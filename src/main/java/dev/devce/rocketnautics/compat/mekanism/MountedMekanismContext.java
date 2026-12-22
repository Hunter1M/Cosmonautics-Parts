package dev.devce.rocketnautics.compat.mekanism;

import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Minimal server-side context for a Mekanism block entity mounted on a Sable sub-level.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
public record MountedMekanismContext(
        ServerLevel level,
        SubLevel subLevel,
        UUID subLevelId,
        BlockPos localBlockPos,
        Vec3 localCenter,
        Vec3 globalCenter,
        BlockPos globalBlockPos
) {
}
