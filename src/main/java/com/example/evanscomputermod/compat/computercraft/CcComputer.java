package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.EvansComputerMod;
import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.api.filesystem.WritableMount;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.WorkMonitor;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * An ECM computer as a ComputerCraft peripheral sees it. There is one per
 * attachment, for as long as it lasts: CC's peripherals tell computers apart
 * by this object (a wired modem keeps its network's peripherals under it).
 *
 * <p>CC reserves implementing this interface for itself; it is the one part
 * of the bridge a CC update could break by adding to it, which
 * {@link CcCompat#incompatible} then handles.
 */
final class CcComputer implements IComputerAccess {
    private final com.example.evanscomputermod.api.peripheral.IComputerAccess ours;
    private final CcPeripheral peripheral;

    CcComputer(com.example.evanscomputermod.api.peripheral.IComputerAccess ours, CcPeripheral peripheral) {
        this.ours = ours;
        this.peripheral = peripheral;
    }

    @Override
    public int getID() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? CcComputerIds.FIRST : CcComputerIds.of(server, ours.getComputerId());
    }

    @Override
    public String getAttachmentName() {
        return ours.getAttachmentName();
    }

    /**
     * CC's events carry the attachment name themselves where they have one.
     * A wired modem says {@code peripheral} and {@code peripheral_detach} for
     * what comes and goes on its network: those become peripherals of this
     * computer, and the computer posts its own events for them.
     */
    @Override
    public void queueEvent(String event, @Nullable Object... arguments) {
        if (peripheral.isHub() && arguments != null && arguments.length > 0 && arguments[0] instanceof String name) {
            if (event.equals("peripheral")) {
                ours.publish(name, new CcRemotePeripheral(peripheral, ours, name));
                return;
            }
            if (event.equals("peripheral_detach")) {
                ours.withdraw(name);
                return;
            }
        }
        ours.queueRawEvent(event, CcValues.event(arguments));
    }

    @Override
    public Map<String, IPeripheral> getAvailablePeripherals() {
        Map<String, IPeripheral> out = new LinkedHashMap<>();
        ours.getAvailablePeripherals().forEach((name, p) -> {
            if (p instanceof CcPeripheral cc) out.put(name, cc.target());
        });
        return out;
    }

    @Override
    @Nullable
    public IPeripheral getAvailablePeripheral(String name) {
        return getAvailablePeripherals().get(name);
    }

    /** Our computers can't mount a CC filesystem; null is CC's own answer for "not mounted". */
    @Override
    @Nullable
    public String mount(String desiredLocation, Mount mount, String driveName) {
        return null;
    }

    @Override
    @Nullable
    public String mountWritable(String desiredLocation, WritableMount mount, String driveName) {
        return null;
    }

    @Override
    public void unmount(@Nullable String location) {
    }

    /** Our computers have no budget for work on the server thread. */
    @Override
    public WorkMonitor getMainThreadMonitor() {
        return UNLIMITED;
    }

    private static final WorkMonitor UNLIMITED = new WorkMonitor() {
        @Override
        public boolean canWork() {
            return true;
        }

        @Override
        public boolean shouldWork() {
            return true;
        }

        @Override
        public void trackWork(long time, TimeUnit unit) {
        }
    };

    static void warn(String what, RuntimeException e) {
        EvansComputerMod.LOGGER.warn("ComputerCraft peripheral: {}", what, e);
    }
}
//?}
