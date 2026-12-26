package com.example.evanscomputermod.computer.wasi;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The permission an installed app needs for a peripheral. */
class ProcessSandboxTest {

    @Test
    void otherModsTypesHaveNamesAPermissionMayHave() {
        assertEquals("peripherals:speaker", ProcessSandbox.peripheralPermission("speaker"));
        assertEquals("peripherals:minecraft_chest", ProcessSandbox.peripheralPermission("minecraft:chest"));
        assertEquals("peripherals:chatbox", ProcessSandbox.peripheralPermission("chatBox"));
        assertEquals("radio", ProcessSandbox.peripheralPermission("sdr"));
    }
}
