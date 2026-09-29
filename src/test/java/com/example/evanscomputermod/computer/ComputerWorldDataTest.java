package com.example.evanscomputermod.computer;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class ComputerWorldDataTest {
    @Test void unloadedOriginalAndOtherDimensionCopyHaveSeparateClaims() {
        var data = new ComputerWorldData(); UUID original = UUID.randomUUID();
        assertEquals(original, data.claim(original, "overworld@1", true));
        UUID copy = data.claim(original, "nether@1", true);
        assertNotEquals(original, copy); assertTrue(data.owns(original, "overworld@1")); assertTrue(data.owns(copy, "nether@1"));
    }
    @Test void moveCannotReleaseClaimBetweenBeforeAndAfter() {
        var data = new ComputerWorldData(); UUID id = UUID.randomUUID(); data.claim(id, "source", true);
        data.beginMove(id, "source", "destination"); data.release(id, "source");
        assertTrue(data.owns(id, "source")); data.finishMove(id, "destination");
        data.release(id, "source"); assertTrue(data.owns(id, "destination"));
        assertEquals(id, data.claim(id, "destination", true));
    }
    @Test void worldBudgetAndRunningLimitsAreEnforced() {
        var data = new ComputerWorldData(); UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        data.claim(first, "first", true); data.claim(second, "second", true);
        data.account(first, 10, 15); assertThrows(IllegalStateException.class, () -> data.account(second, 6, 15));
        assertTrue(data.start(first, 1)); assertFalse(data.start(second, 1)); data.stop(first); assertTrue(data.start(second, 1));
        data.release(first, "first"); data.account(second, 15, 15);
    }
    @Test void nativeContraptionTransportTokenIsConsumedOnlyOnce() {
        var data = new ComputerWorldData(); UUID id = UUID.randomUUID(); data.claim(id, "source", true);
        String token = data.beginContraption(id, "source"); data.release(id, "source");
        assertTrue(data.finishContraption(id, token, "destination"));
        assertFalse(data.finishContraption(id, token, "copy"));
        assertTrue(data.owns(id, "destination"));
    }
    @Test void crossWorldProvenanceForks() {
        var source = new ComputerWorldData(); var destination = new ComputerWorldData(); UUID id = UUID.randomUUID();
        source.claim(id, "here", true); assertNotEquals(source.worldId(), destination.worldId());
        assertNotEquals(id, destination.claim(id, "here", false));
    }
    @Test void repeatedPasteAndDeleteReleasesBudgetButKeepsUnloadedOriginal() {
        var data = new ComputerWorldData(); UUID original = UUID.randomUUID();
        data.claim(original, "unloaded", true); data.account(original, 10, 20);
        var copies = new java.util.HashSet<UUID>();
        for (int i = 0; i < 1000; i++) {
            UUID copy = data.claim(original, "paste", true);
            assertTrue(copies.add(copy)); data.account(copy, 10, 20);
            data.release(copy, "paste"); assertFalse(data.owns(copy, "paste"));
        }
        assertTrue(data.owns(original, "unloaded"));
    }
}
