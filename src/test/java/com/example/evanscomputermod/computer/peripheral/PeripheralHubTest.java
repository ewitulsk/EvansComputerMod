package com.example.evanscomputermod.computer.peripheral;

import com.example.evanscomputermod.api.peripheral.IComputerAccess;
import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralMethods;
import com.example.evanscomputermod.api.peripheral.PeripheralResults;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What a computer does with peripherals that aren't its own: several types and results, raw events, published peripherals. */
class PeripheralHubTest {

    private final PeripheralEventBus bus = new PeripheralEventBus();
    private final PeripheralHub hub = new PeripheralHub(new PeripheralHub.Owner() {
        @Override public Level level() { return null; }
        @Override public BlockPos pos() { return BlockPos.ZERO; }
        @Override public Direction facing() { return Direction.NORTH; }
        @Override public UUID computerId() { return UUID.randomUUID(); }
        @Override public PeripheralEventBus events() { return bus; }
    });
    private final PeripheralEventBus.Subscriber program = bus.subscribe();

    /** A peripheral that publishes {@code brings} while attached, like a wired modem. */
    private static class Fake implements IPeripheral {
        final String type;
        final Map<String, IPeripheral> brings;
        IComputerAccess computer;
        int attached, detached;

        Fake(String type, Map<String, IPeripheral> brings) {
            this.type = type;
            this.brings = brings;
        }

        @Override public String getType() { return type; }
        @Override public Set<String> getAdditionalTypes() { return Set.of("peripheral_hub"); }
        @Override public Set<String> getMethodNames() { return Set.of("getSize", "listItems", "setTextScale"); }
        @Override public boolean runsOnMainThread(String method) { return false; }

        @Override
        public Object callMethod(IComputerAccess c, String method, Object[] args) {
            return switch (method) {
                case "getSize" -> PeripheralResults.of(7, 5);
                case "listItems" -> List.of(7, 5);
                default -> args[0];
            };
        }

        @Override
        public Collection<PeripheralMethods.Info> describeMethods() {
            return List.of(new PeripheralMethods.Info("setTextScale", "",
                    List.of(new PeripheralMethods.Param("scale", double.class, false)), void.class, false));
        }

        @Override
        public void attach(IComputerAccess c) {
            attached++;
            computer = c;
            brings.forEach(c::publish);
        }

        @Override
        public void detach(IComputerAccess c) {
            detached++;
            brings.keySet().forEach(c::withdraw);
        }
    }

    private static Fake fake(String type) {
        return new Fake(type, Map.of());
    }

    private byte[] call(String name, String method, Object... args) {
        return hub.call(name, method, PeripheralValues.encode(Arrays.asList(args)), null);
    }

    private static Object body(byte[] frame) throws Exception {
        return PeripheralValues.decode(Arrays.copyOfRange(frame, 1, frame.length));
    }

    private List<Object> next() throws Exception {
        PeripheralEventBus.Event e = PeripheralEventBus.await(program, null, 0);
        return e == null ? null : Arrays.asList(PeripheralValues.decodeArgs(e.encoded()));
    }

    @Test
    void severalResultsAreNotAList() throws Exception {
        hub.setModule("left", fake("monitor"));
        byte[] many = call("left", "getSize"), list = call("left", "listItems");
        assertEquals(PeripheralValues.STATUS_MANY, many[0]);
        assertEquals(PeripheralValues.STATUS_OK, list[0]);
        assertEquals(body(list), body(many));
        assertNull(PeripheralResults.of());
        assertEquals("x", PeripheralResults.of("x"));
    }

    @Test
    void methodNamesMayBeSnakeCase() throws Exception {
        hub.setModule("left", fake("monitor"));
        assertEquals("a", body(call("left", "set_text_scale", "a")));
        assertEquals("a", body(call("left", "setTextScale", "a")));
        byte[] missing = call("left", "explode");
        assertEquals(PeripheralValues.STATUS_ERROR, missing[0]);
        assertEquals("monitor has no method 'explode'", body(missing));
        // The exact name comes first.
        assertEquals("get_a", PeripheralHub.resolve(List.of("getA", "get_a"), "get_a"));
    }

    @Test
    void typesAndSignaturesCanBeAskedFor() throws Exception {
        hub.setModule("left", fake("monitor"));
        assertEquals(List.of(List.of("left", List.of("monitor", "peripheral_hub"))), body(hub.methods(PeripheralCatalog.TYPES)));
        List<?> described = (List<?>) body(hub.methods(PeripheralCatalog.DESCRIBE + "left"));
        assertEquals(List.of("monitor", "peripheral_hub"), described.get(0));
        assertTrue(((List<?>) described.get(1)).contains(
                List.of("setTextScale", "", List.of(List.of("scale", "float", false)), "")), described.toString());
        assertTrue(((List<?>) described.get(1)).contains(
                List.of("getSize", "", List.of(List.of("args", "any", true)), "any")), "one it doesn't describe: " + described);
        assertEquals(PeripheralValues.STATUS_ERROR, hub.methods(PeripheralCatalog.DESCRIBE + "right")[0]);
        // The Visual Programmer's catalog has the attached type too.
        assertTrue(((List<?>) body(hub.methods(PeripheralCatalog.NAME))).stream()
                .anyMatch(t -> ((List<?>) t).get(0).equals("monitor")));
    }

    @Test
    void publishedPeripheralsComeAndGoWithTheirPublisher() throws Exception {
        Fake remote = fake("printer");
        Fake modem = new Fake("modem", Map.of("printer_0", remote));
        hub.setModule("left", modem);
        assertEquals(List.of("left", "printer_0"), hub.names());
        assertEquals(List.of("peripheral", "left", "modem"), next());
        assertEquals(List.of("peripheral", "printer_0", "printer"), next());

        modem.computer.withdraw("printer_0");
        assertEquals(List.of("left"), hub.names());
        assertEquals(List.of("peripheral_detach", "printer_0"), next());
        modem.computer.publish("printer_0", remote);
        assertEquals(List.of("left", "printer_0"), hub.names());
        next();

        hub.setModule("left", null);
        assertEquals(List.of(), hub.names());
        assertEquals(2, remote.attached);
        assertEquals(2, remote.detached);
        // Published too late: the publisher is gone.
        modem.computer.publish("printer_1", remote);
        assertEquals(List.of(), hub.names());
    }

    @Test
    void aPublishedNameThatIsTakenKeepsItsFirstOwner() {
        Fake own = fake("speaker");
        hub.setModule("right", own);
        hub.setModule("left", new Fake("modem", Map.of("right", fake("printer"))));
        assertSame(own, hub.get("right"));
    }

    @Test
    void rawEventsKeepTheirLayoutAndTheirSource() throws Exception {
        Fake modem = new Fake("modem", Map.of("monitor_0", fake("monitor")));
        hub.setModule("left", modem);
        while (next() != null) { }
        modem.computer.queueRawEvent("modem_message", "left", 5, "hi");
        assertEquals(List.of("modem_message", "left", 5, "hi"), next());
        modem.computer.queueEvent("changed", 1);
        assertEquals(List.of("changed", "left", 1), next());

        // Someone who may only use the monitor sees its events, not the modem's.
        List<String> asked = new ArrayList<>();
        program.attachmentFilter = name -> {
            asked.add(name);
            return name.equals("monitor_0");
        };
        modem.computer.queueRawEvent("modem_message", "left", 5, "hi");
        modem.computer.queueRawEvent("monitor_touch", "monitor_0", 1, 1);
        assertEquals(List.of("monitor_touch", "monitor_0", 1, 1), next());
        assertNull(next());

        hub.setModule("left", null);
        program.attachmentFilter = null;
        while (next() != null) { }
        modem.computer.queueRawEvent("late", "left");
        assertNull(next(), "a detached peripheral's events are dropped");
    }

    @Test
    void aMethodCanListenWithoutTakingTheProgramsEvents() throws Exception {
        Fake modem = fake("modem");
        hub.setModule("left", modem);
        while (next() != null) { }
        try (IComputerAccess.EventListener listener = modem.computer.listen()) {
            modem.computer.queueRawEvent("other", 1);
            modem.computer.queueRawEvent("wanted", 2);
            assertEquals(List.of("wanted", 2), listener.await("wanted", 100));
            assertNull(listener.await("wanted", 1));
        }
        assertEquals(List.of("other", 1), next());
        assertEquals(List.of("wanted", 2), next());
    }
}
