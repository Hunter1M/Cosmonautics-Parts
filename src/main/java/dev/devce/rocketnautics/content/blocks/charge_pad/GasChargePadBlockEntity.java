package dev.devce.rocketnautics.content.blocks.charge_pad;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.equipment.armor.BacktankUtil;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.energy.CustomEnergyStorage;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.devce.rocketnautics.registry.RocketTags;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Gas & Suit Charge Pad.
 * Players standing on the pad automatically have their Jetpack fuel, Create Backtank air,
 * and FE/fluid-capable space suit armor topped up hands-free.
 */
public class GasChargePadBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int FLUID_CAPACITY = 16000;
    public static final int ENERGY_CAPACITY = 64000;
    public static final int ENERGY_MAX_RECEIVE = 1000;
    private static final int FLUID_TRANSFER_PER_CYCLE = 100;
    private static final int ENERGY_TRANSFER_PER_CYCLE = 500;
    private static final int AIR_PER_CYCLE = 20;
    private static final int ENERGY_PER_AIR_CYCLE = 40;

    public final CustomEnergyStorage energyStorage = new CustomEnergyStorage(ENERGY_CAPACITY, ENERGY_MAX_RECEIVE, 0, this::setChanged);
    public final FluidTank fluidTank = new FluidTank(FLUID_CAPACITY, GasChargePadBlockEntity::isAcceptedFluid) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null && !level.isClientSide) sendData();
        }
    };

    private int tickCounter = 0;
    private int soundCooldown = 0;
    private int lastSyncedEnergy = -1;

    public GasChargePadBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static boolean isAcceptedFluid(FluidStack stack) {
        if (stack.isEmpty()) return false;
        return stack.getFluid().is(RocketTags.FluidTags.ROCKET_FUEL.tag)
                || stack.getFluid().is(RocketTags.FluidTags.OXIDIZER.tag)
                || stack.getFluid().is(RocketTags.FluidTags.RCS_PROPELLANT.tag);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;

        if (soundCooldown > 0) soundCooldown--;
        if (++tickCounter < 5) return;
        tickCounter = 0;

        if (Math.abs(energyStorage.getEnergyStored() - lastSyncedEnergy) >= 250) {
            lastSyncedEnergy = energyStorage.getEnergyStored();
            sendData();
        }

        Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(worldPosition));
        AABB box = new AABB(
                worldCenter.x - 0.5, worldCenter.y - 0.1, worldCenter.z - 0.5,
                worldCenter.x + 0.5, worldCenter.y + 1.5, worldCenter.z + 0.5
        );
        List<Player> players = level.getEntitiesOfClass(Player.class, box);
        if (players.isEmpty()) return;

        boolean didCharge = false;
        for (Player player : players) {
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                ItemStack armor = player.getItemBySlot(slot);
                if (armor.isEmpty()) continue;

                // 1. Fluid-capable armor (Jetpack, Ad Astra Space Suit chestplate, etc.)
                if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && !fluidTank.isEmpty()) {
                    IFluidHandlerItem itemFluid = armor.getCapability(Capabilities.FluidHandler.ITEM);
                    if (itemFluid != null) {
                        FluidStack sim = fluidTank.drain(FLUID_TRANSFER_PER_CYCLE, IFluidHandler.FluidAction.SIMULATE);
                        if (!sim.isEmpty()) {
                            int filled = itemFluid.fill(sim, IFluidHandler.FluidAction.EXECUTE);
                            if (filled > 0) {
                                fluidTank.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                                didCharge = true;
                            }
                        }
                    }
                }

                // 2. Create Backtank pressurized air
                if (slot == EquipmentSlot.CHEST && armor.has(AllDataComponents.BACKTANK_AIR)) {
                    int currentAir = armor.getOrDefault(AllDataComponents.BACKTANK_AIR, 0);
                    int maxAir = BacktankUtil.maxAir(armor);
                    if (currentAir < maxAir && energyStorage.getEnergyStored() >= ENERGY_PER_AIR_CYCLE) {
                        energyStorage.extractEnergyInternal(ENERGY_PER_AIR_CYCLE);
                        armor.set(AllDataComponents.BACKTANK_AIR, Math.min(maxAir, currentAir + AIR_PER_CYCLE));
                        didCharge = true;
                    }
                }

                // 3. FE-capable armor & held tools (Ad Astra Jet Suit, Mining Laser, etc.)
                if (energyStorage.getEnergyStored() > 0) {
                    IEnergyStorage itemEnergy = armor.getCapability(Capabilities.EnergyStorage.ITEM);
                    if (itemEnergy != null && itemEnergy.canReceive()) {
                        int avail = Math.min(ENERGY_TRANSFER_PER_CYCLE, energyStorage.getEnergyStored());
                        int accepted = itemEnergy.receiveEnergy(avail, false);
                        if (accepted > 0) {
                            energyStorage.extractEnergyInternal(accepted);
                            didCharge = true;
                        }
                    }
                }
            }
        }

        if (didCharge) {
            setChanged();
            sendData();
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CLOUD,
                        worldCenter.x, worldCenter.y + 0.1, worldCenter.z,
                        3, 0.25, 0.1, 0.25, 0.02);
            }
            if (soundCooldown <= 0) {
                level.playSound(null, worldCenter.x, worldCenter.y, worldCenter.z, RocketSounds.AIR_HISS.get(), SoundSource.BLOCKS, 0.35f, 1.3f);
                soundCooldown = 25;
            }
        }
    }

    public IEnergyStorage getEnergyStorage(@Nullable Direction side) {
        return energyStorage;
    }

    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return fluidTank;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energyStorage.getEnergyStored());
        CompoundTag fTag = new CompoundTag();
        fluidTank.writeToNBT(registries, fTag);
        tag.put("FluidTank", fTag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Energy")) energyStorage.setEnergy(tag.getInt("Energy"));
        if (tag.contains("FluidTank")) fluidTank.readFromNBT(registries, tag.getCompound("FluidTank"));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.gas_charge_pad").withStyle(ChatFormatting.GOLD)));

        String fName = fluidTank.isEmpty() ? "Empty" : fluidTank.getFluid().getHoverName().getString();
        tooltip.add(Component.literal("  Fluid: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(fluidTank.getFluidAmount() + " / " + fluidTank.getCapacity() + " mB (" + fName + ")")
                        .withStyle(ChatFormatting.AQUA)));

        tooltip.add(Component.literal("  Energy: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(energyStorage.getEnergyStored() + " / " + energyStorage.getMaxEnergyStored() + " FE")
                        .withStyle(ChatFormatting.GREEN)));
        return true;
    }
}
