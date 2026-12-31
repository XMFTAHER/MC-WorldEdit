package com.alma.almaedit.selection;

import com.alma.almaedit.AlmaEdit;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Vanilla keeps firing the interaction input while the key is held (creative attack and use),
 * and may consume several queued clicks in one tick. Every physical press earns exactly one
 * wand interaction; anything beyond that is a repeat and gets canceled.
 */
@EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
public final class SelectionInput {
    private static final Map<KeyMapping, Integer> PENDING_PRESSES = new HashMap<>();

    private SelectionInput() {}

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == InputConstants.PRESS) {
            countPresses(binding -> binding.matchesMouse(event.getButton()));
        }
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (event.getAction() == InputConstants.PRESS) {
            countPresses(binding -> binding.matches(event.getKey(), event.getScanCode()));
        }
    }

    private static void countPresses(Predicate<KeyMapping> matches) {
        Minecraft game = Minecraft.getInstance();
        if (!game.hasSingleplayerServer() || game.player == null || game.screen != null) {
            return;
        }
        if (matches.test(game.options.keyAttack)) {
            PENDING_PRESSES.merge(game.options.keyAttack, 1, Integer::sum);
        }
        if (matches.test(game.options.keyUse)) {
            PENDING_PRESSES.merge(game.options.keyUse, 1, Integer::sum);
        }
    }

    @SubscribeEvent
    public static void onInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || !game.hasSingleplayerServer() || event.getHand() != InteractionHand.MAIN_HAND
                || (!event.isAttack() && !event.isUseItem())
                || !SelectionWand.isWand(game.player.getMainHandItem())) {
            return;
        }
        KeyMapping binding = event.getKeyMapping();
        int pending = PENDING_PRESSES.getOrDefault(binding, 0);
        if (pending > 0) {
            PENDING_PRESSES.put(binding, pending - 1);
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (predictsWandClick(event)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (predictsWandClick(event)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    private static boolean predictsWandClick(PlayerInteractEvent event) {
        var game = Minecraft.getInstance();
        return event.getLevel().isClientSide() && game.hasSingleplayerServer() && event.getEntity() == game.player
                && SelectionWand.isWand(event.getEntity().getMainHandItem());
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        // Vanilla drains the click queue during the tick. Discard presses it did not turn into interactions.
        PENDING_PRESSES.clear();
    }
}
