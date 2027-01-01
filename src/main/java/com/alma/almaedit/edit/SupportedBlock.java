package com.alma.almaedit.edit;

import java.util.Optional;

public enum SupportedBlock {
    STONE("stone", "minecraft:stone"),
    GLASS("glass", "minecraft:glass");

    private final String shortName;
    private final String fullId;

    SupportedBlock(String shortName, String fullId) {
        this.shortName = shortName;
        this.fullId = fullId;
    }

    public String shortName() {
        return shortName;
    }

    public String fullId() {
        return fullId;
    }

    public static Optional<SupportedBlock> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        for (SupportedBlock block : values()) {
            if (block.shortName.equals(trimmed) || block.fullId.equals(trimmed)) {
                return Optional.of(block);
            }
        }
        return Optional.empty();
    }
}
