package com.alma.almaedit.client;

import com.alma.almaedit.AlmaEdit;
import com.alma.almaedit.config.AlmaEditConfig;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.network.ClientEditState;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import com.alma.almaedit.selection.SelectionWand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
public final class SelectionHudOverlay {
    private SelectionHudOverlay() {
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!AlmaEditConfig.showHud()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.options.hideGui) {
            return;
        }

        boolean holdingWand = SelectionWand.isWand(player.getMainHandItem());
        String currentDim = level.dimension().location().toString();
        boolean sameDim = currentDim.equals(ClientEditState.dimensionId());
        Selection selection = sameDim ? ClientEditState.selection() : Selection.empty();
        SelectionShapeType shapeType = sameDim ? ClientEditState.shapeType() : SelectionShapeType.CUBOID;
        ClientEditState.ClipboardPreview clipboard = ClientEditState.clipboardPreview();

        boolean hasSelection = selection.first() != null || selection.second() != null
                || (shapeType == SelectionShapeType.POLY && !ClientEditState.polyPoints().isEmpty());
        if (!holdingWand && clipboard == null && !hasSelection) {
            return;
        }

        List<Component> lines = new ArrayList<>(3);
        if (shapeType == SelectionShapeType.POLY) {
            lines.add(Component.translatable("hud.almaedit.poly", ClientEditState.polyPoints().size()));
        } else if (selection.isComplete()) {
            String vol;
            try {
                vol = Long.toString(selection.volume());
            } catch (ArithmeticException overflow) {
                vol = "∞";
            }
            lines.add(Component.translatable("hud.almaedit.selection",
                    shapeType.id(), selection.sizeX(), selection.sizeY(), selection.sizeZ(), vol));
        } else if (holdingWand) {
            lines.add(Component.translatable("hud.almaedit.selection_incomplete", shapeType.id()));
        }

        if (sameDim && (holdingWand || ClientEditState.undoCount() > 0 || ClientEditState.redoCount() > 0)) {
            lines.add(Component.translatable("hud.almaedit.history",
                    ClientEditState.undoCount(), ClientEditState.redoCount()));
        }

        if (clipboard != null) {
            BlockPos feet = player.blockPosition();
            SelectionBounds target = clipboard.targetBoundsAt(new Selection.Point(feet.getX(), feet.getY(), feet.getZ()));
            lines.add(Component.translatable("hud.almaedit.clipboard",
                    clipboard.sizeX(), clipboard.sizeY(), clipboard.sizeZ(),
                    target.minX(), target.minY(), target.minZ()));
        }

        if (lines.isEmpty()) {
            return;
        }

        GuiGraphics gui = event.getGuiGraphics();
        Font font = mc.font;
        int maxWidth = 0;
        for (Component line : lines) {
            maxWidth = Math.max(maxWidth, font.width(line));
        }

        int padX = 6;
        int padY = 4;
        int lineHeight = font.lineHeight + 2;
        int boxWidth = maxWidth + padX * 2;
        int boxHeight = lines.size() * lineHeight + padY * 2 - 2;
        int x = 8;
        int y = gui.guiHeight() - boxHeight - 8;

        gui.fill(x, y, x + boxWidth, y + boxHeight, 0x9912161E);
        gui.fill(x, y, x + 2, y + boxHeight, 0xFF33E680);

        int textY = y + padY;
        for (Component line : lines) {
            gui.drawString(font, line, x + padX, textY, 0xFFEAF6FF, true);
            textY += lineHeight;
        }
    }
}
