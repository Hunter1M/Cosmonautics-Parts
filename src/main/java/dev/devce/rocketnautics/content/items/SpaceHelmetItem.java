package dev.devce.rocketnautics.content.items;

import com.simibubi.create.content.equipment.armor.DivingHelmetItem;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorMaterial;

public class SpaceHelmetItem extends DivingHelmetItem {
    public SpaceHelmetItem(Holder<ArmorMaterial> material, Properties properties, ResourceLocation textureLoc) {
        super(material, properties, textureLoc);
    }

    @Override
    @SuppressWarnings("removal")
    public void initializeClient(java.util.function.Consumer<net.neoforged.neoforge.client.extensions.common.IClientItemExtensions> consumer) {
        // Intentionally do not call super.initializeClient so Create's diving helmet custom renderer is skipped
        // and vanilla armor rendering uses our Space Helmet texture.
    }
}
