package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** A single tank for gases identified by namespaced IDs. */
public final class BigGasTank extends BigResourceTank<ResourceLocation> implements BigGasHandler {
    public BigGasTank() {
        this(Optional.empty(), () -> {});
    }

    /** Pass an empty capacity for memory-limited storage and a listener such as BlockEntity::setChanged. */
    public BigGasTank(Optional<BigInteger> capacity, Runnable onChanged) {
        super(capacity, onChanged);
    }

    @Override
    void saveKey(CompoundTag data, ResourceLocation key) {
        saveId(data, key);
    }

    @Override
    ResourceLocation loadKey(CompoundTag data, ResourceLocation id) {
        return id;
    }
}
