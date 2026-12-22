package dev.devce.rocketnautics.content.blocks.mfd.cartridge;

import dev.devce.rocketnautics.client.RocketClientHooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;

public class MFDCartridgeItem extends Item {

    public MFDCartridgeItem(Properties properties) {
        super(properties);
    }

    public static String getCartridgeId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData != null) {
            CompoundTag tag = customData.copyTag();
            if (tag.contains("CartridgeId")) {
                return tag.getString("CartridgeId");
            }
        }
        return "";
    }

    public static void setCartridgeId(ItemStack stack, String id) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString("CartridgeId", id);
        });
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            String id = getCartridgeId(stack);
            if (id.isEmpty()) {
                id = "pong";
            }
            RocketClientHooks.openMFDCartridgeEditor(id, hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        String id = getCartridgeId(stack);
        if (!id.isEmpty()) {
            CartridgeManager.CartridgeMetadata meta = CartridgeManager.getMetadataIfPresent(id);
            String title = (meta.title != null && !meta.title.isEmpty()) ? meta.title : id;
            String ver = (meta.version != null && !meta.version.isEmpty()) ? "v" + meta.version : "";
            String auth = (meta.author != null && !meta.author.isEmpty()) ? "by " + meta.author : "";

            tooltipComponents.add(Component.literal(title + (ver.isEmpty() ? "" : "  " + ver)).withStyle(ChatFormatting.AQUA));
            if (!auth.isEmpty()) {
                tooltipComponents.add(Component.literal(auth).withStyle(ChatFormatting.DARK_GRAY));
            }
            if (meta.description != null && !meta.description.isEmpty()) {
                tooltipComponents.add(Component.literal(meta.description).withStyle(ChatFormatting.GRAY));
            }
        } else {
            tooltipComponents.add(Component.literal("Empty Cartridge").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
