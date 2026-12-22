package dev.devce.rocketnautics.compat.jei;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.registry.RocketBlocks;
import dev.devce.rocketnautics.registry.RocketItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * JEI integration providing fuel efficiency tables, RCS Tank atmospheric recycling guide,
 * and spacecraft part usage notes directly inside JEI.
 */
@JeiPlugin
public class RocketJeiPlugin implements IModPlugin {

    private static final ResourceLocation UID = RocketNautics.path("jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addItemStackInfo(
                List.of(
                        new ItemStack(RocketBlocks.ROCKET_THRUSTER.get()),
                        new ItemStack(RocketBlocks.VECTOR_THRUSTER.get()),
                        new ItemStack(RocketBlocks.THRUSTER_MOUNT.get())
                ),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.header"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.cryo"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.kerosene"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.ad_astra"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.diesel"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.gasoline"),
                Component.translatable("jei.rocketnautics.info.rocket_fuels.lava")
        );

        registration.addItemStackInfo(
                List.of(
                        new ItemStack(RocketBlocks.RCS_TANK.get()),
                        new ItemStack(RocketBlocks.RCS_THRUSTER.get())
                ),
                Component.translatable("jei.rocketnautics.info.rcs_tank.line1"),
                Component.translatable("jei.rocketnautics.info.rcs_tank.line2"),
                Component.translatable("jei.rocketnautics.info.rcs_tank.line3")
        );

        registration.addItemStackInfo(
                List.of(
                        new ItemStack(RocketItems.JETPACK.get()),
                        new ItemStack(RocketItems.SPACE_HELMET.get())
                ),
                Component.translatable("jei.rocketnautics.info.jetpack.line1"),
                Component.translatable("jei.rocketnautics.info.jetpack.line2")
        );
    }
}
