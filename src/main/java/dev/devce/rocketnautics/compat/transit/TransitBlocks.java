package dev.devce.rocketnautics.compat.transit;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.registry.RocketTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TransitBlocks {
   public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(RocketNautics.MODID);
   public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RocketNautics.MODID);

   public static final TagKey<Block> TIER_1_TAG = TagKey.create(Registries.BLOCK, ResourceLocation.parse("rocketnautics:tier_1_transit_modules"));
   public static final TagKey<Block> TIER_2_TAG = TagKey.create(Registries.BLOCK, ResourceLocation.parse("rocketnautics:tier_2_transit_modules"));
   public static final TagKey<Block> TIER_3_TAG = TagKey.create(Registries.BLOCK, ResourceLocation.parse("rocketnautics:tier_3_transit_modules"));
   public static final TagKey<Block> TIER_4_TAG = TagKey.create(Registries.BLOCK, ResourceLocation.parse("rocketnautics:tier_4_transit_modules"));

   public static final DeferredBlock<TransitModuleBlock> TIER_1_MODULE = registerModule("tier_1_transit_module", 1, MapColor.METAL, 4);
   public static final DeferredBlock<TransitModuleBlock> TIER_2_MODULE = registerModule("tier_2_transit_module", 2, MapColor.COLOR_ORANGE, 6);
   public static final DeferredBlock<TransitModuleBlock> TIER_3_MODULE = registerModule("tier_3_transit_module", 3, MapColor.COLOR_PURPLE, 8);
   public static final DeferredBlock<TransitModuleBlock> TIER_4_MODULE = registerModule("tier_4_transit_module", 4, MapColor.COLOR_RED, 10);

   public static final DeferredItem<BlockItem> TIER_1_MODULE_ITEM = ITEMS.registerSimpleBlockItem(TIER_1_MODULE);
   public static final DeferredItem<BlockItem> TIER_2_MODULE_ITEM = ITEMS.registerSimpleBlockItem(TIER_2_MODULE);
   public static final DeferredItem<BlockItem> TIER_3_MODULE_ITEM = ITEMS.registerSimpleBlockItem(TIER_3_MODULE);
   public static final DeferredItem<BlockItem> TIER_4_MODULE_ITEM = ITEMS.registerSimpleBlockItem(TIER_4_MODULE);

   private static DeferredBlock<TransitModuleBlock> registerModule(String name, int tier, MapColor color, int light) {
      return BLOCKS.register(
         name,
         () -> new TransitModuleBlock(
            tier,
            BlockBehaviour.Properties.of()
               .mapColor(color)
               .strength(5.0F, 6.0F)
               .requiresCorrectToolForDrops()
               .sound(SoundType.METAL)
               .lightLevel(state -> light)
         )
      );
   }

   public static void register(IEventBus modBus) {
      BLOCKS.register(modBus);
      ITEMS.register(modBus);
      modBus.addListener(TransitBlocks::addCreativeTabItems);
   }

   private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
      if (event.getTabKey().equals(RocketTabs.RESOURCE_TAB.getKey())) {
         event.accept(TIER_1_MODULE_ITEM.get());
         event.accept(TIER_2_MODULE_ITEM.get());
         event.accept(TIER_3_MODULE_ITEM.get());
         event.accept(TIER_4_MODULE_ITEM.get());
      }
   }

   private TransitBlocks() {
   }
}
