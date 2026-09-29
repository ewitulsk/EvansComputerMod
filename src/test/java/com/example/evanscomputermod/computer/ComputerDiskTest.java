package com.example.evanscomputermod.computer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
class ComputerDiskTest {
    @TempDir Path temp;
    @Test void migratesLegacyWithoutRemovingRollbackCopy() throws Exception {
        Path legacy = temp.resolve("legacy"); Files.createDirectories(legacy);
        Files.writeString(legacy.resolve("state"), "old");
        var disk = ComputerDisk.at(temp.resolve("world")); disk.migrate(legacy);
        disk.write(disk.resolve("state"), "new".getBytes()); disk.migrate(legacy);
        assertEquals("new", Files.readString(disk.resolve("state")));
        assertEquals("old", Files.readString(legacy.resolve("state")));
    }
    @Test void cachedSnapshotChangesOnlyAfterGuestMutation() throws Exception {
        var disk = ComputerDisk.at(temp.resolve("disk")); disk.migrate(temp.resolve("missing"));
        disk.write(disk.resolve("state"), "a".getBytes()); String first = disk.snapshot();
        assertSame(first, disk.snapshot()); disk.write(disk.resolve("state"), "a".getBytes());
        assertSame(first, disk.snapshot()); disk.write(disk.resolve("state"), "b".getBytes());
        assertNotEquals(first, disk.snapshot());
        assertArrayEquals("b".getBytes(), PortableDiskImage.decode(disk.snapshot()).get("state"));
    }
    @Test void snapshotCannotSplitAWriteTransaction() throws Exception {
        var disk = ComputerDisk.at(temp.resolve("disk")); disk.migrate(temp.resolve("missing"));
        var started = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CountDownLatch(1);
        var writer = java.util.concurrent.CompletableFuture.runAsync(() -> {
            try { disk.mutate(() -> { Files.writeString(disk.resolve("one"), "same"); started.countDown();
                try { finish.await(); } catch (InterruptedException ex) { throw new IOException(ex); }
                Files.writeString(disk.resolve("two"), "same"); return null; }); }
            catch (IOException ex) { throw new RuntimeException(ex); }
        });
        started.await();
        var image = java.util.concurrent.CompletableFuture.supplyAsync(() -> { try { return disk.snapshot(); } catch(IOException ex) { throw new RuntimeException(ex); } });
        assertFalse(image.isDone()); finish.countDown(); writer.get(2, java.util.concurrent.TimeUnit.SECONDS);
        var files = PortableDiskImage.decode(image.get(2, java.util.concurrent.TimeUnit.SECONDS));
        assertArrayEquals(files.get("one"), files.get("two"));
    }
    @Test void externalEditsInvalidateTheCachedImage() throws Exception {
        var disk = ComputerDisk.at(temp.resolve("watched")); disk.migrate(temp.resolve("missing"));
        disk.write(disk.resolve("state"), "old".getBytes()); disk.snapshot();
        Files.writeString(disk.resolve("state"), "new");
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (!new String(PortableDiskImage.decode(disk.snapshot()).get("state")).equals("new") && System.nanoTime() < deadline) Thread.sleep(10);
        assertEquals("new", new String(PortableDiskImage.decode(disk.snapshot()).get("state")));
    }
    @Test void rejectedRestoreKeepsPreviousImageAndDisk() throws Exception {
        var disk = ComputerDisk.at(temp.resolve("disk")); disk.write(disk.resolve("keep"), "safe".getBytes());
        String before = disk.snapshot(); assertThrows(IOException.class, () -> disk.restore("bad"));
        assertEquals(before, disk.snapshot()); assertEquals("safe", Files.readString(disk.resolve("keep")));
    }
}
