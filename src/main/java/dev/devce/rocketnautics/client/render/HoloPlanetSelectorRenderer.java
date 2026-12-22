package dev.devce.rocketnautics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.devce.rocketnautics.content.blocks.holo.HoloPlanetSelectorBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import java.util.Locale;

/**
 * Renders a live animated 3D holographic solar system (Sun, Mercury, Venus, Earth+Moon, Mars, Glacio)
 * floating above the Cosmonautics Hologram Table, highlighting the player's current dimension.
 */
@OnlyIn(Dist.CLIENT)
public class HoloPlanetSelectorRenderer extends SafeBlockEntityRenderer<HoloPlanetSelectorBlockEntity> {

    private record HoloBody(String dimKey, float orbitRadius, float speed, float size, float r, float g, float b) {}

    private static final HoloBody[] BODIES = {
            new HoloBody("mercury", 0.24f, 0.045f, 0.032f, 0.70f, 0.65f, 0.60f),
            new HoloBody("venus",   0.38f, 0.030f, 0.045f, 0.95f, 0.78f, 0.42f),
            new HoloBody("overworld", 0.54f, 0.020f, 0.052f, 0.25f, 0.65f, 1.00f),
            new HoloBody("mars",    0.72f, 0.014f, 0.044f, 0.90f, 0.36f, 0.22f),
            new HoloBody("glacio",  0.92f, 0.009f, 0.050f, 0.65f, 0.90f, 1.00f)
    };

    private final Matrix4f scratchOrient = new Matrix4f();

    public HoloPlanetSelectorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    protected void renderSafe(HoloPlanetSelectorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        if (be.getLevel() == null) return;

        int size = be.getHoloSize();
        float scale = size * 0.55f;
        float time = (Minecraft.getInstance().levelRenderer.getTicks() + partialTicks);
        String dimPath = be.getLevel().dimension().location().getPath().toLowerCase(Locale.ROOT);

        ms.pushPose();
        ms.translate(0.5, 0.95 + (size * 0.22), 0.5);

        // Keep hologram level in world space when mounted on a pitching/rolling Sable ship
        ClientSubLevel subLevel = Sable.HELPER.getContainingClient(be);
        if (subLevel != null) {
            ms.mulPose(subLevel.renderPose().orientation().get(scratchOrient).invert());
        }

        ms.scale(scale, scale, scale);

        // Glowing Sun at center
        float sunR = 0.10f;
        DebugRenderer.renderFilledBox(ms, bufferSource, -sunR, -sunR, -sunR, sunR, sunR, sunR, 1.0f, 0.85f, 0.25f, 0.90f);
        float corona = 0.13f;
        DebugRenderer.renderFilledBox(ms, bufferSource, -corona, -corona, -corona, corona, corona, corona, 1.0f, 0.65f, 0.15f, 0.30f);

        for (HoloBody body : BODIES) {
            boolean isCurrent = dimPath.contains(body.dimKey)
                    || (body.dimKey.equals("overworld") && (dimPath.contains("earth") || dimPath.contains("moon")));

            // Draw orbit ring
            drawOrbitRing(ms, bufferSource, body.orbitRadius,
                    isCurrent ? 0.2f : 0.15f,
                    isCurrent ? 1.0f : 0.70f,
                    isCurrent ? 0.85f : 0.95f,
                    isCurrent ? 0.85f : 0.35f);

            double angle = time * body.speed + body.orbitRadius * 12.0;
            float px = (float) Math.cos(angle) * body.orbitRadius;
            float pz = (float) Math.sin(angle) * body.orbitRadius;

            ms.pushPose();
            ms.translate(px, 0.0f, pz);

            float s = body.size;
            DebugRenderer.renderFilledBox(ms, bufferSource, -s, -s, -s, s, s, s, body.r, body.g, body.b, 0.90f);

            if (isCurrent) {
                // Pulsing golden marker halo around current planet
                float pulse = s + 0.025f + (float) Math.sin(time * 0.15) * 0.01f;
                DebugRenderer.renderFilledBox(ms, bufferSource, -pulse, -pulse, -pulse, pulse, pulse, pulse, 1.0f, 0.95f, 0.35f, 0.30f);
            }

            // Orbiting Moon around Earth
            if (body.dimKey.equals("overworld")) {
                double moonAng = time * 0.09;
                float mx = (float) Math.cos(moonAng) * 0.10f;
                float mz = (float) Math.sin(moonAng) * 0.10f;
                float msSize = 0.022f;
                DebugRenderer.renderFilledBox(ms, bufferSource,
                        mx - msSize, -msSize, mz - msSize,
                        mx + msSize, msSize, mz + msSize,
                        0.85f, 0.85f, 0.90f, 0.90f);
            }

            ms.popPose();
        }

        ms.popPose();
    }

    private static void drawOrbitRing(PoseStack ms, MultiBufferSource bufferSource, float radius, float r, float g, float b, float a) {
        VertexConsumer vc = bufferSource.getBuffer(RenderType.lineStrip());
        int segments = 48;
        for (int i = 0; i <= segments; i++) {
            double theta = (Math.PI * 2.0 * i) / segments;
            float x = (float) Math.cos(theta) * radius;
            float z = (float) Math.sin(theta) * radius;
            vc.addVertex(ms.last(), x, 0.0f, z)
                    .setColor(r, g, b, a)
                    .setNormal(ms.last(), 0.0f, 1.0f, 0.0f);
        }
    }
}
