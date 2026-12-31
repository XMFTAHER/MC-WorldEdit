package com.alma.almaedit.selection;

import com.alma.almaedit.AlmaEdit;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashSet;
import java.util.Set;

/** Vanilla repeats creative attacks and item use while the key stays down. */
@EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
public final class SelectionInput {
    private static final Set<KeyMapping> HELD = new HashSet<>();

    private SelectionInput() {}

    @SubscribeEvent
    public static void onInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || !game.hasSingleplayerServer() || event.getHand() != InteractionHand.MAIN_HAND
                || (!event.isAttack() && !event.isUseItem())
                || !SelectionWand.isWand(game.player.getMainHandItem())) {
            return;
        }
        KeyMapping binding = event.getKeyMapping();
        if (HELD.contains(binding)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        } else if (game.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            HELD.add(binding);
        }
    }

    @SubscribeEvent
    public static void onMouseRelease(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == InputConstants.RELEASE) {
            release(InputConstants.Type.MOUSE.getOrCreate(event.getButton()));
        }
    }

    @SubscribeEvent
    public static void onKeyRelease(InputEvent.Key event) {
        if (event.getAction() == InputConstants.RELEASE) {
            release(InputConstants.getKey(event.getKey(), event.getScanCode()));
        }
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

    private static void release(InputConstants.Key key) {
        HELD.removeIf(binding -> binding.getKey().equals(key));
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        var game = Minecraft.getInstance();
        if (game.level == null || game.screen != null) {
            HELD.clear();
        }
    }
}
