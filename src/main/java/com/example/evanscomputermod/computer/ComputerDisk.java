package com.example.evanscomputermod.computer;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** All guest writes and image capture share a lock; images are cached by mutation generation. */
public final class ComputerDisk {
    private static final Map<Path, ComputerDisk> DISKS = new ConcurrentHashMap<>();
    public static ComputerDisk at(Path root) {
        return DISKS.computeIfAbsent(root.toAbsolutePath().normalize(), ComputerDisk::new);
    }
    public static ComputerDisk forFile(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        return DISKS.values().stream().filter(d -> absolute.startsWith(d.root))
                .max(java.util.Comparator.comparingInt(d -> d.root.getNameCount()))
                .orElseGet(() -> at(absolute.getParent()));
    }
    private final Path root;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private WatchService watcher;
    private final Map<WatchKey, Path> watched = new HashMap<>();
    private long generation, cachedGeneration = -1;
    private void watch() throws IOException {
        if (!Files.exists(root)) return;
        if (watcher == null) { watcher = root.getFileSystem().newWatchService(); registerTree(root); }
        WatchKey key;
        while ((key = watcher.poll()) != null) {
            Path directory = watched.get(key);
            for (var event : key.pollEvents()) {
                generation++;
                if (event.kind() == StandardWatchEventKinds.ENTRY_CREATE && directory != null) {
                    Path path = directory.resolve((Path) event.context());
                    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) registerTree(path);
                }
            }
            if (!key.reset()) watched.remove(key);
        }
    }
    private void registerTree(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.filter(p -> Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).toList())
                watched.put(path.register(watcher, StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE), path);
        }
    }
    public static void closeAll() { for (Path path : List.copyOf(DISKS.keySet())) forget(path); }
    public static void forget(Path path) {
        var disk = DISKS.remove(path.toAbsolutePath().normalize());
        if (disk == null) return;
        disk.lock.writeLock().lock();
        try { if (disk.watcher != null) disk.watcher.close(); disk.watcher = null; disk.watched.clear(); disk.cached = ""; disk.cachedGeneration = -1; }
        catch (IOException ignored) { }
        finally { disk.lock.writeLock().unlock(); }
    }
    private String cached = "";
    private ComputerDisk(Path root) { this.root = root; }
    public Path root() { return root; }
    @FunctionalInterface public interface IO<T> { T run() throws IOException; }
    public <T> T mutate(IO<T> action) throws IOException {
        lock.writeLock().lock();
        try { return action.run(); }
        finally { generation++; lock.writeLock().unlock(); }
    }
    public void write(Path path, byte[] bytes) throws IOException {
        lock.writeLock().lock();
        try {
            if (!path.toAbsolutePath().normalize().startsWith(root)) throw new IOException("Path escapes computer disk");
            if (Files.exists(path) && Arrays.equals(Files.readAllBytes(path), bytes)) return;
            Files.createDirectories(path.getParent());
            Files.write(path, bytes); generation++;
        } finally { lock.writeLock().unlock(); }
    }
    public <T> T read(IO<T> action) throws IOException {
        lock.readLock().lock();
        try { return action.run(); } finally { lock.readLock().unlock(); }
    }
    public void invalidate() { lock.writeLock().lock(); try { generation++; } finally { lock.writeLock().unlock(); } }
    public String snapshot() throws IOException {
        lock.writeLock().lock();
        try {
            watch();
            if (generation != cachedGeneration) {
                String captured = PortableDiskImage.capture(root);
                if (!captured.equals(cached)) cached = captured;
                cachedGeneration = generation;
            }
            return cached;
        } finally { lock.writeLock().unlock(); }
    }
    public void restore(String image) throws IOException {
        mutate(() -> {
            if (watcher != null) { watcher.close(); watcher = null; watched.clear(); }
            PortableDiskImage.restore(root, image); watch(); return null;
        });
    }
    public void migrate(Path legacy) throws IOException {
        if (Files.exists(root)) return;
        if (Files.exists(legacy)) restore(PortableDiskImage.capture(legacy));
        else Files.createDirectories(root);
        lock.writeLock().lock(); try { watch(); } finally { lock.writeLock().unlock(); }
        // The legacy copy is retained for rollback; it is never modified after migration.
    }
    public Path resolve(String relative) throws IOException {
        PortableDiskImage.validatePath(relative);
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) throw new IOException("Path escapes computer disk");
        Path check = path;
        while (check != null && check.startsWith(root)) {
            if (Files.isSymbolicLink(check)) throw new IOException("Symlinks are unsupported");
            check = check.getParent();
        }
        return path;
    }
}
