package dev.devce.rocketnautics.content.physics;

import dev.devce.rocketnautics.api.FreeMotionEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Common 6DOF free-motion physics shared between client prediction and server movement.
 */
public final class FreeMotionPhysics {
    private static final Map<Integer, Vector3f> THRUST_STRENGTH = new ConcurrentHashMap<>();

    private FreeMotionPhysics() {
    }

    public static Vector3f getThrustStrength(int id) {
        return THRUST_STRENGTH.getOrDefault(id, new Vector3f(0));
    }

    public static void putThrustStrength(int id, Vector3f thrustStrength) {
        THRUST_STRENGTH.put(id, thrustStrength);
    }

    public static boolean apply6DOFPhysics(Vector3f motion, LivingEntity e) {
        if (!(e instanceof Player p)) return false;

        if (p.onClimbable()) return false;

        if (!(e instanceof FreeMotionEntity fme)) return false;
        if (!fme.is6DOFEnabled()) return false;

        Level l = p.level();
        if (!l.getFluidState(p.blockPosition()).isEmpty()) {
            fme.setAmbulant(false);
            return false;
        }

        float maxDampenerAcceleration = fme.isAmbulant() ? fme.getDampenerForce() * fme.getMovementAcceleration() : 0.0f;
        Vector3f velocity = e.getDeltaMovement().toVector3f();

        float dragXZ = 0.91f;
        float dragY = 0.98f;
        Vector3f environmentalForceMultiplier = new Vector3f(dragXZ, dragY, dragXZ);

        if (!p.shouldDiscardFriction() && e.onGround()) {
            float friction = l.getBlockState(e.getBlockPosBelowThatAffectsMyMovement()).getFriction(l, e.getBlockPosBelowThatAffectsMyMovement(), e);
            environmentalForceMultiplier.sub(new Vector3f(friction));
        }

        Vector3f gravity = new Vector3f(0, -(float) p.getGravity(), 0);

        velocity.mul(environmentalForceMultiplier);
        if (!p.getAbilities().flying) {
            velocity.add(gravity);
            velocity.y += Math.clamp(maxDampenerAcceleration, 0, (float) p.getGravity());
        }

        Quaternionf orientation = new Quaternionf(fme.getOrientation());

        Vector3f acceleration = orientation.transform(motion.mul(-1));
        acceleration.mul(fme.isAmbulant() ? fme.getMovementAcceleration() : 0.0f);

        Vector3f movementDampenerAcceleration = new Vector3f(
                -Math.clamp(Math.abs(velocity.x), 0, maxDampenerAcceleration) * Math.signum(velocity.x),
                -Math.clamp(Math.abs(velocity.y), 0, maxDampenerAcceleration) * Math.signum(velocity.y),
                -Math.clamp(Math.abs(velocity.z), 0, maxDampenerAcceleration) * Math.signum(velocity.z)
        ).mul(0.05f);

        velocity.add(movementDampenerAcceleration);
        velocity.add(acceleration);

        e.setDeltaMovement(new Vec3(velocity));
        e.move(MoverType.SELF, new Vec3(velocity));

        e.fallDistance = 0;

        if (!l.isClientSide && (e.horizontalCollision || e.verticalCollision)) {
            float speed = velocity.length();

            if (speed > 0.3f) {
                e.playSound((speed * 10) > 4 ? e.getFallSounds().big() : e.getFallSounds().small(), 1.0f, 1.0f);
                e.hurt(
                        e.damageSources().flyIntoWall(),
                        speed * 10.0f
                );
            }
        }

        e.setSwimming(true);
        e.calculateEntityAnimation(false);

        float maxThrust = maxDampenerAcceleration + fme.getMovementAcceleration();
        Vector3f thrust = new Vector3f(acceleration).add(movementDampenerAcceleration).sub(gravity);
        Vector3f thrustStrength = maxThrust > 0 ? new Vector3f(thrust).div(maxThrust) : new Vector3f(0);

        THRUST_STRENGTH.put(e.getId(), thrustStrength);

        return true;
    }
}
