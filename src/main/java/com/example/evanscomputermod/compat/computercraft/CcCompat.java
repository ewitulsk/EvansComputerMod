package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.EvansComputerMod;
import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralProviders;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * CC:Tweaked integration (docs/CC_PERIPHERALS.md): any block that offers a
 * ComputerCraft peripheral is a peripheral of an ECM computer next to it.
 * Only classloaded when CC:Tweaked is installed ({@link #register} is called
 * behind a {@code ModList} check). Compiled against the API of the oldest CC
 * release for Minecraft 1.21.1 and nothing but its public API, which every
 * later release so far kept.
 */
public final class CcCompat {

    public static final String MOD_ID = "computercraft";

    private static volatile boolean broken;

    private CcCompat() {
    }

    public static void register() {
        try {
            PeripheralCapability.get();
        } catch (LinkageError e) {
            incompatible(e);
            return;
        }
        PeripheralProviders.register(CcCompat::find);
        EvansComputerMod.LOGGER.info("CC:Tweaked {} found: its peripherals work with ECM computers", version());
    }

    @Nullable
    private static IPeripheral find(Level level, BlockPos pos, Direction side) {
        if (broken) return null;
        try {
            var target = level.getCapability(PeripheralCapability.get(), pos, side);
            return target == null ? null : new CcPeripheral(target);
        } catch (LinkageError e) {
            incompatible(e);
            return null;
        }
    }

    /** The installed CC release lacks something the bridge needs: switch the bridge off, and nothing else. */
    static void incompatible(LinkageError e) {
        if (broken) return;
        broken = true;
        EvansComputerMod.LOGGER.error("CC:Tweaked {} doesn't work with this version of EvansComputerMod;"
                + " ComputerCraft peripherals are switched off", version(), e);
    }

    /** False once the installed CC release turned out not to fit. */
    public static boolean working() {
        return !broken;
    }

    public static String version() {
        return net.neoforged.fml.ModList.get().getModContainerById(MOD_ID)
                .map(m -> m.getModInfo().getVersion().toString()).orElse("?");
    }
}
//?}
