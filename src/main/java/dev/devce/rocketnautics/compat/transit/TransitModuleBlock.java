package dev.devce.rocketnautics.compat.transit;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

public final class TransitModuleBlock extends Block {
   private final int tier;

   public TransitModuleBlock(int tier, Properties properties) {
      super(properties);
      this.tier = tier;
   }

   public int tier() {
      return this.tier;
   }

   @Override
   public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
      tooltip.add(Component.translatable("tooltip.rocketnautics.tier_module.tier", this.tier).withStyle(ChatFormatting.AQUA));
      tooltip.add(Component.translatable("tooltip.rocketnautics.tier_module.tier_" + this.tier).withStyle(ChatFormatting.GRAY));
      tooltip.add(Component.translatable("tooltip.rocketnautics.tier_module.usage").withStyle(ChatFormatting.DARK_GRAY));
   }
}
