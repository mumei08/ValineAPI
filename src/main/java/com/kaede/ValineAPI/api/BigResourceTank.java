package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.util.INBTSerializable;

abstract class BigResourceTank<K> implements BigTankHandler<K>, INBTSerializable<CompoundTag> {
    private static final String ID = "id";

    private final Optional<BigInteger> capacity;
    private final Runnable onChanged;
    private ValineStack<K> stack;

    BigResourceTank(Optional<BigInteger> capacity, Runnable onChanged) {
        this.capacity = Amounts.validateCapacity(capacity);
        this.onChanged = Objects.requireNonNull(onChanged, "onChanged");
    }

    @Override
    public final Optional<BigStack<K>> contents() {
        return contentsExact().filter(stored -> stored.amount().whole().signum() > 0)
              .map(stored -> new BigStack<>(stored.key(), stored.amount().whole()));
    }

    @Override
    public final Optional<ValineStack<K>> contentsExact() {
        return Optional.ofNullable(stack);
    }

    @Override
    public final Optional<BigInteger> capacity() {
        return capacity;
    }

    @Override
    public final BigInteger insert(K key, BigInteger amount, TransferAction action) {
        return insert(key, ValineAmount.of(amount), action, true).whole();
    }

    @Override
    public final ValineAmount insertExact(K key, ValineAmount amount, TransferAction action) {
        return insert(key, amount, action, false);
    }

    private ValineAmount insert(K key, ValineAmount amount, TransferAction action, boolean wholeOnly) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(action, "action");
        if (amount.isZero() || (stack != null && !stack.key().equals(key))) {
            return ValineAmount.ZERO;
        }
        ValineAmount stored = stack == null ? ValineAmount.ZERO : stack.amount();
        ValineAmount accepted = Amounts.accepted(capacity, stored, amount);
        if (wholeOnly) {
            accepted = ValineAmount.of(accepted.whole());
        }
        if (!accepted.isZero()) {
            ValineAmount total = stored.add(accepted);
            if (action == TransferAction.EXECUTE) {
                stack = new ValineStack<>(key, total);
                onChanged.run();
            }
        }
        return accepted;
    }

    @Override
    public final BigInteger extract(K key, BigInteger amount, TransferAction action) {
        return extract(key, ValineAmount.of(amount), action, true).whole();
    }

    @Override
    public final ValineAmount extractExact(K key, ValineAmount amount, TransferAction action) {
        return extract(key, amount, action, false);
    }

    private ValineAmount extract(K key, ValineAmount amount, TransferAction action, boolean wholeOnly) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(action, "action");
        if (amount.isZero() || stack == null || !stack.key().equals(key)) {
            return ValineAmount.ZERO;
        }
        ValineAmount moved = amount.min(stack.amount());
        if (wholeOnly) {
            moved = ValineAmount.of(moved.whole());
        }
        if (!moved.isZero() && action == TransferAction.EXECUTE) {
            ValineAmount remaining = stack.amount().subtract(moved);
            stack = remaining.isZero() ? null : new ValineStack<>(stack.key(), remaining);
            onChanged.run();
        }
        return moved;
    }

    @Override
    public final CompoundTag serializeNBT() {
        CompoundTag data = new CompoundTag();
        if (stack != null) {
            saveKey(data, stack.key());
            Amounts.write(data, stack.amount());
        }
        return data;
    }

    /** Restores saved contents without triggering the change listener. */
    @Override
    public final void deserializeNBT(CompoundTag data) {
        ValineAmount amount = Amounts.read(data, capacity);
        if (amount.isZero()) {
            if (data.contains(ID)) {
                throw new IllegalArgumentException("Saved resource is missing its amount");
            }
            stack = null;
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(data.getString(ID));
        if (!data.contains(ID, Tag.TAG_STRING) || id == null) {
            throw new IllegalArgumentException("Saved resource is missing a valid ID");
        }
        stack = new ValineStack<>(loadKey(data, id), amount);
    }

    static void saveId(CompoundTag data, ResourceLocation id) {
        data.putString(ID, id.toString());
    }

    abstract void saveKey(CompoundTag data, K key);

    abstract K loadKey(CompoundTag data, ResourceLocation id);
}
