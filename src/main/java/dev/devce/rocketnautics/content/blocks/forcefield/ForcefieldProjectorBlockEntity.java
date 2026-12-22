package dev.devce.rocketnautics.content.blocks.forcefield;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.registry.RocketBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Projects a walk-through airtight Forcefield Airlock up to 8 blocks in front of the projector.
 * Consumes 10 FE/t while actively projecting; applying a Redstone signal temporarily disables the field.
 */
public class ForcefieldProjectorBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int MAX_RANGE = 8;
    public static final int ENERGY_CAPACITY = 32000;
    public static final int ENERGY_MAX_RECEIVE = 500;
    public static final int ENERGY_PER_TICK = 10;

    public final CustomEnergyStorage energyStorage = new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);
    private final List<BlockPos> projectedPositions = new ArrayList<>();
    private final Set<BlockPos> pendingCleanup = new LinkedHashSet<>();
    private int activeLength = 0;
    private boolean fieldActive = false;
    private int scanCooldown = 0;
    private int lastSyncedEnergy = -1;

    public ForcefieldProjectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public boolean ownsProjectedPos(BlockPos pos) {
        return fieldActive && projectedPositions.contains(pos);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;

        flushPendingCleanup();

        boolean disabledByRedstone = level.hasNeighborSignal(worldPosition);
        boolean hasPower = energyStorage.getEnergyStored() >= ENERGY_PER_TICK;
        boolean shouldBeActive = !disabledByRedstone && hasPower;

        if (shouldBeActive) {
            if (!fieldActive || ++scanCooldown >= 10) {
                scanCooldown = 0;
                projectField();
            }
            if (activeLength > 0) {
                energyStorage.extractEnergyInternal(ENERGY_PER_TICK);
                if (!fieldActive) {
                    fieldActive = true;
                    lastSyncedEnergy = energyStorage.getEnergyStored();
                    sendData();
                } else if (Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 200) {
                    lastSyncedEnergy = energyStorage.getEnergyStored();
                    sendData();
                }
            } else if (fieldActive) {
                fieldActive = false;
                sendData();
            }
        } else {
            if (fieldActive || activeLength > 0 || !projectedPositions.isEmpty()) {
                clearField();
                fieldActive = false;
                lastSyncedEnergy = energyStorage.getEnergyStored();
                sendData();
            } else if (Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 200) {
                lastSyncedEnergy = energyStorage.getEnergyStored();
                sendData();
            }
        }
    }

    private void projectField() {
        if (level == null) return;
        Direction facing = getBlockState().getValue(ForcefieldProjectorBlock.FACING);
        BlockState ffState = RocketBlocks.FORCEFIELD.getDefaultState();

        // Clear any previously owned positions no longer along the current beam
        List<BlockPos> desired = new ArrayList<>();
        int length = 0;
        for (int i = 1; i <= MAX_RANGE; i++) {
            BlockPos target = worldPosition.relative(facing, i);
            if (!level.isLoaded(target)) break;
            BlockState existing = level.getBlockState(target);
            if (existing.is(RocketBlocks.FORCEFIELD.get())) {
                if (projectedPositions.contains(target)) {
                    desired.add(target.immutable());
                    length = i;
                    continue;
                }
                // Owned by another projector — stop before colliding with its beam
                break;
            }
            if (existing.isAir()) {
                level.setBlock(target, ffState, Block.UPDATE_ALL);
                desired.add(target.immutable());
                length = i;
            } else {
                break;
            }
        }

        for (BlockPos old : projectedPositions) {
            if (!desired.contains(old)) {
                if (!level.isLoaded(old)) {
                    pendingCleanup.add(old.immutable());
                    if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                        ForcefieldCleanupSavedData.queueCleanup(sl, old);
                    }
                } else if (level.getBlockState(old).is(RocketBlocks.FORCEFIELD.get())) {
                    level.setBlock(old, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        for (BlockPos keep : desired) {
            pendingCleanup.remove(keep);
            if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                ForcefieldCleanupSavedData.unqueueCleanup(sl, keep);
            }
        }
        projectedPositions.clear();
        projectedPositions.addAll(desired);
        if (activeLength != length) {
            activeLength = length;
            setChanged();
            sendData();
        }
    }

    private void flushPendingCleanup() {
        if (level == null || pendingCleanup.isEmpty()) return;
        boolean modified = false;
        Iterator<BlockPos> it = pendingCleanup.iterator();
        while (it.hasNext()) {
            BlockPos target = it.next();
            if (!level.isLoaded(target)) continue;
            if (level.getBlockState(target).is(RocketBlocks.FORCEFIELD.get())) {
                level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            it.remove();
            modified = true;
        }
        if (modified) {
            setChanged();
        }
    }

    public void clearField() {
        if (level == null) return;
        for (BlockPos target : projectedPositions) {
            if (!level.isLoaded(target)) {
                pendingCleanup.add(target.immutable());
                if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                    ForcefieldCleanupSavedData.queueCleanup(sl, target);
                }
                continue;
            }
            if (level.getBlockState(target).is(RocketBlocks.FORCEFIELD.get())) {
                level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            for (BlockPos p : pendingCleanup) {
                if (!level.isLoaded(p)) {
                    ForcefieldCleanupSavedData.queueCleanup(sl, p);
                }
            }
        }
        projectedPositions.clear();
        flushPendingCleanup();
        activeLength = 0;
        setChanged();
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putInt("ActiveLength", activeLength);
        tag.putBoolean("FieldActive", fieldActive);
        if (!clientPacket && !projectedPositions.isEmpty()) {
            long[] packed = new long[projectedPositions.size()];
            for (int i = 0; i < projectedPositions.size(); i++) {
                packed[i] = projectedPositions.get(i).asLong();
            }
            tag.putLongArray("ProjectedPositions", packed);
        }
        if (!clientPacket && !pendingCleanup.isEmpty()) {
            long[] packed = new long[pendingCleanup.size()];
            int idx = 0;
            for (BlockPos p : pendingCleanup) {
                packed[idx++] = p.asLong();
            }
            tag.putLongArray("PendingCleanup", packed);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        activeLength = tag.getInt("ActiveLength");
        fieldActive = tag.getBoolean("FieldActive");
        if (!clientPacket) {
            projectedPositions.clear();
            if (tag.contains("ProjectedPositions")) {
                for (long packed : tag.getLongArray("ProjectedPositions")) {
                    projectedPositions.add(BlockPos.of(packed));
                }
            }
            pendingCleanup.clear();
            if (tag.contains("PendingCleanup")) {
                for (long packed : tag.getLongArray("PendingCleanup")) {
                    pendingCleanup.add(BlockPos.of(packed));
                }
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.forcefield_projector").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fieldActive ? ("ACTIVE (" + activeLength + " blocks)") : "OFFLINE")
                        .withStyle(fieldActive ? ChatFormatting.AQUA : ChatFormatting.RED)));
        tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE")
                        .withStyle(ChatFormatting.GREEN)));
        return true;
    }
}
