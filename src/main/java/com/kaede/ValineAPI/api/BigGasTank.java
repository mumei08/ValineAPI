package com.kaede.ValineAPI.api;

import java.math.BigInteger;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** A single VG tank for gases and keys from {@link VgChemicalType}. */
public final class BigGasTank extends BigResourceTank<ResourceLocation> implements BigGasHandler {
    private static final String TYPED_KEY = "typedChemical";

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
        if (VgChemicalType.encodedType(key) != null) {
            data.putBoolean(TYPED_KEY, true);
        }
    }

    @Override
    ResourceLocation loadKey(CompoundTag data, ResourceLocation id) {
        return data.getBoolean(TYPED_KEY) ? id : VgChemicalType.GAS.key(id);
    }
}
