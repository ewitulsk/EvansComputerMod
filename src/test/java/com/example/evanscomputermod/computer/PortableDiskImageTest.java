package com.example.evanscomputermod.computer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.*;
import java.util.Base64;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class PortableDiskImageTest {
    @TempDir Path temp;

    @Test void roundTripBinaryAndNestedFilesAndDeletions() throws Exception {
        Path source = temp.resolve("source");
        Files.createDirectories(source.resolve("etc"));
        Files.createDirectories(source.resolve("empty/nested"));
        Files.writeString(source.resolve("etc/start.py"), "print('drive')\n");
        Files.write(source.resolve("binary"), new byte[]{0, -1, 5});
        String image = PortableDiskImage.capture(source);
        Path dest = temp.resolve("dest");
        Files.createDirectories(dest);
        Files.writeString(dest.resolve("stale"), "must disappear");
        PortableDiskImage.restore(dest, image);
        assertEquals("print('drive')\n", Files.readString(dest.resolve("etc/start.py")));
        assertArrayEquals(new byte[]{0, -1, 5}, Files.readAllBytes(dest.resolve("binary")));
        assertFalse(Files.exists(dest.resolve("stale")));
        assertTrue(Files.isDirectory(dest.resolve("empty/nested")));
        assertEquals(image, PortableDiskImage.capture(dest));
    }

    @Test void copiesHaveIndependentCaches() throws Exception {
        Path source = temp.resolve("source");
        Files.createDirectories(source);
        Files.writeString(source.resolve("state"), "original");
        String image = PortableDiskImage.capture(source);
        PortableDiskImage.restore(temp.resolve("a"), image);
        PortableDiskImage.restore(temp.resolve("b"), image);
        Files.writeString(temp.resolve("a/state"), "changed");
        assertEquals("original", Files.readString(temp.resolve("b/state")));
    }

    @Test void absentDiskRestoresEmpty() throws Exception {
        Path target = temp.resolve("empty");
        PortableDiskImage.restore(target, PortableDiskImage.capture(temp.resolve("missing")));
        try (var paths = Files.list(target)) { assertEquals(0, paths.count()); }
    }

    @Test void rejectsTraversalWithoutChangingOldDisk() throws Exception {
        Path target = temp.resolve("disk");
        Files.createDirectories(target);
        Files.writeString(target.resolve("keep"), "safe");
        for (String name : new String[]{"../escape", "/absolute", "C:/escape", "a\\b", "a/../b", "a./b"}) {
            assertThrows(IOException.class, () -> PortableDiskImage.restore(target, zip(name, new byte[]{1})));
        }
        assertEquals("safe", Files.readString(target.resolve("keep")));
        assertFalse(Files.exists(temp.resolve("escape")));
    }

    @Test void rejectsZipBomb() throws Exception {
        String image = zip("bomb", new byte[PortableDiskImage.MAX_BYTES + 1]);
        assertThrows(IOException.class, () -> PortableDiskImage.decode(image));
    }

    @Test void rejectsTruncatedAndFakeZipWithoutReplacingDisk() throws Exception {
        byte[] valid = Base64.getDecoder().decode(zip("state", new byte[]{1}));
        String truncated = Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(valid, valid.length - 22));
        Path root = temp.resolve("old");
        Files.createDirectories(root);
        Files.writeString(root.resolve("keep"), "safe");
        assertThrows(IOException.class, () -> PortableDiskImage.restore(root, truncated));
        byte[] fake = new byte[30]; fake[0] = 'P'; fake[1] = 'K';
        assertThrows(IOException.class, () -> PortableDiskImage.restore(root, Base64.getEncoder().encodeToString(fake)));
        assertEquals("safe", Files.readString(root.resolve("keep")));
    }

    @Test void rejectsMalformedEncodingAndOversizedCapture() throws Exception {
        assertThrows(IOException.class, () -> PortableDiskImage.decode("not base64"));
        assertThrows(IOException.class, () -> PortableDiskImage.decode(Base64.getEncoder().encodeToString("garbage".getBytes())));
        Files.createDirectories(temp.resolve("large"));
        Files.write(temp.resolve("large/file"), new byte[PortableDiskImage.MAX_BYTES + 1]);
        assertThrows(IOException.class, () -> PortableDiskImage.capture(temp.resolve("large")));
    }

    @Test void timestampsAndPortableNamesSurviveOrFailBeforeReplacement() throws Exception {
        Path source = temp.resolve("metadata"); Files.createDirectories(source);
        Files.writeString(source.resolve("run.py"), "pass");
        var timestamp = java.nio.file.attribute.FileTime.fromMillis(1700000000000L);
        Files.setLastModifiedTime(source.resolve("run.py"), timestamp);
        Path target = temp.resolve("restored"); PortableDiskImage.restore(target, PortableDiskImage.capture(source));
        assertEquals(timestamp, Files.getLastModifiedTime(target.resolve("run.py")));
        for (String name : new String[] {"CON", "nul.txt", "a?b", "x/COM1.py"})
            assertThrows(IOException.class, () -> PortableDiskImage.restore(target, zip(name, new byte[0])));
        assertEquals("pass", Files.readString(target.resolve("run.py")));
    }
    private static String zip(String name, byte[] data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(data);
            zip.closeEntry();
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    @Test void rejectsCaseAliasedImplicitDirectories() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String name : new String[]{"Route/one", "route/two"}) {
                zip.putNextEntry(new ZipEntry(name)); zip.write(1); zip.closeEntry();
            }
        }
        assertThrows(IOException.class, () -> PortableDiskImage.decode(Base64.getEncoder().encodeToString(bytes.toByteArray())));
    }
}
