package dev.devce.rocketnautics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import dev.devce.rocketnautics.content.blocks.MFDBlock;
import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.EnumMap;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
public class MFDRenderer extends SafeBlockEntityRenderer<MFDBlockEntity> {

    private static final Map<Direction, Quaternionf> FACING_ROTATIONS = new EnumMap<>(Direction.class);
    static {
        FACING_ROTATIONS.put(Direction.NORTH, new Quaternionf().rotateY((float) Math.PI));
        FACING_ROTATIONS.put(Direction.SOUTH, new Quaternionf());
        FACING_ROTATIONS.put(Direction.WEST, new Quaternionf().rotateY((float) (-Math.PI / 2)));
        FACING_ROTATIONS.put(Direction.EAST, new Quaternionf().rotateY((float) (Math.PI / 2)));
        FACING_ROTATIONS.put(Direction.UP, new Quaternionf().rotateX((float) (-Math.PI / 2)));
        FACING_ROTATIONS.put(Direction.DOWN, new Quaternionf().rotateX((float) (Math.PI / 2)));
    }

    public MFDRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    protected void renderSafe(MFDBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(MFDBlock.FACING) ? state.getValue(MFDBlock.FACING) : Direction.NORTH;

        MFDCanvas canvas = be.getCanvas();
        if (canvas == null) return;

        be.render(partialTicks);

        canvas.bindTexture(be.getCachedTextureName());
        RenderType renderType = canvas.getCachedRenderType();
        if (renderType == null) return;

        ms.pushPose();
        ms.translate(0.5, 0.5, 0.5);

        ms.mulPose(FACING_ROTATIONS.getOrDefault(facing, FACING_ROTATIONS.get(Direction.SOUTH)));

        float min = -0.375f;
        float max = 0.375f;
        float z = 0.5005f;

        VertexConsumer vc = buffer.getBuffer(renderType);
        Matrix4f mat = ms.last().pose();

        addVertex(vc, mat, min, max, z, 0.0f, 0.0f);
        addVertex(vc, mat, min, min, z, 0.0f, 1.0f);
        addVertex(vc, mat, max, min, z, 1.0f, 1.0f);
        addVertex(vc, mat, max, max, z, 1.0f, 0.0f);

        ms.popPose();
    }

    private static void addVertex(VertexConsumer vc, Matrix4f mat, float x, float y, float z, float u, float v) {
        vc.addVertex(mat, x, y, z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0.0f, 0.0f, 1.0f);
    }
}
