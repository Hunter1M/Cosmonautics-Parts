package dev.devce.rocketnautics.content.sputnik.node;

import dev.devce.rocketnautics.api.peripherals.IPeripheral;
import dev.devce.rocketnautics.api.peripherals.PeripheralRegistry;
import dev.devce.rocketnautics.content.blocks.SputnikBlockEntity;
import dev.ryanhcode.sable.Sable;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Resolves Sputnik actuator peripherals scoped to the same Sable sublevel (or within
 * 64 blocks on the same main level) to prevent cross-ship remote griefing.
 * Kept in its own class so {@link SputnikNodeRegistry} can be loaded in pure-Java unit tests.
 */
final class SputnikPeripheralScope {
    private static final double MAX_STATIONARY_ACTUATOR_RANGE_SQR = 64.0 * 64.0;

    private SputnikPeripheralScope() {
    }

    static IPeripheral find(SputnikBlockEntity sputnik, int id) {
        if (sputnik == null || sputnik.getLevel() == null || id <= 0) return null;
        var level = sputnik.getLevel();
        IPeripheral peripheral = PeripheralRegistry.getPeripheralById(level, id);
        if (peripheral == null) return null;
        if (peripheral instanceof BlockEntity targetBe) {
            if (targetBe.isRemoved() || targetBe.getLevel() != level) return null;
            var mySub = Sable.HELPER.getContaining(level, sputnik.getBlockPos());
            var targetSub = Sable.HELPER.getContaining(level, targetBe.getBlockPos());
            if (mySub != null) {
                if (targetSub == null || !mySub.getUniqueId().equals(targetSub.getUniqueId())) {
                    return null;
                }
            } else {
                if (targetSub != null) return null;
                if (sputnik.getBlockPos().distSqr(targetBe.getBlockPos()) > MAX_STATIONARY_ACTUATOR_RANGE_SQR) {
                    return null;
                }
            }
        }
        return peripheral;
    }
}
