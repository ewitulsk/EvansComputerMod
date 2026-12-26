package com.example.evanscomputermod.testing.scenario;

//? if <=1.21.1 {
import com.example.evanscomputermod.speaker.SpeakerBlock;
import com.example.evanscomputermod.speaker.SpeakerContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * ComputerCraft peripherals on our computers (docs/CC_PERIPHERALS.md),
 * spawnable with {@code /ecm scenario spawn cc_monitor} and so on; also the
 * {@code ecm_cc} GameTests. All but {@code cc_none} need the CC:Tweaked mod and
 * say so without it. The first three use only the generic {@code peripheral}
 * module; {@code cc_typed} the {@code cc} library and {@code periphgen}.
 *
 * <p>{@code cc_monitor}: two Advanced Monitors the player puts next to a
 * Terminal join into one. {@code cc_monitor.py} and {@code cc_monitor.lua}
 * write on it (checked on the monitor itself), read its size, and get the
 * player's touch. Controls: a text scale out of range and a method it doesn't
 * have are errors that name them, and no touch comes before the player's.
 *
 * <p>{@code cc_speaker}: a ComputerCraft Speaker on one side and our Speaker on
 * the other, told apart by their methods. A note plays, audio fills the
 * speaker's buffer until it refuses more, and {@code speaker_audio_empty} says
 * when it takes some again. Control: an instrument that doesn't exist.
 *
 * <p>{@code cc_network}: a Wired Modem next to the Terminal, two blocks of
 * Networking Cable, and a second modem with a Monitor and a Chest at it.
 * Control: before the player right-clicks the second modem, nothing of it is
 * attached. After, both are there under their names on the network, the
 * chest's items can be listed, a touch of the remote monitor arrives, and
 * cutting the cable detaches both.
 *
 * <p>{@code cc_typed}: the {@code cc} library in Python, Lua and Rust
 * ({@code cc_test}) on one Monitor, and an API that {@code periphgen} drafts
 * from it. Control: the library's Speaker finds none.
 *
 * <p>{@code cc_none}: with no ComputerCraft block (or without the mod) the
 * library's imports work and find nothing, and our Speaker works.
 */
public final class ComputerCraftScenarios {
    private static final BlockPos PC = new BlockPos(0, 1, 0);
    private static final BlockPos WEST = new BlockPos(-1, 1, 0);
    private static final BlockPos WEST2 = new BlockPos(-2, 1, 0);
    private static final BlockPos EAST = new BlockPos(1, 1, 0);
    // cc_network
    private static final BlockPos CABLE = new BlockPos(2, 1, 0);
    private static final BlockPos CABLE2 = new BlockPos(3, 1, 0);
    private static final BlockPos FAR_MODEM = new BlockPos(4, 1, 0);
    private static final BlockPos FAR_MONITOR = new BlockPos(5, 1, 0);
    private static final BlockPos CHEST = new BlockPos(4, 2, 0);
    private static final String PY_ERROR = "^(?:Traceback|\\w*Error)";

    public static final Map<String, Scenario> ALL = new LinkedHashMap<>();

    static {
        for (Scenario s : List.of(monitor(), speaker(), network(), typed(), none())) ALL.put(s.name, s);
    }

    private ComputerCraftScenarios() {
    }

    private static Scenario monitor() {
        var b = Scenario.builder("cc_monitor",
                        "A ComputerCraft Monitor (needs CC:Tweaked): write on it and touch it, from Python and Lua")
                .host("pc", PC, "-")
                .asPlayer()
                .decor(PlayerKit.decor(List.of(WEST, WEST2), null, ComputerCraftScenarios::placeMonitors, null))
                .note("Setup (done for you): two Advanced Monitors west of the computer, which join into one")
                .note("Type cc_monitor.py and cc_monitor.lua in, from Python");
        typeBundled(b, Map.of("/cc_monitor.py", "cc_monitor.py", "/cc_monitor.lua", "cc_monitor.lua"));
        b.send("pc", "peripherals")
                .expect("pc", "^\\w+ +monitor$", "the monitor is attached")
                .expect("pc", PlayerKit.PROMPT, "peripherals finished")
                .send("pc", "python cc_monitor.py")
                .expect("pc", "^METHODS True True$", "it has ComputerCraft's methods", PY_ERROR)
                .expect("pc", "^SIZE 18 5$", "two joined monitors: 18 columns, 5 rows", PY_ERROR)
                .expect("pc", "^CURSOR 4 2$", "three characters further", PY_ERROR)
                .expect("pc", "^SCALE 1(?:\\.0)?$", "peripheral.call by name", PY_ERROR)
                .expect("pc", "^REFUSED .*0\\.5", "control: a text scale of 99 is refused, with the monitor's own words", PY_ERROR)
                .expect("pc", "^REFUSED .*explode", "control: a method it doesn't have is named", PY_ERROR)
                .await(r -> line(r, WEST, 0, " Hello from Python"), "the monitor shows the text", 5_000)
                .await(r -> line(r, WEST, 1, "RGB"), "and the coloured letters", 5_000)
                .expect("pc", "^QUIET None$", "control: no touch yet", PY_ERROR)
                .expect("pc", "^TOUCH ", "the script waits for a touch", PY_ERROR)
                .mutate(r -> touch(r, WEST), "right-click the monitor's front")
                .expect("pc", "^TOUCHED True (?:[1-9]|1[0-8]) 3$", "the touch arrives, in the middle row", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .note("The same from Lua")
                .send("pc", "lua cc_monitor.lua")
                .expect("pc", "^SIZE 18 5$", "getSize returns two values", "^lua: ")
                .expect("pc", "^CURSOR 4 2$", "three characters further", "^lua: ")
                .expect("pc", "^REFUSED .*0\\.5", "control: a text scale of 99 is a Lua error", "^lua: ")
                .expect("pc", "^TOUCH ", "the script waits for a touch", "^lua: ")
                .await(r -> line(r, WEST, 0, " Hello from Lua"), "the monitor shows the text", 5_000)
                .mutate(r -> touch(r, WEST2), "right-click the monitor's other half")
                .expect("pc", "^TOUCHED true (?:[1-9]|1[0-8]) 3$", "the touch arrives", "^lua: ")
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .note("Break the monitor next to the computer")
                .mutate(r -> r.player().breakBlock(r.abs(WEST), Direction.NORTH), "break the monitor")
                .until("pc", "peripherals", "^No peripherals attached", "control: it is gone from the list");
        return b.timeLimit(120_000).build();
    }

    private static Scenario speaker() {
        var b = Scenario.builder("cc_speaker",
                        "A ComputerCraft Speaker (needs CC:Tweaked) beside one of ours: a note, and audio until its buffer is full")
                .host("pc", PC, "-")
                .asPlayer()
                .realTime()
                .decor(PlayerKit.decor(List.of(WEST, EAST), null, r -> {
                    r.player().place(cc("speaker"), r.abs(WEST), Direction.SOUTH, s -> s.is(cc("speaker")));
                    placeOurSpeaker(r, EAST);
                }, null))
                .note("Setup (done for you): a ComputerCraft Speaker west of the computer, an EvansComputerMod Speaker east of it")
                .note("Type cc_speaker.py in, from Python");
        typeBundled(b, Map.of("/cc_speaker.py", "cc_speaker.py"));
        b.send("pc", "python cc_speaker.py")
                .expect("pc", "^SPEAKERS 2$", "both are of type speaker", PY_ERROR)
                .expect("pc", "^OURS True$", "ours answers its own method", PY_ERROR)
                .expect("pc", "^NOTE True$", "the note plays", PY_ERROR)
                .expect("pc", "^REFUSED Invalid instrument", "control: no such instrument, in the speaker's own words (CC doesn't name it)", PY_ERROR)
                .expect("pc", "^PLAYED 5 WAITED True$",
                        "it takes audio until its buffer is full, and more after speaker_audio_empty", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends");
        return b.timeLimit(120_000).build();
    }

    private static Scenario network() {
        var b = Scenario.builder("cc_network",
                        "A ComputerCraft wired network (needs CC:Tweaked): a Monitor and a Chest far from the computer, by name")
                .host("pc", PC, "-")
                .asPlayer()
                .decor(PlayerKit.decor(List.of(EAST, CABLE, CABLE2, FAR_MODEM, FAR_MONITOR, CHEST), null,
                        ComputerCraftScenarios::placeNetwork, null))
                .note("Setup (done for you): Wired Modem, two Networking Cables, Wired Modem; at the far one a Monitor and"
                        + " a Chest with 3 diamonds and 5 torches")
                .note("Type cc_network.py in, from Python");
        typeBundled(b, Map.of("/cc_network.py", "cc_network.py"));
        b.note("Control: the far modem isn't switched on yet")
                .send("pc", "python cc_network.py")
                .expect("pc", "^HUB modem True False$", "the modem next to the computer, a wired one", PY_ERROR)
                .expect("pc", "^NETWORK *$", "nothing on its network", "^NETWORK .*\\w|" + PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .mutate(ComputerCraftScenarios::switchOnModem, "right-click the far modem, which connects the blocks at it")
                .until("pc", "peripherals", "^monitor_0 +monitor$", "the monitor is attached by its network name")
                .send("pc", "python cc_network.py")
                .expect("pc", "^NETWORK minecraft:chest_0 monitor_0$", "both are there", PY_ERROR)
                .expect("pc", "^REMOTE 7 5$", "the monitor answers over the network", PY_ERROR)
                .await(r -> line(r, FAR_MONITOR, 0, "Remote"), "and shows the text", 5_000)
                .expect("pc", "^CHEST True 27$", "the chest is an inventory of 27 slots", PY_ERROR)
                .expect("pc", "^SLOT 1 minecraft:diamond 3$", "its first slot", PY_ERROR)
                .expect("pc", "^SLOT 2 minecraft:torch 5$", "its second", PY_ERROR)
                .expect("pc", "^TOUCH ", "the script waits for a touch", PY_ERROR)
                .mutate(r -> touch(r, FAR_MONITOR), "right-click the monitor's front")
                .expect("pc", "^EVENT monitor_touch monitor_0$", "the touch comes under its network name", PY_ERROR)
                .expect("pc", "^CUT ", "the script waits for the cut", PY_ERROR)
                .mutate(r -> r.player().breakBlock(r.abs(CABLE2), Direction.NORTH), "break a cable")
                .expect("pc", "^GONE minecraft:chest_0 monitor_0$", "both are detached", PY_ERROR)
                .expect("pc", "^REFUSED .*monitor_0", "control: calling it now is an error", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends");
        return b.timeLimit(120_000).build();
    }

    private static Scenario typed() {
        var b = Scenario.builder("cc_typed",
                        "The cc library (needs CC:Tweaked) on a Monitor from Python, Lua and Rust, and an API periphgen drafts")
                .host("pc", PC, "-")
                .asPlayer()
                .decor(PlayerKit.decor(List.of(WEST, WEST2), null, ComputerCraftScenarios::placeMonitors, null))
                .note("Setup (done for you): two Advanced Monitors west of the computer")
                .note("Type the scripts in, from Python");
        typeBundled(b, Map.of("/cc_typed.py", "cc_typed.py", "/cc_typed.lua", "cc_typed.lua", "/cc_drafted.py", "cc_drafted.py"));
        b.send("pc", "python cc_typed.py")
                .expect("pc", "^PYTHON 18 5 1(?:\\.0)? True$", "typed calls", PY_ERROR)
                .expect("pc", "^GENERIC True 1(?:\\.0)?$", "the same object still takes any method", PY_ERROR)
                .expect("pc", "^SPEAKER None$", "control: no speaker, no error", PY_ERROR)
                .await(r -> line(r, WEST, 0, "Typed"), "the monitor shows the text", 5_000)
                .expect("pc", "^TOUCH ", "it waits for a touch", PY_ERROR)
                .mutate(r -> touch(r, WEST), "right-click the monitor's front")
                .expect("pc", "^TOUCHED \\d+ 3$", "wait_touch returns the place", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .send("pc", "lua cc_typed.lua")
                .expect("pc", "^LUA 18 5 true nil$", "the same from Lua", "^lua: ")
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .await(r -> line(r, WEST, 0, "Lua"), "the monitor shows the text", 5_000)
                .note("A Rust program (rust/wasm-programs/cc_test) with the ecm-cc crate")
                .send("pc", "cc_test")
                .expect("pc", "^RUST 18x5 scale 1 cursor \\(5, 1\\)$", "typed calls from Rust", "^cc_test: ")
                .expect("pc", "^REFUSED .*0\\.5", "control: an error is a Result", "^cc_test: ")
                .expect("pc", "^TOUCH ", "it waits for a touch", "^cc_test: ")
                .mutate(r -> touch(r, WEST2), "right-click the monitor's other half")
                .expect("pc", "^TOUCHED \\d+ 3$", "wait_touch returns the place", "^(?:cc_test: |NOT TOUCHED)")
                .expect("pc", PlayerKit.PROMPT, "the program ends")
                .note("Draft an API from the monitor itself, and use it")
                .sendFn("pc", r -> "periphgen draft " + side(WEST) + " /screen.toml", "periphgen draft " + side(WEST) + " /screen.toml")
                .expect("pc", "^wrote /screen\\.toml$", "a definition with every method", "^periphgen: ")
                .send("pc", "periphgen draft bottom")
                .expect("pc", "^periphgen: .*bottom", "control: nothing is attached there, and it says so")
                .expect("pc", PlayerKit.PROMPT, "periphgen ends")
                .send("pc", "periphgen python /screen.toml /lib/screen.py")
                .expect("pc", "^wrote /lib/screen\\.py$", "the Python module", "^periphgen: ")
                .send("pc", "python cc_drafted.py")
                .expect("pc", "^DRAFTED \\w+ 2(?:\\.0)?$", "a script uses it", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends");
        return b.timeLimit(150_000).build();
    }

    private static Scenario none() {
        var b = Scenario.builder("cc_none",
                        "No ComputerCraft block around (or no CC:Tweaked at all): the cc library finds nothing, our Speaker works")
                .host("pc", PC, "-")
                .asPlayer()
                .decor(PlayerKit.decor(List.of(EAST), null, r -> placeOurSpeaker(r, EAST), null))
                .note("Setup (done for you): an EvansComputerMod Speaker east of the computer")
                .note("Type cc_none.py in, from Python");
        typeBundled(b, Map.of("/cc_none.py", "cc_none.py"));
        b.send("pc", "python cc_none.py")
                .expect("pc", "^MONITOR None None$", "no monitor, and no error", PY_ERROR)
                .expect("pc", "^CCSPEAKER None$", "our Speaker isn't taken for ComputerCraft's", PY_ERROR)
                .expect("pc", "^OURS speaker 50$", "our Speaker works", PY_ERROR)
                .expect("pc", PlayerKit.PROMPT, "the script ends")
                .send("pc", "cc_test")
                .expect("pc", "^cc_test: no monitor attached$", "the Rust library says there is none")
                .expect("pc", PlayerKit.PROMPT, "the program ends");
        return b.timeLimit(90_000).build();
    }

    // ------------------------------------------------------------ what the player does

    /** A block of CC:Tweaked's, which isn't there without the mod. */
    private static Block cc(String name) {
        if (!ModList.get().isLoaded("computercraft")) {
            throw new IllegalStateException("this scenario needs the CC:Tweaked mod installed (1.113.0 or newer)");
        }
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("computercraft", name))
                .orElseThrow(() -> new IllegalStateException("CC:Tweaked has no block " + name));
    }

    /** The item that places it: a cable and a small modem share one block, so the block can't say. */
    private static ItemStack ccItem(String name) {
        cc("cable");
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("computercraft", name))
                .orElseThrow(() -> new IllegalStateException("CC:Tweaked has no item " + name)));
    }

    private static void placeMonitors(ScenarioRun r) {
        for (BlockPos p : List.of(WEST, WEST2)) placeMonitor(r, p);
    }

    private static void placeMonitor(ScenarioRun r, BlockPos p) {
        Block monitor = cc("monitor_advanced");
        r.player().place(monitor, r.abs(p), Direction.NORTH, s -> s.is(monitor));
    }

    private static void placeOurSpeaker(ScenarioRun r, BlockPos p) {
        r.player().place(SpeakerContent.SPEAKER.get(), r.abs(p), Direction.SOUTH,
                s -> s.getValue(SpeakerBlock.FACING) == Direction.SOUTH);
    }

    private static void placeNetwork(ScenarioRun r) {
        Block modem = cc("wired_modem_full"), cable = cc("cable");
        r.player().place(modem, r.abs(EAST), Direction.NORTH, s -> s.is(modem));
        for (BlockPos p : List.of(CABLE, CABLE2)) {
            r.player().place(ccItem("cable"), r.abs(p), Direction.NORTH, s -> s.is(cable), null);
        }
        r.player().place(modem, r.abs(FAR_MODEM), Direction.NORTH, s -> s.is(modem));
        placeMonitor(r, FAR_MONITOR);
        r.player().place(Blocks.CHEST, r.abs(CHEST), Direction.NORTH, s -> s.is(Blocks.CHEST));
        PlayerKit.chest(r, CHEST, Direction.NORTH, new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.TORCH, 5));
    }

    private static void switchOnModem(ScenarioRun r) {
        List<String> said = r.player().useEmpty(r.abs(FAR_MODEM), Direction.NORTH, false);
        if (said.stream().noneMatch(s -> s.contains("monitor_0"))) {
            throw new IllegalStateException("the modem didn't connect the monitor: " + said);
        }
    }

    /** Right-click the middle of a monitor block's front. */
    private static void touch(ScenarioRun r, BlockPos p) {
        Vec3 middle = ScenarioPlayer.faceCentre(r.abs(p), Direction.NORTH);
        r.player().use(ItemStack.EMPTY, r.abs(p), Direction.NORTH, middle, false);
    }

    /** The name the computer (screen to the north) has for the block at {@code p}. */
    private static String side(BlockPos p) {
        return com.example.evanscomputermod.computer.peripheral.PeripheralHub.sideName(Direction.NORTH,
                Direction.fromDelta(p.getX() - PC.getX(), p.getY() - PC.getY(), p.getZ() - PC.getZ()));
    }

    // ------------------------------------------------------------ checks

    /**
     * Null once row {@code row} of the monitor {@code p} belongs to starts with
     * {@code text}. Read from CC's own block entity by reflection: nothing of
     * CC but its API is compiled against.
     */
    private static String line(ScenarioRun r, BlockPos p, int row, String text) {
        try {
            Object be = r.level().getBlockEntity(r.abs(p));
            if (be == null) return "no monitor there";
            Object server = be.getClass().getMethod("getCachedServerMonitor").invoke(be);
            if (server == null) return "the monitor has no screen yet";
            Object terminal = server.getClass().getMethod("getTerminal").invoke(server);
            if (terminal == null) return "the monitor has no screen yet";
            String shown = terminal.getClass().getMethod("getLine", int.class).invoke(terminal, row).toString();
            return shown.startsWith(text) ? null : "row " + (row + 1) + " shows '" + shown + "'";
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("can't read the monitor: " + e, e);
        }
    }

    /** {@link PlayerKit#typeFiles} with files bundled in the mod (computer path -> resource name). */
    private static void typeBundled(Scenario.Builder b, Map<String, String> files) {
        Map<String, String> texts = new LinkedHashMap<>();
        for (var e : new TreeMap<>(files).entrySet()) {
            String resource = "/evanscomputermod/scenarios/" + e.getValue();
            try (InputStream in = ComputerCraftScenarios.class.getResourceAsStream(resource)) {
                if (in == null) throw new IllegalStateException("missing bundled file " + resource);
                String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
                texts.put(e.getKey(), text.endsWith("\n") ? text.substring(0, text.length() - 1) : text);
            } catch (IOException ex) {
                throw new IllegalStateException("reading " + resource, ex);
            }
        }
        PlayerKit.typeFiles(b, Map.of("pc", texts));
    }
}
//?}
