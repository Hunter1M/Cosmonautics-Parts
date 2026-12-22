package dev.devce.rocketnautics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Renders the glowing vertical orbital mining beam beneath an active Orbital Laser Drill.
 */
public class OrbitalLaserDrillRenderer implements BlockEntityRenderer<OrbitalLaserDrillBlockEntity> {

    private static final ResourceLocation BEAM_TEX = ResourceLocation.withDefaultNamespace("textures/entity/beacon_beam.png");
    private static final float BEAM_LENGTH = 160.0f;

    public OrbitalLaserDrillRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(OrbitalLaserDrillBlockEntity be, float partialTicks, PoseStack ms,
                       MultiBufferSource buffer, int light, int overlay) {
        if (!be.isDrilling()) return;

        long gameTime = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        float t = (gameTime + partialTicks) * 0.15f;
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * 2.5f);

        ms.pushPose();
        // Start beam directly at the hanging emitter crystal tip (Y = -13/16 = -0.8125)
        ms.translate(0.5, -0.80, 0.5);

        VertexConsumer vc = buffer.getBuffer(RenderType.beaconBeam(BEAM_TEX, true));
        Matrix4f mat = ms.last().pose();

        // Inner white-cyan core
        drawBeamPrism(vc, mat, 0.09f * pulse, -BEAM_LENGTH, 0.0f, t, 0.75f, 0.96f, 1.0f, 0.92f);
        // Outer magenta-cyan plasma sheath
        drawBeamPrism(vc, mat, 0.20f * pulse, -BEAM_LENGTH, 0.0f, -t * 0.7f, 0.25f, 0.72f, 1.0f, 0.38f);

        ms.popPose();
    }

    private static void drawBeamPrism(VertexConsumer vc, Matrix4f mat, float r, float yMin, float yMax,
                                      float vOffset, float red, float green, float blue, float alpha) {
        float v0 = vOffset;
        float v1 = vOffset + Math.abs(yMax - yMin) * 0.5f;
        int ri = (int) (red * 255);
        int gi = (int) (green * 255);
        int bi = (int) (blue * 255);
        int ai = (int) (alpha * 255);

        // Four vertical sides of a square beam prism
        quad(vc, mat, -r, yMin, -r,  r, yMin, -r,  r, yMax, -r, -r, yMax, -r, v0, v1, ri, gi, bi, ai, 0, 0, -1);
        quad(vc, mat,  r, yMin,  r, -r, yMin,  r, -r, yMax,  r,  r, yMax,  r, v0, v1, ri, gi, bi, ai, 0, 0,  1);
        quad(vc, mat,  r, yMin, -r,  r, yMin,  r,  r, yMax,  r,  r, yMax, -r, v0, v1, ri, gi, bi, ai, 1, 0,  0);
        quad(vc, mat, -r, yMin,  r, -r, yMin, -r, -r, yMax, -r, -r, yMax,  r, v0, v1, ri, gi, bi, ai, -1, 0, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f mat,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float v0, float v1,
                             int r, int g, int b, int a,
                             float nx, float ny, float nz) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(nx, ny, nz);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(nx, ny, nz);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(nx, ny, nz);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(nx, ny, nz);
    }

    @Override
    public boolean shouldRenderOffScreen(OrbitalLaserDrillBlockEntity be) {
        return be.isDrilling();
    }

    @Override
    public int getViewDistance() {
        return 192;
    }
}
