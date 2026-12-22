package dev.devce.rocketnautics.content.blocks.railgun;

import dev.devce.rocketnautics.registry.RocketBlocks;
import dev.devce.rocketnautics.registry.RocketMenus;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

public class CargoRailgunMenu extends AbstractContainerMenu {

    public static final int BUFFER_SLOTS = 9;
    public static final int SLOT_START_X = 8;
    public static final int BUFFER_Y = 98;
    public static final int PLAYER_INV_Y = 132;
    public static final int HOTBAR_Y = 190;

    private final BlockPos pos;
    private final Level level;
    @Nullable
    private final CargoRailgunBlockEntity blockEntity;

    public CargoRailgunMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, extraData.readBlockPos());
    }

    public CargoRailgunMenu(int containerId, Inventory playerInv, BlockPos pos) {
        super(RocketMenus.CARGO_RAILGUN.get(), containerId);
        this.pos = pos;
        this.level = playerInv.player.level();
        this.blockEntity = level.getBlockEntity(pos) instanceof CargoRailgunBlockEntity be ? be : null;

        IItemHandler handler = blockEntity != null ? blockEntity.inventory : new ItemStackHandler(BUFFER_SLOTS);
        for (int i = 0; i < BUFFER_SLOTS; i++) {
            addSlot(new SlotItemHandler(handler, i, SLOT_START_X + i * 18, BUFFER_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    CargoRailgunBlockEntity be = getBlockEntity();
                    return (be == null || be.isSendMode()) && super.mayPlace(stack);
                }
            });
        }

        // Player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, SLOT_START_X + col * 18, PLAYER_INV_Y + row * 18));
            }
        }
        // Hotbar (1x9)
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, SLOT_START_X + col * 18, HOTBAR_Y));
        }
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    @Nullable
    public CargoRailgunBlockEntity getBlockEntity() {
        if (blockEntity != null && !blockEntity.isRemoved()) return blockEntity;
        return level.getBlockEntity(pos) instanceof CargoRailgunBlockEntity be ? be : null;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < BUFFER_SLOTS) {
            if (!moveItemStackTo(stack, BUFFER_SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, 0, BUFFER_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!level.getBlockState(pos).is(RocketBlocks.CARGO_RAILGUN.get())) {
            return false;
        }
        Vec3 worldCenter = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(pos));
        return player.distanceToSqr(worldCenter) <= 64.0;
    }
}
