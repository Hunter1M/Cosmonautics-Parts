package dev.devce.rocketnautics.content.items;

import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.registry.RocketDataComponents;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Handheld Mining Laser.
 * FE-powered long-range precision mining tool designed for zero-G EVA salvaging
 * and asteroid/ore harvesting. Recharges on the Gas & Suit Charge Pad or any FE charger.
 */
public class MiningLaserItem extends RocketItem {

    public static final int ENERGY_CAPACITY = 100_000;
    public static final int ENERGY_MAX_RECEIVE = 2_000;
    public static final double LASER_RANGE = 32.0;

    public MiningLaserItem(Properties properties) {
        super(properties);
    }

    public static int getEnergy(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(RocketDataComponents.STORED_ENERGY, 0), 0, ENERGY_CAPACITY);
    }

    public static void setEnergy(ItemStack stack, int energy) {
        stack.set(RocketDataComponents.STORED_ENERGY, Math.clamp(energy, 0, ENERGY_CAPACITY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }

        int cost = RocketConfig.SERVER.miningLaserEnergyPerBlock.get();
        int stored = getEnergy(stack);
        if (!player.isCreative() && stored < cost) {
            player.displayClientMessage(
                    Component.literal("Mining Laser out of power! Recharge on a Gas & Suit Charge Pad.")
                            .withStyle(ChatFormatting.RED),
                    true);
            level.playSound(null, player.blockPosition(), RocketSounds.UI_BLIP.get(), SoundSource.PLAYERS, 0.5f, 0.6f);
            return InteractionResultHolder.fail(stack);
        }

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(LASER_RANGE));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));

        Vec3 beamEnd = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : end;
        spawnBeamParticles((ServerLevel) level, eye.add(look.scale(0.6)), beamEnd);
        level.playSound(null, player.blockPosition(), RocketSounds.MINING_LASER.get(), SoundSource.PLAYERS, 0.55f, 1.05f);

        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos targetPos = hit.getBlockPos();
            BlockState targetState = level.getBlockState(targetPos);
            float destroySpeed = targetState.getDestroySpeed(level, targetPos);
            if (!targetState.isAir()
                    && destroySpeed >= 0.0f
                    && destroySpeed <= 55.0f
                    && level.mayInteract(player, targetPos)
                    && player instanceof ServerPlayer sp) {
                boolean broken;
                if (hand == InteractionHand.MAIN_HAND) {
                    broken = sp.gameMode.destroyBlock(targetPos);
                } else {
                    // Offhand laser: temporarily swap into mainhand so sp.gameMode.destroyBlock executes
                    // the full vanilla/NeoForge block-break lifecycle (BreakEvent, playerWillDestroy,
                    // onDestroyedByPlayer, playerDestroy, Adventure/GameMaster checks, stats, and tool tier).
                    ItemStack prevMain = sp.getMainHandItem();
                    sp.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    try {
                        broken = sp.gameMode.destroyBlock(targetPos);
                    } finally {
                        ItemStack updatedLaser = sp.getMainHandItem();
                        sp.setItemInHand(InteractionHand.MAIN_HAND, prevMain);
                        sp.setItemInHand(InteractionHand.OFF_HAND, updatedLaser);
                        stack = updatedLaser;
                    }
                }
                if (broken && !player.isCreative()) {
                    setEnergy(stack, stored - cost);
                }
            }
        } else if (!player.isCreative()) {
            // Firing into empty space still spends a tiny pulse cost
            setEnergy(stack, Math.max(0, stored - Math.max(10, cost / 5)));
        }

        player.getCooldowns().addCooldown(this, 6);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        return !state.is(BlockTags.INCORRECT_FOR_DIAMOND_TOOL);
    }

    private static void spawnBeamParticles(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        int steps = Math.clamp((int) Math.ceil(dist * 2.5), 4, 64);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = start.x + delta.x * t;
            double y = start.y + delta.y * t;
            double z = start.z + delta.z * t;
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 6, 0.12, 0.12, 0.12, 0.04);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0f * getEnergy(stack) / (float) ENERGY_CAPACITY);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x38D9FF;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        int fe = getEnergy(stack);
        tooltip.add(Component.literal("Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fe + " / " + ENERGY_CAPACITY + " FE")
                        .withStyle(fe > 0 ? ChatFormatting.AQUA : ChatFormatting.RED)));
    }
}
