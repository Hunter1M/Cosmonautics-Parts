package dev.devce.rocketnautics.data;

import com.tterrag.registrate.providers.RegistrateTagsProvider;
import dev.devce.rocketnautics.registry.RocketTags;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

public class RocketFluidTagsProvider {

    private static TagKey<Fluid> getCommonTag( String tag ) {
        return TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", tag ) );
    }

    private static TagKey<Fluid> getAdAstraTag( String tag ) {
        return TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("ad_astra", tag ) );
    }

    protected static void addTags(RegistrateTagsProvider.IntrinsicImpl<Fluid> prov) {
        prov.addTag(RocketTags.FluidTags.ROCKET_FUEL.tag)
                .add(Fluids.LAVA)
                .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "fuel"))
                .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "cryo_fuel"))
                .addOptionalTag(getAdAstraTag("fuel"))
                .addOptionalTag(getAdAstraTag("efficient_fuel"))
                .addOptionalTag(getAdAstraTag("hydrogen"))
                .addOptionalTag(getCommonTag("fuel"))
                .addOptionalTag(getCommonTag("fuel_oil"))
                .addOptionalTag(getCommonTag("biodiesel"))
                .addOptionalTag(getCommonTag("gasoline"))
                .addOptionalTag(getCommonTag("petrol"))
                .addOptionalTag(getCommonTag("diesel"))
                .addOptionalTag(getCommonTag("diesel_sulfur"))
                .addOptionalTag(getCommonTag("kerosene"))
                .addOptionalTag(getCommonTag("hydrogen"))
                .addOptionalTag(getCommonTag("lpg"))
                .addOptionalTag(getCommonTag("petroleum_gas"))
                .addOptionalTag(getCommonTag("napalm"))
                .addOptionalTag(getCommonTag("naphtha"));

        prov.addTag(RocketTags.FluidTags.OXIDIZER.tag)
            .add(Fluids.WATER)
            .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "oxygen"))
            .addOptionalTag(getAdAstraTag("oxygen"))
            .addOptionalTag(getCommonTag("oxygen"))
            .addOptionalTag(getCommonTag("air"));

        prov.addTag(RocketTags.FluidTags.RCS_PROPELLANT.tag)
            .add(Fluids.WATER)
            .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "oxygen"))
            .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "hydrogen"))
            .addOptionalTag(getAdAstraTag("oxygen"))
            .addOptionalTag(getAdAstraTag("hydrogen"))
            .addOptionalTag(getCommonTag("oxygen"))
            .addOptionalTag(getCommonTag("hydrogen"))
            .addOptionalTag(getCommonTag("air"))
            .addOptionalTag(getCommonTag("nitrogen"));

        prov.addTag(RocketTags.FluidTags.HYDROGEN_FUEL.tag)
            .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "hydrogen"))
            .addOptional(ResourceLocation.fromNamespaceAndPath("ad_astra", "cryo_fuel"))
            .addOptional(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen"))
            .addOptional(ResourceLocation.fromNamespaceAndPath("electrodynamics", "fluidhydrogen"))
            .addOptionalTag(getAdAstraTag("hydrogen"))
            .addOptionalTag(getCommonTag("hydrogen"));
    }
}
