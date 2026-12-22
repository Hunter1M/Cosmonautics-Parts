package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.RocketNauticsClient;
import dev.devce.rocketnautics.api.FreeMotionEntity;
import dev.devce.rocketnautics.content.physics.FreeMotionPhysics;
import dev.devce.rocketnautics.network.FreeMotionPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static net.minecraft.util.Mth.approach;

@EventBusSubscriber(modid = RocketNautics.MODID, value = Dist.CLIENT)
public class FreeMotionHandler {
    private static float rollVelocity = 0.0f;
    private static float currentRoll = 0.0f;

    private static final float ROLL_ACCELERATION = 240.0f; // deg/sec2
    private static final float MAX_ROLL_SPEED = 180.0f; // deg/sec
    private static final float ROLL_DAMPING = 4.0f;

    public static Vector3f getThrustStrength(int id) {
        return FreeMotionPhysics.getThrustStrength(id);
    }

    public static void putThrustStrength(int id, Vector3f thrustStrength) {
        FreeMotionPhysics.putThrustStrength(id, thrustStrength);
    }

    @SubscribeEvent
    public static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            dev.devce.rocketnautics.client.render.JetpackLayer.clearTransforms();
            FreeMotionPhysics.clearClient();
            currentRoll = 0.0f;
            rollVelocity = 0.0f;
        }
    }

    @SubscribeEvent
    public static void onRender(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;

        if (player == null || mc.isPaused()) return;

        FreeMotionEntity fme = (FreeMotionEntity) player;

        if (!fme.is6DOFEnabled() || !player.level().getFluidState(player.blockPosition()).isEmpty()) {
            currentRoll = 0.0f;
            rollVelocity = 0.0f;

            return;
        }

        Quaternionf quat = fme.getOrientation();

        DeltaTracker dTracker = event.getPartialTick();
        float dTime = dTracker.getRealtimeDeltaTicks() / 20.0f;

        quat.rotateZ((float) Math.toRadians(-currentRoll));

        if (Math.abs(rollVelocity) > 0.001f) {
            currentRoll += rollVelocity * dTime;
        }

        quat.rotateZ((float) Math.toRadians(currentRoll));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null) return;
        if (!player.level().getFluidState(player.blockPosition()).isEmpty()) return;

        FreeMotionEntity fme = (FreeMotionEntity) player;
        if (!fme.is6DOFEnabled()) {
            if (player.isSwimming() && player.level().getFluidState(player.blockPosition()).isEmpty()) {
                player.setSwimming(false);
                player.setPose(net.minecraft.world.entity.Pose.STANDING);
            }
            return;
        }

        if (!fme.isAmbulant()) return;

        Quaternionf quat = new Quaternionf(fme.getOrientation());
        Vector3f thrust = getThrustStrength(player.getId());

        PacketDistributor.sendToServer(new FreeMotionPayload(quat, player.getDeltaMovement().toVector3f(), thrust));

        float dTime = 1.0f / 20.0f;

        float rollInput = 0.0f;

        if (RocketNauticsClient.JETPACK_ROLL_LEFT.isDown()) rollInput += 1.0f;
        if (RocketNauticsClient.JETPACK_ROLL_RIGHT.isDown()) rollInput -= 1.0f;

        rollVelocity = Math.clamp(
                rollVelocity + rollInput * ROLL_ACCELERATION * dTime,
                -MAX_ROLL_SPEED,
                MAX_ROLL_SPEED
        );

        if (rollInput == 0) {
            rollVelocity = approach(
                    rollVelocity,
                    0.0f,
                    ROLL_DAMPING * 100.0f * dTime
            );
        }

        float vertical = 0.0f;

        if (mc.options.keyJump.isDown()) vertical += 1.0f;
        if (mc.options.keyShift.isDown()) vertical -= 1.0f;

        Vector3f motion = new Vector3f(0, vertical, 0);
        motion = quat.transform(motion);

        if (Math.abs(vertical) != 0 ) player.addDeltaMovement(new Vec3(motion).normalize().scale(0.02f));

        // Emit jetpack / leg thruster flame particles once per client tick, strictly for worn slots
        boolean hasJetpack = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem() instanceof dev.devce.rocketnautics.content.items.JetpackItem;
        boolean hasLegThrusters = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS).getItem() instanceof dev.devce.rocketnautics.content.items.LegThrustersItem;
        if (hasJetpack || hasLegThrusters) {
            emitJetpackFlames(player, thrust, hasJetpack, hasLegThrusters);
        }
    }

    private static void emitJetpackFlames(Player player, Vector3f thrustStrength, boolean hasJetpack, boolean hasLegThrusters) {
        if (thrustStrength.lengthSquared() < 0.001f) return;

        Vector3f common_velocity = new Vector3f(0.0f, 2.0f, 1.0f);

        if (hasJetpack) {
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.BODY, new Vector3f(0, 11, 8), new Vector3f(0.0f, 2.0f, 4.0f), 3.0f, thrustStrength, 2.0f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.BODY, new Vector3f(0, 6, -6), new Vector3f(0.0f, 0.0f, -2.0f), 3.0f, thrustStrength, 2.0f, player);

            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.BODY, new Vector3f(6, 2.5f, 3.5f), new Vector3f(1.5f, 0.0f, 0.0f), 0.75f, thrustStrength, 0.75f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.BODY, new Vector3f(-6, 2.5f, 3.5f), new Vector3f(-1.5f, 0.0f, 0.0f), 0.75f, thrustStrength, 0.75f, player);

            Vector3f arm_origin = new Vector3f(-0.5f, 8.0f, 5.0f);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.RIGHT_ARM, new Vector3f(arm_origin), common_velocity, 1.0f, thrustStrength, 1.0f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.LEFT_ARM, new Vector3f(arm_origin).mul(-1, 1, 1), common_velocity, 1.0f, thrustStrength, 1.0f, player);
        }

        if (hasLegThrusters) {
            Vector3f leg_down_main_origin = new Vector3f(0, 12, 5);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.RIGHT_LEG, new Vector3f(leg_down_main_origin), common_velocity, 2.0f, thrustStrength, 1.5f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.LEFT_LEG, new Vector3f(leg_down_main_origin).mul(-1, 1, 1), common_velocity, 2.0f, thrustStrength, 1.5f, player);

            Vector3f leg_up_main_origin = new Vector3f(0, 3, 4);
            Vector3f leg_up_main_velocity = new Vector3f(common_velocity).mul(1, -1, 1);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.RIGHT_LEG, new Vector3f(leg_up_main_origin), leg_up_main_velocity, 1.0f, thrustStrength, 1.0f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.LEFT_LEG, new Vector3f(leg_up_main_origin).mul(-1, 1, 1), leg_up_main_velocity, 1.0f, thrustStrength, 1.0f, player);

            Vector3f leg_sides_main_origin = new Vector3f(-4.75f, 8f, 0.0f);
            Vector3f leg_sides_main_velocity = new Vector3f(-1.0f, 2.0f, 0.0f);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.RIGHT_LEG, new Vector3f(leg_sides_main_origin), leg_sides_main_velocity, 1.0f, thrustStrength, 1.0f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.LEFT_LEG, new Vector3f(leg_sides_main_origin).mul(-1, 1, 1), new Vector3f(leg_sides_main_velocity).mul(-1, 1, 1), 1.0f, thrustStrength, 1.0f, player);

            Vector3f leg_forward_aux_origin = new Vector3f(-3f, 3f, -3f);
            Vector3f leg_forward_aux_velocity = new Vector3f(0.0f, 0.0f, -1.0f);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.RIGHT_LEG, new Vector3f(leg_forward_aux_origin), leg_forward_aux_velocity, 0.75f, thrustStrength, 0.75f, player);
            spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.LEFT_LEG, new Vector3f(leg_forward_aux_origin).mul(-1, 1, 1), leg_forward_aux_velocity, 0.75f, thrustStrength, 0.75f, player);
        }
    }

    private static final Vector3f SCRATCH_LOCAL_TAIL = new Vector3f();
    private static final Vector3f SCRATCH_DELTA = new Vector3f();
    private static final Vector3f SCRATCH_DIR = new Vector3f();
    private static final Vector3f SCRATCH_THRUST_NORM = new Vector3f();
    private static final Vector3f SCRATCH_FP_OFFSET = new Vector3f();
    private static final Vector3f SCRATCH_FLAME_COLOR = new Vector3f(0.1f, 1.0f, 1.0f);

    private static void spawnJetpackFlame(dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart anchor, Vector3f originLocal, Vector3f velocityLocal, float maxThrust, Vector3f thrust, float scale, Player player) {
        Vector3f origin = dev.devce.rocketnautics.client.render.JetpackLayer.modelPart2worldSpace(player, anchor, originLocal);
        Vector3f tail = null;
        if (origin != null) {
            SCRATCH_LOCAL_TAIL.set(originLocal).add(velocityLocal);
            tail = dev.devce.rocketnautics.client.render.JetpackLayer.modelPart2worldSpace(player, anchor, SCRATCH_LOCAL_TAIL);
        }

        if (origin == null || tail == null) {
            // First-person fallback when the local player model isn't rendered
            if (anchor != dev.devce.rocketnautics.client.render.JetpackLayer.JetpackModelPart.BODY) return;
            Quaternionf q = player instanceof FreeMotionEntity fme ? fme.getOrientation() : new Quaternionf();
            SCRATCH_FP_OFFSET.set(originLocal.x / 16.0f, -originLocal.y / 16.0f, -originLocal.z / 16.0f);
            q.transform(SCRATCH_FP_OFFSET);
            origin = new Vector3f(
                    (float) player.getX() + SCRATCH_FP_OFFSET.x,
                    (float) (player.getY() + player.getBbHeight() * 0.65) + SCRATCH_FP_OFFSET.y,
                    (float) player.getZ() + SCRATCH_FP_OFFSET.z);
            SCRATCH_DELTA.set(velocityLocal.x / 16.0f, -velocityLocal.y / 16.0f, -velocityLocal.z / 16.0f);
            q.transform(SCRATCH_DELTA);
        } else {
            SCRATCH_DELTA.set(tail).sub(origin);
        }

        if (SCRATCH_DELTA.lengthSquared() < 1e-6f) return;
        SCRATCH_DIR.set(SCRATCH_DELTA).mul(-1.0f).normalize();

        SCRATCH_THRUST_NORM.set(thrust);
        if (SCRATCH_THRUST_NORM.lengthSquared() > 1e-6f) {
            SCRATCH_THRUST_NORM.normalize();
        }
        float thrustStrength = (SCRATCH_DIR.dot(SCRATCH_THRUST_NORM) + 1.0f) * 0.5f;

        SCRATCH_DELTA.mul(maxThrust * thrustStrength * 0.5f);

        if (thrustStrength > 0.1f) {
            player.level().addParticle(
                    new dev.devce.rocketnautics.content.particles.JetpackFlameParticle.JetpackFlameParticleOptions(SCRATCH_FLAME_COLOR, scale * thrustStrength, 3),
                    origin.x, origin.y, origin.z,
                    SCRATCH_DELTA.x, SCRATCH_DELTA.y, SCRATCH_DELTA.z
            );
        }
    }
    public static boolean apply6DOFPhysics(Vector3f motion, LivingEntity e) {
        return FreeMotionPhysics.apply6DOFPhysics(motion, e);
    }
}
