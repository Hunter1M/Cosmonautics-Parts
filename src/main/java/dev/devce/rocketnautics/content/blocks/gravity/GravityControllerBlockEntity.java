package dev.devce.rocketnautics.content.blocks.gravity;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.api.FreeMotionEntity;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Area Gravity Controller.
 * Generates an artificial gravity field (0.0g..2.0g) within a configurable radius
 * using FE — ideal for giving orbital space stations Earth-like floor gravity
 * or creating low-gravity hangar bays on planets.
 */
public class GravityControllerBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int ENERGY_CAPACITY = 64_000;
    public static final int ENERGY_MAX_RECEIVE = 1_500;
    private static final float[] GRAVITY_PRESETS = {0.0f, 0.25f, 0.5f, 1.0f, 1.5f, 2.0f};
    private static final int[] RADIUS_PRESETS = {8, 12, 16, 24, 32, 48};
    private static final double VANILLA_LIVING_GRAVITY = 0.08;
    private static final double VANILLA_ITEM_GRAVITY = 0.04;
    private static long lastClientLocalPlayerTick = Long.MIN_VALUE;

    public final CustomEnergyStorage energyStorage =
            new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);

    private float targetGravity = 1.0f;
    private int radius = 12;
    private boolean active = false;
    private int soundCooldown = 0;
    private int lastSyncedEnergy = -1;
    private boolean lastSyncedActive = false;

    public GravityControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public float getTargetGravity() {
        return targetGravity;
    }

    public int getRadius() {
        int maxR = RocketConfig.SERVER_SPEC.isLoaded() ? RocketConfig.SERVER.gravityControllerMaxRadius.get() : 24;
        return Math.min(radius, maxR);
    }

    public boolean isActive() {
        return active;
    }

    public float cycleTargetGravity() {
        int nextIdx = 0;
        for (int i = 0; i < GRAVITY_PRESETS.length; i++) {
            if (Math.abs(GRAVITY_PRESETS[i] - targetGravity) < 0.05f) {
                nextIdx = (i + 1) % GRAVITY_PRESETS.length;
                break;
            }
        }
        targetGravity = GRAVITY_PRESETS[nextIdx];
        setChanged();
        sendData();
        return targetGravity;
    }

    public void setTargetGravity(float g) {
        float clamped = Math.clamp(g, 0.0f, 2.0f);
        if (Math.abs(this.targetGravity - clamped) > 0.001f) {
            this.targetGravity = clamped;
            setChanged();
            sendData();
        }
    }

    public int cycleRadius() {
        int maxR = RocketConfig.SERVER.gravityControllerMaxRadius.get();
        int nextRadius = -1;
        for (int preset : RADIUS_PRESETS) {
            if (preset <= maxR && preset > radius) {
                nextRadius = preset;
                break;
            }
        }
        if (nextRadius < 0) {
            // If maxR itself is larger than the last smaller preset and not yet selected, allow selecting maxR; otherwise wrap
            if (radius < maxR) {
                nextRadius = maxR;
            } else {
                nextRadius = Math.min(RADIUS_PRESETS[0], maxR);
            }
        }
        radius = nextRadius;
        setChanged();
        sendData();
        return radius;
    }

    public void setRadius(int r) {
        int clamped = Math.clamp(r, 4, RocketConfig.SERVER.gravityControllerMaxRadius.get());
        if (this.radius != clamped) {
            this.radius = clamped;
            setChanged();
            sendData();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;

        int effRadius = getRadius();

        // Client side: smoothly apply artificial gravity to the local player only (no server hurtMarked fighting)
        if (level.isClientSide) {
            if (active) {
                applyGravityField(effRadius, true);
            }
            return;
        }

        boolean redstoneDisabled = level.hasNeighborSignal(worldPosition);
        int baseCost = RocketConfig.SERVER.gravityControllerEnergyPerTick.get();
        int energyCost = Math.max(0, Math.round(baseCost * (effRadius / 12.0f)));

        if (redstoneDisabled || energyStorage.getEnergyStored() < energyCost) {
            active = false;
            syncIfNeeded();
            return;
        }

        if (energyCost > 0) {
            energyStorage.extractEnergyInternal(energyCost);
        }
        active = true;

        if (soundCooldown > 0) {
            soundCooldown--;
        } else {
            Vec3 soundPos = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
            level.playSound(null, soundPos.x, soundPos.y, soundPos.z, RocketSounds.GRAVITY_HUM.get(), SoundSource.BLOCKS, 0.25f, 1.0f);
            soundCooldown = 80;
        }

        if (level instanceof ServerLevel sl && (level.getGameTime() % 10 == 0)) {
            Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
            sl.sendParticles(ParticleTypes.END_ROD,
                    worldCenter.x, worldCenter.y + 0.25, worldCenter.z,
                    1, 0.25, 0.15, 0.25, 0.01);
        }

        applyGravityField(effRadius, false);
        syncIfNeeded();
    }

    private void applyGravityField(int effRadius, boolean clientSide) {
        if (level == null) return;
        // Project out of Sable sublevel space into world space so ships in motion work accurately
        Vec3 center = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
        double naturalG = TransitCompat.getGravityAcceleration(level, BlockPos.containing(center)) / 9.807;
        double deltaG = targetGravity - naturalG;
        if (Math.abs(deltaG) < 0.02) return;
        AABB box = new AABB(
                center.x - effRadius, center.y - effRadius, center.z - effRadius,
                center.x + effRadius, center.y + effRadius, center.z + effRadius
        );
        double maxDistSq = (double) effRadius * effRadius;

        List<Entity> entities = level.getEntitiesOfClass(Entity.class, box,
                e -> !e.isRemoved() && !e.isNoGravity() && (e instanceof LivingEntity || e instanceof ItemEntity));

        for (Entity entity : entities) {
            double distSq = entity.distanceToSqr(center.x, center.y, center.z);
            if (distSq > maxDistSq) continue;

            if (entity.isInWater() || entity.isInLava() || entity.isPassenger()) continue;

            if (entity instanceof Player p) {
                if (p.isSpectator() || p.getAbilities().flying) continue;
                if (p instanceof FreeMotionEntity fme && fme.is6DOFEnabled()) continue;

                if (clientSide) {
                    if (!p.isLocalPlayer()) continue;
                    // Guard against overlapping Gravity Controllers stacking multiple pulls in one tick
                    long gameTime = level.getGameTime();
                    if (lastClientLocalPlayerTick == gameTime) continue;
                    lastClientLocalPlayerTick = gameTime;
                } else {
                    // Never overwrite ServerPlayer velocity or set hurtMarked (causes random launches on Sable ships);
                    // only soften server-side fall distance in low-G fields.
                    if (targetGravity <= 0.5f && p.fallDistance > 0.0f) {
                        p.fallDistance *= Math.max(0.2f, targetGravity);
                    }
                    continue;
                }
            } else if (clientSide) {
                // Non-player entities are simulated authoritatively on the server
                continue;
            }

            double accelY = (entity instanceof ItemEntity ? -VANILLA_ITEM_GRAVITY : -VANILLA_LIVING_GRAVITY) * deltaG;
            Vec3 vel = entity.getDeltaMovement();

            // Never push grounded entities through the deck OR lift grounded entities off the floor in low-G
            if (entity.onGround()) {
                if (accelY > 0.0 || vel.y <= 0.0) {
                    continue;
                }
            }

            double nextVy = Math.clamp(vel.y + accelY, -2.5, 2.5);
            entity.setDeltaMovement(vel.x, nextVy, vel.z);
            if (!clientSide && targetGravity <= 0.5f && entity.fallDistance > 0.0f) {
                entity.fallDistance *= Math.max(0.2f, targetGravity);
            }
        }
    }

    private void syncIfNeeded() {
        if (active != lastSyncedActive || Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 500) {
            lastSyncedActive = active;
            lastSyncedEnergy = energyStorage.getEnergyStored();
            setChanged();
            sendData();
        }
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putFloat("TargetGravity", targetGravity);
        tag.putInt("Radius", radius);
        tag.putBoolean("Active", active);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        if (tag.contains("TargetGravity")) targetGravity = Math.clamp(tag.getFloat("TargetGravity"), 0.0f, 2.0f);
        if (tag.contains("Radius")) radius = Math.max(4, tag.getInt("Radius"));
        active = tag.getBoolean("Active");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.gravity_controller").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(active ? "FIELD ACTIVE" : "OFFLINE")
                        .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.RED)));
        tooltip.add(Component.literal("  Target Gravity: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(String.format(Locale.ROOT, "%.2fg", targetGravity))
                        .withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Field Radius: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(getRadius() + " blocks").withStyle(ChatFormatting.WHITE)));
        tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE")
                        .withStyle(ChatFormatting.GREEN)));
        tooltip.add(Component.literal("  Right-click to open control panel")
                .withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
