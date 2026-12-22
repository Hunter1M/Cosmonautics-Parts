package dev.devce.rocketnautics.content.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class EngineNozzleBlockEntity extends BlockEntity {
    /** Server-authoritative heat value, 0.0–2.5 */
    public float heat = 0.0f;
    /** Client-only smoothed heat used by the renderer for interpolation */
    public float smoothedHeat = 0.0f;

    private int syncCooldown = 0;
    private float lastSyncedHeat = 0.0f;
    private net.minecraft.world.phys.AABB cachedRenderBox = null;

    public EngineNozzleBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, EngineNozzleBlockEntity be) {
        if (!level.isClientSide) {
            Direction facing = state.getValue(EngineNozzleBlock.FACING);
            BlockPos mountPos = pos.relative(facing.getOpposite(), 2);

            boolean isThrusting = false;
            float heatModifier = 1.0f;
            int nozzleType = state.getValue(EngineNozzleBlock.NOZZLE_TYPE);

            if (level.isLoaded(mountPos) && level.getBlockEntity(mountPos) instanceof ThrusterMountBlockEntity mount) {
                isThrusting = mount.isThrusting;
                heatModifier = mount.getHeatModifier();
                float maxLimit = 200 * mount.getThrustModifier();
                float throttle = maxLimit > 0 ? Math.clamp(mount.thrustLimit.getValue() / maxLimit, 0.0f, 1.0f) : 0f;
                heatModifier *= throttle;
            }

            float prevHeat = be.heat;
            if (isThrusting) {
                be.heat = Math.min(2.5f, be.heat + 0.006f * heatModifier);
            } else {
                be.heat = Math.max(0.0f, be.heat - 0.008f);
            }

            if (Math.abs(be.heat - prevHeat) > 1e-5f) {
                be.setChanged();
            }

            // Copper nozzles overheat and explode
            if (nozzleType == 1 && be.heat > 1.0f) {
                if (level.random.nextFloat() < (be.heat - 1.0f) * 0.05f) {
                    level.destroyBlock(pos, true);
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                            net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
                    return;
                }
            }

            // Sync heat only when changed meaningfully
            be.syncCooldown--;
            if (be.syncCooldown <= 0 && Math.abs(be.heat - be.lastSyncedHeat) > 0.005f) {
                be.syncCooldown = 5;
                be.lastSyncedHeat = be.heat;
                level.sendBlockUpdated(pos, state, state, 2);
            } else if (be.syncCooldown < 0) {
                be.syncCooldown = 5;
            }
        } else {
            // Smooth the heat value on the client for butter-smooth rendering
            be.smoothedHeat = be.smoothedHeat + (be.heat - be.smoothedHeat) * 0.15f;
            dev.devce.rocketnautics.client.render.ExhaustClientRenderer.tickClientThruster(be);
        }
    }

    // ── Sync: send heat value to clients via block update packet ──────────────

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Heat", heat);
        return tag;
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookup) {
        if (pkt.getTag() != null && pkt.getTag().contains("Heat")) {
            heat = pkt.getTag().getFloat("Heat");
        }
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("Heat", heat);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        heat = tag.getFloat("Heat");
        smoothedHeat = heat; // Avoid jump on load
    }

    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        if (cachedRenderBox == null) {
            cachedRenderBox = new net.minecraft.world.phys.AABB(this.worldPosition).inflate(10.0);
        }
        return cachedRenderBox;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) {
            dev.devce.rocketnautics.client.render.ExhaustClientRenderer.removePlume(level, getBlockPos());
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            dev.devce.rocketnautics.client.render.ExhaustClientRenderer.removePlume(level, getBlockPos());
        }
    }
}
