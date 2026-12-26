package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The number each ECM computer has for ComputerCraft peripherals
 * ({@code IComputerAccess.getID}), where ours have a UUID. Kept with the
 * world. Numbers start at {@link #FIRST} so they don't meet those CC hands to
 * its own computers, which count up from 0.
 */
final class CcComputerIds extends SavedData {
    static final int FIRST = 1_000_000;
    private static final String NAME = "evanscomputermod_cc_computer_ids";

    private final Map<UUID, Integer> ids = new HashMap<>();

    static int of(MinecraftServer server, UUID computer) {
        CcComputerIds data = server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(CcComputerIds::new, CcComputerIds::load, null), NAME);
        synchronized (data) {
            Integer id = data.ids.get(computer);
            if (id == null) {
                id = FIRST + data.ids.size();
                data.ids.put(computer, id);
                data.setDirty();
            }
            return id;
        }
    }

    private static CcComputerIds load(CompoundTag tag, HolderLookup.Provider registries) {
        CcComputerIds data = new CcComputerIds();
        CompoundTag ids = tag.getCompound("ids");
        for (String key : ids.getAllKeys()) data.ids.put(UUID.fromString(key), ids.getInt(key));
        return data;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag out = new CompoundTag();
        ids.forEach((uuid, id) -> out.putInt(uuid.toString(), id));
        tag.put("ids", out);
        return tag;
    }
}
//?}
