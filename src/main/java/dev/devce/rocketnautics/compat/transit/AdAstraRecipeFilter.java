package dev.devce.rocketnautics.compat.transit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * Optionally removes Ad Astra's Tier 1-4 NASA Workbench rocket recipes according to
 * {@link TransitConfig#DISABLE_AD_ASTRA_ROCKETS}.
 */
final class AdAstraRecipeFilter {
    private static final Set<ResourceLocation> ROCKET_RECIPES = Set.of(
        ResourceLocation.fromNamespaceAndPath("ad_astra", "nasa_workbench/tier_1_rocket_from_nasa_workbench"),
        ResourceLocation.fromNamespaceAndPath("ad_astra", "nasa_workbench/tier_2_rocket_from_nasa_workbench"),
        ResourceLocation.fromNamespaceAndPath("ad_astra", "nasa_workbench/tier_3_rocket_from_nasa_workbench"),
        ResourceLocation.fromNamespaceAndPath("ad_astra", "nasa_workbench/tier_4_rocket_from_nasa_workbench")
    );

    private static final List<RecipeHolder<?>> REMOVED_RECIPES = new ArrayList<>();
    private static boolean initialized = false;

    static void init(IEventBus modBus, Logger logger) {
        if (initialized) {
            return;
        }
        initialized = true;

        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> {
            REMOVED_RECIPES.clear();
            apply(event.getServer(), logger, false);
        });
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) {
                REMOVED_RECIPES.clear();
                apply(event.getPlayerList().getServer(), logger, true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> REMOVED_RECIPES.clear());
        modBus.addListener((ModConfigEvent.Reloading event) -> {
            if (event.getConfig().getSpec() == TransitConfig.SPEC) {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server != null) {
                    server.execute(() -> apply(server, logger, true));
                }
            }
        });
    }

    private static void apply(MinecraftServer server, Logger logger, boolean syncClients) {
        if (server == null) {
            return;
        }
        RecipeManager manager = server.getRecipeManager();
        Collection<RecipeHolder<?>> current = manager.getRecipes();
        boolean disable = TransitConfig.DISABLE_AD_ASTRA_ROCKETS.get();
        boolean changed = false;

        if (disable) {
            List<RecipeHolder<?>> kept = new ArrayList<>(current.size());
            for (RecipeHolder<?> holder : current) {
                if (ROCKET_RECIPES.contains(holder.id())) {
                    if (REMOVED_RECIPES.stream().noneMatch(r -> r.id().equals(holder.id()))) {
                        REMOVED_RECIPES.add(holder);
                    }
                    changed = true;
                } else {
                    kept.add(holder);
                }
            }
            if (changed) {
                manager.replaceRecipes(kept);
                logger.info("Astra Transit: Disabled {} Ad Astra rocket crafting recipe(s) per config.", REMOVED_RECIPES.size());
            }
        } else if (!REMOVED_RECIPES.isEmpty()) {
            List<RecipeHolder<?>> restored = new ArrayList<>(current.size() + REMOVED_RECIPES.size());
            restored.addAll(current);
            for (RecipeHolder<?> holder : REMOVED_RECIPES) {
                if (current.stream().noneMatch(r -> r.id().equals(holder.id()))) {
                    restored.add(holder);
                    changed = true;
                }
            }
            int restoredCount = REMOVED_RECIPES.size();
            REMOVED_RECIPES.clear();
            if (changed) {
                manager.replaceRecipes(restored);
                logger.info("Astra Transit: Restored {} Ad Astra rocket crafting recipe(s) per config.", restoredCount);
            }
        }

        if (changed && syncClients) {
            server.getPlayerList().broadcastAll(new ClientboundUpdateRecipesPacket(manager.getOrderedRecipes()));
        }
    }

    private AdAstraRecipeFilter() {}
}
