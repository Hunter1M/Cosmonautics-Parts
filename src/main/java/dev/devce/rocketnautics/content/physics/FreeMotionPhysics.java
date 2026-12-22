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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Common 6DOF free-motion physics shared between client prediction and server movement.
 */
public final class FreeMotionPhysics {
    private static final Map<UUID, Vector3f> CLIENT_THRUST_STRENGTH = new ConcurrentHashMap<>();
    private static final Map<UUID, Vector3f> SERVER_THRUST_STRENGTH = new ConcurrentHashMap<>();
    private static final Map<Integer, UUID> ID_TO_UUID = new ConcurrentHashMap<>();

    private FreeMotionPhysics() {
    }

    public static Vector3f getThrustStrength(UUID uuid) {
        return getThrustStrength(true, uuid);
    }

    public static Vector3f getThrustStrength(boolean clientSide, UUID uuid) {
        if (uuid == null) return new Vector3f(0);
        return (clientSide ? CLIENT_THRUST_STRENGTH : SERVER_THRUST_STRENGTH).getOrDefault(uuid, new Vector3f(0));
    }

    public static Vector3f getThrustStrength(int id) {
        UUID uuid = ID_TO_UUID.get(id);
        return uuid != null ? getThrustStrength(true, uuid) : new Vector3f(0);
    }

    public static Vector3f getThrustStrength(boolean clientSide, int id) {
        UUID uuid = ID_TO_UUID.get(id);
        return uuid != null ? getThrustStrength(clientSide, uuid) : new Vector3f(0);
    }

    public static void putThrustStrength(UUID uuid, Vector3f thrustStrength) {
        if (uuid != null && thrustStrength != null) {
            CLIENT_THRUST_STRENGTH.put(uuid, new Vector3f(thrustStrength));
        }
    }

    public static void putThrustStrength(int id, Vector3f thrustStrength) {
        UUID uuid = ID_TO_UUID.get(id);
        if (uuid != null && thrustStrength != null) {
            CLIENT_THRUST_STRENGTH.put(uuid, new Vector3f(thrustStrength));
        }
    }

    public static void removeEntity(UUID uuid) {
        if (uuid != null) {
            CLIENT_THRUST_STRENGTH.remove(uuid);
            SERVER_THRUST_STRENGTH.remove(uuid);
        }
    }

    public static void removeEntity(int id) {
        UUID uuid = ID_TO_UUID.remove(id);
        if (uuid != null) {
            removeEntity(uuid);
        }
    }

    public static void clearClient() {
        CLIENT_THRUST_STRENGTH.clear();
        ID_TO_UUID.clear();
    }

    public static void clearServer() {
        SERVER_THRUST_STRENGTH.clear();
    }

    public static boolean apply6DOFPhysics(Vector3f motion, LivingEntity e) {
        if (!(e instanceof Player p)) return false;
        if (p.onClimbable()) return false;
        if (!(e instanceof FreeMotionEntity fme)) return false;
        if (!fme.is6DOFEnabled()) return false;

        Level l = p.level();
        if (!l.getFluidState(p.blockPosition()).isEmpty()) {
            // Gracefully hand off to vanilla swim physics: clear residual thrust vector & reset orientation
            fme.setAmbulant(false);
            fme.setOrientation(new Quaternionf());
            (l.isClientSide ? CLIENT_THRUST_STRENGTH : SERVER_THRUST_STRENGTH).remove(e.getUUID());
            return false;
        }

        float maxDampenerAcceleration = fme.isAmbulant() ? fme.getDampenerForce() * fme.getMovementAcceleration() : 0.0f;
        Vector3f velocity = e.getDeltaMovement().toVector3f();

        float dragXZ = 0.91f;
        float dragY = 0.98f;
        if (!p.shouldDiscardFriction() && e.onGround()) {
            float friction = l.getBlockState(e.getBlockPosBelowThatAffectsMyMovement())
                    .getFriction(l, e.getBlockPosBelowThatAffectsMyMovement(), e);
            dragXZ *= Math.clamp(friction, 0.0f, 1.0f);
        }
        Vector3f environmentalForceMultiplier = new Vector3f(dragXZ, dragY, dragXZ);

        Vector3f gravity = new Vector3f(0, -(float) p.getGravity(), 0);

        velocity.mul(environmentalForceMultiplier);
        if (!p.getAbilities().flying) {
            velocity.add(gravity);
            velocity.y += Math.clamp(maxDampenerAcceleration, 0, (float) p.getGravity());
        }

        Quaternionf orientation = new Quaternionf(fme.getOrientation());

        // Copy motion so caller's vector is never mutated
        Vector3f acceleration = orientation.transform(new Vector3f(motion).mul(-1.0f));
        acceleration.mul(fme.isAmbulant() ? fme.getMovementAcceleration() : 0.0f);

        Vector3f movementDampenerAcceleration = new Vector3f(
                -Math.clamp(Math.abs(velocity.x), 0, maxDampenerAcceleration) * Math.signum(velocity.x),
                -Math.clamp(Math.abs(velocity.y), 0, maxDampenerAcceleration) * Math.signum(velocity.y),
                -Math.clamp(Math.abs(velocity.z), 0, maxDampenerAcceleration) * Math.signum(velocity.z)
        ).mul(0.05f);

        velocity.add(movementDampenerAcceleration);
        velocity.add(acceleration);

        Vec3 preMove = new Vec3(velocity);
        e.setDeltaMovement(preMove);
        e.move(MoverType.SELF, preMove);
        Vec3 postMove = e.getDeltaMovement();

        e.fallDistance = 0;

        if (!l.isClientSide && (e.horizontalCollision || e.verticalCollision)) {
            // Compute impact from actual normal deceleration instead of tangential sliding speed
            double dx = e.horizontalCollision ? Math.abs(preMove.x - postMove.x) : 0.0;
            double dy = e.verticalCollision ? Math.abs(preMove.y - postMove.y) : 0.0;
            double dz = e.horizontalCollision ? Math.abs(preMove.z - postMove.z) : 0.0;
            float impactSpeed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (impactSpeed > 0.3f) {
                e.playSound((impactSpeed * 10) > 4 ? e.getFallSounds().big() : e.getFallSounds().small(), 1.0f, 1.0f);
                e.hurt(
                        e.damageSources().flyIntoWall(),
                        impactSpeed * 10.0f
                );
            }
        }

        e.calculateEntityAnimation(false);

        Vector3f thrustStrength;
        if (!fme.isAmbulant()) {
            thrustStrength = new Vector3f(0);
        } else {
            float maxThrust = maxDampenerAcceleration + fme.getMovementAcceleration();
            Vector3f thrust = new Vector3f(acceleration).add(movementDampenerAcceleration).sub(gravity);
            thrustStrength = maxThrust > 0 ? new Vector3f(thrust).div(maxThrust) : new Vector3f(0);
        }

        ID_TO_UUID.put(e.getId(), e.getUUID());
        (l.isClientSide ? CLIENT_THRUST_STRENGTH : SERVER_THRUST_STRENGTH).put(e.getUUID(), thrustStrength);

        return true;
    }
}
