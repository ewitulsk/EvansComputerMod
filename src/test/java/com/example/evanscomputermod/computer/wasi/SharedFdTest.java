package com.example.evanscomputermod.computer.wasi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
class SharedFdTest {
    @TempDir Path temp;
    @Test void redirectedFileRetainsSeekMetadataAndLifetimeAfterKernelClosesItsLease() throws Exception {
        Path file = temp.resolve("result"); Files.writeString(file, "abc");
        var raw = new VfsFileFd(file, true, true, false);
        var kernel = new SharedFd(raw); var child = kernel.retain(); kernel.close();
        var resource = assertInstanceOf(VfsFileFd.class, SharedFd.resource(child));
        assertEquals(3, resource.size()); assertEquals(1, resource.seek(1, 0));
        byte[] b = new byte[2]; assertEquals(2, child.read(b, 0, 2)); assertArrayEquals("bc".getBytes(), b);
        child.close(); assertThrows(IOException.class, resource::size);
    }
}
