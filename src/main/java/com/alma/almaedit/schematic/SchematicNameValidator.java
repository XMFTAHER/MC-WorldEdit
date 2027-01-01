package com.alma.almaedit.schematic;

import java.util.regex.Pattern;

/**
 * Pure-Java strict validator for schematic filenames to prevent path traversal or invalid filesystem characters.
 */
public final class SchematicNameValidator {
    private static final Pattern VALID_NAME = Pattern.compile("^[a-z0-9_-]{1,64}$");

    private SchematicNameValidator() {
    }

    public static boolean isValid(String name) {
        return name != null && VALID_NAME.matcher(name).matches();
    }
}
