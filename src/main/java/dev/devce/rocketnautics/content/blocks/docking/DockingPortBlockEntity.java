package dev.devce.rocketnautics.content.blocks.docking;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.registry.RocketBlocks;
import dev.devce.rocketnautics.registry.RocketSounds;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/**
 * Free-form Spacecraft Docking Port BlockEntity.
 * <p>
 * Adjacent coplanar Docking Port blocks facing the same direction automatically group
 * into a single Docking Ring (1x1, 2x2, 3x3 hollow walk-through, or custom shape).
 * The ring controller detects opposing rings on other Sable ships (or static world stations),
 * locks them rigidly with a Sable {@link FixedConstraintHandle}, and cleanly releases on
 * Redstone pulse, Shift+Right-Click, Wrench, or ComputerCraft command.
 */
public class DockingPortBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation, BlockEntitySubLevelActor {

    public static final int MAX_RING_BLOCKS = 64;
    public static final double MAGNETIC_CAPTURE_DISTANCE = 3.2;
    public static final double HARD_LOCK_DISTANCE = 0.75;
    public static final double CAPTURE_DISTANCE = MAGNETIC_CAPTURE_DISTANCE;
    public static final double OPPOSING_FACING_DOT = -0.75;
    public static final double HARD_LOCK_FACING_DOT = -0.96;
    public static final double HARD_LOCK_MAX_REL_SPEED = 2.0;
    public static final double HARD_LOCK_MAX_REL_ANG_SPEED = 1.0;
    /** 0.09-block clearance per side (0.18 total) keeps block colliders well clear of Rapier's contact margin even under heavy torque. */
    public static final double CENTROID_OUTWARD_OFFSET = 0.59;
    private static final int LOCK_RAMP_TICKS = 15;
    public static final int UNDOCK_COOLDOWN_TICKS = 60;
    private static final int BRIDGE_ENERGY_TRANSFER = 2000;
    private static final int BRIDGE_FLUID_TRANSFER = 250;

    private static final Set<DockingPortBlockEntity> ACTIVE_CONTROLLERS = ConcurrentHashMap.newKeySet();

    public static void clearAllControllers() {
        ACTIVE_CONTROLLERS.clear();
    }

    private BlockPos controllerPos = null;
    private int ringSize = 1;
    private boolean ringCapped = false;
    private Vector3d localCentroid = null;
    private final Set<BlockPos> ringMembers = new HashSet<>();
    private final Set<BlockPos> activeSealPositions = new HashSet<>();
    private int syncedSealCount = 0;
    private boolean sealObstructed = false;
    private boolean sealRefreshPending = false;
    private int ringScanCooldown = 0;
    private int searchCooldown = 0;

    private boolean docked = false;
    @Nullable
    private BlockPos partnerPos = null;
    @Nullable
    private UUID partnerSubLevelId = null;
    @Nullable
    private FixedConstraintHandle constraintHandle = null;
    private boolean lockRampActive = false;
    private double lockRampElapsed = 0.0;
    @Nullable
    private Vector3d lockAnchorALocal = null;
    @Nullable
    private Vector3d lockAnchorBLocal = null;
    @Nullable
    private Vector3d lockStartRelPosLocalB = null;
    @Nullable
    private Quaterniond lockStartRelOrient = null;
    @Nullable
    private Quaterniond lockTargetRelOrient = null;
    @Nullable
    private Vector3d dockAnchorLocal = null;
    @Nullable
    private Vector3d dockPartnerAnchorLocal = null;
    @Nullable
    private Quaterniond dockRelOrient = null;
    private int constraintRestoreFailures = 0;
    private int undockCooldown = 0;
    private int bridgeCooldown = 0;

    public DockingPortBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    private Vector3d getOrDefaultLocalCentroid() {
        if (localCentroid != null) return localCentroid;
        Direction f = getFacing();
        return new Vector3d(
                worldPosition.getX() + 0.5 + f.getStepX() * CENTROID_OUTWARD_OFFSET,
                worldPosition.getY() + 0.5 + f.getStepY() * CENTROID_OUTWARD_OFFSET,
                worldPosition.getZ() + 0.5 + f.getStepZ() * CENTROID_OUTWARD_OFFSET
        );
    }

    private static boolean isSameBody(@Nullable SubLevel a, @Nullable SubLevel b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.getUniqueId().equals(b.getUniqueId());
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide) {
            // Defer initial ring scan to first server tick so initialize() never performs world edits (L-51)
            ringScanCooldown = 20;
            if (isController()) {
                ACTIVE_CONTROLLERS.add(this);
            }
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        // Chunk unload/teardown: drop the runtime handle but keep the persisted dock state so it
        // can be rebuilt when the chunk loads again.
        discardConstraint();
        clearLockSmoother();
        ACTIVE_CONTROLLERS.remove(this);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        discardConstraint();
        clearLockSmoother();
        ACTIVE_CONTROLLERS.remove(this);
    }

    public void onPortRemoved() {
        DockingPortBlockEntity ctrl = getController();
        if (ctrl != null && ctrl.isDocked()) {
            ctrl.undock(false);
        }
        ACTIVE_CONTROLLERS.remove(this);
    }

    public void refreshRingNow() {
        if (level != null && !level.isClientSide) {
            ringScanCooldown = 0;
            scanRing();
        }
    }

    public void resetAfterAssemblyMove() {
        discardConstraint();
        clearLockSmoother();
        clearDockPose();
        constraintRestoreFailures = 0;
        docked = false;
        partnerPos = null;
        partnerSubLevelId = null;
        activeSealPositions.clear();
        ringMembers.clear();
        // Do not touch persisted seal positions here: they may point at plot coordinates that
        // belong to another sub-level in the destination level.
        if (level instanceof ServerLevel sl && sl.isLoaded(worldPosition)) {
            BlockState state = sl.getBlockState(worldPosition);
            if (state.getBlock() instanceof DockingPortBlock && state.hasProperty(DockingPortBlock.DOCKED)
                    && state.getValue(DockingPortBlock.DOCKED)) {
                sl.setBlock(worldPosition, state.setValue(DockingPortBlock.DOCKED, false),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
    }

    @Nullable
    private static ServerSubLevel containingSubLevel(ServerLevel level, BlockPos pos) {
        return Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel sub && !sub.isRemoved() ? sub : null;
    }

    @Nullable
    private static UUID containingSubLevelId(ServerLevel level, BlockPos pos) {
        ServerSubLevel sub = containingSubLevel(level, pos);
        return sub != null ? sub.getUniqueId() : null;
    }

    private static boolean isConstraintOwner(ServerLevel level, DockingPortBlockEntity a, DockingPortBlockEntity b) {
        ServerSubLevel subA = containingSubLevel(level, a.worldPosition);
        ServerSubLevel subB = containingSubLevel(level, b.worldPosition);
        if (subA != null && subB == null) return true;
        if (subA == null && subB != null) return false;
        if (subA == null) return false;
        return a.worldPosition.compareTo(b.worldPosition) <= 0;
    }

    private void discardConstraint() {
        if (constraintHandle != null) {
            if (constraintHandle.isValid()) {
                constraintHandle.remove();
            }
            constraintHandle = null;
        }
    }

    private void clearLockSmoother() {
        lockRampActive = false;
        lockRampElapsed = 0.0;
        lockAnchorALocal = null;
        lockAnchorBLocal = null;
        lockStartRelPosLocalB = null;
        lockStartRelOrient = null;
        lockTargetRelOrient = null;
    }

    private void clearDockPose() {
        dockAnchorLocal = null;
        dockPartnerAnchorLocal = null;
        dockRelOrient = null;
    }

    public boolean isController() {
        return controllerPos == null || controllerPos.equals(worldPosition);
    }

    @Nullable
    public DockingPortBlockEntity getController() {
        if (level == null) return isController() ? this : null;
        if (isController()) return this;
        if (level.isLoaded(controllerPos) && level.getBlockEntity(controllerPos) instanceof DockingPortBlockEntity be && !be.isRemoved()) {
            return be;
        }
        return null;
    }

    public int getRingSize() {
        return ringSize;
    }

    public boolean isDocked() {
        return docked;
    }

    public boolean ownsSealPos(BlockPos pos) {
        return docked && activeSealPositions.contains(pos);
    }

    /**
     * Returns all distinct {@link ServerSubLevel}s currently docked to {@code ship} in {@code level}.
     */
    public static List<ServerSubLevel> getDockedPartnerSubLevels(ServerLevel level, ServerSubLevel ship) {
        if (level == null || ship == null) return List.of();
        List<ServerSubLevel> partners = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        seen.add(ship.getUniqueId());
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        for (DockingPortBlockEntity ctrl : ACTIVE_CONTROLLERS) {
            if (ctrl.isRemoved() || ctrl.level != level || !ctrl.isDocked() || ctrl.partnerPos == null) continue;
            ServerSubLevel subA = containingSubLevel(level, ctrl.worldPosition);
            if (subA == null || !subA.getUniqueId().equals(ship.getUniqueId())) continue;
            ServerSubLevel subB = null;
            if (ctrl.partnerSubLevelId != null) {
                if (container != null && container.getSubLevel(ctrl.partnerSubLevelId) instanceof ServerSubLevel stored
                        && !stored.isRemoved()) {
                    subB = stored;
                }
            } else if (level.isLoaded(ctrl.partnerPos)) {
                subB = containingSubLevel(level, ctrl.partnerPos);
            }
            if (subB != null && !subB.getUniqueId().equals(ship.getUniqueId()) && seen.add(subB.getUniqueId())) {
                partners.add(subB);
            }
        }
        return partners;
    }

    /**
     * Detaches any docks that would be left behind by a transit warp (for example a ship docked to
     * a static world station) before the ship's sub-level group is moved to another dimension.
     */
    public static void releaseDocksLeavingGroup(ServerLevel level, Collection<ServerSubLevel> group) {
        if (level == null || group == null || group.isEmpty()) return;
        Set<UUID> groupIds = new HashSet<>();
        for (ServerSubLevel ship : group) {
            if (ship != null) groupIds.add(ship.getUniqueId());
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        Set<DockingPortBlockEntity> candidates = new java.util.LinkedHashSet<>();
        for (DockingPortBlockEntity ctrl : ACTIVE_CONTROLLERS) {
            if (ctrl.level == level && !ctrl.isRemoved() && ctrl.isDocked() && ctrl.partnerPos != null) {
                candidates.add(ctrl);
            }
        }
        // H-52: Also scan plot block entities in group in case a loaded docked controller hasn't scanned yet
        for (ServerSubLevel ship : group) {
            if (ship == null || ship.isRemoved() || ship.getPlot() == null) continue;
            for (var holder : ship.getPlot().getLoadedChunks()) {
                var chunk = holder.getChunk();
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof DockingPortBlockEntity port && !port.isRemoved() && port.isDocked() && port.partnerPos != null) {
                        candidates.add(port);
                    }
                }
            }
        }
        for (DockingPortBlockEntity ctrl : candidates) {
            ServerSubLevel own = containingSubLevel(level, ctrl.worldPosition);
            if (own == null || !groupIds.contains(own.getUniqueId())) continue;
            boolean partnerInGroup = false;
            if (ctrl.partnerSubLevelId != null && container != null) {
                SubLevel partner = container.getSubLevel(ctrl.partnerSubLevelId);
                partnerInGroup = partner instanceof ServerSubLevel ship && groupIds.contains(ship.getUniqueId());
            }
            if (!partnerInGroup) {
                ctrl.undock(false);
            }
        }
    }

    public Direction getFacing() {
        return getBlockState().getValue(DockingPortBlock.FACING);
    }

    private void scanRing() {
        if (level == null || level.isClientSide) return;
        Direction facing = getFacing();
        Direction.Axis axis = facing.getAxis();
        SubLevel originSub = Sable.HELPER.getContaining(level, worldPosition);

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        List<DockingPortBlockEntity> members = new ArrayList<>();
        boolean scanIncomplete = false;

        visited.add(worldPosition);
        queue.add(worldPosition);

        int[][] coplanarOffsets = {
                {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };

        while (!queue.isEmpty() && members.size() < MAX_RING_BLOCKS) {
            BlockPos cur = queue.poll();
            if (!level.isLoaded(cur)) {
                scanIncomplete = true;
                continue;
            }
            if (!isSameBody(Sable.HELPER.getContaining(level, cur), originSub)) continue;
            BlockEntity be = level.getBlockEntity(cur);
            if (!(be instanceof DockingPortBlockEntity port) || port.isRemoved()) continue;
            if (port.getFacing() != facing) continue;

            members.add(port);
            int curU = getPlaneU(cur, axis);
            int curV = getPlaneV(cur, axis);
            int planeConst = getAxisCoord(cur, axis);
            for (int[] off : coplanarOffsets) {
                BlockPos next = fromPlane(axis, planeConst, curU + off[0], curV + off[1]);
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }

        boolean capped = false;
        while (!queue.isEmpty() && !capped) {
            BlockPos extra = queue.poll();
            if (level.isLoaded(extra)
                    && isSameBody(Sable.HELPER.getContaining(level, extra), originSub)
                    && level.getBlockEntity(extra) instanceof DockingPortBlockEntity port
                    && !port.isRemoved()
                    && port.getFacing() == facing) {
                capped = true;
            }
        }

        if (members.isEmpty()) return;

        // Elect a deterministic controller unless the ring is already docked: keep the docked
        // controller so adding a port to the ring never strands the existing constraint/dock state.
        BlockPos minPos = members.get(0).worldPosition;
        DockingPortBlockEntity dockedMember = null;
        double sumX = 0, sumY = 0, sumZ = 0;
        for (DockingPortBlockEntity m : members) {
            BlockPos p = m.worldPosition;
            if (p.compareTo(minPos) < 0) minPos = p;
            if (m.docked && (dockedMember == null || p.compareTo(dockedMember.worldPosition) < 0)) {
                dockedMember = m;
            }
            sumX += p.getX() + 0.5;
            sumY += p.getY() + 0.5;
            sumZ += p.getZ() + 0.5;
        }
        BlockPos electedController = dockedMember != null ? dockedMember.worldPosition : minPos;

        Vector3d centroid = new Vector3d(
                sumX / members.size() + facing.getStepX() * CENTROID_OUTWARD_OFFSET,
                sumY / members.size() + facing.getStepY() * CENTROID_OUTWARD_OFFSET,
                sumZ / members.size() + facing.getStepZ() * CENTROID_OUTWARD_OFFSET
        );

        int size = members.size();
        Set<BlockPos> memberPosSet = new HashSet<>(size);
        for (DockingPortBlockEntity m : members) {
            memberPosSet.add(m.worldPosition.immutable());
        }
        for (DockingPortBlockEntity m : members) {
            boolean membershipChanged = !m.ringMembers.equals(memberPosSet);
            boolean centroidChanged = m.localCentroid == null || m.localCentroid.distanceSquared(centroid) > 1e-6;
            boolean changed = m.ringSize != size || m.ringCapped != capped || !electedController.equals(m.controllerPos)
                    || membershipChanged || centroidChanged;
            m.controllerPos = electedController;
            m.ringSize = size;
            m.ringCapped = capped;
            m.localCentroid = new Vector3d(centroid);
            m.ringMembers.clear();
            m.ringMembers.addAll(memberPosSet);
            if (m.worldPosition.equals(electedController)) {
                ACTIVE_CONTROLLERS.add(m);
                if (m.docked && membershipChanged && scanIncomplete) {
                    m.sealRefreshPending = true;
                }
                // During chunk streaming the plot can be partially loaded; do not rebuild seals
                // from a partial ring (that would temporarily erase the persisted seal layout).
                if (m.docked && (membershipChanged || m.sealRefreshPending) && !scanIncomplete && level instanceof ServerLevel sl) {
                    m.sealRefreshPending = false;
                    m.applyDockedVisualsAndSeal(sl, true);
                }
            } else {
                ACTIVE_CONTROLLERS.remove(m);
            }
            if (changed) {
                m.setChanged();
                m.sendData();
            }
        }
    }

    public Vector3d getWorldCentroid() {
        Vector3d out = new Vector3d(getOrDefaultLocalCentroid());
        if (level == null) return out;
        SubLevel sub = Sable.HELPER.getContaining(level, worldPosition);
        if (sub != null) {
            sub.logicalPose().transformPosition(out);
        }
        return out;
    }

    public Vector3d getWorldFacing() {
        Direction f = getFacing();
        Vector3d out = new Vector3d(f.getStepX(), f.getStepY(), f.getStepZ());
        if (level == null) return out;
        SubLevel sub = Sable.HELPER.getContaining(level, worldPosition);
        if (sub != null) {
            sub.logicalPose().orientation().transform(out);
        }
        return out.normalize();
    }

    public Quaterniondc getWorldOrientation() {
        if (level != null) {
            SubLevel sub = Sable.HELPER.getContaining(level, worldPosition);
            if (sub != null) {
                return sub.logicalPose().orientation();
            }
        }
        return new Quaterniond();
    }

    @Override
    public @Nullable Iterable<@NotNull SubLevel> sable$getConnectionDependencies() {
        if (!docked || partnerSubLevelId == null || level == null) {
            return null;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        SubLevel other = container.getSubLevel(partnerSubLevelId);
        if (other == null || other.isRemoved()) {
            return null;
        }
        return List.of(other);
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (level == null || level.isClientSide || !docked || !lockRampActive || !(level instanceof ServerLevel sl)) {
            return;
        }
        if (!isController() || partnerPos == null) {
            return;
        }
        if (!sl.isLoaded(partnerPos)
                || !(sl.getBlockEntity(partnerPos) instanceof DockingPortBlockEntity partner)
                || partner.isRemoved()
                || !partner.docked
                || partner.partnerPos == null
                || !partner.partnerPos.equals(worldPosition)) {
            return;
        }
        if (!isConstraintOwner(sl, this, partner)) {
            return;
        }

        // Drive the anchor/orientation ramp on physics substeps (Create: Simulated style) so the
        // constraint is refreshed in step with the solver instead of jumping once per game tick.
        lockRampElapsed += Math.max(0.0, timeStep);
        double duration = LOCK_RAMP_TICKS / 20.0;
        double progress = duration <= 0.0 ? 1.0 : Math.min(1.0, lockRampElapsed / duration);
        if (!applyDockConstraint(sl, partner, progress)) {
            return;
        }
        constraintRestoreFailures = 0;
        if (progress >= 1.0) {
            clearLockSmoother();
            setChanged();
        }
    }

    public static boolean isAlignedForDock(Vector3d posA, Vector3d dirA, Vector3d posB, Vector3d dirB) {
        if (posA.distanceSquared(posB) > MAGNETIC_CAPTURE_DISTANCE * MAGNETIC_CAPTURE_DISTANCE) return false;
        return dirA.dot(dirB) <= OPPOSING_FACING_DOT;
    }

    /**
     * Computes the exact block-aligned relative orientation (bodyB in bodyA's local frame)
     * that makes {@code facingB} strictly anti-parallel to {@code facingA}, snapped to the
     * nearest 90-degree roll increment relative to the current world orientations.
     */
    public static Quaterniond computeSnappedRelativeOrientation(
            Direction facingA, Quaterniondc worldOrientA,
            Direction facingB, Quaterniondc worldOrientB) {
        Vector3d fA = new Vector3d(facingA.getStepX(), facingA.getStepY(), facingA.getStepZ());
        Vector3d negFA = new Vector3d(-fA.x, -fA.y, -fA.z);
        Vector3d fB = new Vector3d(facingB.getStepX(), facingB.getStepY(), facingB.getStepZ());

        Quaterniond base = new Quaterniond();
        double dot = fB.dot(negFA);
        if (dot < -0.9999) {
            // fB == fA (180 degrees from -fA): rotate 180 deg around any orthogonal cardinal axis
            Vector3d ortho = Math.abs(fA.y) < 0.9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0);
            base.fromAxisAngleRad(ortho.x, ortho.y, ortho.z, Math.PI);
        } else if (dot < 0.9999) {
            base.rotationTo(fB, negFA);
        }

        Quaterniond currentRel = new Quaterniond(worldOrientA).conjugate().mul(worldOrientB).normalize();
        Quaterniond best = null;
        double bestScore = -1.0;

        for (int k = 0; k < 4; k++) {
            Quaterniond candidate = new Quaterniond()
                    .fromAxisAngleRad(fA.x, fA.y, fA.z, k * (Math.PI * 0.5))
                    .mul(base)
                    .normalize();
            double score = Math.abs(candidate.dot(currentRel));
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best != null ? best : base;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;

        if (++ringScanCooldown >= 20) {
            ringScanCooldown = 0;
            // H-53: Only controllers (or members whose controller is missing/unloaded) run the ring BFS
            if (isController() || controllerPos == null || getController() == null) {
                scanRing();
            }
        }

        if (!isController()) {
            if (docked) {
                undock(false);
            }
            // Propagate redstone undock trigger from any ring block to controller
            if (level.hasNeighborSignal(worldPosition)) {
                DockingPortBlockEntity ctrl = getController();
                if (ctrl != null && ctrl.isDocked()) {
                    ctrl.undock(true);
                }
            }
            return;
        }

        if (undockCooldown > 0) {
            undockCooldown--;
        }

        if (level.hasNeighborSignal(worldPosition)) {
            if (docked) {
                undock(true);
            }
            return;
        }

        if (docked) {
            tickDocked(sl);
            return;
        }

        if (undockCooldown > 0) {
            return;
        }

        // H-53: Throttle idle auto-dock discovery to every 4 ticks
        if (++searchCooldown < 4) {
            return;
        }
        searchCooldown = 0;

        tryAutoDock(sl);
    }

    private void tickDocked(ServerLevel sl) {
        if (partnerPos == null) {
            undock(false);
            return;
        }
        if (!sl.isLoaded(partnerPos)) {
            // The partner plot chunk is (re)loading. Keep the logical dock and persisted anchors
            // rather than dropping the connection while chunks stream in.
            return;
        }
        if (!(sl.getBlockEntity(partnerPos) instanceof DockingPortBlockEntity partner)
                || partner.isRemoved()
                || !partner.docked
                || partner.partnerPos == null
                || !partner.partnerPos.equals(worldPosition)) {
            undock(false);
            return;
        }

        // Rebuild constraints after world load, Sable physics recovery, or chunk reloads instead
        // of treating a missing runtime handle as proof that the dock is gone.
        if (isConstraintOwner(sl, this, partner)) {
            ensureDockConstraint(sl, partner);
        } else {
            partner.ensureDockConstraint(sl, this);
        }

        if (worldPosition.compareTo(partner.worldPosition) < 0 && ++bridgeCooldown >= 5) {
            bridgeCooldown = 0;
            bridgeResources(sl, partner);
        }
    }

    private void ensureDockConstraint(ServerLevel sl, DockingPortBlockEntity partner) {
        if (!docked || partnerPos == null || !isConstraintOwner(sl, this, partner)) {
            return;
        }
        if (lockRampActive) {
            if (constraintHandle != null && constraintHandle.isValid()) {
                return;
            }
            double duration = LOCK_RAMP_TICKS / 20.0;
            double progress = duration <= 0.0 ? 1.0 : Math.min(1.0, lockRampElapsed / duration);
            if (applyDockConstraint(sl, partner, progress)) {
                constraintRestoreFailures = 0;
            } else {
                noteConstraintFailure(sl, partner);
            }
            return;
        }
        if (constraintHandle != null && constraintHandle.isValid()) {
            constraintRestoreFailures = 0;
            return;
        }
        if (applyDockConstraint(sl, partner, 1.0)) {
            constraintRestoreFailures = 0;
            setChanged();
        } else {
            noteConstraintFailure(sl, partner);
        }
    }

    private void noteConstraintFailure(ServerLevel sl, DockingPortBlockEntity partner) {
        if (++constraintRestoreFailures >= 60) {
            constraintRestoreFailures = 0;
            RocketNautics.LOGGER.warn("[Cosmonautics] Releasing dock at {} after failing to restore its physics constraint.", worldPosition);
            undock(false);
        }
    }

    private void ensureSavedDockPose(ServerLevel sl, DockingPortBlockEntity partner) {
        if (dockAnchorLocal != null && dockPartnerAnchorLocal != null && dockRelOrient != null) {
            return;
        }
        if (!isConstraintOwner(sl, this, partner)) {
            return;
        }
        dockAnchorLocal = new Vector3d(getOrDefaultLocalCentroid());
        dockPartnerAnchorLocal = new Vector3d(partner.getOrDefaultLocalCentroid());
        dockRelOrient = computeSnappedRelativeOrientation(
                getFacing(), getWorldOrientation(), partner.getFacing(), partner.getWorldOrientation());
        setChanged();
    }

    private boolean applyDockConstraint(ServerLevel sl, DockingPortBlockEntity partner, double progress) {
        if (!isConstraintOwner(sl, this, partner)) {
            return false;
        }
        ServerSubLevel bodyA = containingSubLevel(sl, worldPosition);
        if (bodyA == null) {
            return false;
        }
        ServerSubLevel bodyB = containingSubLevel(sl, partner.worldPosition);
        if (bodyB != null && bodyA.getUniqueId().equals(bodyB.getUniqueId())) {
            return false;
        }

        // Backfill the persisted sub-level link for docks loaded from older saves.
        UUID expectedPartnerSubLevel = bodyB != null ? bodyB.getUniqueId() : null;
        if (!Objects.equals(partnerSubLevelId, expectedPartnerSubLevel)) {
            partnerSubLevelId = expectedPartnerSubLevel;
            setChanged();
        }
        if (!Objects.equals(partner.partnerSubLevelId, bodyA.getUniqueId())) {
            partner.partnerSubLevelId = bodyA.getUniqueId();
            partner.setChanged();
        }

        Vector3d anchorA;
        Vector3d anchorB;
        Quaterniondc orientation;
        if (lockRampActive && lockAnchorALocal != null && lockAnchorBLocal != null && lockStartRelPosLocalB != null
                && lockStartRelOrient != null && lockTargetRelOrient != null) {
            double t = Math.max(0.0, Math.min(1.0, progress));
            double lerpFactor = t * t;
            double rotLerp = Math.min(1.0, lerpFactor * 2.0);
            anchorA = new Vector3d(lockAnchorALocal);
            anchorB = new Vector3d(lockAnchorBLocal).fma(1.0 - lerpFactor, lockStartRelPosLocalB);
            orientation = new Quaterniond(lockStartRelOrient).slerp(lockTargetRelOrient, rotLerp).normalize();
        } else {
            ensureSavedDockPose(sl, partner);
            if (dockAnchorLocal == null || dockPartnerAnchorLocal == null || dockRelOrient == null) {
                return false;
            }
            anchorA = new Vector3d(dockAnchorLocal);
            anchorB = new Vector3d(dockPartnerAnchorLocal);
            orientation = new Quaterniond(dockRelOrient);
        }

        FixedConstraintConfiguration config = new FixedConstraintConfiguration(anchorA, anchorB, orientation);
        discardConstraint();
        FixedConstraintHandle handle;
        try {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
            if (container == null) {
                return false;
            }
            handle = container.physicsSystem().getPipeline().addConstraint(bodyA, bodyB, config);
        } catch (RuntimeException e) {
            if (constraintRestoreFailures == 0) {
                RocketNautics.LOGGER.warn("[Cosmonautics] Failed to create docking constraint at {}: {}", worldPosition, e.getMessage());
            }
            return false;
        }
        if (handle == null) {
            return false;
        }
        constraintHandle = handle;
        return true;
    }

    private void bridgeResources(ServerLevel sl, DockingPortBlockEntity partner) {
        // Equalize FE and fluid handlers adjacent to the docked controllers (one-way from fuller to emptier)
        List<IEnergyStorage> sideAEnergy = collectAdjacentEnergy(sl, this.worldPosition);
        List<IEnergyStorage> sideBEnergy = collectAdjacentEnergy(sl, partner.worldPosition);
        if (!sideAEnergy.isEmpty() && !sideBEnergy.isEmpty()) {
            bridgeEnergyBetween(sideAEnergy, sideBEnergy);
            bridgeEnergyBetween(sideBEnergy, sideAEnergy);
        }

        List<IFluidHandler> sideAFluid = collectAdjacentFluids(sl, this.worldPosition);
        List<IFluidHandler> sideBFluid = collectAdjacentFluids(sl, partner.worldPosition);
        if (!sideAFluid.isEmpty() && !sideBFluid.isEmpty()) {
            bridgeFluidBetween(sideAFluid, sideBFluid);
            bridgeFluidBetween(sideBFluid, sideAFluid);
        }
    }

    private static List<IEnergyStorage> collectAdjacentEnergy(ServerLevel sl, BlockPos center) {
        List<IEnergyStorage> out = new ArrayList<>();
        for (Direction dir : Direction.values()) {
            BlockPos adj = center.relative(dir);
            if (!sl.isLoaded(adj)) continue;
            if (sl.getBlockEntity(adj) instanceof DockingPortBlockEntity) continue;
            IEnergyStorage es = sl.getCapability(Capabilities.EnergyStorage.BLOCK, adj, dir.getOpposite());
            if (es != null) out.add(es);
        }
        return out;
    }

    private static void bridgeEnergyBetween(List<IEnergyStorage> sources, List<IEnergyStorage> targets) {
        int remaining = BRIDGE_ENERGY_TRANSFER;
        for (IEnergyStorage src : sources) {
            if (remaining <= 0 || !src.canExtract() || src.getMaxEnergyStored() <= 0) continue;
            double srcRatio = (double) src.getEnergyStored() / src.getMaxEnergyStored();
            for (IEnergyStorage dst : targets) {
                if (remaining <= 0 || !dst.canReceive() || dst.getMaxEnergyStored() <= 0) continue;
                double dstRatio = (double) dst.getEnergyStored() / dst.getMaxEnergyStored();
                if (srcRatio <= dstRatio + 0.02) continue;
                int simExtract = src.extractEnergy(remaining, true);
                if (simExtract <= 0) break;
                int accepted = dst.receiveEnergy(simExtract, false);
                if (accepted > 0) {
                    src.extractEnergy(accepted, false);
                    remaining -= accepted;
                }
            }
        }
    }

    private static List<IFluidHandler> collectAdjacentFluids(ServerLevel sl, BlockPos center) {
        List<IFluidHandler> out = new ArrayList<>();
        for (Direction dir : Direction.values()) {
            BlockPos adj = center.relative(dir);
            if (!sl.isLoaded(adj)) continue;
            if (sl.getBlockEntity(adj) instanceof DockingPortBlockEntity) continue;
            IFluidHandler fh = sl.getCapability(Capabilities.FluidHandler.BLOCK, adj, dir.getOpposite());
            if (fh != null) out.add(fh);
        }
        return out;
    }

    private static void bridgeFluidBetween(List<IFluidHandler> sources, List<IFluidHandler> targets) {
        int remaining = BRIDGE_FLUID_TRANSFER;
        for (IFluidHandler src : sources) {
            if (remaining <= 0) break;
            FluidStack simDrain = src.drain(remaining, IFluidHandler.FluidAction.SIMULATE);
            if (simDrain.isEmpty()) continue;
            int srcAmount = totalFluidAmount(src, simDrain);
            for (IFluidHandler dst : targets) {
                if (remaining <= 0) break;
                int dstAmount = totalFluidAmount(dst, simDrain);
                if (dstAmount >= srcAmount - 10) continue;
                int maxPush = Math.min(remaining, Math.max(1, (srcAmount - dstAmount) / 2));
                FluidStack toMove = src.drain(maxPush, IFluidHandler.FluidAction.SIMULATE);
                if (toMove.isEmpty()) break;
                int filled = dst.fill(toMove, IFluidHandler.FluidAction.EXECUTE);
                if (filled > 0) {
                    src.drain(filled, IFluidHandler.FluidAction.EXECUTE);
                    remaining -= filled;
                    srcAmount -= filled;
                }
            }
        }
    }

    private static int totalFluidAmount(IFluidHandler handler, FluidStack match) {
        int total = 0;
        for (int i = 0; i < handler.getTanks(); i++) {
            FluidStack s = handler.getFluidInTank(i);
            if (!s.isEmpty() && FluidStack.isSameFluidSameComponents(s, match)) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private void tryAutoDock(ServerLevel sl) {
        ServerSubLevel mySub = containingSubLevel(sl, worldPosition);
        Vector3d myPos = getWorldCentroid();
        Vector3d myDir = getWorldFacing();

        DockingPortBlockEntity bestPartner = null;
        ServerSubLevel bestPartnerSub = null;
        double bestDistSq = MAGNETIC_CAPTURE_DISTANCE * MAGNETIC_CAPTURE_DISTANCE;

        for (DockingPortBlockEntity other : ACTIVE_CONTROLLERS) {
            if (other == this || other.isRemoved() || other.level != sl) continue;
            if (!other.isController() || other.isDocked() || other.undockCooldown > 0) continue;

            // H-53: Cheap distance & facing check BEFORE expensive redstone / Sable body-pair queries
            Vector3d otherPos = other.getWorldCentroid();
            double distSq = myPos.distanceSquared(otherPos);
            if (distSq > bestDistSq) continue;
            if (myDir.dot(other.getWorldFacing()) > OPPOSING_FACING_DOT) continue;

            if (sl.hasNeighborSignal(other.worldPosition)) continue;

            ServerSubLevel otherSub = containingSubLevel(sl, other.worldPosition);
            if (isSameBody(mySub, otherSub)) continue; // Must be two distinct bodies (ship-ship or ship-world)
            if (mySub == null && otherSub == null) continue;
            if (isBodyPairAlreadyDocked(sl, mySub, otherSub)) continue; // One rigid constraint per body pair

            bestDistSq = distSq;
            bestPartner = other;
            bestPartnerSub = otherSub;
        }

        if (bestPartner == null) return;

        // Avoid double-applying magnetic forces from both controllers in the same tick
        if (worldPosition.compareTo(bestPartner.worldPosition) > 0) return;

        engageMagneticOrLock(sl, mySub, bestPartner, bestPartnerSub);
    }

    private static boolean isBodyPairAlreadyDocked(ServerLevel level, @Nullable ServerSubLevel a, @Nullable ServerSubLevel b) {
        UUID idA = a != null ? a.getUniqueId() : null;
        UUID idB = b != null ? b.getUniqueId() : null;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        for (DockingPortBlockEntity ctrl : ACTIVE_CONTROLLERS) {
            if (ctrl.level != level || ctrl.isRemoved() || !ctrl.isDocked() || ctrl.partnerPos == null) continue;
            UUID ownId = containingSubLevelId(level, ctrl.worldPosition);
            UUID partnerId = null;
            if (ctrl.partnerSubLevelId != null) {
                if (container == null || !(container.getSubLevel(ctrl.partnerSubLevelId) instanceof SubLevel other)) {
                    continue;
                }
                partnerId = other.getUniqueId();
            } else {
                if (!level.isLoaded(ctrl.partnerPos)) continue;
                partnerId = containingSubLevelId(level, ctrl.partnerPos);
            }
            if (sameBodyPair(idA, idB, ownId, partnerId)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameBodyPair(@Nullable UUID a, @Nullable UUID b, @Nullable UUID x, @Nullable UUID y) {
        return (Objects.equals(a, x) && Objects.equals(b, y))
                || (Objects.equals(a, y) && Objects.equals(b, x));
    }

    private void engageMagneticOrLock(ServerLevel sl, @Nullable ServerSubLevel mySub, DockingPortBlockEntity other, @Nullable ServerSubLevel otherSub) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
        if (container == null) return;

        ServerSubLevel bodyA = mySub != null ? mySub : otherSub;
        ServerSubLevel bodyB = mySub != null ? otherSub : mySub;
        DockingPortBlockEntity portA = mySub != null ? this : other;
        DockingPortBlockEntity portB = mySub != null ? other : this;
        if (bodyA == null) return;

        RigidBodyHandle handleA = container.physicsSystem().getPhysicsHandle(bodyA);
        RigidBodyHandle handleB = bodyB != null ? container.physicsSystem().getPhysicsHandle(bodyB) : null;
        if (handleA == null || !handleA.isValid()) return;
        if (bodyB != null && (handleB == null || !handleB.isValid())) return;

        Vector3d posA = portA.getWorldCentroid();
        Vector3d posB = portB.getWorldCentroid();
        Vector3d dirA = portA.getWorldFacing();
        Vector3d dirB = portB.getWorldFacing();

        double dist = posA.distance(posB);
        if (dist > MAGNETIC_CAPTURE_DISTANCE) return;
        double facingDot = dirA.dot(dirB);
        if (facingDot > OPPOSING_FACING_DOT) return;

        Vector3d velA = handleA.getLinearVelocity(new Vector3d());
        Vector3d angA = handleA.getAngularVelocity(new Vector3d());
        Vector3d velB = handleB != null ? handleB.getLinearVelocity(new Vector3d()) : new Vector3d();
        Vector3d angB = handleB != null ? handleB.getAngularVelocity(new Vector3d()) : new Vector3d();

        Vector3d relVel = new Vector3d(velB).sub(velA);
        Vector3d relAng = new Vector3d(angB).sub(angA);

        Quaterniondc orientA = portA.getWorldOrientation();
        Quaterniondc orientB = portB.getWorldOrientation();
        Quaterniond snappedRel = computeSnappedRelativeOrientation(portA.getFacing(), orientA, portB.getFacing(), orientB);

        // Stage 2: hard lock once closely aligned and slow enough. The fixed constraint starts
        // with zero positional error at the current pose, then ramps its anchors/orientation
        // from that pose to the exact snapped docking pose during physics ticks.
        if (dist <= HARD_LOCK_DISTANCE
                && facingDot <= HARD_LOCK_FACING_DOT
                && relVel.length() <= HARD_LOCK_MAX_REL_SPEED
                && relAng.length() <= HARD_LOCK_MAX_REL_ANG_SPEED) {
            applyRelativeVelocityChange(handleA, handleB, bodyA, bodyB, container,
                    new Vector3d(relVel).mul(-0.85),
                    new Vector3d(relAng).mul(-0.85));

            Vector3d relPosLocalB = new Vector3d(posA).sub(posB);
            orientB.transformInverse(relPosLocalB);
            Quaterniond startRelOrient = new Quaterniond(orientA).conjugate().mul(orientB).normalize();

            portA.dockAnchorLocal = new Vector3d(portA.getOrDefaultLocalCentroid());
            portA.dockPartnerAnchorLocal = new Vector3d(portB.getOrDefaultLocalCentroid());
            portA.dockRelOrient = new Quaterniond(snappedRel);
            portA.lockAnchorALocal = new Vector3d(portA.dockAnchorLocal);
            portA.lockAnchorBLocal = new Vector3d(portA.dockPartnerAnchorLocal);
            portA.lockStartRelPosLocalB = relPosLocalB;
            portA.lockStartRelOrient = startRelOrient;
            portA.lockTargetRelOrient = new Quaterniond(snappedRel);
            portA.lockRampElapsed = 0.0;
            portA.lockRampActive = true;
            portA.constraintRestoreFailures = 0;

            if (!portA.applyDockConstraint(sl, portB, 0.0)) {
                portA.clearLockSmoother();
                portA.clearDockPose();
                return;
            }

            portA.partnerPos = portB.worldPosition;
            portA.partnerSubLevelId = containingSubLevelId(sl, portB.worldPosition);
            portA.docked = true;
            portA.applyDockedVisualsAndSeal(sl, true);
            portA.setChanged();
            portA.sendData();

            portB.partnerPos = portA.worldPosition;
            portB.partnerSubLevelId = containingSubLevelId(sl, portA.worldPosition);
            portB.docked = true;
            portB.applyDockedVisualsAndSeal(sl, true);
            portB.setChanged();
            portB.sendData();

            sl.playSound(null, portA.worldPosition, RocketSounds.GRAVITY_HUM.get(), SoundSource.BLOCKS, 0.8f, 1.2f);
            return;
        }

        // Stage 1: gentle mass-aware damped magnetic alignment pull + torque toward the exact
        // snapped lock pose.
        Vector3d posErr = new Vector3d(posA).sub(posB); // Pull B toward A
        if (posErr.lengthSquared() < 0.02 * 0.02) {
            posErr.zero();
        }
        Vector3d desiredRelVel = clampLength(new Vector3d(posErr).mul(1.1), 1.4);
        Vector3d dv = clampLength(new Vector3d(desiredRelVel).sub(relVel).mul(0.18), 0.25);

        // Compute shortest-arc angular error from current orientB to target orientB = orientA * snappedRel
        Quaterniond targetOrientB = new Quaterniond(orientA).mul(snappedRel).normalize();
        Quaterniond qErr = new Quaterniond(targetOrientB).mul(new Quaterniond(orientB).conjugate()).normalize();
        if (qErr.w < 0.0) {
            qErr.set(-qErr.x, -qErr.y, -qErr.z, -qErr.w);
        }
        double sinHalf = Math.sqrt(qErr.x * qErr.x + qErr.y * qErr.y + qErr.z * qErr.z);
        Vector3d angErr = new Vector3d();
        if (sinHalf > 1e-5) {
            double angle = 2.0 * Math.atan2(sinHalf, qErr.w);
            if (angle > 0.02) {
                angErr.set(qErr.x / sinHalf, qErr.y / sinHalf, qErr.z / sinHalf).mul(angle);
            }
        }

        Vector3d desiredRelAng = clampLength(new Vector3d(angErr).mul(1.4), 0.9);
        Vector3d dw = clampLength(new Vector3d(desiredRelAng).sub(relAng).mul(0.22), 0.18);

        applyRelativeVelocityChange(handleA, handleB, bodyA, bodyB, container, dv, dw);
    }

    private static double inverseMass(@Nullable ServerSubLevel body) {
        if (body == null || body.isRemoved()) return 0.0;
        MassData data = body.getMassTracker();
        return data != null && !data.isInvalid() ? data.getInverseMass() : 0.0;
    }

    private static double angularInverseMass(@Nullable ServerSubLevel body, Vector3d axisWorld) {
        if (body == null || body.isRemoved() || axisWorld.lengthSquared() < 1e-12) return 0.0;
        MassData data = body.getMassTracker();
        if (data == null || data.isInvalid()) return 0.0;
        Vector3d localAxis = new Vector3d(axisWorld).normalize();
        body.logicalPose().orientation().transformInverse(localAxis);
        Vector3d inverse = data.getInverseInertiaTensor().transform(localAxis, new Vector3d());
        return Math.max(0.0, inverse.dot(localAxis));
    }

    private static void applyRelativeVelocityChange(
            RigidBodyHandle handleA,
            @Nullable RigidBodyHandle handleB,
            @Nullable ServerSubLevel bodyA,
            @Nullable ServerSubLevel bodyB,
            ServerSubLevelContainer container,
            Vector3d dvForB,
            Vector3d dwForB) {
        double invMassA = inverseMass(bodyA);
        double invMassB = inverseMass(bodyB);
        double massSum = invMassA + invMassB;
        if (massSum > 1e-9) {
            double shareA = invMassA / massSum;
            double shareB = invMassB / massSum;
            handleA.addLinearAndAngularVelocity(new Vector3d(dvForB).mul(-shareA), new Vector3d());
            if (handleB != null) {
                handleB.addLinearAndAngularVelocity(new Vector3d(dvForB).mul(shareB), new Vector3d());
            }
        }
        double invAngA = angularInverseMass(bodyA, dwForB);
        double invAngB = angularInverseMass(bodyB, dwForB);
        double angularSum = invAngA + invAngB;
        if (angularSum > 1e-9) {
            double shareA = invAngA / angularSum;
            double shareB = invAngB / angularSum;
            handleA.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(dwForB).mul(-shareA));
            if (handleB != null) {
                handleB.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(dwForB).mul(shareB));
            }
        }
        if (bodyA != null) {
            container.physicsSystem().getPipeline().wakeUp(bodyA);
        }
        if (bodyB != null) {
            container.physicsSystem().getPipeline().wakeUp(bodyB);
        }
    }

    private static Vector3d clampLength(Vector3d v, double maxLen) {
        double lenSq = v.lengthSquared();
        if (lenSq > maxLen * maxLen && lenSq > 1e-12) {
            v.mul(maxLen / Math.sqrt(lenSq));
        }
        return v;
    }

    public void undock(boolean playSound) {
        discardConstraint();
        clearLockSmoother();
        clearDockPose();
        constraintRestoreFailures = 0;
        BlockPos oldPartner = partnerPos;
        partnerPos = null;
        partnerSubLevelId = null;
        docked = false;
        undockCooldown = UNDOCK_COOLDOWN_TICKS;
        if (level instanceof ServerLevel sl) {
            applyDockedVisualsAndSeal(sl, false);
        }
        setChanged();
        sendData();

        // Gentle push-off impulse so docked ships separate cleanly without scraping
        if (playSound && level instanceof ServerLevel sl) {
            applyUndockPushOff(sl, this);
        }

        if (level != null && oldPartner != null
                && level.isLoaded(oldPartner)
                && level.getBlockEntity(oldPartner) instanceof DockingPortBlockEntity other && !other.isRemoved()) {
            other.discardConstraint();
            other.clearLockSmoother();
            other.clearDockPose();
            other.constraintRestoreFailures = 0;
            other.partnerPos = null;
            other.partnerSubLevelId = null;
            other.docked = false;
            other.undockCooldown = UNDOCK_COOLDOWN_TICKS;
            if (level instanceof ServerLevel sl) {
                other.applyDockedVisualsAndSeal(sl, false);
            }
            other.setChanged();
            other.sendData();
            if (playSound && level instanceof ServerLevel sl) {
                applyUndockPushOff(sl, other);
            }
        }

        if (playSound && level != null) {
            level.playSound(null, worldPosition, RocketSounds.AIR_HISS.get(), SoundSource.BLOCKS, 0.7f, 1.0f);
        }
    }

    private static void applyUndockPushOff(ServerLevel sl, DockingPortBlockEntity port) {
        if (!(Sable.HELPER.getContaining(sl, port.worldPosition) instanceof ServerSubLevel ssl)) return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
        if (container == null) return;
        RigidBodyHandle handle = container.physicsSystem().getPhysicsHandle(ssl);
        if (handle != null && handle.isValid()) {
            Vector3d pushDir = port.getWorldFacing().mul(-0.35);
            handle.addLinearAndAngularVelocity(pushDir, new Vector3d());
            container.physicsSystem().getPipeline().wakeUp(ssl);
        }
    }

    /**
     * Updates the extended visual docking collar ({@link DockingPortBlock#DOCKED}) on all ring members
     * and places/removes invisible walk-through {@link DockingSealBlock}s inside the enclosed hollow
     * interior of the ring so both Ad Astra Oxygen Distributors and Cosmonautics cabin checks seal cleanly.
     */
    private void applyDockedVisualsAndSeal(ServerLevel sl, boolean nowDocked) {
        if (ringMembers.isEmpty()) {
            ringMembers.add(worldPosition.immutable());
        }
        // 1. Update DOCKED blockstate on every port in the ring
        for (BlockPos memberPos : ringMembers) {
            if (!sl.isLoaded(memberPos)) continue;
            BlockState st = sl.getBlockState(memberPos);
            if (st.getBlock() instanceof DockingPortBlock && st.hasProperty(DockingPortBlock.DOCKED)
                    && st.getValue(DockingPortBlock.DOCKED) != nowDocked) {
                sl.setBlock(memberPos, st.setValue(DockingPortBlock.DOCKED, nowDocked), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }

        if (!nowDocked || ringMembers.size() < 2) {
            // Clear all seals when undocked or single 1x1 port
            if (!activeSealPositions.isEmpty()) {
                for (BlockPos sealPos : new ArrayList<>(activeSealPositions)) {
                    if (sl.isLoaded(sealPos) && sl.getBlockState(sealPos).getBlock() instanceof DockingSealBlock) {
                        sl.setBlock(sealPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
                    }
                }
                activeSealPositions.clear();
            }
            return; // 1x1 single port has no enclosed hollow interior
        }

        // 2. 2D coplanar flood-fill inside the ring's padded bounding box to find enclosed interior air cells.
        // Include both DockingPortBlocks and any airtight hull blocks in the ring plane so + frames,
        // U-shaped doorway arches on hull floors, and 3x3/5x5 rings all seal reliably.
        Direction.Axis normalAxis = getFacing().getAxis();
        int minU = Integer.MAX_VALUE, maxU = Integer.MIN_VALUE;
        int minV = Integer.MAX_VALUE, maxV = Integer.MIN_VALUE;
        int planeConst = getAxisCoord(worldPosition, normalAxis);

        Set<Long> frame2D = new HashSet<>();
        for (BlockPos p : ringMembers) {
            int u = getPlaneU(p, normalAxis);
            int v = getPlaneV(p, normalAxis);
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
            frame2D.add(pack2D(u, v));
        }

        if ((maxU - minU) > 16 || (maxV - minV) > 16) {
            return;
        }

        // Expand bounding box by 1 in all coplanar directions to catch hull floor/corner blocks framing the opening
        int scanMinU = minU - 1, scanMaxU = maxU + 1;
        int scanMinV = minV - 1, scanMaxV = maxV + 1;
        for (int u = scanMinU; u <= scanMaxU; u++) {
            for (int v = scanMinV; v <= scanMaxV; v++) {
                long key = pack2D(u, v);
                if (frame2D.contains(key)) continue;
                BlockPos cell = fromPlane(normalAxis, planeConst, u, v);
                if (!sl.isLoaded(cell)) continue;
                BlockState st = sl.getBlockState(cell);
                if (!(st.getBlock() instanceof DockingSealBlock)
                        && dev.devce.rocketnautics.content.items.SealDetectorItem.isAirtightBlock(sl, cell)) {
                    frame2D.add(key);
                }
            }
        }

        int padMinU = scanMinU - 1, padMaxU = scanMaxU + 1;
        int padMinV = scanMinV - 1, padMaxV = scanMaxV + 1;

        Set<Long> outside = new HashSet<>();
        Queue<long[]> q = new ArrayDeque<>();
        long startKey = pack2D(padMinU, padMinV);
        outside.add(startKey);
        q.add(new long[]{padMinU, padMinV});

        int[][] dirs2D = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            long[] cur = q.poll();
            int cu = (int) cur[0];
            int cv = (int) cur[1];
            for (int[] d : dirs2D) {
                int nu = cu + d[0];
                int nv = cv + d[1];
                if (nu < padMinU || nu > padMaxU || nv < padMinV || nv > padMaxV) continue;
                long key = pack2D(nu, nv);
                if (frame2D.contains(key) || !outside.add(key)) continue;
                q.add(new long[]{nu, nv});
            }
        }

        sealObstructed = false;
        Set<BlockPos> desiredSeals = new HashSet<>();
        for (int u = scanMinU; u <= scanMaxU; u++) {
            for (int v = scanMinV; v <= scanMaxV; v++) {
                long key = pack2D(u, v);
                if (frame2D.contains(key) || outside.contains(key)) continue;
                BlockPos cell = fromPlane(normalAxis, planeConst, u, v);
                if (!sl.isLoaded(cell)) continue;
                BlockState existing = sl.getBlockState(cell);
                if (existing.isAir() || existing.getBlock() instanceof DockingSealBlock) {
                    desiredSeals.add(cell.immutable());
                } else {
                    // Non-air, non-airtight block (e.g. torch/slab/sign) inside the ring plane leaves a leak
                    sealObstructed = true;
                }
            }
        }
        // L-51 / H-53: Diff-update seals instead of clearing and re-placing unchanged seals
        for (BlockPos oldSeal : new ArrayList<>(activeSealPositions)) {
            if (!desiredSeals.contains(oldSeal)) {
                if (sl.isLoaded(oldSeal) && sl.getBlockState(oldSeal).getBlock() instanceof DockingSealBlock) {
                    sl.setBlock(oldSeal, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
                }
                activeSealPositions.remove(oldSeal);
            }
        }
        BlockState sealState = RocketBlocks.DOCKING_SEAL.getDefaultState();
        for (BlockPos newSeal : desiredSeals) {
            activeSealPositions.add(newSeal);
            if (!sl.getBlockState(newSeal).is(RocketBlocks.DOCKING_SEAL.get())) {
                sl.setBlock(newSeal, sealState, net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
        }
    }

    private static long pack2D(int u, int v) {
        return (((long) u) << 32) | (v & 0xFFFFFFFFL);
    }

    private static int getAxisCoord(BlockPos p, Direction.Axis axis) {
        return switch (axis) {
            case X -> p.getX();
            case Y -> p.getY();
            case Z -> p.getZ();
        };
    }

    private static int getPlaneU(BlockPos p, Direction.Axis normalAxis) {
        return switch (normalAxis) {
            case X -> p.getY();
            case Y -> p.getX();
            case Z -> p.getX();
        };
    }

    private static int getPlaneV(BlockPos p, Direction.Axis normalAxis) {
        return switch (normalAxis) {
            case X -> p.getZ();
            case Y -> p.getZ();
            case Z -> p.getY();
        };
    }

    private static BlockPos fromPlane(Direction.Axis normalAxis, int c, int u, int v) {
        return switch (normalAxis) {
            case X -> new BlockPos(c, u, v);
            case Y -> new BlockPos(u, c, v);
            case Z -> new BlockPos(u, v, c);
        };
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("Docked", docked);
        tag.putInt("RingSize", ringSize);
        tag.putBoolean("RingCapped", ringCapped);
        tag.putInt("SealCount", activeSealPositions.size());
        tag.putBoolean("SealObstructed", sealObstructed);
        if (localCentroid != null) {
            tag.putDouble("CentroidX", localCentroid.x);
            tag.putDouble("CentroidY", localCentroid.y);
            tag.putDouble("CentroidZ", localCentroid.z);
        }
        if (controllerPos != null) tag.putLong("ControllerPos", controllerPos.asLong());
        if (partnerPos != null) tag.putLong("PartnerPos", partnerPos.asLong());
        if (partnerSubLevelId != null) tag.putUUID("PartnerSubLevelId", partnerSubLevelId);
        if (!clientPacket && dockAnchorLocal != null && dockPartnerAnchorLocal != null && dockRelOrient != null) {
            CompoundTag pose = new CompoundTag();
            pose.putDouble("AnchorX", dockAnchorLocal.x);
            pose.putDouble("AnchorY", dockAnchorLocal.y);
            pose.putDouble("AnchorZ", dockAnchorLocal.z);
            pose.putDouble("PartnerAnchorX", dockPartnerAnchorLocal.x);
            pose.putDouble("PartnerAnchorY", dockPartnerAnchorLocal.y);
            pose.putDouble("PartnerAnchorZ", dockPartnerAnchorLocal.z);
            pose.putDouble("RelOrientX", dockRelOrient.x);
            pose.putDouble("RelOrientY", dockRelOrient.y);
            pose.putDouble("RelOrientZ", dockRelOrient.z);
            pose.putDouble("RelOrientW", dockRelOrient.w);
            tag.put("DockConstraint", pose);
        }
        if (!clientPacket && !activeSealPositions.isEmpty()) {
            long[] packed = activeSealPositions.stream().mapToLong(BlockPos::asLong).toArray();
            tag.putLongArray("SealPositions", packed);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        docked = tag.getBoolean("Docked");
        ringSize = Math.max(1, tag.getInt("RingSize"));
        ringCapped = tag.getBoolean("RingCapped");
        syncedSealCount = tag.getInt("SealCount");
        sealObstructed = tag.getBoolean("SealObstructed");
        if (tag.contains("CentroidX") && tag.contains("CentroidY") && tag.contains("CentroidZ")) {
            localCentroid = new Vector3d(tag.getDouble("CentroidX"), tag.getDouble("CentroidY"), tag.getDouble("CentroidZ"));
        } else {
            localCentroid = null;
        }
        controllerPos = tag.contains("ControllerPos") ? BlockPos.of(tag.getLong("ControllerPos")) : null;
        partnerPos = tag.contains("PartnerPos") ? BlockPos.of(tag.getLong("PartnerPos")) : null;
        partnerSubLevelId = tag.hasUUID("PartnerSubLevelId") ? tag.getUUID("PartnerSubLevelId") : null;
        if (!clientPacket) {
            activeSealPositions.clear();
            if (tag.contains("SealPositions")) {
                for (long l : tag.getLongArray("SealPositions")) {
                    activeSealPositions.add(BlockPos.of(l));
                }
            }
            clearDockPose();
            if (tag.contains("DockConstraint", CompoundTag.TAG_COMPOUND)) {
                CompoundTag pose = tag.getCompound("DockConstraint");
                if (pose.contains("AnchorX") && pose.contains("PartnerAnchorX") && pose.contains("RelOrientX")) {
                    dockAnchorLocal = new Vector3d(
                            pose.getDouble("AnchorX"), pose.getDouble("AnchorY"), pose.getDouble("AnchorZ"));
                    dockPartnerAnchorLocal = new Vector3d(
                            pose.getDouble("PartnerAnchorX"), pose.getDouble("PartnerAnchorY"), pose.getDouble("PartnerAnchorZ"));
                    dockRelOrient = new Quaterniond(
                            pose.getDouble("RelOrientX"), pose.getDouble("RelOrientY"),
                            pose.getDouble("RelOrientZ"), pose.getDouble("RelOrientW")).normalize();
                }
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        DockingPortBlockEntity ctrl = getController();
        boolean isDockedNow = ctrl != null && ctrl.isDocked();
        int size = ctrl != null ? ctrl.getRingSize() : ringSize;
        boolean isCapped = ctrl != null ? ctrl.ringCapped : ringCapped;

        tooltip.add(Component.literal("    ")
                .append(Component.translatable("block.rocketnautics.docking_port").withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("  Status: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(isDockedNow ? "DOCKED" : "READY")
                        .withStyle(isDockedNow ? ChatFormatting.GREEN : ChatFormatting.AQUA)));
        tooltip.add(Component.literal("  Ring Size: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(size + " blocks (Free-Form)").withStyle(ChatFormatting.WHITE)));
        if (isCapped) {
            tooltip.add(Component.literal("  Warning: Ring capped at " + MAX_RING_BLOCKS + " blocks")
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (isDockedNow) {
            int sealCount = ctrl != null
                    ? Math.max(ctrl.activeSealPositions.size(), ctrl.syncedSealCount)
                    : Math.max(activeSealPositions.size(), syncedSealCount);
            boolean obstructed = ctrl != null ? ctrl.sealObstructed : sealObstructed;
            tooltip.add(Component.literal("  Airlock Seal: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(obstructed
                            ? "OBSTRUCTED (non-airtight block in doorway)"
                            : (sealCount > 0 ? "SEALED (" + sealCount + " airlock cells)" : "SOLID CLAMP"))
                            .withStyle(obstructed ? ChatFormatting.YELLOW : ChatFormatting.GREEN)));
            tooltip.add(Component.literal("  Shift+Click, Wrench, or Redstone to undock").withStyle(ChatFormatting.DARK_GRAY));
        }
        return true;
    }
}
