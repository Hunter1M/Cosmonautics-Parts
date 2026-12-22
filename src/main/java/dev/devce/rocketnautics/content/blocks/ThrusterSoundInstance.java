package dev.devce.rocketnautics.content.blocks;

import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ThrusterSoundInstance extends AbstractTickableSoundInstance {
    private final IThruster blockEntity;

    public ThrusterSoundInstance(IThruster blockEntity) {
        super(RocketSounds.ROCKET_THRUST.get(), SoundSource.BLOCKS,
                blockEntity.getLevel() != null ? blockEntity.getLevel().getRandom() : net.minecraft.util.RandomSource.create());
        this.blockEntity = blockEntity;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.5f;
        this.pitch = 1.0f;
        this.x = blockEntity.getBlockPos().getX() + 0.5f;
        this.y = blockEntity.getBlockPos().getY() + 0.5f;
        this.z = blockEntity.getBlockPos().getZ() + 0.5f;
    }

    @Override
    public void tick() {
        if (blockEntity.isRemoved() || !blockEntity.isActive()) {
            this.stop();
            return;
        }

        float normPower;
        com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour behaviour = blockEntity.getThrustPower();
        if (blockEntity instanceof CreativeThrusterBlockEntity) {
            normPower = behaviour != null ? behaviour.getValue() / 200.0f : 0.5f;
        } else if (blockEntity instanceof ThrusterMountBlockEntity tm) {
            float max = Math.max(1.0f, 200.0f * tm.getThrustModifier());
            normPower = behaviour != null ? behaviour.getValue() / max : 0.5f;
        } else if (blockEntity instanceof RocketThrusterBlockEntity) {
            normPower = behaviour != null ? behaviour.getValue() / 20.0f : 0.5f;
        } else if (blockEntity instanceof BoosterThrusterBlockEntity) {
            normPower = behaviour != null ? behaviour.getValue() / 20.0f : 0.5f;
        } else {
            normPower = Mth.clamp(blockEntity.getFlow(), 0.0f, 1.0f);
        }
        normPower = Mth.clamp(normPower, 0.0f, 1.0f);

        float targetVolume = Mth.clamp(0.4f + normPower * 0.6f, 0.05f, 1.5f);
        float targetPitch = Mth.clamp(0.7f + normPower * 0.5f, 0.5f, 2.0f);

        if (blockEntity instanceof RCSThrusterBlockEntity) {
            targetVolume *= 0.3f;
            targetPitch = Mth.clamp(targetPitch * 1.5f, 0.5f, 2.0f);
        }

        this.volume = Mth.lerp(0.05f, this.volume, targetVolume);
        this.pitch = Mth.lerp(0.05f, this.pitch, targetPitch);
        
        
        this.x = blockEntity.getBlockPos().getX() + 0.5f;
        this.y = blockEntity.getBlockPos().getY() + 0.5f;
        this.z = blockEntity.getBlockPos().getZ() + 0.5f;
    }

    public void stopSound() {
        this.stop();
    }
}
