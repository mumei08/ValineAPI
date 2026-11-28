package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** A single tank which distinguishes fluid variants by ID and NBT. */
public final class BigFluidTank extends BigResourceTank<FluidKey> implements BigFluidHandler {
    private static final String VARIANT = "variant";

    public BigFluidTank() {
        this(Optional.empty(), () -> {});
    }

    /** Pass an empty capacity for memory-limited storage and a listener such as BlockEntity::setChanged. */
    public BigFluidTank(Optional<BigInteger> capacity, Runnable onChanged) {
        super(capacity, onChanged);
    }

    @Override
    void saveKey(CompoundTag data, FluidKey key) {
        saveId(data, key.id());
        CompoundTag variant = key.tag();
        if (variant != null) {
            data.put(VARIANT, variant);
        }
    }

    @Override
    FluidKey loadKey(CompoundTag data, ResourceLocation id) {
        if (!data.contains(VARIANT)) {
            return new FluidKey(id);
        }
        if (!data.contains(VARIANT, Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("Saved fluid variant must be an NBT compound");
        }
        return new FluidKey(id, data.getCompound(VARIANT));
    }
}
