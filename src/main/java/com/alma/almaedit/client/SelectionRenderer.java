package com.alma.almaedit.client;

import com.alma.almaedit.AlmaEdit;
import com.alma.almaedit.geometry.CylinderShape;
import com.alma.almaedit.geometry.PolygonPrismShape;
import com.alma.almaedit.geometry.RegionShape;
import com.alma.almaedit.geometry.RegionShapes;
import com.alma.almaedit.geometry.SelectionShapeType;
import com.alma.almaedit.geometry.SphereShape;
import com.alma.almaedit.network.ClientEditState;
import com.alma.almaedit.selection.Selection;
import com.alma.almaedit.selection.SelectionBounds;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.Optional;

@EventBusSubscriber(modid = AlmaEdit.MOD_ID, value = Dist.CLIENT)
public final class SelectionRenderer {
    private static final double REGION_EPSILON = 0.002;
    private static final double FIRST_EPSILON = 0.004;
    private static final double SECOND_EPSILON = 0.006;
    private static final double PASTE_EPSILON = 0.008;
    private static final int CIRCLE_SEGMENTS = 36;

    private SelectionRenderer() {
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientEditState.clear();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return;
        }
        if (!ClientEditState.overlayVisible()) {
            return;
        }

        String currentDim = level.dimension().location().toString();
        boolean sameDim = currentDim.equals(ClientEditState.dimensionId());

        Selection selection = sameDim ? ClientEditState.selection() : Selection.empty();
        SelectionShapeType shapeType = sameDim ? ClientEditState.shapeType() : SelectionShapeType.CUBOID;
        List<Selection.Point> polyPoints = sameDim ? ClientEditState.polyPoints() : List.of();
        SelectionBounds.OverlayGeometry geometry = SelectionBounds.OverlayGeometry.from(selection);

        ClientEditState.ClipboardPreview clip = ClientEditState.clipboardPreview();
        BlockPos feet = player.blockPosition();
        SelectionBounds pastePreview = clip != null
                ? clip.targetBoundsAt(new Selection.Point(feet.getX(), feet.getY(), feet.getZ()))
                : null;

        if (geometry.isEmpty() && polyPoints.isEmpty() && pastePreview == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 cameraPos = event.getCamera().getPosition();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        boolean depthTest = ClientEditState.depthTest();

        poseStack.pushPose();
        try {
            if (!depthTest) {
                RenderSystem.disableDepthTest();
            }

            // Translucent corner block highlights
            if (geometry.first() != null || geometry.second() != null) {
                VertexConsumer fillConsumer = bufferSource.getBuffer(RenderType.debugFilledBox());
                if (geometry.first() != null) {
                    renderFilledBox(poseStack, fillConsumer, geometry.first(), cameraPos, FIRST_EPSILON,
                            0.10F, 0.92F, 1.0F, 0.18F);
                }
                if (geometry.second() != null) {
                    renderFilledBox(poseStack, fillConsumer, geometry.second(), cameraPos, SECOND_EPSILON,
                            1.0F, 0.56F, 0.10F, 0.18F);
                }
                bufferSource.endBatch(RenderType.debugFilledBox());
            }

            // Wireframes
            VertexConsumer lineConsumer = bufferSource.getBuffer(RenderType.lines());
            if (shapeType == SelectionShapeType.CUBOID) {
                if (geometry.region() != null) {
                    renderBox(poseStack, lineConsumer, geometry.region(), cameraPos, REGION_EPSILON,
                            0.95F, 0.98F, 1.0F, 0.90F);
                }
            } else {
                renderNonCuboidShape(poseStack, lineConsumer, shapeType, selection, polyPoints, cameraPos);
            }

            if (geometry.first() != null) {
                renderBox(poseStack, lineConsumer, geometry.first(), cameraPos, FIRST_EPSILON,
                        0.10F, 0.92F, 1.0F, 1.0F);
            }
            if (geometry.second() != null) {
                renderBox(poseStack, lineConsumer, geometry.second(), cameraPos, SECOND_EPSILON,
                        1.0F, 0.56F, 0.10F, 1.0F);
            }
            if (pastePreview != null) {
                renderBox(poseStack, lineConsumer, pastePreview, cameraPos, PASTE_EPSILON,
                        0.20F, 0.95F, 0.45F, 0.92F);
            }
            bufferSource.endBatch(RenderType.lines());
        } finally {
            if (!depthTest) {
                RenderSystem.enableDepthTest();
            }
            poseStack.popPose();
        }
    }

    private static void renderNonCuboidShape(
            PoseStack poseStack,
            VertexConsumer consumer,
            SelectionShapeType shapeType,
            Selection selection,
            List<Selection.Point> polyPoints,
            Vec3 cam
    ) {
        Optional<RegionShape> shapeOpt = RegionShapes.fromSelection(shapeType, selection, polyPoints);
        if (shapeOpt.isEmpty()) {
            // Still render individual polygon vertices if < 3 points
            if (shapeType == SelectionShapeType.POLY && !polyPoints.isEmpty()) {
                for (Selection.Point pt : polyPoints) {
                    renderBox(poseStack, consumer, SelectionBounds.ofPoint(pt), cam, FIRST_EPSILON,
                            0.35F, 0.85F, 1.0F, 0.95F);
                }
            }
            return;
        }
        RegionShape shape = shapeOpt.get();
        if (shape instanceof SphereShape sphere) {
            double cx = sphere.center().x() + 0.5 - cam.x;
            double cy = sphere.center().y() + 0.5 - cam.y;
            double cz = sphere.center().z() + 0.5 - cam.z;
            double r = sphere.radius() + 0.5;
            renderCircleXZ(poseStack, consumer, cx, cy, cz, r, 0.95F, 0.98F, 1.0F, 0.90F);
            renderCircleXY(poseStack, consumer, cx, cy, cz, r, 0.95F, 0.98F, 1.0F, 0.90F);
            renderCircleYZ(poseStack, consumer, cx, cy, cz, r, 0.95F, 0.98F, 1.0F, 0.90F);
        } else if (shape instanceof CylinderShape cyl) {
            double cx = cyl.baseCenter().x() + 0.5 - cam.x;
            double baseY = cyl.baseCenter().y() - cam.y;
            double topY = cyl.baseCenter().y() + cyl.height() - cam.y;
            double cz = cyl.baseCenter().z() + 0.5 - cam.z;
            double r = cyl.radius() + 0.5;
            renderCircleXZ(poseStack, consumer, cx, baseY, cz, r, 0.95F, 0.98F, 1.0F, 0.90F);
            renderCircleXZ(poseStack, consumer, cx, topY, cz, r, 0.95F, 0.98F, 1.0F, 0.90F);
            for (int i = 0; i < 8; i++) {
                double angle = (Math.PI * 2.0 * i) / 8.0;
                double x = cx + Math.cos(angle) * r;
                double z = cz + Math.sin(angle) * r;
                emitLine(poseStack, consumer, x, baseY, z, x, topY, z, 0.95F, 0.98F, 1.0F, 0.85F);
            }
        } else if (shape instanceof PolygonPrismShape poly) {
            SelectionBounds b = poly.boundingBox();
            double minY = b.minY() - cam.y;
            double maxY = b.maxY() - cam.y;
            List<Selection.Point> verts = poly.vertices();
            for (int i = 0; i < verts.size(); i++) {
                Selection.Point a = verts.get(i);
                Selection.Point next = verts.get((i + 1) % verts.size());
                double ax = a.x() + 0.5 - cam.x;
                double az = a.z() + 0.5 - cam.z;
                double bx = next.x() + 0.5 - cam.x;
                double bz = next.z() + 0.5 - cam.z;
                emitLine(poseStack, consumer, ax, minY, az, bx, minY, bz, 0.95F, 0.98F, 1.0F, 0.90F);
                emitLine(poseStack, consumer, ax, maxY, az, bx, maxY, bz, 0.95F, 0.98F, 1.0F, 0.90F);
                emitLine(poseStack, consumer, ax, minY, az, ax, maxY, az, 0.45F, 0.90F, 1.0F, 0.90F);
            }
        }
    }

    private static void renderCircleXZ(PoseStack ps, VertexConsumer c, double cx, double cy, double cz, double r,
                                       float red, float green, float blue, float alpha) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            emitLine(ps, c,
                    cx + Math.cos(a0) * r, cy, cz + Math.sin(a0) * r,
                    cx + Math.cos(a1) * r, cy, cz + Math.sin(a1) * r,
                    red, green, blue, alpha);
        }
    }

    private static void renderCircleXY(PoseStack ps, VertexConsumer c, double cx, double cy, double cz, double r,
                                       float red, float green, float blue, float alpha) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            emitLine(ps, c,
                    cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cz,
                    cx + Math.cos(a1) * r, cy + Math.sin(a1) * r, cz,
                    red, green, blue, alpha);
        }
    }

    private static void renderCircleYZ(PoseStack ps, VertexConsumer c, double cx, double cy, double cz, double r,
                                       float red, float green, float blue, float alpha) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = (Math.PI * 2.0 * i) / CIRCLE_SEGMENTS;
            double a1 = (Math.PI * 2.0 * (i + 1)) / CIRCLE_SEGMENTS;
            emitLine(ps, c,
                    cx, cy + Math.sin(a0) * r, cz + Math.cos(a0) * r,
                    cx, cy + Math.sin(a1) * r, cz + Math.cos(a1) * r,
                    red, green, blue, alpha);
        }
    }

    private static void emitLine(PoseStack poseStack, VertexConsumer consumer,
                                 double x1, double y1, double z1,
                                 double x2, double y2, double z2,
                                 float r, float g, float b, float a) {
        PoseStack.Pose pose = poseStack.last();
        float dx = (float) (x2 - x1);
        float dy = (float) (y2 - y1);
        float dz = (float) (z2 - z1);
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-6F ? dx / len : 0.0F;
        float ny = len > 1e-6F ? dy / len : 1.0F;
        float nz = len > 1e-6F ? dz / len : 0.0F;
        consumer.addVertex(pose, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, (float) x2, (float) y2, (float) z2).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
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

    private static void renderFilledBox(PoseStack poseStack, VertexConsumer consumer, SelectionBounds bounds,
                                        Vec3 cameraPos, double epsilon,
                                        float red, float green, float blue, float alpha) {
        double minX = (double) bounds.minX() - cameraPos.x - epsilon;
        double minY = (double) bounds.minY() - cameraPos.y - epsilon;
        double minZ = (double) bounds.minZ() - cameraPos.z - epsilon;
        double maxX = (double) bounds.maxX() - cameraPos.x + epsilon;
        double maxY = (double) bounds.maxY() - cameraPos.y + epsilon;
        double maxZ = (double) bounds.maxZ() - cameraPos.z + epsilon;
        LevelRenderer.addChainedFilledBoxVertices(poseStack, consumer, minX, minY, minZ, maxX, maxY, maxZ, red, green, blue, alpha);
    }
}
