package dev.devce.rocketnautics;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.actors.seat.SeatInteractionBehaviour;
import com.simibubi.create.content.contraptions.actors.seat.SeatMovementBehaviour;
import com.simibubi.create.foundation.item.ItemDescription;
import com.simibubi.create.foundation.item.KineticStats;
import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.item.TooltipModifier;
import com.tterrag.registrate.util.nullness.NonNullSupplier;

import dev.devce.rocketnautics.compat.computercraft.ComputerCraftCompat;
import dev.devce.rocketnautics.compat.transit.TransitBlocks;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.physics.GlobalSpacePhysicsHandler;
import dev.devce.rocketnautics.data.RocketDatagen;
import dev.devce.rocketnautics.network.NetworkHandler;
import dev.devce.rocketnautics.registry.*;
import dev.simulated_team.simulated.util.SimColors;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Main class for the Cosmonautics (RocketNautics) mod. This class handles mod
 * initialization, configuration registration, and various system setups for
 * physics, commands, and registry.
 */
@Mod(RocketNautics.MODID)
public class RocketNautics {
    /** The unique identifier for this mod. */
    public static final String MODID = "rocketnautics";
    /** Global logger instance for this mod. */
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final NonNullSupplier<RocketRegistrate> REGISTRATE = NonNullSupplier.lazy(
            () -> (RocketRegistrate) new RocketRegistrate(path(MODID), MODID).defaultCreativeTab((ResourceKey<CreativeModeTab>) null));

    /**
     * Constructor for the mod. Performs initial registration of configs, blocks,
     * and handlers.
     *
     * @param modEventBus  The event bus for mod-specific events.
     * @param modContainer The container for this mod instance.
     */
    public RocketNautics(IEventBus modEventBus, net.neoforged.fml.ModContainer modContainer) {
        LOGGER.info("Initializing Cosmonautics!");

        // Register mod configurations
        modContainer.registerConfig(ModConfig.Type.SERVER, RocketConfig.SERVER_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, RocketConfig.CLIENT_SPEC);
        modEventBus.addListener((net.neoforged.fml.event.config.ModConfigEvent.Loading e) -> {
            if (e.getConfig().getSpec() == RocketConfig.SERVER_SPEC) RocketConfig.validateServerConfig();
        });
        modEventBus.addListener((net.neoforged.fml.event.config.ModConfigEvent.Reloading e) -> {
            if (e.getConfig().getSpec() == RocketConfig.SERVER_SPEC) RocketConfig.validateServerConfig();
        });

        modEventBus.addListener(RocketDatagen::gatherData);

        // Register registries
        getRegistrate().registerEventListeners(modEventBus);
        setTooltips();

        RocketItems.init();
        RocketBlocks.init();
        TransitBlocks.register(modEventBus);
        RocketTabs.register(modEventBus);
        RocketBlockEntities.register(modEventBus);
        RocketMenus.register(modEventBus);
        dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager.register(modEventBus);
        RocketParticles.register(modEventBus);
        RocketSounds.register(modEventBus);
        RocketDataComponents.register(modEventBus);

        // Register mod-bus event subscribers manually to avoid deprecated bus()
        // parameter
        modEventBus.register(NetworkHandler.class);
        if (net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
            modEventBus.register(dev.devce.rocketnautics.client.ClientModEvents.class);
            modEventBus.register(RocketNauticsClient.class);
            NeoForge.EVENT_BUS.register(dev.devce.rocketnautics.client.RocketNauticsClientEvents.class);
            net.createmod.ponder.foundation.PonderIndex.addPlugin(new dev.devce.rocketnautics.ponder.RocketPonderPlugin());
        }

        modEventBus.addListener(this::setup);
        NeoForge.EVENT_BUS.register(this);

        // Initialize physics handlers
        GlobalSpacePhysicsHandler.init();

        if (ModList.get().isLoaded("computercraft"))
            ComputerCraftCompat.init();

        TransitCompat.init(modEventBus, modContainer);
    }

    public static ResourceLocation path(final String path) {
        return ResourceLocation.tryBuild(MODID, path);
    }

    public static RocketRegistrate getRegistrate() {
        return REGISTRATE.get();
    }

    public static void setTooltips() {
        getRegistrate().setTooltipModifierFactory(item -> {
            final Rarity rarity = item.getDefaultInstance().getRarity();
            FontHelper.Palette color = FontHelper.Palette.STANDARD_CREATE;
            if (rarity == Rarity.EPIC)
                color = new FontHelper.Palette(TooltipHelper.styleFromColor(SimColors.EPIC_OURPLE),
                        TooltipHelper.styleFromColor(rarity.color()));

            return new ItemDescription.Modifier(item, color).andThen(TooltipModifier.mapNull(KineticStats.create(item)));
        });
    }

    /**
     * Common setup logic that runs during the mod loading phase.
     */
    private void setup(final FMLCommonSetupEvent event) {
        LOGGER.info("Cosmonautics Setup");
        event.enqueueWork(() -> {
            MovementBehaviour.REGISTRY.register(RocketBlocks.AIRPLANE_SEAT.get(), new SeatMovementBehaviour());
            MovingInteractionBehaviour.REGISTRY.register(RocketBlocks.AIRPLANE_SEAT.get(), new SeatInteractionBehaviour());
            MovementBehaviour.REGISTRY.register(RocketBlocks.PILOT_SEAT.get(), new SeatMovementBehaviour());
            MovingInteractionBehaviour.REGISTRY.register(RocketBlocks.PILOT_SEAT.get(), new SeatInteractionBehaviour());
        });
    }

    /**
     * Registers console commands for the mod.
     */
    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        dev.devce.rocketnautics.content.commands.CosmonauticsCommand.register(event.getDispatcher());
    }

    /**
     * Temporary fix for
     * <a href="https://github.com/ryanhcode/sable/issues/919">Sable issue #919</a>
     * that corrupts the world when logging out while seated on a sublevel outside
     * the overworld.
     */
    @SubscribeEvent
    public void preventWorldCorruptionOnSeatedLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide())
            return;
        NetworkHandler.clearPlayerState(player.getUUID());
        dev.devce.rocketnautics.content.commands.CosmonauticsCommand.clearClipboard(player.getUUID());
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(player.getUUID());
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(player.getId());
        if (!player.isPassenger())
            return;
        if (player.level().dimension() != Level.OVERWORLD) {
            player.stopRiding();
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getUUID());
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getId());
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getUUID());
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getId());
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getUUID());
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.removeEntity(event.getEntity().getId());
    }

    @SubscribeEvent
    public void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        dev.devce.rocketnautics.content.sputnik.storage.SputnikStorageManager.flushPendingSaves();
        GlobalSpacePhysicsHandler.clear();
        dev.devce.rocketnautics.api.peripherals.PeripheralRegistry.clear();
        dev.devce.rocketnautics.content.blocks.LinkedSignalHandler.clear();
        dev.devce.rocketnautics.content.physics.SubLevelFuelMassTracker.clear();
        dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager.clear();
        dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.clear();
        dev.devce.rocketnautics.content.commands.CosmonauticsCommand.clearAllClipboards();
        dev.devce.rocketnautics.content.physics.FreeMotionPhysics.clearServer();
        dev.devce.rocketnautics.content.physics.SubLevelExplosionHandler.clearPending();
        dev.devce.rocketnautics.content.physics.ShipResourceScanner.clearCache();
        dev.devce.rocketnautics.content.blocks.docking.DockingPortBlockEntity.clearAllControllers();
        dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager.clear();
        dev.devce.rocketnautics.content.blocks.microwave.OrbitalPowerRegistry.clearEndpoints();
        dev.devce.rocketnautics.content.blocks.railgun.OrbitalCargoRegistry.clearEndpoints();
        NetworkHandler.clearAllRateLimits();
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide()) {
            GlobalSpacePhysicsHandler.clearDimension(level.dimension());
            dev.devce.rocketnautics.content.blocks.chunkloader.OrbitalChunkLoaderManager.clearDimension(level.dimension());
            dev.devce.rocketnautics.api.peripherals.PeripheralRegistry.clearLevel(level);
            dev.devce.rocketnautics.content.blocks.LinkedSignalHandler.onWorldUnload(level);
        }
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        // Tick LinkedSignalHandler once per server tick to avoid duplication
        // when multiple Sputnik blocks exist on the same level.
        if (!event.getLevel().isClientSide()) {
            dev.devce.rocketnautics.content.blocks.LinkedSignalHandler.tick(event.getLevel());
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) {
                dev.devce.rocketnautics.content.physics.SubLevelExplosionHandler.tickPendingClears(sl);
                if (sl.getGameTime() % 20 == 0) {
                    dev.devce.rocketnautics.content.blocks.forcefield.ForcefieldCleanupSavedData.flushLoaded(sl);
                }
            }
        }
    }
}
