package com.alma.almaedit.edit;

import java.util.Optional;

/**
 * Pure-Java parser for Minecraft block identifiers that rejects empty namespaces (e.g. {@code :stone}),
 * empty paths, uppercase characters, and blockstate bracket suffixes before Minecraft normalizes them.
 */
public final class BlockIdParser {
    private static final String DEFAULT_NAMESPACE = "minecraft";

    private BlockIdParser() {
    }

    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }

        int colon = trimmed.indexOf(':');
        String namespace;
        String path;
        if (colon < 0) {
            namespace = DEFAULT_NAMESPACE;
            path = trimmed;
        } else {
            if (trimmed.indexOf(':', colon + 1) >= 0) {
                return Optional.empty();
            }
            namespace = trimmed.substring(0, colon);
            path = trimmed.substring(colon + 1);
            if (namespace.isEmpty() || path.isEmpty()) {
                return Optional.empty();
            }
        }

        if (!isValidNamespace(namespace) || !isValidPath(path)) {
            return Optional.empty();
        }
        return Optional.of(namespace + ":" + path);
    }

    private static boolean isValidNamespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.')) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidPath(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '/')) {
                return false;
            }
        }
        return true;
    }
}
