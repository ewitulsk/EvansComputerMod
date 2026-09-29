package com.example.evanscomputermod.computer;

import com.mojang.serialization.Codec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Persistent ownership survives chunk unload. Only explicit destruction releases a claim. */
public final class ComputerWorldData extends SavedData {
    private final Map<String, String> data;
    private final Set<UUID> running = new HashSet<>();
    private record Move(String to, long deadline) {}
    private final Map<UUID, Move> moves = new HashMap<>();
    public ComputerWorldData() {
        this(new HashMap<>());
        data.putIfAbsent("world", UUID.randomUUID().toString());
        setDirty();
    }
    private ComputerWorldData(Map<String, String> saved) {
        data = new HashMap<>(saved);
        data.putIfAbsent("world", UUID.randomUUID().toString());
    }
    //? if >=26.1 {
    private static final net.minecraft.world.level.saveddata.SavedDataType<ComputerWorldData> TYPE =
            new net.minecraft.world.level.saveddata.SavedDataType<>(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("evanscomputermod", "computers"),
                    ComputerWorldData::new, Codec.unboundedMap(Codec.STRING, Codec.STRING)
                    .xmap(ComputerWorldData::new, d -> Map.copyOf(d.data)), null);
    public static ComputerWorldData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }
    //?} else {
    /*public static ComputerWorldData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ComputerWorldData::new, (tag, registries) -> {
                    var map = new HashMap<String, String>();
                    for (String k : tag.getAllKeys()) map.put(k, tag.getString(k));
                    return new ComputerWorldData(map);
                }), "evanscomputermod_computers");
    }
    @Override public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag,
                                                       net.minecraft.core.HolderLookup.Provider registries) {
        data.forEach(tag::putString);
        return tag;
    }*/
    //?}
    public String worldId() { return data.get("world"); }
    public String binding(String location) { return worldId() + "@" + location; }
    public boolean owns(UUID id, String location) { return location.equals(data.get(id.toString())); }
    public UUID claim(UUID requested, String location, boolean ownProvenance) {
        String owner = data.get(requested.toString());
        UUID result = ((owner != null && !owner.equals(location)) || (owner == null && !ownProvenance))
                ? UUID.randomUUID() : requested;
        data.put(result.toString(), location);
        setDirty();
        return result;
    }
    public String beginContraption(UUID id, String from) {
        if (!owns(id, from)) throw new IllegalStateException("Contraption move has no source claim");
        String token = UUID.randomUUID().toString();
        data.put("transit:" + id, token); data.put(id.toString(), "contraption@" + token); setDirty();
        return token;
    }
    public boolean finishContraption(UUID id, String token, String destination) {
        if (token.isEmpty() || !token.equals(data.get("transit:" + id))) return false;
        data.remove("transit:" + id); data.put(id.toString(), destination); setDirty(); return true;
    }
    public void beginMove(UUID id, String from, String to) {
        if (!owns(id, from)) throw new IllegalStateException("Computer move has no source claim");
        moves.put(id, new Move(to, System.nanoTime() + 2_000_000_000L));
    }
    public void finishMove(UUID id, String to) {
        Move move = moves.remove(id);
        if (move == null || !to.equals(move.to())) throw new IllegalStateException("Computer move destination changed");
        data.put(id.toString(), to);
        setDirty();
    }
    public boolean inTransit(UUID id) { moves.values().removeIf(m -> System.nanoTime() > m.deadline()); return moves.containsKey(id); }
    public void release(UUID id, String location) {
        if (!owns(id, location) || inTransit(id)) return;
        data.remove(id.toString()); data.remove("size:" + id); running.remove(id);
        setDirty();
    }
    public void account(UUID id, int size, long limit) {
        long total = size;
        for (var e : data.entrySet()) if (e.getKey().startsWith("size:") && !e.getKey().equals("size:" + id))
            total += Long.parseLong(e.getValue());
        if (total > limit) throw new IllegalStateException("World computer image budget exceeded");
        String value = Integer.toString(size);
        if (!value.equals(data.put("size:" + id, value))) setDirty();
    }
    public boolean start(UUID id, int limit) {
        if (running.contains(id)) return true;
        if (running.size() >= limit) return false;
        running.add(id); return true;
    }
    public void stop(UUID id) { running.remove(id); }
}
