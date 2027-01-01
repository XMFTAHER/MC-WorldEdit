package com.alma.almaedit.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class AlmaEditConfig {
    public static final int DEFAULT_MAX_EDIT_VOLUME = 4096;
    public static final int MIN_EDIT_VOLUME = 1;
    public static final int MAX_SYNC_EDIT_VOLUME = 65536;

    public static final int DEFAULT_MAX_HISTORY_DEPTH = 10;
    public static final int MIN_HISTORY_DEPTH = 1;
    public static final int MAX_HISTORY_DEPTH_CAP = 100;

    public static final int DEFAULT_MAX_ASYNC_VOLUME = 262_144;
    public static final int MIN_ASYNC_VOLUME = 4096;
    public static final int MAX_ASYNC_VOLUME_CAP = 1_048_576;

    public static final int DEFAULT_BLOCKS_PER_TICK = 2048;
    public static final int MIN_BLOCKS_PER_TICK = 64;
    public static final int MAX_BLOCKS_PER_TICK = 32_768;

    public static final ModConfigSpec.BooleanValue DIAGNOSTICS;
    public static final ModConfigSpec.IntValue MAX_EDIT_VOLUME;
    public static final ModConfigSpec.IntValue MAX_HISTORY_DEPTH;
    public static final ModConfigSpec.BooleanValue DEFAULT_OVERLAY_VISIBLE;
    public static final ModConfigSpec.BooleanValue ALLOW_BLOCK_ENTITIES;
    public static final ModConfigSpec.BooleanValue SHOW_HUD;
    public static final ModConfigSpec.IntValue MAX_ASYNC_VOLUME;
    public static final ModConfigSpec.IntValue BLOCKS_PER_TICK;
    public static final ModConfigSpec.BooleanValue AUDIT_LOG;
    public static final ModConfigSpec SPEC;

    static {
        var builder = new ModConfigSpec.Builder();
        DIAGNOSTICS = builder.comment("Log the loaded configuration file on startup.")
                .define("diagnostics", false);
        MAX_EDIT_VOLUME = builder.comment("Maximum blocks edited synchronously in a single tick (1..65536).")
                .defineInRange("max_edit_volume", DEFAULT_MAX_EDIT_VOLUME, MIN_EDIT_VOLUME, MAX_SYNC_EDIT_VOLUME);
        MAX_HISTORY_DEPTH = builder.comment("Maximum undo/redo history entries retained per player per dimension (1..100).")
                .defineInRange("max_history_depth", DEFAULT_MAX_HISTORY_DEPTH, MIN_HISTORY_DEPTH, MAX_HISTORY_DEPTH_CAP);
        DEFAULT_OVERLAY_VISIBLE = builder.comment("Whether selection wireframes are visible by default.")
                .define("default_overlay_visible", true);
        ALLOW_BLOCK_ENTITIES = builder.comment("Allow copying, pasting, replacing, and undoing block entities (chests, signs, furnaces, etc.) with NBT preservation.")
                .define("allow_block_entities", false);
        SHOW_HUD = builder.comment("Show compact AlmaEdit HUD overlay while holding the Selection Wand or holding a selection/clipboard.")
                .define("show_hud", true);
        MAX_ASYNC_VOLUME = builder.comment("Maximum blocks allowed for multi-tick async edits (4096..1048576).")
                .defineInRange("max_async_volume", DEFAULT_MAX_ASYNC_VOLUME, MIN_ASYNC_VOLUME, MAX_ASYNC_VOLUME_CAP);
        BLOCKS_PER_TICK = builder.comment("Maximum blocks written per server tick during async edits (64..32768).")
                .defineInRange("blocks_per_tick", DEFAULT_BLOCKS_PER_TICK, MIN_BLOCKS_PER_TICK, MAX_BLOCKS_PER_TICK);
        AUDIT_LOG = builder.comment("Emit structured server audit logs for AlmaEdit world modifications.")
                .define("audit_log", true);
        SPEC = builder.build();
    }

    private AlmaEditConfig() {
    }

    public static int maxEditVolume() {
        return SPEC.isLoaded() ? MAX_EDIT_VOLUME.getAsInt() : DEFAULT_MAX_EDIT_VOLUME;
    }

    public static int maxHistoryDepth() {
        return SPEC.isLoaded() ? MAX_HISTORY_DEPTH.getAsInt() : DEFAULT_MAX_HISTORY_DEPTH;
    }

    public static boolean defaultOverlayVisible() {
        return SPEC.isLoaded() ? DEFAULT_OVERLAY_VISIBLE.getAsBoolean() : true;
    }

    public static boolean allowBlockEntities() {
        return SPEC.isLoaded() ? ALLOW_BLOCK_ENTITIES.getAsBoolean() : false;
    }

    public static boolean showHud() {
        return SPEC.isLoaded() ? SHOW_HUD.getAsBoolean() : true;
    }

    public static int maxAsyncVolume() {
        return SPEC.isLoaded() ? MAX_ASYNC_VOLUME.getAsInt() : DEFAULT_MAX_ASYNC_VOLUME;
    }

    public static int blocksPerTick() {
        return SPEC.isLoaded() ? BLOCKS_PER_TICK.getAsInt() : DEFAULT_BLOCKS_PER_TICK;
    }

    public static boolean auditLog() {
        return SPEC.isLoaded() ? AUDIT_LOG.getAsBoolean() : true;
    }
}
