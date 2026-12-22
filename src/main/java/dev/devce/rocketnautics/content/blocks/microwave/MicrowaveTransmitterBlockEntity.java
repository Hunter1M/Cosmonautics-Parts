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
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Orbital Microwave Power Transmitter.
 * Accepts FE from orbital solar arrays and beams it wirelessly into the selected
 * frequency channel (1..16) for planetary Microwave Receivers to harvest.
 */
public class MicrowaveTransmitterBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int CAPACITY = 100000;
    public static final int MAX_BEAM_RATE = 5000;

    public final CustomEnergyStorage energyStorage = new CustomEnergyStorage(CAPACITY, MAX_BEAM_RATE, 0, this::setChanged);
    private int channel = 1;
    private int lastBeamed = 0;
    private long channelStored = 0;
    private int linkedTransmitters = 0;
    private int linkedReceivers = 0;
    private boolean chunkLoaderEnabled = false;
    private boolean chunkLoaderActive = false;
    private boolean chunkLoaderSable = false;
    private int syncCooldown = 0;

    public MicrowaveTransmitterBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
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
        lastBeamed = 0;
        if (level instanceof ServerLevel sl && sl.getServer() != null) {
            channelStored = OrbitalPowerRegistry.get(sl.getServer()).getStored(channel);
            long serverTick = sl.getServer().getTickCount();
            OrbitalPowerRegistry.recordHeartbeat(sl, worldPosition, channel, true, serverTick);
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

    public int getLastBeamed() {
        return lastBeamed;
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

    public boolean hasPartnerReceiver() {
        return linkedReceivers > 0;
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
        OrbitalPowerRegistry.recordHeartbeat(sl, worldPosition, channel, true, serverTick);
        OrbitalPowerRegistry.ChannelLinkStatus linkStatus = OrbitalPowerRegistry.getChannelStatus(channel, serverTick);
        linkedTransmitters = linkStatus.transmitters();
        linkedReceivers = linkStatus.receivers();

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

        OrbitalPowerRegistry reg = OrbitalPowerRegistry.get(sl.getServer());
        if (TransitCompat.isSpace(sl)) {
            int avail = Math.min(MAX_BEAM_RATE, energyStorage.getEnergyStored());
            if (avail > 0) {
                long deposited = reg.deposit(channel, avail);
                if (deposited > 0) {
                    energyStorage.extractEnergyInternal((int) deposited);
                    lastBeamed = (int) deposited;
                    setChanged();
                } else {
                    lastBeamed = 0;
                }
            } else {
                lastBeamed = 0;
            }
        } else {
            lastBeamed = 0;
        }
        channelStored = reg.getStored(channel);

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
        tag.putInt("LastBeamed", lastBeamed);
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
        lastBeamed = tag.getInt("LastBeamed");
        channelStored = tag.getLong("ChannelStored");
        linkedTransmitters = tag.getInt("LinkedTx");
        linkedReceivers = tag.getInt("LinkedRx");
        chunkLoaderEnabled = tag.getBoolean("ChunkLoader");
        chunkLoaderActive = tag.getBoolean("ChunkLoaderActive");
        chunkLoaderSable = tag.getBoolean("ChunkLoaderSable");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean inOrbit = level != null && TransitCompat.isSpace(level);
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.microwave_transmitter").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Channel: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("#" + channel + (inOrbit ? " (ORBITAL)" : " (REQUIRES ORBIT)"))
                        .withStyle(inOrbit ? ChatFormatting.AQUA : ChatFormatting.RED)));
        boolean connected = isChannelConnected();
        boolean paired = hasPartnerReceiver();
        tooltip.add(Component.literal("  Link: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(connected
                        ? (paired ? "CONNECTED" : "LINKED") + " (" + linkedTransmitters + " TX, " + linkedReceivers + " RX)"
                        : "NO PARTNER ON CH #" + channel)
                        .withStyle(paired ? ChatFormatting.GREEN : (connected ? ChatFormatting.AQUA : ChatFormatting.RED))));
        tooltip.add(Component.literal("  Beaming: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(lastBeamed + " FE/t").withStyle(lastBeamed > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        tooltip.add(Component.literal("  Channel Buffer: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(channelStored + " / " + OrbitalPowerRegistry.MAX_CHANNEL_BUFFER + " FE").withStyle(ChatFormatting.WHITE)));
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
