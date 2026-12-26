package com.example.evanscomputermod.testing.v1211;

//? if <=1.21.1 {
import com.example.evanscomputermod.testing.scenario.ComputerCraftScenarios;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * ComputerCraft peripherals, namespace {@code ecm_cc}: the same definitions
 * {@code /ecm scenario spawn cc_*} builds. {@code Test.ps1 -Cc 1.113.0} loads that
 * CC:Tweaked release; without {@code -Cc} only {@code cc_none} can pass
 * ({@code -GameTestOnly cc_none}).
 */
@GameTestHolder(ComputerCraftTests.NS)
@PrefixGameTestTemplate(false)
public final class ComputerCraftTests {
    static final String NS = "ecm_cc";
    private static final String STRUCTURE = "gametest_empty";

    /** Text and touches on two joined Advanced Monitors, from Python and Lua. */
    @GameTest(template = STRUCTURE, timeoutTicks = TestDriver.BACKSTOP_TICKS, batch = NS + ".monitor")
    public static void cc_monitor(GameTestHelper h) {
        TestDriver.scenario(h, NS, ComputerCraftScenarios.ALL.get("cc_monitor"), true);
    }

    /** A note, audio and speaker_audio_empty, beside one of our Speakers. */
    @GameTest(template = STRUCTURE, timeoutTicks = TestDriver.BACKSTOP_TICKS, batch = NS + ".speaker")
    public static void cc_speaker(GameTestHelper h) {
        TestDriver.scenario(h, NS, ComputerCraftScenarios.ALL.get("cc_speaker"), true);
    }

    /** A Monitor and a Chest over wired modems and cable, until the cable is cut. */
    @GameTest(template = STRUCTURE, timeoutTicks = TestDriver.BACKSTOP_TICKS, batch = NS + ".network")
    public static void cc_network(GameTestHelper h) {
        TestDriver.scenario(h, NS, ComputerCraftScenarios.ALL.get("cc_network"), true);
    }

    /** The cc library in Python, Lua and Rust, and periphgen. */
    @GameTest(template = STRUCTURE, timeoutTicks = TestDriver.BACKSTOP_TICKS, batch = NS + ".typed")
    public static void cc_typed(GameTestHelper h) {
        TestDriver.scenario(h, NS, ComputerCraftScenarios.ALL.get("cc_typed"), true);
    }

    /** No ComputerCraft block: also passes without CC:Tweaked installed. */
    @GameTest(template = STRUCTURE, timeoutTicks = TestDriver.BACKSTOP_TICKS, batch = NS + ".none")
    public static void cc_none(GameTestHelper h) {
        TestDriver.scenario(h, NS, ComputerCraftScenarios.ALL.get("cc_none"), true);
    }
}
//?}
