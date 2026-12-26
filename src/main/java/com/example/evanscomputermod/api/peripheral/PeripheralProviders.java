package com.example.evanscomputermod.api.peripheral;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Other ways to find a peripheral in a block, for blocks that don't offer
 * {@link PeripheralCapability#PERIPHERAL} themselves (another mod's
 * peripherals, behind that mod's own interface). A computer asks the
 * providers in the order they were registered and takes the first answer.
 */
public final class PeripheralProviders {

    @FunctionalInterface
    public interface Provider {
        /**
         * The peripheral of the block at {@code pos}, seen from its face
         * {@code side}, or null. Server thread. Called on every rescan, so a
         * new wrapper per call must implement {@link IPeripheral#isSame}.
         */
        @Nullable
        IPeripheral find(Level level, BlockPos pos, Direction side);
    }

    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();

    private PeripheralProviders() {
    }

    public static void register(Provider provider) {
        PROVIDERS.add(provider);
    }

    /** The block's own peripheral capability, else the first provider's answer, else null. */
    @Nullable
    public static IPeripheral find(Level level, BlockPos pos, Direction side) {
        IPeripheral own = level.getCapability(PeripheralCapability.PERIPHERAL, pos, side);
        if (own != null) return own;
        for (Provider p : PROVIDERS) {
            IPeripheral found = p.find(level, pos, side);
            if (found != null) return found;
        }
        return null;
    }
}
