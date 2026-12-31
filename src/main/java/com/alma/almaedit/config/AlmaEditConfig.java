package com.alma.almaedit.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class AlmaEditConfig {
    public static final ModConfigSpec.BooleanValue DIAGNOSTICS;
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        DIAGNOSTICS = builder.comment("Log the loaded configuration file on startup.")
                .define("diagnostics", false);
        SPEC = builder.build();
    }

    private AlmaEditConfig() {}
}
