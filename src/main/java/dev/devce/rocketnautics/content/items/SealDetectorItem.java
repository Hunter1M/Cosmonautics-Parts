package dev.devce.rocketnautics.content.items;

import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Handheld Seal Detector for inspecting spacecraft hull blocks and testing cabin airtightness.
 */
public class SealDetectorItem extends RocketItem {

    private static final TagKey<Block> AD_ASTRA_BLOCKS_FLOOD_FILL = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("ad_astra", "blocks_flood_fill"));
    private static final int MAX_ENCLOSED_BLOCKS = 2048;
    private static final int MAX_SCAN_RADIUS = 24;

    public SealDetectorItem(Properties properties) {
        super(properties);
    }

    public static boolean isAirtightBlock(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return true;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        if (state.is(AD_ASTRA_BLOCKS_FLOOD_FILL)) return true;
        return state.isCollisionShapeFullBlock(level, pos);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;

        BlockPos clicked = context.getClickedPos();
        BlockPos airStart = clicked.relative(context.getClickedFace());

        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            boolean blockSealed = isAirtightBlock(level, clicked);
            if (player.isShiftKeyDown()) {
                player.displayClientMessage(
                        Component.literal("[Seal Detector] ")
                                .withStyle(ChatFormatting.AQUA)
                                .append(Component.translatable(level.getBlockState(clicked).getBlock().getDescriptionId())
                                        .withStyle(ChatFormatting.WHITE))
                                .append(Component.literal(blockSealed ? " is AIRTIGHT" : " is NOT airtight")
                                        .withStyle(blockSealed ? ChatFormatting.GREEN : ChatFormatting.RED)),
                        false);
                level.playSound(null, clicked, RocketSounds.UI_BLIP.get(), SoundSource.PLAYERS, 0.7f, blockSealed ? 1.2f : 0.7f);
                return InteractionResult.SUCCESS;
            }

            if (player.getCooldowns().isOnCooldown(this)) {
                return InteractionResult.PASS;
            }
            player.getCooldowns().addCooldown(this, 20);

            java.util.concurrent.atomic.AtomicBoolean hitUnloadedChunk = new java.util.concurrent.atomic.AtomicBoolean(false);
            CabinLeakChecker.Result res = CabinLeakChecker.check(
                    new CabinLeakChecker.Coord(airStart.getX(), airStart.getY(), airStart.getZ()),
                    c -> {
                        BlockPos bp = new BlockPos(c.x(), c.y(), c.z());
                        if (!level.isLoaded(bp)) {
                            hitUnloadedChunk.set(true);
                            return true;
                        }
                        return isAirtightBlock(level, bp);
                    },
                    MAX_ENCLOSED_BLOCKS,
                    MAX_SCAN_RADIUS
            );

            if (res.sealed()) {
                String suffix = hitUnloadedChunk.get()
                        ? "CABIN SEALED IN LOADED AREA (" + res.enclosedBlocks() + " air blocks; hit unloaded chunk)"
                        : "CABIN SEALED (" + res.enclosedBlocks() + " air blocks)";
                player.displayClientMessage(
                        Component.literal("[Seal Detector] ")
                                .withStyle(ChatFormatting.AQUA)
                                .append(Component.literal(suffix)
                                        .withStyle(hitUnloadedChunk.get() ? ChatFormatting.YELLOW : ChatFormatting.GREEN)),
                        true);
                serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        airStart.getX() + 0.5, airStart.getY() + 0.5, airStart.getZ() + 0.5,
                        8, 0.3, 0.3, 0.3, 0.02);
                level.playSound(null, airStart, RocketSounds.UI_BLIP.get(), SoundSource.PLAYERS, 0.8f, 1.3f);
            } else if (res.tooLarge()) {
                player.displayClientMessage(
                        Component.literal("[Seal Detector] ")
                                .withStyle(ChatFormatting.AQUA)
                                .append(Component.literal("VOLUME EXCEEDS " + MAX_ENCLOSED_BLOCKS + " BLOCKS (too large or unsealed)")
                                        .withStyle(ChatFormatting.YELLOW)),
                        true);
                level.playSound(null, airStart, RocketSounds.WARNING_SHOCK.get(), SoundSource.PLAYERS, 0.6f, 1.1f);
            } else {
                String leakStr = "";
                for (CabinLeakChecker.Coord lp : res.leakPoints()) {
                    serverLevel.sendParticles(ParticleTypes.FLAME,
                            lp.x() + 0.5, lp.y() + 0.5, lp.z() + 0.5,
                            10, 0.25, 0.25, 0.25, 0.01);
                    if (leakStr.isEmpty()) {
                        leakStr = " near [" + lp.x() + ", " + lp.y() + ", " + lp.z() + "]";
                    }
                }
                String msg = res.hitRadiusLimit()
                        ? "HULL BREACH OR EXCEEDS " + MAX_SCAN_RADIUS + "-BLOCK SCAN RANGE" + leakStr
                        : "HULL BREACH / LEAK" + leakStr;
                player.displayClientMessage(
                        Component.literal("[Seal Detector] ")
                                .withStyle(ChatFormatting.AQUA)
                                .append(Component.literal(msg)
                                        .withStyle(ChatFormatting.RED)),
                        true);
                level.playSound(null, airStart, RocketSounds.WARNING_SHOCK.get(), SoundSource.PLAYERS, 0.7f, 1.0f);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
