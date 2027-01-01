package com.alma.almaedit.selection;

import com.alma.almaedit.AlmaEdit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
public final class SelectionOverlay {
    private static final double REGION_EPSILON = 0.002;
    private static final double FIRST_EPSILON = 0.004;
    private static final double SECOND_EPSILON = 0.006;
    private static final double PASTE_EPSILON = 0.008;

    private static Selection cachedSelection = Selection.empty();
    private static SelectionBounds.OverlayGeometry cachedGeometry = SelectionBounds.OverlayGeometry.EMPTY;

    private SelectionOverlay() {
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearCache();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        IntegratedServer server = mc.getSingleplayerServer();
        if (player == null || level == null || server == null || !mc.hasSingleplayerServer()
                || !server.isSingleplayer()
                || !server.isSingleplayerOwner(player.getGameProfile())
                || !player.hasPermissions(2)) {
            clearCache();
            return;
        }

        String dimensionId = level.dimension().location().toString();
        SelectionEvents.OverlaySnapshot snapshot = SelectionEvents.getLocalOverlaySnapshot(
                server, player.getUUID(), dimensionId);
        if (!snapshot.visible()) {
            clearCache();
            return;
        }

        Selection selection = snapshot.selection();
        if (!selection.equals(cachedSelection)) {
            cachedSelection = selection;
            cachedGeometry = SelectionBounds.OverlayGeometry.from(selection);
        }

        BlockPos feet = player.blockPosition();
        SelectionBounds pastePreview = server.isPublished()
                ? null
                : SelectionEvents.getLocalClipboardPreviewBounds(
                        server, player.getUUID(), new Selection.Point(feet.getX(), feet.getY(), feet.getZ()));
        if (cachedGeometry.isEmpty() && pastePreview == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 cameraPos = event.getCamera().getPosition();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.lines());

        poseStack.pushPose();
        try {
            if (cachedGeometry.region() != null) {
                renderBox(poseStack, consumer, cachedGeometry.region(), cameraPos, REGION_EPSILON,
                        0.95F, 0.98F, 1.0F, 0.90F);
            }
            if (cachedGeometry.first() != null) {
                renderBox(poseStack, consumer, cachedGeometry.first(), cameraPos, FIRST_EPSILON,
                        0.10F, 0.92F, 1.0F, 1.0F);
            }
            if (cachedGeometry.second() != null) {
                renderBox(poseStack, consumer, cachedGeometry.second(), cameraPos, SECOND_EPSILON,
                        1.0F, 0.56F, 0.10F, 1.0F);
            }
            if (pastePreview != null) {
                renderBox(poseStack, consumer, pastePreview, cameraPos, PASTE_EPSILON,
                        0.20F, 0.95F, 0.45F, 0.92F);
            }
        } finally {
            poseStack.popPose();
        }
        bufferSource.endBatch(RenderType.lines());
    }

    private static void renderBox(PoseStack poseStack, VertexConsumer consumer, SelectionBounds bounds,
                                  Vec3 cameraPos, double epsilon,
                                  float red, float green, float blue, float alpha) {
        double minX = (double) bounds.minX() - cameraPos.x - epsilon;
        double minY = (double) bounds.minY() - cameraPos.y - epsilon;
        double minZ = (double) bounds.minZ() - cameraPos.z - epsilon;
        double maxX = (double) bounds.maxX() - cameraPos.x + epsilon;
        double maxY = (double) bounds.maxY() - cameraPos.y + epsilon;
        double maxZ = (double) bounds.maxZ() - cameraPos.z + epsilon;
        LevelRenderer.renderLineBox(poseStack, consumer, minX, minY, minZ, maxX, maxY, maxZ, red, green, blue, alpha);
    }

    private static void clearCache() {
        cachedSelection = Selection.empty();
        cachedGeometry = SelectionBounds.OverlayGeometry.EMPTY;
    }
}
