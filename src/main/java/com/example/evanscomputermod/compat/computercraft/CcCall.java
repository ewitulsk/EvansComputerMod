package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.api.peripheral.IComputerAccess;
import com.example.evanscomputermod.api.peripheral.PeripheralException;
import dan200.computercraft.api.lua.ILuaCallback;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaTask;
import dan200.computercraft.api.lua.MethodResult;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * One method call: the Lua context a CC method gets, and the waiting it may
 * ask for. A CC method can hand work to the server thread or wait for an
 * event before it returns; in CC the Lua coroutine yields, here the program's
 * thread waits. The events come from a listener of the call's own, so the
 * program still gets every one of them.
 */
final class CcCall implements ILuaContext, AutoCloseable {
    /** How often a waiting call looks for finished work and for its peripheral being gone. */
    private static final long SLICE_MS = 20;
    private static final String TASK_DONE = "task_complete";
    private static final AtomicLong TASKS = new AtomicLong();

    interface Start {
        MethodResult run(ILuaContext context) throws LuaException;
    }

    private final ConcurrentLinkedQueue<Object[]> finished = new ConcurrentLinkedQueue<>();
    @Nullable private final IComputerAccess.EventListener events;

    /** {@code listen}: the method may wait for events, so hear them from before it starts. */
    CcCall(IComputerAccess computer, boolean listen) {
        events = listen ? computer.listen() : null;
    }

    @Nullable
    Object[] run(Start start, BooleanSupplier attached) throws LuaException, PeripheralException {
        MethodResult result = start.run(this);
        ILuaCallback callback;
        while ((callback = result.getCallback()) != null) {
            Object[] yielded = result.getResult();
            String filter = yielded != null && yielded.length > 0 && yielded[0] instanceof String s ? s : null;
            result = callback.resume(await(filter, attached));
        }
        return result.getResult();
    }

    private Object[] await(@Nullable String filter, BooleanSupplier attached) throws PeripheralException {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        boolean onServer = server != null && server.isSameThread();
        while (true) {
            Object[] task;
            while ((task = finished.poll()) != null) {
                if (filter == null || filter.equals(TASK_DONE)) return task;
            }
            if (onServer) throw new PeripheralException("this method waits for an event, which it can't on the server thread");
            if (!attached.getAsBoolean()) throw new PeripheralException("the peripheral was detached during the call");
            try {
                if (events == null || TASK_DONE.equals(filter)) {
                    Thread.sleep(1);
                    continue;
                }
                List<Object> event = events.await(filter, SLICE_MS);
                if (event != null) return CcValues.toCc(event.toArray()).toArray();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("peripheral call interrupted");
            }
        }
    }

    @Override
    public long issueMainThreadTask(LuaTask task) throws LuaException {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) throw new LuaException("the server isn't running");
        long id = TASKS.incrementAndGet();
        server.execute(() -> {
            List<Object> done = new ArrayList<>(List.of(TASK_DONE, (double) id));
            try {
                Object[] results = task.execute();
                done.add(true);
                if (results != null) done.addAll(Arrays.asList(results));
            } catch (LuaException e) {
                done.add(false);
                done.add(e.getMessage());
            } catch (RuntimeException e) {
                CcComputer.warn("a task on the server thread failed", e);
                done.add(false);
                done.add("Java Exception Thrown: " + e);
            }
            finished.add(done.toArray());
        });
        return id;
    }

    @Override
    public void close() {
        if (events != null) events.close();
    }
}
//?}
