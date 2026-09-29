package com.example.evanscomputermod.computer;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class PortableConfig {
    public enum ImportPolicy { ISOLATED, TRUSTED, IDLE_ONLY }
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue DISK_BYTES, ZIP_BYTES, FILES, WORLD_BYTES, RUNNING, PROCESSES;
    public static final ModConfigSpec.EnumValue<ImportPolicy> IMPORT_POLICY;
    static {
        var b = new ModConfigSpec.Builder();
        b.push("portableComputers");
        DISK_BYTES = b.defineInRange("maxDiskBytes", 8 * 1024 * 1024, 1024, PortableDiskImage.MAX_BYTES);
        ZIP_BYTES = b.defineInRange("maxArchiveBytes", 2 * 1024 * 1024, 1024, PortableDiskImage.MAX_ARCHIVE);
        FILES = b.defineInRange("maxEntries", 4096, 1, PortableDiskImage.MAX_FILES);
        WORLD_BYTES = b.defineInRange("maxWorldArchiveBytes", 256 * 1024 * 1024, 1024, Integer.MAX_VALUE);
        RUNNING = b.defineInRange("maxRunningComputers", 64, 1, 4096);
        PROCESSES = b.defineInRange("maxProcessesPerComputer", 16, 1, 128);
        IMPORT_POLICY = b.comment("ISOLATED: preserve autorun, block cable networking on imported computers. Create radio remains enabled.",
                "TRUSTED: allow networking. IDLE_ONLY: start imports at the prompt without replaying jobs.")
                .defineEnum("importPolicy", ImportPolicy.ISOLATED);
        b.pop();
        SPEC = b.build();
    }
    private PortableConfig() {}
}
