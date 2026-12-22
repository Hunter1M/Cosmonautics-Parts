package dev.devce.rocketnautics.content.blocks.wire;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class CopperWireBlockEntity extends BlockEntity implements IHaveGoggleInformation {

    public static final int WIRE_CAPACITY = 2000;
    public static final int WIRE_TRANSFER_RATE = 1000;

    private final WireEnergyStorage energyStorage;
    private final Map<Direction, IEnergyStorage> sidedStorages = new EnumMap<>(Direction.class);
    private int bufferEnergy = 0;
    private boolean routing = false;
    private int lastTransferredEnergy = 0;
    private int currentTransferRate = 0;
    private int syncCooldown = 0;

    // Reusable buffers to avoid per-transfer allocations during graph traversal
    private final Set<BlockPos> reusableVisited = new HashSet<>();
    private final ArrayDeque<BlockPos> reusableQueue = new ArrayDeque<>();
    private final ArrayDeque<Integer> reusableDepthQueue = new ArrayDeque<>();
    private final List<ConsumerTarget> reusableConsumers = new ArrayList<>();

    public CopperWireBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.energyStorage = new WireEnergyStorage(null);
        for (Direction dir : Direction.values()) {
            this.sidedStorages.put(dir, new WireEnergyStorage(dir));
        }
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return side == null ? energyStorage : sidedStorages.get(side);
    }

    public void tick() {
        if (level == null) return;

        if (!level.isClientSide) {
            int previousTransferred = lastTransferredEnergy;
            lastTransferredEnergy = currentTransferRate;
            currentTransferRate = 0;

            pullFromSources();

            if (energyStorage.getEnergyStored() > 0) {
                pushBufferToConsumers();
            }

            syncCooldown++;
            if (previousTransferred != lastTransferredEnergy || (energyStorage.getEnergyStored() > 0 && syncCooldown >= 20)) {
                syncCooldown = 0;
                setChanged();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            }
        }
    }

    private void pullFromSources() {
        if (level == null || routing) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof CopperWireBlock)) return;

        for (Direction dir : Direction.values()) {
            if (!state.getValue(CopperWireBlock.PROPERTY_BY_DIRECTION.get(dir))) continue;
            BlockPos neighborPos = worldPosition.relative(dir);
            if (!level.isLoaded(neighborPos)) continue;
            BlockEntity neighborBe = level.getBlockEntity(neighborPos);
            if (neighborBe instanceof CopperWireBlockEntity || neighborBe instanceof dev.devce.rocketnautics.content.blocks.solar.SolarPanelBlockEntity) {
                continue;
            }

            IEnergyStorage source = level.getCapability(Capabilities.EnergyStorage.BLOCK, neighborPos, dir.getOpposite());
            if (source == null || !source.canExtract()) continue;

            int available = source.extractEnergy(WIRE_TRANSFER_RATE, true);
            if (available <= 0) continue;

            int accepted = routeEnergy(available, true, neighborPos, false);
            if (accepted > 0) {
                int canExtract = source.extractEnergy(accepted, true);
                if (canExtract > 0) {
                    int routed = routeEnergy(canExtract, false, neighborPos, false);
                    if (routed > 0) {
                        source.extractEnergy(routed, false);
                    }
                }
            }
        }
    }

    private void pushBufferToConsumers() {
        if (routing) return;
        routing = true;
        try {
            List<ConsumerTarget> consumers = collectConsumers(null);
            if (consumers.isEmpty()) return;

            int toDistribute = Math.min(bufferEnergy, WIRE_TRANSFER_RATE);
            int perConsumer = Math.max(1, toDistribute / consumers.size());

            for (ConsumerTarget target : consumers) {
                if (bufferEnergy <= 0) break;
                int accepted = target.storage.receiveEnergy(Math.min(bufferEnergy, perConsumer), false);
                if (accepted > 0) {
                    extractBufferInternal(accepted);
                    currentTransferRate += accepted;
                }
            }
        } finally {
            routing = false;
        }
    }

    public int routeEnergy(int maxReceive, boolean simulate) {
        return routeEnergy(maxReceive, simulate, null, true);
    }

    public int routeEnergy(int maxReceive, boolean simulate, @Nullable BlockPos sourcePos, boolean allowBuffer) {
        if (level == null || maxReceive <= 0 || routing) return 0;

        routing = true;
        try {
            List<ConsumerTarget> consumers = collectConsumers(sourcePos);

            if (consumers.isEmpty()) {
                return allowBuffer ? receiveBufferInternal(maxReceive, simulate) : 0;
            }

            int remaining = Math.min(maxReceive, WIRE_TRANSFER_RATE);
            int totalAccepted = 0;

            int perConsumer = Math.max(1, remaining / consumers.size());
            for (ConsumerTarget target : consumers) {
                if (remaining <= 0) break;
                int amount = Math.min(remaining, perConsumer);
                int accepted = target.storage.receiveEnergy(amount, simulate);
                if (accepted > 0) {
                    remaining -= accepted;
                    totalAccepted += accepted;
                }
            }

            if (remaining > 0) {
                for (ConsumerTarget target : consumers) {
                    if (remaining <= 0) break;
                    int accepted = target.storage.receiveEnergy(remaining, simulate);
                    if (accepted > 0) {
                        remaining -= accepted;
                        totalAccepted += accepted;
                    }
                }
            }

            if (!simulate) {
                currentTransferRate += totalAccepted;
            }

            return totalAccepted;
        } finally {
            routing = false;
        }
    }

    private List<ConsumerTarget> collectConsumers(@Nullable BlockPos excludePos) {
        reusableVisited.clear();
        reusableQueue.clear();
        reusableDepthQueue.clear();
        reusableConsumers.clear();
        if (level == null) return reusableConsumers;

        reusableVisited.add(worldPosition);
        if (excludePos != null) {
            reusableVisited.add(excludePos);
        }
        reusableQueue.add(worldPosition);
        reusableDepthQueue.add(64);

        while (!reusableQueue.isEmpty()) {
            BlockPos current = reusableQueue.poll();
            int depth = reusableDepthQueue.poll();
            if (depth <= 0) continue;

            BlockState state = level.getBlockState(current);
            if (!(state.getBlock() instanceof CopperWireBlock)) continue;

            for (Direction dir : Direction.values()) {
                if (!state.getValue(CopperWireBlock.PROPERTY_BY_DIRECTION.get(dir))) continue;

                BlockPos neighborPos = current.relative(dir);
                if (!reusableVisited.add(neighborPos) || !level.isLoaded(neighborPos)) continue;

                BlockState neighborState = level.getBlockState(neighborPos);
                if (neighborState.getBlock() instanceof CopperWireBlock) {
                    reusableQueue.add(neighborPos);
                    reusableDepthQueue.add(depth - 1);
                } else {
                    IEnergyStorage neighborStorage = level.getCapability(Capabilities.EnergyStorage.BLOCK, neighborPos, dir.getOpposite());
                    if (neighborStorage != null && neighborStorage.canReceive()) {
                        reusableConsumers.add(new ConsumerTarget(neighborStorage, neighborPos, dir.getOpposite()));
                    }
                }
            }
        }
        return reusableConsumers;
    }

    private int receiveBufferInternal(int maxReceive, boolean simulate) {
        int accepted = Math.min(maxReceive, Math.min(WIRE_CAPACITY - bufferEnergy, WIRE_TRANSFER_RATE));
        if (!simulate && accepted > 0) {
            bufferEnergy += accepted;
            setChanged();
        }
        return accepted;
    }

    private void extractBufferInternal(int amount) {
        bufferEnergy = Math.max(0, bufferEnergy - amount);
        setChanged();
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("block.rocketnautics.copper_wire").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.wire_transfer").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(Component.literal(lastTransferredEnergy + " FE/t").withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  ")
                .append(Component.translatable("gui.rocketnautics.goggles.wire_max_rate").withStyle(ChatFormatting.GRAY))
                .append(": ")
                .append(Component.literal(WIRE_TRANSFER_RATE + " FE/t").withStyle(ChatFormatting.DARK_AQUA)));
        return true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Energy", bufferEnergy);
        tag.putInt("Transferred", lastTransferredEnergy);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        bufferEnergy = Math.max(0, Math.min(WIRE_CAPACITY, tag.getInt("Energy")));
        lastTransferredEnergy = tag.getInt("Transferred");
    }

    private static class ConsumerTarget {
        final IEnergyStorage storage;
        final BlockPos pos;
        final Direction side;

        ConsumerTarget(IEnergyStorage storage, BlockPos pos, Direction side) {
            this.storage = storage;
            this.pos = pos;
            this.side = side;
        }
    }

    private class WireEnergyStorage implements IEnergyStorage {

        @Nullable
        private final Direction side;

        WireEnergyStorage(@Nullable Direction side) {
            this.side = side;
        }

        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            BlockPos sourcePos = side != null ? worldPosition.relative(side) : null;
            return routeEnergy(maxReceive, simulate, sourcePos, true);
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            if (maxExtract <= 0) return 0;
            int extracted = Math.min(bufferEnergy, Math.min(maxExtract, WIRE_TRANSFER_RATE));
            if (!simulate && extracted > 0) {
                extractBufferInternal(extracted);
                currentTransferRate += extracted;
            }
            return extracted;
        }

        @Override
        public int getEnergyStored() {
            return bufferEnergy;
        }

        @Override
        public int getMaxEnergyStored() {
            return WIRE_CAPACITY;
        }

        @Override
        public boolean canExtract() {
            return true;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }
}
