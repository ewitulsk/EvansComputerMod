package com.example.evanscomputermod.computer.wasi;

import com.example.evanscomputermod.EvansComputerMod;
import com.example.evanscomputermod.api.wasm.WasmHostFunc;
import com.example.evanscomputermod.api.wasm.WasmInstance;
import com.example.evanscomputermod.api.wasm.WasmModuleHandle;
import com.example.evanscomputermod.api.wasm.WasmRuntime;
import com.example.evanscomputermod.api.wasm.WasmTrap;
import com.example.evanscomputermod.wasm.WasmManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages WASI child processes spawned by the kernel.
 * Each child runs on its own thread with its own {@link WasmInstance}.
 */
public class ProcessManager {

    private final Map<Integer, ProcessEntry> processes = new ConcurrentHashMap<>();
    private final Map<Integer, Path> binaryPaths = new ConcurrentHashMap<>();
    public java.util.List<Path> activeBinaryPaths() { return binaryPaths.entrySet().stream().filter(e -> { var process = processes.get(e.getKey()); return process != null && process.state != ProcessState.ZOMBIE; }).map(Map.Entry::getValue).distinct().toList(); }
    private final AtomicInteger nextPid = new AtomicInteger(1);
    private final Path storagePath;
    private final Map<Integer, SharedFd> kernelFds = new HashMap<>();
    private int nextKernelFd = 4;
    public int openKernel(Path path, int flags, boolean readOnly) {
        boolean writable = (flags & 3) != 0;
        if (readOnly && writable) return -1;
        try {
            var disk = com.example.evanscomputermod.computer.ComputerDisk.at(storagePath);
            return disk.mutate(() -> {
                if ((flags & 4) != 0) { Files.createDirectories(path.getParent()); if (!Files.exists(path)) Files.createFile(path); }
                VfsFileFd fd = new VfsFileFd(path, !writable || (flags & 2) != 0, writable, (flags & 16) != 0, disk);
                if ((flags & 8) != 0 && writable) fd.truncate();
                int result = nextKernelFd++; kernelFds.put(result, new SharedFd(fd)); return result;
            });
        } catch (java.io.IOException ex) { return -1; }
    }
    public int[] createKernelPipe() {
        WasiPipe pipe = new WasiPipe(65536);
        pipe.setOnActivity(() -> activityListener.run());
        int read = nextKernelFd++, write = nextKernelFd++;
        kernelFds.put(read, new SharedFd(new PipeFd(pipe, true)));
        kernelFds.put(write, new SharedFd(new PipeFd(pipe, false)));
        return new int[] {read, write};
    }
    public int closeKernel(int fd) {
        SharedFd descriptor = kernelFds.remove(fd);
        if (descriptor == null) return -1;
        descriptor.close(); return 0;
    }
    private final NetIpcBridge netIpcBridge;
    private final ChildHostBridge childBridge;

    /** Maps PID → stdout pipe (for parent to drain in process_wait). */
    private final Map<Integer, WasiPipe> childOutputPipes = new ConcurrentHashMap<>();
    /** Maps PID → stdin pipe (for parent to forward keyboard input). */
    private final Map<Integer, WasiPipe> childInputPipes = new ConcurrentHashMap<>();

    /** Woken whenever a child writes output or exits (wakes the kernel worker). */
    private volatile Runnable activityListener = () -> {};

    public void setActivityListener(Runnable r) {
        this.activityListener = r != null ? r : () -> {};
    }

    public ProcessManager(Path storagePath, NetIpcBridge netIpcBridge, ChildHostBridge childBridge) {
        this.storagePath = storagePath;
        try {
            com.example.evanscomputermod.computer.ComputerDisk.at(storagePath).mutate(() -> {
                for (String name : List.of("hooks", "acks")) {
                    Path directory = storagePath.resolve(".ecm/" + name);
                    if (Files.isDirectory(directory)) try (var entries = Files.list(directory)) {
                        for (Path path : entries.toList()) if (Files.isRegularFile(path)) Files.delete(path);
                    }
                }
                Files.deleteIfExists(storagePath.resolve(".ecm/checkpoint-request"));
                return null;
            });
        } catch (java.io.IOException ex) { throw new IllegalStateException("Cannot reset checkpoint handshake", ex); }
        this.netIpcBridge = netIpcBridge;
        this.childBridge = childBridge;
    }

    /**
     * Spawn a child WASI process.
     */
    public int spawn(Path wasmPath, String[] argv, java.util.Map<String, String> envVars) {
        return spawn(wasmPath, argv, envVars, 0, 1, 2);
    }
    public int spawn(Path wasmPath, String[] argv, java.util.Map<String, String> envVars, int stdin, int stdout, int stderr) {
        if (processes.values().stream().filter(e -> e.state != ProcessState.ZOMBIE).count()
                >= com.example.evanscomputermod.computer.PortableConfig.PROCESSES.get()) return -1;
        for (int fd : new int[] {stdin, stdout, stderr}) if (fd > 2 && !kernelFds.containsKey(fd)) return -1;
        if (!Files.exists(wasmPath)) {
            EvansComputerMod.LOGGER.warn("WASI spawn: file not found: {}", wasmPath);
            return -1;
        }

        int pid = nextPid.getAndIncrement();
        var childEnv = new HashMap<>(envVars);
        childEnv.put("ECM_PID", Integer.toString(pid));

        WasiPipe stdoutPipe = new WasiPipe(16384);
        WasiPipe stdinPipe = new WasiPipe(4096);
        stdoutPipe.setOnActivity(() -> activityListener.run());
        childOutputPipes.put(pid, stdoutPipe);
        childInputPipes.put(pid, stdinPipe);

        FdTable fdTable = new FdTable();
        fdTable.insertAt(0, stdin > 2 ? kernelFds.get(stdin).retain() : new PipeFd(stdinPipe, true));
        fdTable.insertAt(1, stdout > 2 ? kernelFds.get(stdout).retain() : new PipeFd(stdoutPipe, false));
        fdTable.insertAt(2, stderr > 2 ? kernelFds.get(stderr).retain() : new PipeFd(stdoutPipe, false));

        String name = wasmPath.getFileName().toString();
        CountDownLatch exitLatch = new CountDownLatch(1);
        ProcessEntry entry = new ProcessEntry(pid, name, exitLatch);
        processes.put(pid, entry);
        binaryPaths.put(pid, wasmPath.toAbsolutePath().normalize());

        byte[] wasmBytes;
        try {
            wasmBytes = Files.readAllBytes(wasmPath);
        } catch (Exception e) {
            EvansComputerMod.LOGGER.error("WASI spawn: failed to read {}", wasmPath, e);
            processes.remove(pid);
            childOutputPipes.remove(pid);
            return -1;
        }

        Thread childThread = new Thread(() -> {
            int exitCode = runWasiProcess(wasmBytes, argv, fdTable, pid, childEnv);
            entry.exitCode = exitCode;
            entry.state = ProcessState.ZOMBIE;
            // Requests the dead child left queued can never be answered.
            netIpcBridge.cancelPending(pid);
            fdTable.closeAll();
            stdoutPipe.closeWrite();
            stdinPipe.closeRead();
            exitLatch.countDown();
            activityListener.run();
            EvansComputerMod.LOGGER.debug("WASI process {} ({}) exited with code {}",
                    pid, name, exitCode);
        }, "WASI-PID-" + pid);
        childThread.setDaemon(true);
        entry.thread = childThread;
        childThread.start();

        EvansComputerMod.LOGGER.info("Spawned WASI process {} ({})", pid, name);
        return pid;
    }

    /** Cooperative hooks must use disk-only operations; a failed hook rejects the image. */
    public void checkpoint() throws Exception {
        var disk = com.example.evanscomputermod.computer.ComputerDisk.at(storagePath);
        String token = UUID.randomUUID().toString();
        var expected = processes.values().stream().filter(e -> e.state != ProcessState.ZOMBIE)
                .map(e -> e.pid).filter(pid -> Files.exists(storagePath.resolve(".ecm/hooks/" + pid))).toList();
        if (expected.isEmpty()) return;
        disk.mutate(() -> { Files.createDirectories(storagePath.resolve(".ecm")); Files.writeString(storagePath.resolve(".ecm/checkpoint-request"), token); return null; });
        long deadline = System.nanoTime() + 500_000_000L;
        for (int pid : expected) {
            Path ack = storagePath.resolve(".ecm/acks/" + pid);
            while (!Files.exists(ack) || !token.equals(Files.readString(ack))) {
                if (System.nanoTime() >= deadline) throw new java.io.IOException("Checkpoint hook failed for PID " + pid);
                Thread.sleep(5);
            }
        }
    }
    public WasiPipe getChildOutputPipe(int pid) { return childOutputPipes.get(pid); }
    public WasiPipe getChildInputPipe(int pid)  { return childInputPipes.get(pid); }

    // --- Non-blocking accessors for the kernel (event-driven job control) ---

    /**
     * Exit status without blocking.
     * @return the exit code if the process has exited, {@code null} if it is
     *         still running; {@code Integer.MIN_VALUE} if the pid is unknown.
     */
    public Integer tryWait(int pid) {
        ProcessEntry entry = processes.get(pid);
        if (entry == null) return Integer.MIN_VALUE;
        if (entry.state != ProcessState.ZOMBIE) return null;
        entry.exitReported = true;
        return entry.exitCode != null ? entry.exitCode : -1;
    }

    /**
     * Non-blocking read of the child's terminal output. Once the exit has
     * been reported and the pipe is drained, the process entry is reaped.
     * @return bytes read, 0 if none available, -1 if the pid is unknown
     */
    public int readOutput(int pid, byte[] buf) {
        WasiPipe pipe = childOutputPipes.get(pid);
        if (pipe == null) return -1;
        int n = pipe.tryRead(buf);
        if (n == 0) {
            ProcessEntry entry = processes.get(pid);
            if (entry != null && entry.exitReported && !pipe.hasData()) {
                reap(pid);
            }
        }
        return n;
    }

    /** Non-blocking write to the child's stdin. Returns bytes accepted or -1. */
    public int writeInput(int pid, byte[] data) {
        WasiPipe pipe = childInputPipes.get(pid);
        if (pipe == null) return -1;
        return pipe.tryWrite(data, 0, data.length);
    }

    private void reap(int pid) {
        processes.remove(pid);
        binaryPaths.remove(pid);
        childOutputPipes.remove(pid);
        childInputPipes.remove(pid);
    }

    public int waitForExit(int pid) {
        ProcessEntry entry = processes.get(pid);
        if (entry == null) return -1;

        try {
            entry.exitLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }

        int code = entry.exitCode != null ? entry.exitCode : -1;
        processes.remove(pid);
        binaryPaths.remove(pid);
        childOutputPipes.remove(pid);
        childInputPipes.remove(pid);
        return code;
    }

    public ProcessState getState(int pid) {
        ProcessEntry entry = processes.get(pid);
        if (entry == null) return ProcessState.ZOMBIE;
        return entry.state;
    }

    public int kill(int pid) {
        ProcessEntry entry = processes.get(pid);
        if (entry == null) return -1;
        if (entry.thread != null) {
            entry.thread.interrupt();
        }
        return 0;
    }

    /**
     * Interrupt every running child process. Their blocking host functions
     * (e.g. NetIpcBridge.callBlocking, poll_oneoff sleeps) will throw
     * InterruptedException and unwind; their Rust main loops then observe
     * the resulting errors and return naturally. Called from
     * {@code ComputerInstance.interrupt()} on Ctrl+T so killed children
     * release their kernel-side IPC sessions instead of sitting blocked
     * for the full 30-second socket timeout.
     */
    public void killAll() {
        for (ProcessEntry entry : processes.values()) {
            if (entry.thread != null && entry.thread.isAlive()) {
                entry.thread.interrupt();
            }
        }
    }

    /**
     * Snapshot of currently-known PIDs (live or zombie). The returned list
     * is a defensive copy and safe to iterate without holding any locks.
     * Used by the worker thread to reap dead sessions on its main loop.
     */
    public java.util.List<Integer> snapshotPids() {
        return new java.util.ArrayList<>(processes.keySet());
    }

    /**
     * True if a process for {@code pid} exists and its worker thread is
     * still alive. False for unknown PIDs or after the thread has exited.
     */
    public boolean isAlive(int pid) {
        ProcessEntry entry = processes.get(pid);
        return entry != null && entry.thread != null && entry.thread.isAlive();
    }

    /**
     * List all processes as JSON-like string.
     */
    public String listProcesses() {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (ProcessEntry entry : processes.values()) {
            if (!first) sb.append(",");
            sb.append(String.format("{\"pid\":%d,\"name\":\"%s\",\"state\":\"%s\"}",
                    entry.pid, entry.name, entry.state));
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    // --- Private: run the child WASM process ---

    private int runWasiProcess(byte[] wasmBytes, String[] argv, FdTable fdTable, int pid,
                               java.util.Map<String, String> envVars) {
        WasmRuntime runtime = WasmManager.runtime();
        if (runtime == null) {
            EvansComputerMod.LOGGER.error("WASI PID {}: no WASM runtime bound", pid);
            return 1;
        }

        WasiFunctions.WasiState state = new WasiFunctions.WasiState(fdTable, argv, storagePath, envVars);
        WasmInstance instance = null;

        try {
            WasmModuleHandle module = runtime.compile(wasmBytes);

            // Build the import list. Handlers reference state.instance for
            // memory access; we set state.instance below before any host
            // function can run, so the closure-capture of `state` is safe.
            List<WasmHostFunc> imports = new ArrayList<>();
            WasiFunctions.register(state, imports, childBridge);
            WasiFunctions.registerSocketFunctions(state, imports, netIpcBridge, pid);

            instance = runtime.instantiate(module, imports);
            state.instance = instance;

            if (instance.hasExport("_start")) {
                instance.callExport("_start");
                return 0;
            } else if (instance.hasExport("main")) {
                instance.callExport("main");
                return 0;
            } else {
                EvansComputerMod.LOGGER.warn("WASI PID {}: no _start or main function", pid);
                return 127;
            }
        } catch (WasmTrap e) {
            if (e.kind() == WasmTrap.Kind.EXIT) {
                return e.exitCode();
            }
            if (e.kind() == WasmTrap.Kind.INTERRUPTED) {
                EvansComputerMod.LOGGER.info("WASI PID {} interrupted", pid);
                Thread.interrupted(); // clear the flag so the finally block runs cleanly
                return 130; // SIGINT-equivalent
            }
            // Old wasmtime path used to bury proc_exit() in arbitrary error
            // chains; now WasmTrap.Kind.EXIT covers it cleanly. Anything
            // else here is a real crash.
            EvansComputerMod.LOGGER.error("WASI PID {} crashed: {}", pid, e.getMessage(), e);
            return 1;
        } catch (Throwable e) {
            // NetIpcBridge.callBlocking and poll_oneoff throw a plain
            // RuntimeException("... interrupted") when Ctrl+T fires
            // processManager.killAll(). A runtime that doesn't classify that
            // as WasmTrap.Kind.INTERRUPTED lands here; treat it as a clean
            // shutdown (exit code 130 = 128 + SIGINT), not a crash.
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (msg.contains("interrupted") || Thread.currentThread().isInterrupted()) {
                EvansComputerMod.LOGGER.debug("WASI PID {} interrupted, exiting", pid);
                Thread.interrupted(); // clear the flag so the finally block runs cleanly
                return 130;
            }
            EvansComputerMod.LOGGER.error("WASI PID {} crashed", pid, e);
            return 1;
        } finally {
            fdTable.closeAll();
            if (state.peripheralEvents != null && childBridge != null) {
                childBridge.peripheralUnsubscribe(state.peripheralEvents);
            }
            if (instance != null) {
                try { instance.close(); } catch (Exception ignored) {}
            }
        }
    }

    // --- Inner types ---

    public enum ProcessState { RUNNING, ZOMBIE }

    static class ProcessEntry {
        final int pid;
        final String name;
        volatile ProcessState state = ProcessState.RUNNING;
        volatile Integer exitCode;
        /** Set once the kernel has observed the exit (tryWait). */
        volatile boolean exitReported;
        Thread thread;
        final CountDownLatch exitLatch;

        ProcessEntry(int pid, String name, CountDownLatch exitLatch) {
            this.pid = pid;
            this.name = name;
            this.exitLatch = exitLatch;
        }
    }
}
