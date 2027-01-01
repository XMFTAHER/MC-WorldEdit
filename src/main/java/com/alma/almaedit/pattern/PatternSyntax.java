package com.alma.almaedit.pattern;

import com.alma.almaedit.edit.BlockIdParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pure-Java parser for AlmaEdit block specifications, weighted random patterns, and masks.
 *
 * <p>Supported syntax:
 * <ul>
 *   <li>Block spec: {@code stone}, {@code minecraft:oak_stairs[facing=north,half=top]}</li>
 *   <li>Weighted pattern: {@code 70%stone,20%cobblestone,10%andesite} or {@code stone,oak_planks}</li>
 *   <li>Mask: {@code dirt,grass_block}, {@code #minecraft:planks}, {@code !air}, {@code oak_log[axis=x]}</li>
 * </ul>
 */
public final class PatternSyntax {
    public record BlockSpec(String fullId, Map<String, String> properties) {
        public BlockSpec {
            properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
        }

        public boolean hasProperties() {
            return !properties.isEmpty();
        }
    }

    public record PatternTerm(double weight, BlockSpec blockSpec) {
    }

    public record MaskTerm(boolean negated, boolean isTag, String tagId, BlockSpec blockSpec) {
    }

    private PatternSyntax() {
    }

    public static Optional<BlockSpec> parseBlockSpec(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        int open = trimmed.indexOf('[');
        if (open < 0) {
            if (trimmed.indexOf(']') >= 0) {
                return Optional.empty();
            }
            return BlockIdParser.normalize(trimmed)
                    .map(id -> new BlockSpec(id, Map.of()));
        }
        if (!trimmed.endsWith("]")) {
            return Optional.empty();
        }
        String idPart = trimmed.substring(0, open).trim();
        Optional<String> normalizedId = BlockIdParser.normalize(idPart);
        if (normalizedId.isEmpty()) {
            return Optional.empty();
        }

        String propBody = trimmed.substring(open + 1, trimmed.length() - 1).trim();
        if (propBody.isEmpty()) {
            return Optional.empty();
        }

        Map<String, String> props = new LinkedHashMap<>();
        String[] pairs = propBody.split(",", -1);
        for (String pair : pairs) {
            String p = pair.trim();
            int eq = p.indexOf('=');
            if (eq <= 0 || eq == p.length() - 1 || p.indexOf('=', eq + 1) >= 0) {
                return Optional.empty();
            }
            String key = p.substring(0, eq).trim();
            String val = p.substring(eq + 1).trim();
            if (!isValidPropertyToken(key) || !isValidPropertyToken(val) || props.containsKey(key)) {
                return Optional.empty();
            }
            props.put(key, val);
        }
        return Optional.of(new BlockSpec(normalizedId.get(), props));
    }

    public static Optional<List<PatternTerm>> parsePattern(String raw) {
        Optional<List<String>> partsOpt = splitTopLevelCommas(raw);
        if (partsOpt.isEmpty()) {
            return Optional.empty();
        }
        List<PatternTerm> terms = new ArrayList<>();
        for (String part : partsOpt.get()) {
            String token = part.trim();
            if (token.isEmpty()) {
                return Optional.empty();
            }
            double weight = 1.0;
            String specPart = token;
            int pct = token.indexOf('%');
            if (pct >= 0) {
                if (pct == 0 || pct == token.length() - 1 || token.indexOf('%', pct + 1) >= 0) {
                    return Optional.empty();
                }
                String weightStr = token.substring(0, pct).trim();
                try {
                    weight = Double.parseDouble(weightStr);
                } catch (NumberFormatException e) {
                    return Optional.empty();
                }
                if (!Double.isFinite(weight) || weight <= 0.0) {
                    return Optional.empty();
                }
                specPart = token.substring(pct + 1).trim();
            }
            Optional<BlockSpec> spec = parseBlockSpec(specPart);
            if (spec.isEmpty()) {
                return Optional.empty();
            }
            terms.add(new PatternTerm(weight, spec.get()));
        }
        return terms.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(terms));
    }

    public static Optional<List<MaskTerm>> parseMask(String raw) {
        Optional<List<String>> partsOpt = splitTopLevelCommas(raw);
        if (partsOpt.isEmpty()) {
            return Optional.empty();
        }
        List<MaskTerm> terms = new ArrayList<>();
        for (String part : partsOpt.get()) {
            String token = part.trim();
            if (token.isEmpty()) {
                return Optional.empty();
            }
            boolean negated = false;
            if (token.startsWith("!")) {
                negated = true;
                token = token.substring(1).trim();
                if (token.isEmpty() || token.startsWith("!")) {
                    return Optional.empty();
                }
            }
            if (token.startsWith("#")) {
                String rawTag = token.substring(1).trim();
                Optional<String> normalizedTag = BlockIdParser.normalize(rawTag);
                if (normalizedTag.isEmpty()) {
                    return Optional.empty();
                }
                terms.add(new MaskTerm(negated, true, normalizedTag.get(), null));
            } else {
                Optional<BlockSpec> spec = parseBlockSpec(token);
                if (spec.isEmpty()) {
                    return Optional.empty();
                }
                terms.add(new MaskTerm(negated, false, null, spec.get()));
            }
        }
        return terms.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(terms));
    }

    static Optional<List<String>> splitTopLevelCommas(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == '[') {
                depth++;
                if (depth > 1) {
                    return Optional.empty();
                }
            } else if (c == ']') {
                depth--;
                if (depth < 0) {
                    return Optional.empty();
                }
            } else if (c == ',' && depth == 0) {
                parts.add(trimmed.substring(start, i));
                start = i + 1;
            }
        }
        if (depth != 0) {
            return Optional.empty();
        }
        parts.add(trimmed.substring(start));
        return Optional.of(parts);
    }

    private static boolean isValidPropertyToken(String token) {
        if (token.isEmpty()) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_')) {
                return false;
            }
        }
        return true;
    }
}
