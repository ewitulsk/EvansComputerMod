package com.example.evanscomputermod.computer;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Version 1: base64 ZIP of the writable root. Bundled /bin is a separate mount. */
public final class PortableDiskImage {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int MAX_ARCHIVE = 2 * 1024 * 1024;
    public static final int MAX_FILES = 4096;
    private PortableDiskImage() {}

    public static String capture(Path root) throws IOException {
        var bytes = new ByteArrayOutputStream();
        long total = 0;
        int count = 0;
        var folded = new HashSet<String>();
        try (var zip = new ZipOutputStream(bytes)) {
            if (Files.exists(root)) {
                try (var paths = Files.walk(root)) {
                    for (Path path : paths.sorted().toList()) {
                        if (path.equals(root)) continue;
                        if (Files.isSymbolicLink(path)) throw new IOException("Disk contains a symbolic link");
                        if (!folded.add(root.relativize(path).toString().replace('\\', '/').toLowerCase(Locale.ROOT)))
                            throw new IOException("Case-colliding disk paths");
                        if (Files.isDirectory(path)) {
                            if (++count > MAX_FILES) throw new IOException("Too many disk entries");
                            String name = root.relativize(path).toString().replace('\\', '/');
                            validateName(name);
                            var entry = new ZipEntry(name + "/");
                            setMetadata(entry, path);
                            zip.putNextEntry(entry);
                            zip.closeEntry();
                            continue;
                        }
                        if (!Files.isRegularFile(path)) throw new IOException("Disk contains a special file");
                        if (++count > MAX_FILES) throw new IOException("Too many disk files");
                        byte[] data;
                        try (var in = Files.newInputStream(path)) {
                            data = in.readNBytes((int)(MAX_BYTES - total + 1));
                        }
                        total += data.length;
                        if (total > MAX_BYTES) throw new IOException("Disk image exceeds 8 MiB");
                        String name = root.relativize(path).toString().replace('\\', '/');
                        validateName(name);
                        var entry = new ZipEntry(name);
                        setMetadata(entry, path);
                        zip.putNextEntry(entry);
                        zip.write(data);
                        zip.closeEntry();
                        if (bytes.size() > MAX_ARCHIVE) throw new IOException("Compressed disk exceeds 2 MiB");
                    }
                }
            }
        }
        if (bytes.size() > MAX_ARCHIVE) throw new IOException("Compressed disk exceeds 2 MiB");
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private record Decoded(Map<String, byte[]> files, Map<String, java.nio.file.attribute.FileTime> times, Map<String, Integer> modes) {}
    public static Map<String, byte[]> decode(String encoded) throws IOException { return readImage(encoded).files(); }
    private static Decoded readImage(String encoded) throws IOException {
        if (encoded.length() > ((MAX_ARCHIVE + 2) / 3) * 4) throw new IOException("Disk archive too large");
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException ex) { throw new IOException("Invalid disk encoding", ex); }
        // ZipInputStream otherwise silently accepts arbitrary non-ZIP input as an empty disk.
        if (bytes.length < 22 || bytes[0] != 'P' || bytes[1] != 'K') throw new IOException("Invalid ZIP image");
        int expectedEntries = zipEntryCount(bytes);
        var files = new LinkedHashMap<String, byte[]>();
        var times = new LinkedHashMap<String, java.nio.file.attribute.FileTime>();
        var modes = new HashMap<String, Integer>();
        var folded = new HashSet<String>();
        int total = 0;
        var spelling = new HashMap<String, String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) name = name.substring(0, name.length() - 1);
                validateName(name);
                // ZIP authors may omit directory entries. Detect aliases in implicit parents too.
                String prefix = "";
                for (String part : name.split("/")) {
                    prefix = prefix.isEmpty() ? part : prefix + "/" + part;
                    String previous = spelling.putIfAbsent(prefix.toLowerCase(Locale.ROOT), prefix);
                    if (previous != null && !previous.equals(prefix)) throw new IOException("Case-colliding disk paths");
                }
                if (!folded.add(name.toLowerCase(Locale.ROOT))) throw new IOException("Case-colliding disk paths");
                if (entry.getLastModifiedTime() != null) times.put(name, entry.getLastModifiedTime());
                byte[] extra = entry.getExtra();
                if (extra != null) for (int i = 0; i + 4 <= extra.length;) {
                    int id = u16(extra, i), len = u16(extra, i + 2); i += 4;
                    if (i + len > extra.length) throw new IOException("Invalid ZIP metadata");
                    if (id == 0xec01 && len == 2) modes.put(name, u16(extra, i));
                    i += len;
                }
                if (files.size() >= MAX_FILES || files.containsKey(name)) throw new IOException("Invalid disk file table");
                if (entry.isDirectory()) {
                    files.put(name, null);
                    zip.closeEntry();
                    continue;
                }
                byte[] data = zip.readNBytes(MAX_BYTES - total + 1);
                total += data.length;
                if (total > MAX_BYTES) throw new IOException("Expanded disk exceeds 8 MiB");
                files.put(name, data);
            }
        }
        if (files.size() != expectedEntries) throw new IOException("Truncated ZIP file table");
        return new Decoded(files, times, modes);
    }

    private static void setMetadata(ZipEntry entry, Path path) throws IOException {
        entry.setLastModifiedTime(Files.getLastModifiedTime(path));
        try {
            var permissions = Files.getPosixFilePermissions(path);
            int mask = 0;
            for (var permission : permissions) mask |= 1 << permission.ordinal();
            entry.setExtra(new byte[] {1, (byte)0xec, 2, 0, (byte)mask, (byte)(mask >>> 8)});
        } catch (UnsupportedOperationException ignored) { }
    }

    private static int zipEntryCount(byte[] bytes) throws IOException {
        // Require the ZIP end record. Otherwise a truncated or PK-prefixed non-ZIP blob
        // can look like an empty disk to ZipInputStream and erase a valid cache.
        for (int i = bytes.length - 22; i >= Math.max(0, bytes.length - 65557); i--) {
            if (bytes[i] != 'P' || bytes[i + 1] != 'K' || bytes[i + 2] != 5 || bytes[i + 3] != 6) continue;
            if (i + 22 + u16(bytes, i + 20) != bytes.length) continue;
            if (u16(bytes, i + 4) != 0 || u16(bytes, i + 6) != 0 || u16(bytes, i + 8) != u16(bytes, i + 10))
                throw new IOException("Multipart ZIP images are unsupported");
            int count = u16(bytes, i + 10);
            if (count > MAX_FILES) throw new IOException("Too many disk entries");
            return count;
        }
        throw new IOException("Missing ZIP end record");
    }

    private static int u16(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8);
    }

    public static void validatePath(String name) throws IOException { validateName(name); }

    private static void validateName(String name) throws IOException {
        if (name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains(":"))
            throw new IOException("Invalid disk path");
        for (String part : name.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.endsWith(".") || part.endsWith(" ") || part.chars().anyMatch(c -> c < 32 || "<>\"|?*".indexOf(c) >= 0)
                    || part.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?"))
                throw new IOException("Invalid disk path");
        }
    }

    /** Validate completely before touching the old disk. The image replaces the cache, including deletions. */
    public static void restore(Path root, String encoded) throws IOException {
        Decoded image = readImage(encoded);
        Map<String, byte[]> files = image.files();
        root = root.toAbsolutePath().normalize();
        Files.createDirectories(root.getParent());
        if (Files.isSymbolicLink(root)) throw new IOException("Disk root is a symbolic link");
        Path staging = Files.createTempDirectory(root.getParent(), "image-stage-");
        Path backup = root.resolveSibling(root.getFileName() + ".backup-" + UUID.randomUUID());
        boolean moved = false;
        try {
            for (var file : files.entrySet()) {
                Path target = staging.resolve(file.getKey()).normalize();
                if (!target.startsWith(staging)) throw new IOException("Path escapes disk root");
                if (file.getValue() == null) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.write(target, file.getValue());
            }
            for (var file : image.modes().entrySet()) {
                var permissions = java.util.EnumSet.noneOf(java.nio.file.attribute.PosixFilePermission.class);
                for (var permission : java.nio.file.attribute.PosixFilePermission.values())
                    if ((file.getValue() & (1 << permission.ordinal())) != 0) permissions.add(permission);
                try { Files.setPosixFilePermissions(staging.resolve(file.getKey()), permissions); }
                catch (UnsupportedOperationException ignored) { }
            }
            for (var time : image.times().entrySet().stream().sorted(Map.Entry.<String, java.nio.file.attribute.FileTime>comparingByKey().reversed()).toList())
                Files.setLastModifiedTime(staging.resolve(time.getKey()), time.getValue());
            if (Files.exists(root)) { Files.move(root, backup); moved = true; }
            try { Files.move(staging, root); }
            catch (IOException ex) {
                if (moved) Files.move(backup, root);
                throw ex;
            }
        } finally {
            removeTree(staging);
        }
        if (moved) removeTree(backup);
    }

    private static void removeTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        try (var paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
