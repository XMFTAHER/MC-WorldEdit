package com.alma.almaedit.pattern;

import com.alma.almaedit.edit.BlockSnapshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves {@link PatternSyntax} AST nodes against Minecraft's {@link BuiltInRegistries#BLOCK},
 * {@link StateDefinition}, and {@link TagKey}s.
 */
public final class BlockPatternResolver {
    private BlockPatternResolver() {
    }

    public static Optional<BlockState> resolveBlockState(PatternSyntax.BlockSpec spec, boolean allowBlockEntities) {
        ResourceLocation loc = ResourceLocation.tryParse(spec.fullId());
        if (loc == null) {
            return Optional.empty();
        }
        Optional<Block> blockOpt = BuiltInRegistries.BLOCK.getOptional(loc);
        if (blockOpt.isEmpty()) {
            return Optional.empty();
        }
        Block block = blockOpt.get();
        BlockState state = block.defaultBlockState();
        if (!allowBlockEntities && state.hasBlockEntity()) {
            return Optional.empty();
        }
        if (spec.hasProperties()) {
            StateDefinition<Block, BlockState> definition = block.getStateDefinition();
            for (var entry : spec.properties().entrySet()) {
                Property<?> prop = definition.getProperty(entry.getKey());
                if (prop == null) {
                    return Optional.empty();
                }
                Optional<BlockState> updated = applyProperty(state, prop, entry.getValue());
                if (updated.isEmpty()) {
                    return Optional.empty();
                }
                state = updated.get();
            }
        }
        return Optional.of(state);
    }

    public static Optional<BlockPattern<BlockSnapshot>> resolvePattern(String raw, boolean allowBlockEntities) {
        Optional<List<PatternSyntax.PatternTerm>> parsedOpt = PatternSyntax.parsePattern(raw);
        if (parsedOpt.isEmpty()) {
            return Optional.empty();
        }
        List<PatternSyntax.PatternTerm> terms = parsedOpt.get();
        if (terms.size() == 1) {
            return resolveBlockState(terms.getFirst().blockSpec(), allowBlockEntities)
                    .map(state -> BlockPattern.single(BlockSnapshot.of(state)));
        }
        List<WeightedPattern.Entry<BlockSnapshot>> entries = new ArrayList<>(terms.size());
        for (PatternSyntax.PatternTerm term : terms) {
            Optional<BlockState> stateOpt = resolveBlockState(term.blockSpec(), allowBlockEntities);
            if (stateOpt.isEmpty()) {
                return Optional.empty();
            }
            entries.add(new WeightedPattern.Entry<>(term.weight(), BlockSnapshot.of(stateOpt.get())));
        }
        return Optional.of(new WeightedPattern<>(entries));
    }

    public static Optional<BlockMask<BlockSnapshot>> resolveMask(String raw, boolean allowBlockEntities) {
        Optional<List<PatternSyntax.MaskTerm>> parsedOpt = PatternSyntax.parseMask(raw);
        if (parsedOpt.isEmpty()) {
            return Optional.empty();
        }
        List<BlockMask<BlockSnapshot>> positive = new ArrayList<>();
        List<BlockMask<BlockSnapshot>> excluded = new ArrayList<>();

        for (PatternSyntax.MaskTerm term : parsedOpt.get()) {
            Optional<BlockMask<BlockSnapshot>> singleOpt;
            if (term.isTag()) {
                ResourceLocation tagLoc = ResourceLocation.tryParse(term.tagId());
                if (tagLoc == null) {
                    return Optional.empty();
                }
                TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagLoc);
                singleOpt = Optional.of(snapshot -> snapshot.state().is(tagKey));
            } else {
                singleOpt = resolveSpecMask(term.blockSpec(), allowBlockEntities);
            }
            if (singleOpt.isEmpty()) {
                return Optional.empty();
            }
            if (term.negated()) {
                excluded.add(singleOpt.get());
            } else {
                positive.add(singleOpt.get());
            }
        }
        return Optional.of(BlockMask.composite(positive, excluded));
    }

    private static Optional<BlockMask<BlockSnapshot>> resolveSpecMask(
            PatternSyntax.BlockSpec spec,
            boolean allowBlockEntities
    ) {
        ResourceLocation loc = ResourceLocation.tryParse(spec.fullId());
        if (loc == null) {
            return Optional.empty();
        }
        Optional<Block> blockOpt = BuiltInRegistries.BLOCK.getOptional(loc);
        if (blockOpt.isEmpty()) {
            return Optional.empty();
        }
        Block block = blockOpt.get();
        if (!allowBlockEntities && block.defaultBlockState().hasBlockEntity()) {
            return Optional.empty();
        }
        if (!spec.hasProperties()) {
            // Match any BlockState of this block type regardless of properties (e.g. all oak_log axes).
            return Optional.of(snapshot -> snapshot.state().is(block));
        }
        StateDefinition<Block, BlockState> definition = block.getStateDefinition();
        Map<Property<?>, Comparable<?>> expectedProps = new LinkedHashMap<>();
        for (var entry : spec.properties().entrySet()) {
            Property<?> prop = definition.getProperty(entry.getKey());
            if (prop == null) {
                return Optional.empty();
            }
            Optional<?> parsedVal = prop.getValue(entry.getValue());
            if (parsedVal.isEmpty()) {
                return Optional.empty();
            }
            expectedProps.put(prop, (Comparable<?>) parsedVal.get());
        }
        Map<Property<?>, Comparable<?>> immutableProps = Map.copyOf(expectedProps);
        return Optional.of(snapshot -> {
            BlockState state = snapshot.state();
            if (!state.is(block)) {
                return false;
            }
            for (var entry : immutableProps.entrySet()) {
                if (!state.hasProperty(entry.getKey()) || !state.getValue(entry.getKey()).equals(entry.getValue())) {
                    return false;
                }
            }
            return true;
        });
    }

    private static <T extends Comparable<T>> Optional<BlockState> applyProperty(
            BlockState state, Property<T> property, String rawValue
    ) {
        return property.getValue(rawValue).map(value -> state.setValue(property, value));
    }
}
