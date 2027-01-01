package com.alma.almaedit.client;

import com.alma.almaedit.AlmaEdit;
import com.alma.almaedit.network.KeyActionPayload;
import com.alma.almaedit.selection.SelectionWand;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;

public final class AlmaEditKeyMappings {
    public static final String CATEGORY = "key.categories.almaedit";

    public static final KeyMapping KEY_UNDO = new KeyMapping(
            "key.almaedit.undo",
            KeyConflictContext.IN_GAME,
            KeyModifier.CONTROL,
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_Z,
            CATEGORY
    );

    public static final KeyMapping KEY_REDO = new KeyMapping(
            "key.almaedit.redo",
            KeyConflictContext.IN_GAME,
            KeyModifier.CONTROL,
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_Y,
            CATEGORY
    );

    public static final KeyMapping KEY_TOGGLE_SELVIS = new KeyMapping(
            "key.almaedit.toggle_selvis",
            KeyConflictContext.IN_GAME,
            KeyModifier.ALT,
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_V,
            CATEGORY
    );

    private AlmaEditKeyMappings() {
    }

    @EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {
        }

        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(KEY_UNDO);
            event.register(KEY_REDO);
            event.register(KEY_TOGGLE_SELVIS);
        }
    }

    @EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || mc.getConnection() == null) {
                return;
            }
            while (KEY_UNDO.consumeClick()) {
                PacketDistributor.sendToServer(new KeyActionPayload(KeyActionPayload.Action.UNDO));
            }
            while (KEY_REDO.consumeClick()) {
                PacketDistributor.sendToServer(new KeyActionPayload(KeyActionPayload.Action.REDO));
            }
            while (KEY_TOGGLE_SELVIS.consumeClick()) {
                PacketDistributor.sendToServer(new KeyActionPayload(KeyActionPayload.Action.TOGGLE_SELVIS));
            }
        }

        @SubscribeEvent
        public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || mc.getConnection() == null) {
                return;
            }
            if (!SelectionWand.isWand(mc.player.getMainHandItem())) {
                return;
            }
            double delta = event.getScrollDeltaY();
            if (delta == 0.0) {
                return;
            }
            if (Screen.hasShiftDown()) {
                event.setCanceled(true);
                PacketDistributor.sendToServer(new KeyActionPayload(
                        delta > 0.0 ? KeyActionPayload.Action.SCROLL_EXPAND_POS : KeyActionPayload.Action.SCROLL_EXPAND_NEG));
            } else if (Screen.hasAltDown()) {
                event.setCanceled(true);
                PacketDistributor.sendToServer(new KeyActionPayload(
                        delta > 0.0 ? KeyActionPayload.Action.SCROLL_SHIFT_POS : KeyActionPayload.Action.SCROLL_SHIFT_NEG));
            }
        }
    }
}
