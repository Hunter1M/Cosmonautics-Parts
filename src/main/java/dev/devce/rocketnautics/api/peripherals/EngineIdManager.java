package dev.devce.rocketnautics.api.peripherals;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

public class EngineIdManager extends SavedData {
    public static final String ID = "rocketnautics_engine_ids";
    private int nextId = 1;

    public static EngineIdManager getInstance(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getChunkSource().getDataStorage().computeIfAbsent(
            new Factory<>(EngineIdManager::new, EngineIdManager::load, null), ID
        );
    }

    public EngineIdManager() {}

    public synchronized int getNextId() {
        if (nextId < 1) {
            nextId = 1;
        }
        int id = nextId++;
        setDirty();
        return id;
    }

    public synchronized void observeExistingId(int existingId) {
        if (existingId >= nextId) {
            nextId = existingId + 1;
            setDirty();
        }
    }

    public static int getNextPeripheralId(Level level) {
        if (level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (server != null) {
                return getInstance(server).getNextId();
            }
        }
        return 0;
    }

    public static void observePeripheralId(Level level, int existingId) {
        if (existingId > 0 && level instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            if (server != null) {
                getInstance(server).observeExistingId(existingId);
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("nextId", Math.max(1, nextId));
        return tag;
    }

    private static EngineIdManager load(CompoundTag tag, HolderLookup.Provider provider) {
        EngineIdManager manager = new EngineIdManager();
        manager.nextId = Math.max(1, tag.getInt("nextId"));
        return manager;
    }
}
