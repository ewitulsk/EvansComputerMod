package com.example.evanscomputermod.computer.peripheral;

import com.example.evanscomputermod.EvansComputerMod;
import com.example.evanscomputermod.api.peripheral.IComputerAccess;
import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralCapability;
import com.example.evanscomputermod.api.peripheral.PeripheralProviders;
import com.example.evanscomputermod.api.peripheral.PeripheralException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The peripherals one computer can see: blocks on its six sides (through
 * {@link PeripheralCapability#PERIPHERAL} or a {@link PeripheralProviders
 * provider}), modules in its bays, wireless devices connected to it
 * (controllers), and what any of those {@linkplain IComputerAccess#publish
 * publish} (the peripherals on a modem's network). Owned by
 * the computer's block entity; all attach/detach work runs on the server
 * thread, while programs query and call through a published immutable
 * snapshot from their own threads.
 *
 * <p>Attaching or detaching posts {@code peripheral} / {@code peripheral_detach}
 * events to the computer.
 */
public final class PeripheralHub {

    /** Side names, relative to the computer's facing (same convention as redstone sides). */
    public static final String[] SIDE_NAMES = {"bottom", "top", "front", "back", "left", "right"};

    /** How long a program waits for the server thread to run a main-thread call. */
    private static final long MAIN_THREAD_TIMEOUT_MS = 10_000;

    /** What the hub needs from its owner. */
    public interface Owner {
        @Nullable Level level();

        BlockPos pos();

        Direction facing();

        UUID computerId();

        /** The running computer's event bus, or null while it's off. */
        @Nullable PeripheralEventBus events();
    }

    private final class Attachment implements IComputerAccess {
        final String name;
        final IPeripheral peripheral;

        Attachment(String name, IPeripheral peripheral) {
            this.name = name;
            this.peripheral = peripheral;
        }

        @Override
        public String getAttachmentName() {
            return name;
        }

        @Override
        public UUID getComputerId() {
            return owner.computerId();
        }

        @Override
        public void queueEvent(String event, Object... arguments) {
            if (attached.get(name) != this) return; // detached: stale access
            post(event, name, arguments);
        }

        @Override
        public void queueRawEvent(String event, Object... arguments) {
            if (attached.get(name) != this) return;
            PeripheralEventBus bus = owner.events();
            // An event of a peripheral this one published is that one's (it names it first).
            String from = arguments.length > 0 && arguments[0] instanceof String s && attached.containsKey(s) ? s : name;
            if (bus != null) bus.postRaw(event, from, arguments);
        }

        @Override
        public Map<String, IPeripheral> getAvailablePeripherals() {
            Map<String, IPeripheral> out = new LinkedHashMap<>();
            for (Attachment a : attached.values()) out.put(a.name, a.peripheral);
            return out;
        }

        @Override
        public void publish(String published, IPeripheral p) {
            synchronized (brought) {
                brought.computeIfAbsent(this, k -> new LinkedHashMap<>()).put(published, p);
            }
            applyOnServer();
        }

        @Override
        public void withdraw(String published) {
            synchronized (brought) {
                Map<String, IPeripheral> mine = brought.get(this);
                if (mine == null || mine.remove(published) == null) return;
            }
            applyOnServer();
        }

        @Override
        public EventListener listen() {
            PeripheralEventBus bus = owner.events();
            if (bus == null) return null;
            PeripheralEventBus.Subscriber sub = bus.subscribe();
            return new EventListener() {
                @Override
                public List<Object> await(@Nullable String filter, long timeoutMs) throws InterruptedException {
                    PeripheralEventBus.Event e = PeripheralEventBus.await(sub, filter, timeoutMs);
                    if (e == null) return null;
                    try {
                        return java.util.Arrays.asList(PeripheralValues.decodeArgs(e.encoded()));
                    } catch (PeripheralValues.DecodeException ex) {
                        throw new IllegalStateException(ex);
                    }
                }

                @Override
                public void close() {
                    bus.unsubscribe(sub);
                }
            };
        }
    }

    private final Owner owner;
    private final Map<String, IPeripheral> sides = new LinkedHashMap<>();
    private final Map<String, IPeripheral> modules = new LinkedHashMap<>();
    /** Companion attachment name -> the bay slot whose module brought it. */
    private final Map<String, String> companionOf = new java.util.HashMap<>();
    /** Peripherals with no place on the block: wireless controllers. */
    private final Map<String, IPeripheral> wireless = new LinkedHashMap<>();
    /** What attached peripherals published ({@link IComputerAccess#publish}), by publisher. Guarded by itself. */
    private final Map<Attachment, Map<String, IPeripheral>> brought = new LinkedHashMap<>();
    /** Set when a neighbour's capabilities changed without a block update; the next {@link #tick} looks again. */
    private volatile boolean sidesChanged;
    /** Told by the level about those changes. The level only holds it weakly. */
    @Nullable private net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener sideListener;
    @Nullable private Level listeningIn;
    @Nullable private BlockPos listeningAt;
    private boolean applying, applyAgain;
    /** Published snapshot (immutable), read by program threads. */
    private volatile Map<String, Attachment> attached = Map.of();

    public PeripheralHub(Owner owner) {
        this.owner = owner;
    }

    // ------------------------------------------------------------ server thread

    /** Relative side name for an absolute direction, given the computer's facing. */
    public static String sideName(Direction facing, Direction dir) {
        if (dir == Direction.DOWN) return "bottom";
        if (dir == Direction.UP) return "top";
        if (dir == facing) return "front";
        if (dir == facing.getOpposite()) return "back";
        if (dir == facing.getCounterClockWise()) return "left";
        return "right";
    }

    /** Look up block peripherals on all six sides. Server thread. */
    public void rescanSides() {
        Level level = owner.level();
        if (level == null || level.isClientSide()) return;
        sidesChanged = false;
        sides.clear();
        BlockPos pos = owner.pos();
        listenToSides(level, pos);
        Direction facing = owner.facing();
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!level.isLoaded(neighbor)) continue;
            IPeripheral p = PeripheralProviders.find(level, neighbor, dir.getOpposite());
            if (p != null) sides.put(sideName(facing, dir), p);
        }
        apply();
    }

    /** Look at the sides again if a neighbour's capabilities changed. Server thread, every tick. */
    public void tick() {
        if (sidesChanged) rescanSides();
    }

    /** Hear about neighbours whose capabilities change with no block update next to us (a modem switched on). */
    private void listenToSides(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || (level == listeningIn && pos.equals(listeningAt))) return;
        listeningIn = level;
        listeningAt = pos.immutable();
        var listener = new net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener() {
            @Override
            public boolean onInvalidate() {
                if (sideListener != this) return false; // the computer moved: a newer one listens
                sidesChanged = true;
                return true;
            }
        };
        sideListener = listener;
        for (Direction dir : Direction.values()) sl.registerCapabilityListener(pos.relative(dir), listener);
    }

    /**
     * Set or clear the module peripheral in a bay slot, with its companions
     * ({@link com.example.evanscomputermod.api.module.IComputerModule#companions},
     * attached as {@code <slot>_<key>}). Server thread.
     */
    public void setModule(String slotName, @Nullable IPeripheral module) {
        modules.keySet().removeIf(k -> k.startsWith(slotName + "_") && companionOf.getOrDefault(k, "").equals(slotName));
        companionOf.values().removeIf(slotName::equals);
        if (module == null) modules.remove(slotName);
        else {
            modules.put(slotName, module);
            if (module instanceof com.example.evanscomputermod.api.module.IComputerModule m) {
                m.companions().forEach((key, p) -> {
                    String name = slotName + "_" + key;
                    modules.put(name, p);
                    companionOf.put(name, slotName);
                });
            }
        }
        apply();
    }

    /** Set or clear a wireless peripheral (e.g. {@code controller_1}). Server thread. */
    public void setWireless(String name, @Nullable IPeripheral peripheral) {
        if (peripheral == null) wireless.remove(name);
        else wireless.put(name, peripheral);
        apply();
    }

    /** Detach everything (block removed / chunk unloaded / moving). Server thread. */
    public void detachAll() {
        sides.clear();
        modules.clear();
        companionOf.clear();
        wireless.clear();
        apply();
    }

    private void applyOnServer() {
        Level level = owner.level();
        MinecraftServer server = level == null ? null : level.getServer();
        if (server == null || server.isSameThread()) apply();
        else server.execute(this::apply);
    }

    /** Attaching and detaching may publish and withdraw, which comes back here: then go round again. */
    private void apply() {
        if (applying) {
            applyAgain = true;
            return;
        }
        applying = true;
        try {
            do {
                applyAgain = false;
                applyOnce();
            } while (applyAgain);
        } finally {
            applying = false;
        }
    }

    private void applyOnce() {
        Map<String, IPeripheral> desired = new LinkedHashMap<>(sides);
        desired.putAll(modules);
        desired.putAll(wireless);

        Map<String, Attachment> old = attached;
        synchronized (brought) {
            // Only peripherals that stay attached keep what they published.
            brought.keySet().removeIf(a -> old.get(a.name) != a);
            boolean more = true;
            while (more) {
                more = false;
                for (var e : brought.entrySet()) {
                    IPeripheral now = desired.get(e.getKey().name);
                    if (now == null || !(now == e.getKey().peripheral || e.getKey().peripheral.isSame(now))) continue;
                    for (var p : e.getValue().entrySet()) {
                        if (desired.putIfAbsent(p.getKey(), p.getValue()) == null) more = true;
                    }
                }
            }
        }

        Map<String, Attachment> next = new LinkedHashMap<>();
        List<Attachment> detached = new ArrayList<>();
        List<Attachment> added = new ArrayList<>();
        for (Map.Entry<String, IPeripheral> e : desired.entrySet()) {
            Attachment prev = old.get(e.getKey());
            if (prev != null && (prev.peripheral == e.getValue() || prev.peripheral.isSame(e.getValue()))) {
                next.put(e.getKey(), prev);
            } else {
                if (prev != null) detached.add(prev);
                Attachment a = new Attachment(e.getKey(), e.getValue());
                next.put(e.getKey(), a);
                added.add(a);
            }
        }
        for (Map.Entry<String, Attachment> e : old.entrySet()) {
            if (!desired.containsKey(e.getKey())) detached.add(e.getValue());
        }
        if (detached.isEmpty() && added.isEmpty()) return;

        attached = Collections.unmodifiableMap(next);
        for (Attachment a : detached) {
            try {
                a.peripheral.detach(a);
            } catch (RuntimeException ex) {
                EvansComputerMod.LOGGER.warn("Peripheral {} ({}) failed in detach", a.name, a.peripheral.getType(), ex);
            }
            post("peripheral_detach", a.name);
        }
        for (Attachment a : added) {
            try {
                a.peripheral.attach(a);
            } catch (RuntimeException ex) {
                EvansComputerMod.LOGGER.warn("Peripheral {} ({}) failed in attach", a.name, a.peripheral.getType(), ex);
            }
            post("peripheral", a.name, a.peripheral.getType());
        }
    }

    private void post(String event, String attachment, Object... args) {
        PeripheralEventBus bus = owner.events();
        if (bus != null) bus.post(event, attachment, args);
    }

    // ------------------------------------------------------------ program threads

    /** Encoded result: LIST of {@code [name, type]} pairs. */
    public byte[] list() {
        List<List<String>> out = new ArrayList<>();
        for (Attachment a : attached.values()) {
            out.add(List.of(a.name, a.peripheral.getType()));
        }
        return PeripheralValues.ok(out);
    }

    /** The peripherals attached now. Any thread. */
    public List<IPeripheral> all() {
        List<IPeripheral> out = new ArrayList<>();
        for (Attachment a : attached.values()) out.add(a.peripheral);
        return out;
    }

    /** Encoded result: a LIST of {@code [name, [type, additional types...]]}. */
    private byte[] types() {
        List<Object> out = new ArrayList<>();
        for (Attachment a : attached.values()) out.add(List.of(a.name, typesOf(a.peripheral)));
        return PeripheralValues.ok(out);
    }

    private static List<String> typesOf(IPeripheral p) {
        List<String> types = new ArrayList<>();
        types.add(p.getType());
        p.getAdditionalTypes().stream().sorted().filter(t -> !types.contains(t)).forEach(types::add);
        return types;
    }

    /**
     * Encoded result: {@code [type, [method names...]]}, or an error if nothing
     * is attached as {@code name}. Reserved names ask for something else:
     * {@link PeripheralCatalog#NAME}, {@link PeripheralCatalog#TYPES} (every
     * type of everything attached) and {@link PeripheralCatalog#DESCRIBE} +
     * an attachment name (its types and method signatures).
     */
    public byte[] methods(String name) {
        if (PeripheralCatalog.NAME.equals(name)) return PeripheralCatalog.encoded(all());
        if (PeripheralCatalog.TYPES.equals(name)) return types();
        if (name.startsWith(PeripheralCatalog.DESCRIBE)) {
            String which = name.substring(PeripheralCatalog.DESCRIBE.length());
            Attachment a = attached.get(which);
            if (a == null) return PeripheralValues.error("no peripheral named '" + which + "'");
            return PeripheralValues.ok(List.of(typesOf(a.peripheral), PeripheralCatalog.signatures(a.peripheral)));
        }
        Attachment a = attached.get(name);
        if (a == null) return PeripheralValues.error("no peripheral named '" + name + "'");
        return PeripheralValues.ok(List.of(a.peripheral.getType(), new ArrayList<>(a.peripheral.getMethodNames())));
    }

    /**
     * Call {@code method} on the peripheral attached as {@code name}.
     * Blocks the calling program thread until the server thread has run the
     * call (for main-thread methods).
     */
    public byte[] call(String name, String method, byte[] encodedArgs, @Nullable MinecraftServer server) {
        Attachment a = attached.get(name);
        if (a == null) return PeripheralValues.error("no peripheral named '" + name + "'");
        String actual = resolve(a.peripheral.getMethodNames(), method);
        if (actual == null) {
            return PeripheralValues.error(a.peripheral.getType() + " has no method '" + method + "'");
        }
        Object[] args;
        try {
            args = PeripheralValues.decodeArgs(encodedArgs);
        } catch (PeripheralValues.DecodeException e) {
            return PeripheralValues.error("malformed arguments: " + e.getMessage());
        }

        if (!a.peripheral.runsOnMainThread(actual) || server == null || server.isSameThread()) {
            return invoke(a, actual, args);
        }
        CompletableFuture<byte[]> future = server.submit(() -> {
            if (attached.get(name) != a) {
                return PeripheralValues.error("peripheral '" + name + "' was detached");
            }
            return invoke(a, actual, args);
        });
        try {
            return future.get(MAIN_THREAD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            future.cancel(false);
            Thread.currentThread().interrupt();
            throw new RuntimeException("peripheral call interrupted");
        } catch (TimeoutException e) {
            future.cancel(false);
            return PeripheralValues.error("peripheral call timed out (server busy)");
        } catch (ExecutionException e) {
            return PeripheralValues.error("internal error: " + e.getCause());
        }
    }

    /**
     * The method {@code asked} names: that exact one, or the one spelled the
     * same but for case and underscores, so {@code set_text_scale} calls
     * {@code setTextScale}. Null if there is none.
     */
    @Nullable
    static String resolve(java.util.Collection<String> methods, String asked) {
        if (methods.contains(asked)) return asked;
        String plain = plain(asked);
        for (String m : methods) if (plain(m).equals(plain)) return m;
        return null;
    }

    private static String plain(String method) {
        return method.replace("_", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static byte[] invoke(Attachment a, String method, Object[] args) {
        try {
            return PeripheralValues.ok(a.peripheral.callMethod(a, method, args));
        } catch (PeripheralException e) {
            return PeripheralValues.error(e.getMessage());
        } catch (RuntimeException e) {
            EvansComputerMod.LOGGER.error("Peripheral {} ({}) method {} threw", a.name, a.peripheral.getType(), method, e);
            return PeripheralValues.error("internal error in " + method + ": " + e);
        }
    }

    /** Current attachment names (for tests and debugging). */
    public List<String> names() {
        return new ArrayList<>(attached.keySet());
    }

    @Nullable
    public IPeripheral get(String name) {
        Attachment a = attached.get(name);
        return a == null ? null : a.peripheral;
    }
}
