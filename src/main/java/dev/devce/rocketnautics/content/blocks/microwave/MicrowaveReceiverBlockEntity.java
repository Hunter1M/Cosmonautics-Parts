package dev.devce.rocketnautics.content.blocks.microwave;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Planetary Microwave Power Receiver.
 * Draws beamed FE from the matching orbital channel (at 90% atmospheric efficiency)
 * and pushes it into adjacent Copper Wires, Energy Tanks, or machines.
 */
public class MicrowaveReceiverBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int CAPACITY = 100000;
    public static final int MAX_DRAW_RATE = 4000;
    public static final double EFFICIENCY = 0.90;

    public final CustomEnergyStorage energyStorage = new CustomEnergyStorage(CAPACITY, 0, MAX_DRAW_RATE, this::setChanged);
    private int channel = 1;
    private int lastReceived = 0;
    private long channelStored = 0;
    private int linkedTransmitters = 0;
    private int linkedReceivers = 0;
    private boolean chunkLoaderEnabled = false;
    private boolean chunkLoaderActive = false;
    private boolean chunkLoaderSable = false;
    private int syncCooldown = 0;

    public MicrowaveReceiverBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public int cycleChannel() {
        return setChannel((channel % OrbitalPowerRegistry.MAX_CHANNEL) + 1);
    }

    public int setChannel(int ch) {
        int clamped = OrbitalPowerRegistry.clampChannel(ch);
        if (this.channel == clamped) return channel;
        channel = clamped;
        lastReceived = 0;
        if (level instanceof ServerLevel sl && sl.getServer() != null) {
            channelStored = OrbitalPowerRegistry.get(sl.getServer()).getStored(channel);
            long serverTick = sl.getServer().getTickCount();
            OrbitalPowerRegistry.recordHeartbeat(sl, worldPosition, channel, false, serverTick);
            OrbitalPowerRegistry.ChannelLinkStatus st = OrbitalPowerRegistry.getChannelStatus(channel, serverTick);
            linkedTransmitters = st.transmitters();
            linkedReceivers = st.receivers();
        }
        setChanged();
        sendData();
        return channel;
    }

    public int getChannel() {
        return channel;
    }

    public int getLastReceived() {
        return lastReceived;
    }

    public long getChannelStored() {
        return channelStored;
    }

    public int getLinkedTransmitters() {
        return linkedTransmitters;
    }

    public int getLinkedReceivers() {
        return linkedReceivers;
    }

    public boolean isChannelConnected() {
        return (linkedTransmitters + linkedReceivers) >= 2;
    }

    public boolean hasPartnerTransmitter() {
        return linkedTransmitters > 0;
    }

    public boolean isChunkLoaderEnabled() {
        return chunkLoaderEnabled;
    }

    public boolean isChunkLoaderActive() {
        return chunkLoaderActive;
    }

    public boolean isChunkLoaderSable() {
        return chunkLoaderSable;
    }

    public boolean toggleChunkLoader() {
        chunkLoaderEnabled = !chunkLoaderEnabled;
        if (level instanceof ServerLevel sl) {
            if (!chunkLoaderEnabled) {
                OrbitalChunkLoaderManager.release(sl, worldPosition);
                chunkLoaderActive = false;
            } else {
                chunkLoaderActive = OrbitalChunkLoaderManager.update(sl, worldPosition, true);
                chunkLoaderSable = OrbitalChunkLoaderManager.isSableSubLevel(sl, worldPosition);
            }
        }
        setChanged();
        sendData();
        return chunkLoaderEnabled;
    }

    @Override
    public void destroy() {
        super.destroy();
        if (level instanceof ServerLevel sl) {
            OrbitalChunkLoaderManager.release(sl, worldPosition);
            OrbitalPowerRegistry.unregisterEndpoint(sl, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel sl) {
            OrbitalPowerRegistry.unregisterEndpoint(sl, worldPosition);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl) || sl.getServer() == null) return;

        long serverTick = sl.getServer().getTickCount();
        OrbitalPowerRegistry.recordHeartbeat(sl, worldPosition, channel, false, serverTick);
        OrbitalPowerRegistry.ChannelLinkStatus linkStatus = OrbitalPowerRegistry.getChannelStatus(channel, serverTick);
        linkedTransmitters = linkStatus.transmitters();
        linkedReceivers = linkStatus.receivers();

        OrbitalPowerRegistry reg = OrbitalPowerRegistry.get(sl.getServer());

        int space = energyStorage.getMaxEnergyStored() - energyStorage.getEnergyStored();
        int want = Math.min(space, MAX_DRAW_RATE);
        if (want > 0 && !TransitCompat.isSpace(sl)) {
            long drawn = reg.withdraw(channel, want);
            int delivered = (int) Math.round(drawn * EFFICIENCY);
            if (delivered > 0) {
                energyStorage.generateEnergyInternal(delivered);
                lastReceived = delivered;
                setChanged();
            } else {
                lastReceived = 0;
            }
        } else {
            lastReceived = 0;
        }
        channelStored = reg.getStored(channel);

        // Chunk loader upkeep & ticket management (zero-overhead fast path when disabled)
        if (chunkLoaderEnabled || chunkLoaderActive) {
            boolean wantLoad = chunkLoaderEnabled && RocketConfig.SERVER.allowOrbitalChunkLoading.get();
            if (wantLoad) {
                int upkeep = RocketConfig.SERVER.orbitalChunkLoaderEnergyPerTick.get();
                if (upkeep > 0) {
                    if (energyStorage.getEnergyStored() >= upkeep) {
                        energyStorage.extractEnergyInternal(upkeep);
                    } else {
                        wantLoad = false;
                    }
                }
            }
            var st = OrbitalChunkLoaderManager.updateStatus(sl, worldPosition, wantLoad);
            boolean nowLoaded = st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_WORLD
                    || st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_SABLE;
            boolean nowSable = st == OrbitalChunkLoaderManager.LoaderStatus.ACTIVE_SABLE;
            if (nowLoaded != chunkLoaderActive || nowSable != chunkLoaderSable) {
                chunkLoaderActive = nowLoaded;
                chunkLoaderSable = nowSable;
                sendData();
            }
        }

        // Push energy to adjacent neighbors
        if (energyStorage.getEnergyStored() > 0) {
            for (Direction dir : Direction.values()) {
                if (energyStorage.getEnergyStored() <= 0) break;
                BlockPos neighbor = worldPosition.relative(dir);
                if (!sl.isLoaded(neighbor)) continue;
                IEnergyStorage sink = sl.getCapability(Capabilities.EnergyStorage.BLOCK, neighbor, dir.getOpposite());
                if (sink != null && sink.canReceive()) {
                    int avail = energyStorage.extractEnergy(MAX_DRAW_RATE, true);
                    int accepted = sink.receiveEnergy(avail, false);
                    if (accepted > 0) {
                        energyStorage.extractEnergy(accepted, false);
                        setChanged();
                    }
                }
            }
        }

        if (++syncCooldown >= 15) {
            syncCooldown = 0;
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
        tag.putInt("Channel", channel);
        tag.putInt("LastReceived", lastReceived);
        tag.putLong("ChannelStored", channelStored);
        tag.putInt("LinkedTx", linkedTransmitters);
        tag.putInt("LinkedRx", linkedReceivers);
        tag.putBoolean("ChunkLoader", chunkLoaderEnabled);
        tag.putBoolean("ChunkLoaderActive", chunkLoaderActive);
        tag.putBoolean("ChunkLoaderSable", chunkLoaderSable);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        channel = OrbitalPowerRegistry.clampChannel(tag.contains("Channel") ? tag.getInt("Channel") : 1);
        lastReceived = tag.getInt("LastReceived");
        channelStored = tag.getLong("ChannelStored");
        linkedTransmitters = tag.getInt("LinkedTx");
        linkedReceivers = tag.getInt("LinkedRx");
        chunkLoaderEnabled = tag.getBoolean("ChunkLoader");
        chunkLoaderActive = tag.getBoolean("ChunkLoaderActive");
        chunkLoaderSable = tag.getBoolean("ChunkLoaderSable");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean inSpace = level != null && TransitCompat.isSpace(level);
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.microwave_receiver").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Channel: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("#" + channel + (inSpace ? " (REQUIRES PLANETARY SURFACE)" : ""))
                        .withStyle(inSpace ? ChatFormatting.RED : ChatFormatting.AQUA)));
        boolean connected = isChannelConnected();
        boolean paired = hasPartnerTransmitter();
        tooltip.add(Component.literal("  Link: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(connected
                        ? (paired ? "CONNECTED" : "LINKED") + " (" + linkedTransmitters + " TX, " + linkedReceivers + " RX)"
                        : "NO PARTNER ON CH #" + channel)
                        .withStyle(paired ? ChatFormatting.GREEN : (connected ? ChatFormatting.AQUA : ChatFormatting.RED))));
        tooltip.add(Component.literal("  Receiving: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(lastReceived + " FE/t").withStyle(lastReceived > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        tooltip.add(Component.literal("  Buffer: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE").withStyle(ChatFormatting.WHITE)));
        if (chunkLoaderEnabled) {
            tooltip.add(Component.literal("  Chunk Loader: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(chunkLoaderActive
                            ? (chunkLoaderSable ? "ACTIVE (Sable Vessel)" : "ACTIVE (Chunk)")
                            : "LOW POWER / DISABLED")
                            .withStyle(chunkLoaderActive ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        }
        tooltip.add(Component.literal("  Right-click to open control panel").withStyle(ChatFormatting.DARK_GRAY));
        return true;
    }
}
