package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.util.INBTSerializable;

/** Storage for VE, including all fractional FE. */
public final class BigEnergyStorage implements BigEnergyHandler, INBTSerializable<CompoundTag> {
    private final Optional<BigInteger> capacity;
    private final Runnable onChanged;
    private ValineAmount stored = ValineAmount.ZERO;

    public BigEnergyStorage() {
        this(Optional.empty(), () -> {});
    }

    /** Pass an empty capacity for memory-limited storage and a listener such as BlockEntity::setChanged. */
    public BigEnergyStorage(Optional<BigInteger> capacity, Runnable onChanged) {
        this.capacity = Amounts.validateCapacity(capacity);
        this.onChanged = Objects.requireNonNull(onChanged, "onChanged");
    }

    @Override
    public BigInteger stored() {
        return stored.whole();
    }

    @Override
    public ValineAmount storedExact() {
        return stored;
    }

    @Override
    public Optional<BigInteger> capacity() {
        return capacity;
    }

    @Override
    public BigInteger insert(BigInteger amount, TransferAction action) {
        return insert(ValineAmount.of(amount), action, true).whole();
    }

    @Override
    public ValineAmount insertExact(ValineAmount amount, TransferAction action) {
        return insert(amount, action, false);
    }

    private ValineAmount insert(ValineAmount amount, TransferAction action, boolean wholeOnly) {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(action, "action");
        ValineAmount accepted = Amounts.accepted(capacity, stored, amount);
        if (wholeOnly) {
            accepted = ValineAmount.of(accepted.whole());
        }
        if (!accepted.isZero()) {
            ValineAmount total = stored.add(accepted);
            if (action == TransferAction.EXECUTE) {
                stored = total;
                onChanged.run();
            }
        }
        return accepted;
    }

    @Override
    public BigInteger extract(BigInteger amount, TransferAction action) {
        return extract(ValineAmount.of(amount), action, true).whole();
    }

    @Override
    public ValineAmount extractExact(ValineAmount amount, TransferAction action) {
        return extract(amount, action, false);
    }

    private ValineAmount extract(ValineAmount amount, TransferAction action, boolean wholeOnly) {
        Objects.requireNonNull(action, "action");
        ValineAmount moved = amount.min(stored);
        if (wholeOnly) {
            moved = ValineAmount.of(moved.whole());
        }
        if (!moved.isZero() && action == TransferAction.EXECUTE) {
            stored = stored.subtract(moved);
            onChanged.run();
        }
        return moved;
    }

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag data = new CompoundTag();
        Amounts.write(data, stored);
        return data;
    }

    /** Restores saved contents without triggering the change listener. */
    @Override
    public void deserializeNBT(CompoundTag data) {
        stored = Amounts.read(data, capacity);
    }
}
