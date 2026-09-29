package com.example.evanscomputermod.computer.wasi;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
/** A kernel descriptor remains open until all children have released their leases. */
public final class SharedFd implements WasiFileDescriptor {
    private final WasiFileDescriptor delegate;
    private final AtomicInteger references = new AtomicInteger(1);
    public SharedFd(WasiFileDescriptor delegate) { this.delegate = delegate; }
    public static WasiFileDescriptor resource(WasiFileDescriptor descriptor) {
        return descriptor instanceof SharedFd shared ? shared.delegate : descriptor;
    }
    public SharedFd retain() { references.incrementAndGet(); return this; }
    public int read(byte[] b, int o, int n) throws IOException { return delegate.read(b,o,n); }
    public int write(byte[] b, int o, int n) throws IOException { return delegate.write(b,o,n); }
    public void close() { if (references.decrementAndGet() == 0) delegate.close(); }
    public boolean isReadable() { return delegate.isReadable(); }
    public boolean isWritable() { return delegate.isWritable(); }
}
