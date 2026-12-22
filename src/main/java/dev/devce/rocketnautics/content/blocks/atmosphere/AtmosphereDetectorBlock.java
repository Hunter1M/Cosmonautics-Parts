package dev.devce.rocketnautics.content.blocks.atmosphere;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public class AtmosphereDetectorBlock extends Block implements IBE<AtmosphereDetectorBlockEntity>, IWrenchable {

    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public AtmosphereDetectorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof AtmosphereDetectorBlockEntity be) {
            boolean alarmMode = be.toggleBreachAlarmMode();
            player.displayClientMessage(
                    Component.literal("Atmosphere Detector Mode: ")
                            .withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(alarmMode ? "BREACH ALARM (Signal on Vacuum)" : "OXYGEN PRESENT (Signal on Air)")
                                    .withStyle(alarmMode ? ChatFormatting.RED : ChatFormatting.AQUA)),
                    true);
            level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.BLOCKS, 0.5f, 1.15f);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && state.getValue(POWERED)) {
            level.updateNeighborsAt(pos, this);
        }
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<AtmosphereDetectorBlockEntity> getBlockEntityClass() {
        return AtmosphereDetectorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends AtmosphereDetectorBlockEntity> getBlockEntityType() {
        return RocketBlockEntities.ATMOSPHERE_DETECTOR.get();
    }
}
