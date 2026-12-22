package dev.devce.rocketnautics.content.blocks.landing_pad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-dimension SavedData registry of active Landing Pads.
 * Allows orbital descents to lock onto and descend directly over a registered Landing Pad.
 */
public class LandingPadRegistry extends SavedData {

    private static final String DATA_NAME = "rocketnautics_landing_pads";
    private final Map<BlockPos, String> pads = new LinkedHashMap<>();

    public static LandingPadRegistry get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(LandingPadRegistry::new, LandingPadRegistry::load),
                DATA_NAME
        );
    }

    public void register(BlockPos pos, String name) {
        String clean = (name == null || name.isBlank()) ? ("Pad " + pos.getX() + "," + pos.getZ()) : name.trim();
        BlockPos key = pos.immutable();
        String prev = pads.put(key, clean);
        if (!clean.equals(prev)) {
            setDirty();
        }
    }

    public void unregister(BlockPos pos) {
        if (pads.remove(pos) != null) {
            setDirty();
        }
    }

    public Map<BlockPos, String> getPads() {
        return Collections.unmodifiableMap(pads);
    }

    @Nullable
    public BlockPos findNearest(double x, double z, double maxHorizontalRange) {
        return findNearestInMap(pads, x, z, maxHorizontalRange);
    }

    @Nullable
    public static BlockPos findNearestInMap(Map<BlockPos, String> map, double x, double z, double maxHorizontalRange) {
        BlockPos best = null;
        double bestDistSq = maxHorizontalRange * maxHorizontalRange;
        for (BlockPos pos : map.keySet()) {
            double dx = (pos.getX() + 0.5) - x;
            double dz = (pos.getZ() + 0.5) - z;
            double distSq = dx * dx + dz * dz;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                best = pos;
            }
        }
        return best;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, String> entry : pads.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putLong("Pos", entry.getKey().asLong());
            item.putString("Name", entry.getValue());
            list.add(item);
        }
        tag.put("Pads", list);
        return tag;
    }

    public static LandingPadRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        LandingPadRegistry reg = new LandingPadRegistry();
        ListTag list = tag.getList("Pads", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            if (!item.contains("Pos", Tag.TAG_LONG)) continue;
            BlockPos pos = BlockPos.of(item.getLong("Pos"));
            String name = item.getString("Name");
            String clean = (name == null || name.isBlank()) ? ("Pad " + pos.getX() + "," + pos.getZ()) : name.trim();
            reg.pads.putIfAbsent(pos, clean);
        }
        return reg;
    }
}
