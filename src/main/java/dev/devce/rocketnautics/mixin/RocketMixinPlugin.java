package dev.devce.rocketnautics.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Gates optional-mod mixins on NeoForge's mod list before Mixin resolves their targets.
 */
public final class RocketMixinPlugin implements IMixinConfigPlugin {
    private static final String MEKANISM_MIXIN_PACKAGE = "dev.devce.rocketnautics.mixin.mekanism.";
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("rocketnautics-mixin");
    private boolean mekanismMountedCompatEnabled;

    @Override
    public void onLoad(String mixinPackage) {
        boolean mekanismLoaded = LoadingModList.get().getModFileById("mekanism") != null;
        boolean externalCompatLoaded = LoadingModList.get().getModFileById("create_mekanism_compat") != null;
        mekanismMountedCompatEnabled = mekanismLoaded && !externalCompatLoaded;
        if (mekanismLoaded && externalCompatLoaded) {
            LOGGER.info("Create Aeronautics: Mekanism Compatibility is installed; disabling Cosmonautics' built-in Mekanism mounted-rendering mixins to avoid collisions.");
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(MEKANISM_MIXIN_PACKAGE)) {
            return mekanismMountedCompatEnabled;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
