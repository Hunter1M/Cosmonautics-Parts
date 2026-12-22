package dev.devce.rocketnautics.content.blocks.solar;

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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * BlockEntity for the Solar Panel.
 * Generates Forge Energy based on sunlight incidence angle.
 * Adjacent coplanar solar panels automatically unite into a single shared FE solar array.
 */
public class SolarPanelBlockEntity extends BlockEntity implements IHaveGoggleInformation {

    public static final int MAX_SPACE_GENERATION = 160; // Max FE/t in Deep Space at optimal 90 deg angle
    public static final int MAX_OVERWORLD_GENERATION = 60; // Max FE/t in Overworld during clear midday
    public static final int CAPACITY_PER_PANEL = 10000;
    public static final int TRANSFER_PER_PANEL = 200;

    private final CustomEnergyStorage energyStorage = new CustomEnergyStorage(CAPACITY_PER_PANEL, TRANSFER_PER_PANEL);

    // Multiblock / Array state
    @Nullable
    private BlockPos controllerPos = null;
    private int connectedPanelsCount = 1;
    private boolean connectivityDirty = true;
    private boolean recomputingConnectivity = false;

    // Generation stats
    private int currentGeneration = 0;
    private float efficiency = 0.0f;
    private int totalArrayGeneration = 0;
    private float avgArrayEfficiency = 0.0f;
    private long lastPushBudgetTick = Long.MIN_VALUE;
    private int pushBudgetRemaining = 0;

    public SolarPanelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void tick() {
        if (level == null) return;

        if (!level.isClientSide) {
            if (connectivityDirty) {
                updateConnectivity();
                connectivityDirty = false;
            }

            // 1. Calculate local panel generation
            int generated = computeGeneration();
            this.currentGeneration = generated;

            // 2. Feed generated energy into the controller
            SolarPanelBlockEntity controller = getController();
            if (controller != null) {
                if (generated > 0) {
                    controller.energyStorage.receiveEnergyInternal(generated);
                }
            }

            // 3. If controller, aggregate array statistics and push energy
            if (isController()) {
                aggregateArrayStats();
            }

            // 4. Any panel in the array with an adjacent consumer can push energy from the shared buffer
            pushEnergy();

            // 5. Periodic sync
            if (level.getGameTime() % 10 == 0) {
                setChanged();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    public boolean isController() {
        return controllerPos == null || controllerPos.equals(worldPosition);
    }

    @Nullable
    public SolarPanelBlockEntity getController() {
        if (isController()) return this;
        if (level != null && controllerPos != null) {
            if (level.isLoaded(controllerPos)) {
                BlockEntity be = level.getBlockEntity(controllerPos);
                if (be instanceof SolarPanelBlockEntity solarBe && !solarBe.isRemoved()
                        && solarBe.getBlockState().getBlock() instanceof SolarPanelBlock
                        && getBlockState().getBlock() instanceof SolarPanelBlock
                        && solarBe.getBlockState().getValue(SolarPanelBlock.FACING) == getBlockState().getValue(SolarPanelBlock.FACING)) {
                    return solarBe;
                }
            }
            // Controller missing or in an unloaded chunk: rescan synchronously on server
            if (!level.isClientSide) {
                controllerPos = null;
                connectivityDirty = false;
                if (!recomputingConnectivity) {
                    recomputingConnectivity = true;
                    try {
                        updateConnectivity();
                    } finally {
                        recomputingConnectivity = false;
                    }
                }
                if (isController()) return this;
                if (controllerPos != null && level.isLoaded(controllerPos)) {
                    BlockEntity resolved = level.getBlockEntity(controllerPos);
                    if (resolved instanceof SolarPanelBlockEntity sb && !sb.isRemoved()) {
                        return sb;
                    }
                }
                return null;
            } else {
                // Client: clear stale controller pointer instead of returning a wrong panel
                controllerPos = null;
                return null;
            }
        }
        return null;
    }

    public static List<Direction> getPerpendicularDirections(Direction facing) {
        return switch (facing.getAxis()) {
            case Y -> List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
            case Z -> List.of(Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST);
            case X -> List.of(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH);
        };
    }

    /**
     * Traverses adjacent coplanar solar panels and forms a unified network with a deterministic controller.
     */
    public void updateConnectivity() {
        updateConnectivity(null, 0);
    }

    public void updateConnectivity(@Nullable BlockPos excludedPos, int bonusEnergy) {
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SolarPanelBlock)) return;
        Direction facing = state.getValue(SolarPanelBlock.FACING);

        Set<BlockPos> visited = new HashSet<>();
        if (excludedPos != null) visited.add(excludedPos);
        Queue<BlockPos> queue = new ArrayDeque<>();
        List<SolarPanelBlockEntity> members = new ArrayList<>();

        if (visited.contains(worldPosition)) return;
        queue.add(worldPosition);
        visited.add(worldPosition);

        long totalEnergyStored = Math.max(0, bonusEnergy);

        while (!queue.isEmpty()) {
            BlockPos currentPos = queue.poll();
            if (!level.isLoaded(currentPos)) continue;
            BlockEntity be = level.getBlockEntity(currentPos);
            if (be instanceof SolarPanelBlockEntity solarBe && !solarBe.isRemoved()) {
                BlockState beState = solarBe.getBlockState();
                if (beState.getBlock() instanceof SolarPanelBlock && beState.getValue(SolarPanelBlock.FACING) == facing) {
                    members.add(solarBe);
                    totalEnergyStored += Math.max(0, solarBe.energyStorage.getEnergyStored());

                    for (Direction dir : getPerpendicularDirections(facing)) {
                        BlockPos neighborPos = currentPos.relative(dir);
                        if (!visited.contains(neighborPos) && level.isLoaded(neighborPos)) {
                            visited.add(neighborPos);
                            queue.add(neighborPos);
                        }
                    }
                }
            }
        }

        if (members.isEmpty()) return;

        // Find member with minimum BlockPos to serve as the master controller
        SolarPanelBlockEntity controller = members.stream()
                .min(Comparator.comparingInt((SolarPanelBlockEntity b) -> b.worldPosition.getX())
                        .thenComparingInt(b -> b.worldPosition.getY())
                        .thenComparingInt(b -> b.worldPosition.getZ()))
                .orElse(this);

        int memberCount = members.size();
        int newMax = memberCount * CAPACITY_PER_PANEL;
        controller.energyStorage.setCapacity(newMax);
        controller.energyStorage.setMaxExtract(memberCount * TRANSFER_PER_PANEL);
        controller.energyStorage.setEnergy((int) Math.min(newMax, totalEnergyStored));

        for (SolarPanelBlockEntity member : members) {
            member.controllerPos = controller.worldPosition;
            member.connectedPanelsCount = memberCount;
            member.connectivityDirty = false;
            if (member != controller) {
                member.energyStorage.setEnergy(0);
            }
            member.setChanged();
            level.invalidateCapabilities(member.worldPosition);
            level.sendBlockUpdated(member.worldPosition, member.getBlockState(), member.getBlockState(), 3);
        }
    }

    /**
     * Splits remaining connected panels and rebuilds connectivity when this panel is removed.
     */
    public void destroyConnectivity() {
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SolarPanelBlock)) return;
        Direction facing = state.getValue(SolarPanelBlock.FACING);

        List<SolarPanelBlockEntity> neighborsToUpdate = new ArrayList<>();
        for (Direction dir : getPerpendicularDirections(facing)) {
            BlockPos neighborPos = worldPosition.relative(dir);
            if (!level.isLoaded(neighborPos)) continue;
            BlockEntity be = level.getBlockEntity(neighborPos);
            if (be instanceof SolarPanelBlockEntity solarBe && !solarBe.isRemoved()
                    && solarBe.getBlockState().getBlock() instanceof SolarPanelBlock
                    && solarBe.getBlockState().getValue(SolarPanelBlock.FACING) == facing) {
                neighborsToUpdate.add(solarBe);
            }
        }

        level.invalidateCapabilities(worldPosition);
        if (neighborsToUpdate.isEmpty()) return;

        // Preserve any energy stored on this controller before rebuilding surviving fragments
        int savedEnergy = this.energyStorage.getEnergyStored();
        this.energyStorage.setEnergy(0);

        // Partition surviving neighbors into distinct connected fragments so energy splits proportionally
        // by panel count and each fragment is rescanned exactly once.
        Set<BlockPos> seenAcrossFragments = new HashSet<>();
        seenAcrossFragments.add(worldPosition);
        List<SolarPanelBlockEntity> fragmentSeeds = new ArrayList<>();
        List<Integer> fragmentSizes = new ArrayList<>();
        int totalSurvivingPanels = 0;

        for (SolarPanelBlockEntity neighbor : neighborsToUpdate) {
            if (seenAcrossFragments.contains(neighbor.worldPosition)) continue;
            Queue<BlockPos> q = new ArrayDeque<>();
            q.add(neighbor.worldPosition);
            seenAcrossFragments.add(neighbor.worldPosition);
            int fragSize = 0;
            while (!q.isEmpty()) {
                BlockPos cur = q.poll();
                fragSize++;
                for (Direction dir : getPerpendicularDirections(facing)) {
                    BlockPos np = cur.relative(dir);
                    if (seenAcrossFragments.contains(np) || !level.isLoaded(np)) continue;
                    BlockEntity nbe = level.getBlockEntity(np);
                    if (nbe instanceof SolarPanelBlockEntity sb && !sb.isRemoved()
                            && sb.getBlockState().getBlock() instanceof SolarPanelBlock
                            && sb.getBlockState().getValue(SolarPanelBlock.FACING) == facing) {
                        seenAcrossFragments.add(np);
                        q.add(np);
                    }
                }
            }
            fragmentSeeds.add(neighbor);
            fragmentSizes.add(fragSize);
            totalSurvivingPanels += fragSize;
        }

        int distributed = 0;
        for (int i = 0; i < fragmentSeeds.size(); i++) {
            SolarPanelBlockEntity seed = fragmentSeeds.get(i);
            int share;
            if (i == fragmentSeeds.size() - 1) {
                share = Math.max(0, savedEnergy - distributed);
            } else {
                share = totalSurvivingPanels > 0
                        ? (int) ((long) savedEnergy * fragmentSizes.get(i) / totalSurvivingPanels)
                        : 0;
                distributed += share;
            }
            seed.controllerPos = null;
            seed.connectedPanelsCount = 1;
            seed.updateConnectivity(worldPosition, share);
        }
    }

    private int arrayStoredEnergy = 0;
    private int arrayMaxEnergy = CAPACITY_PER_PANEL;

    private void aggregateArrayStats() {
        if (level == null || !isController()) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SolarPanelBlock)) return;
        Direction facing = state.getValue(SolarPanelBlock.FACING);

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        List<SolarPanelBlockEntity> members = new ArrayList<>();

        queue.add(worldPosition);
        visited.add(worldPosition);

        int sumGen = 0;
        float sumEff = 0.0f;
        int count = 0;

        while (!queue.isEmpty()) {
            BlockPos currentPos = queue.poll();
            if (!level.isLoaded(currentPos)) continue;
            BlockEntity be = level.getBlockEntity(currentPos);
            if (be instanceof SolarPanelBlockEntity solarBe && !solarBe.isRemoved()) {
                BlockState beState = solarBe.getBlockState();
                if (beState.getBlock() instanceof SolarPanelBlock && beState.getValue(SolarPanelBlock.FACING) == facing) {
                    members.add(solarBe);
                    sumGen += solarBe.currentGeneration;
                    sumEff += solarBe.efficiency;
                    count++;

                    for (Direction dir : getPerpendicularDirections(facing)) {
                        BlockPos neighborPos = currentPos.relative(dir);
                        if (!visited.contains(neighborPos) && level.isLoaded(neighborPos)) {
                            visited.add(neighborPos);
                            queue.add(neighborPos);
                        }
                    }
                }
            }
        }

        this.totalArrayGeneration = sumGen;
        this.avgArrayEfficiency = count > 0 ? (sumEff / count) : 0.0f;
        this.connectedPanelsCount = count;
        this.arrayStoredEnergy = energyStorage.getEnergyStored();
        this.arrayMaxEnergy = energyStorage.getMaxEnergyStored();

        for (SolarPanelBlockEntity member : members) {
            member.totalArrayGeneration = this.totalArrayGeneration;
            member.avgArrayEfficiency = this.avgArrayEfficiency;
            member.connectedPanelsCount = this.connectedPanelsCount;
            member.arrayStoredEnergy = this.arrayStoredEnergy;
            member.arrayMaxEnergy = this.arrayMaxEnergy;
        }
    }

    private int computeGeneration() {
        if (level == null) return 0;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SolarPanelBlock)) return 0;
        Direction facing = state.getValue(SolarPanelBlock.FACING);

        // Check if facing top is obstructed by a solid block
        BlockPos frontPos = worldPosition.relative(facing);
        if (level.getBlockState(frontPos).isSolidRender(level, frontPos)) {
            this.efficiency = 0.0f;
            return 0;
        }

        if (!level.canSeeSky(frontPos)) {
            this.efficiency = 0.0f;
            return 0;
        }

        boolean isOrbit = dev.devce.rocketnautics.compat.transit.TransitCompat.isSpace(level);
        boolean isVacuum = dev.devce.rocketnautics.compat.transit.TransitCompat.isVacuum(level);

        double sunFactor;
        if (isOrbit) {
            sunFactor = 1.0;
        } else {
            float sunAngle = level.getSunAngle(1.0f);
            sunFactor = Math.max(0.0, Math.cos(sunAngle));
            if (!isVacuum) {
                if (level.isRaining()) sunFactor *= 0.35;
                if (level.isThundering()) sunFactor *= 0.15;
            }
        }

        double orientFactor = (facing == Direction.UP) ? 1.0 : (facing == Direction.DOWN ? 0.0 : (isOrbit ? 0.75 : 0.6));
        double totalEfficiency = sunFactor * orientFactor;
        double solarMult = dev.devce.rocketnautics.compat.transit.TransitCompat.getSolarMultiplier(level);
        int maxOutput = (int) Math.min(MAX_SPACE_GENERATION * 2, Math.round(MAX_OVERWORLD_GENERATION * solarMult));

        this.efficiency = (float) Math.min(1.0, totalEfficiency);
        return (int) Math.round(maxOutput * efficiency);
    }

    private void pushEnergy() {
        SolarPanelBlockEntity controller = getController();
        if (controller == null || controller.energyStorage.getEnergyStored() <= 0 || level == null) return;
        long gameTime = level.getGameTime();
        if (controller.lastPushBudgetTick != gameTime) {
            controller.lastPushBudgetTick = gameTime;
            controller.pushBudgetRemaining = Math.max(TRANSFER_PER_PANEL, controller.connectedPanelsCount * TRANSFER_PER_PANEL);
        }
        if (controller.pushBudgetRemaining <= 0) return;

        Direction facing = getBlockState().getValue(SolarPanelBlock.FACING);

        // Push energy to neighbor non-solar blocks on all sides except the front active surface
        for (Direction d : Direction.values()) {
            if (d == facing) continue;
            if (controller.pushBudgetRemaining <= 0 || controller.energyStorage.getEnergyStored() <= 0) break;
            BlockPos targetPos = worldPosition.relative(d);
            if (!level.isLoaded(targetPos)) continue;
            BlockEntity targetBe = level.getBlockEntity(targetPos);
            if (targetBe instanceof SolarPanelBlockEntity) continue;

            IEnergyStorage target = level.getCapability(Capabilities.EnergyStorage.BLOCK, targetPos, d.getOpposite());
            if (target != null && target.canReceive()) {
                int toOffer = Math.min(controller.energyStorage.getEnergyStored(), controller.pushBudgetRemaining);
                int simulated = target.receiveEnergy(toOffer, true);
                if (simulated > 0) {
                    int canExtract = controller.energyStorage.extractEnergy(simulated, true);
                    if (canExtract > 0) {
                        int accepted = target.receiveEnergy(canExtract, false);
                        if (accepted > 0) {
                            controller.energyStorage.extractEnergy(accepted, false);
                            controller.pushBudgetRemaining -= accepted;
                            controller.setChanged();
                        }
                    }
                }
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean isArray = this.connectedPanelsCount > 1;

        if (isArray) {
            tooltip.add(Component.literal("    ")
                    .append(Component.translatable("block.rocketnautics.solar_panel.array", this.connectedPanelsCount)
                            .withStyle(ChatFormatting.GOLD)));
        } else {
            tooltip.add(Component.literal("    ")
                    .append(Component.translatable(getBlockState().getBlock().getDescriptionId())
                            .withStyle(ChatFormatting.GOLD)));
        }

        int output = isArray ? this.totalArrayGeneration : this.currentGeneration;
        float eff = isArray ? this.avgArrayEfficiency : this.efficiency;

        Direction facing = getBlockState().getValue(SolarPanelBlock.FACING);
        BlockPos frontPos = worldPosition.relative(facing);
        boolean isObstructed = level != null && level.getBlockState(frontPos).isSolidRender(level, frontPos);

        if (isObstructed) {
            tooltip.add(Component.literal("  Status: ")
                    .append(Component.literal("Obstructed").withStyle(ChatFormatting.RED)));
        } else if (output > 0) {
            tooltip.add(Component.literal("  Status: ")
                    .append(Component.literal("Generating").withStyle(ChatFormatting.GREEN)));
            int pct = Math.round(eff * 100.0f);
            ChatFormatting effColor = pct >= 75 ? ChatFormatting.GREEN : (pct >= 35 ? ChatFormatting.YELLOW : ChatFormatting.GOLD);
            tooltip.add(Component.literal("  Efficiency: ")
                    .append(Component.literal(pct + "%").withStyle(effColor)));
            tooltip.add(Component.literal(isArray ? "  Array Output: " : "  Output: ")
                    .append(Component.literal(output + " FE/t").withStyle(ChatFormatting.AQUA)));
        } else {
            tooltip.add(Component.literal("  Status: ")
                    .append(Component.literal("Inactive (No Sunlight)").withStyle(ChatFormatting.RED)));
            tooltip.add(Component.literal("  Efficiency: ")
                    .append(Component.literal("0%").withStyle(ChatFormatting.GRAY)));
        }

        int stored = isArray ? this.arrayStoredEnergy : this.energyStorage.getEnergyStored();
        int max = isArray ? this.arrayMaxEnergy : this.energyStorage.getMaxEnergyStored();

        tooltip.add(Component.literal("  Stored: ")
                .append(Component.literal(stored + " / " + max + " FE").withStyle(ChatFormatting.WHITE)));

        return true;
    }

    @Nullable
    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        if (side != null && getBlockState().getBlock() instanceof SolarPanelBlock && side == getBlockState().getValue(SolarPanelBlock.FACING)) {
            return null;
        }
        SolarPanelBlockEntity controller = getController();
        return controller != null ? controller.energyStorage : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putInt("MaxEnergy", energyStorage.getMaxEnergyStored());
        tag.putInt("Generation", currentGeneration);
        tag.putFloat("Efficiency", efficiency);
        tag.putInt("ConnectedPanels", connectedPanelsCount);
        tag.putInt("ArrayGen", totalArrayGeneration);
        tag.putFloat("ArrayEff", avgArrayEfficiency);
        tag.putInt("ArrayStored", arrayStoredEnergy);
        tag.putInt("ArrayMax", arrayMaxEnergy);
        if (controllerPos != null) {
            tag.putLong("ControllerPos", controllerPos.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("MaxEnergy")) {
            energyStorage.setCapacity(Math.max(CAPACITY_PER_PANEL, tag.getInt("MaxEnergy")));
        }
        energyStorage.setEnergy(tag.getInt("Energy"));
        this.currentGeneration = tag.getInt("Generation");
        this.efficiency = tag.getFloat("Efficiency");
        this.connectedPanelsCount = tag.getInt("ConnectedPanels");
        this.totalArrayGeneration = tag.getInt("ArrayGen");
        this.avgArrayEfficiency = tag.getFloat("ArrayEff");
        this.arrayStoredEnergy = tag.getInt("ArrayStored");
        this.arrayMaxEnergy = tag.getInt("ArrayMax");
        if (tag.contains("ControllerPos")) {
            this.controllerPos = BlockPos.of(tag.getLong("ControllerPos"));
        } else {
            this.controllerPos = null;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public int getCurrentGeneration() {
        return currentGeneration;
    }

    public float getEfficiency() {
        return efficiency;
    }

    public int getConnectedPanelsCount() {
        return connectedPanelsCount;
    }

    public int getTotalArrayGeneration() {
        return totalArrayGeneration;
    }

    public float getAvgArrayEfficiency() {
        return avgArrayEfficiency;
    }

    public static class CustomEnergyStorage extends EnergyStorage {
        public CustomEnergyStorage(int capacity, int maxTransfer) {
            super(capacity, 0, maxTransfer);
        }

        public int receiveEnergyInternal(int maxReceive) {
            if (maxReceive <= 0) return 0;
            int energyReceived = Math.min(Math.max(0, capacity - energy), maxReceive);
            energy += energyReceived;
            return energyReceived;
        }

        public void setEnergy(int energy) {
            this.energy = Math.max(0, Math.min(energy, Math.max(0, this.capacity)));
        }

        public void setCapacity(int capacity) {
            this.capacity = Math.max(0, capacity);
            this.energy = Math.min(this.energy, this.capacity);
        }

        public void setMaxExtract(int maxExtract) {
            this.maxExtract = Math.max(0, maxExtract);
        }
    }
}
