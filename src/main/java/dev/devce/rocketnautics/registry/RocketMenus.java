package dev.devce.rocketnautics.registry;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserDrillMenu;
import dev.devce.rocketnautics.content.blocks.railgun.CargoRailgunMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RocketMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, RocketNautics.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<CargoRailgunMenu>> CARGO_RAILGUN =
            MENUS.register("cargo_railgun", () -> IMenuTypeExtension.create(CargoRailgunMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<OrbitalLaserDrillMenu>> ORBITAL_LASER_DRILL =
            MENUS.register("orbital_laser_drill", () -> IMenuTypeExtension.create(OrbitalLaserDrillMenu::new));

    private RocketMenus() {}

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
