package dev.devce.rocketnautics.content.blocks.holo;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Cosmonautics Hologram Table / Planet Selector console.
 * Projects a live 3D holographic solar system above the table and opens
 * the Celestial Navigation screen on right-click.
 */
public class HoloPlanetSelectorBlock extends Block implements IWrenchable, IBE<HoloPlanetSelectorBlockEntity> {

    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 9, 16);

    public HoloPlanetSelectorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (sp.isSpectator()) {
                return InteractionResult.PASS;
            }
            if (!TransitCompat.isActive()) {
                boolean hasAdAstra = net.neoforged.fml.ModList.get().isLoaded("ad_astra");
                boolean hasDimSable = net.neoforged.fml.ModList.get().isLoaded("dimensional_sable");
                String missing = !hasAdAstra && !hasDimSable
                        ? "Ad Astra and Dimensional Sable"
                        : (!hasAdAstra ? "Ad Astra" : "Dimensional Sable");
                sp.displayClientMessage(Component.literal("[Hologram Table] Install " + missing + " to enable planetary transit.")
                        .withStyle(ChatFormatting.YELLOW), true);
                level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.7f, 0.7f);
            } else if (TransitCompat.openNavigationConsole(sp)) {
                level.playSound(null, pos, RocketSounds.GRAVITY_HUM.get(), SoundSource.BLOCKS, 0.6f, 1.3f);
            } else {
                sp.displayClientMessage(Component.literal("[Hologram Table] Celestial navigation is disabled or unavailable in this dimension.")
                        .withStyle(ChatFormatting.RED), true);
                level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.7f, 0.6f);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public Class<HoloPlanetSelectorBlockEntity> getBlockEntityClass() {
        return HoloPlanetSelectorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends HoloPlanetSelectorBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.HOLO_PLANET_SELECTOR.get();
    }
}
