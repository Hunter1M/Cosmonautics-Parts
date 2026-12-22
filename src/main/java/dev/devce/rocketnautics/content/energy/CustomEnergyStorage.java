package dev.devce.rocketnautics.content.energy;

import net.neoforged.neoforge.energy.EnergyStorage;
import org.jetbrains.annotations.Nullable;

public class CustomEnergyStorage extends EnergyStorage {

    @Nullable
    private final Runnable onChanged;

    public CustomEnergyStorage(int capacity) {
        this(capacity, capacity, capacity, null);
    }

    public CustomEnergyStorage(int capacity, int maxTransfer) {
        this(capacity, maxTransfer, maxTransfer, null);
    }

    public CustomEnergyStorage(int capacity, int maxReceive, int maxExtract) {
        this(capacity, maxReceive, maxExtract, null);
    }

    public CustomEnergyStorage(int capacity, int maxReceive, int maxExtract, @Nullable Runnable onChanged) {
        super(Math.max(0, capacity), Math.max(0, maxReceive), Math.max(0, maxExtract));
        this.onChanged = onChanged;
    }

    private void notifyChanged() {
        if (onChanged != null) {
            onChanged.run();
        }
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        int received = super.receiveEnergy(toReceive, simulate);
        if (!simulate && received > 0) {
            notifyChanged();
        }
        return received;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        int extracted = super.extractEnergy(toExtract, simulate);
        if (!simulate && extracted > 0) {
            notifyChanged();
        }
        return extracted;
    }

    public void setEnergy(int energy) {
        int clamped = Math.max(0, Math.min(energy, Math.max(0, this.capacity)));
        if (clamped != this.energy) {
            this.energy = clamped;
            notifyChanged();
        }
    }

    public void setCapacity(int capacity) {
        this.capacity = Math.max(0, capacity);
        int clamped = Math.max(0, Math.min(this.energy, this.capacity));
        if (clamped != this.energy) {
            this.energy = clamped;
            notifyChanged();
        }
    }

    public void setMaxReceive(int maxReceive) {
        this.maxReceive = Math.max(0, maxReceive);
    }

    public void setMaxExtract(int maxExtract) {
        this.maxExtract = Math.max(0, maxExtract);
    }

    public int generateEnergyInternal(int amount) {
        if (amount <= 0) return 0;
        int received = Math.min(Math.max(0, this.capacity - this.energy), amount);
        if (received > 0) {
            this.energy += received;
            notifyChanged();
        }
        return received;
    }

    public int extractEnergyInternal(int amount) {
        if (amount <= 0) return 0;
        int extracted = Math.min(Math.max(0, this.energy), amount);
        if (extracted > 0) {
            this.energy -= extracted;
            notifyChanged();
        }
        return extracted;
    }
}
