package com.kaede.ValineAPI.api;

import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Fluid registry ID and an optional, defensively copied NBT variant. */
public record FluidKey(ResourceLocation id, CompoundTag tag) {
    public FluidKey {
        Objects.requireNonNull(id, "id");
        tag = tag == null ? null : tag.copy();
    }

    public FluidKey(ResourceLocation id) {
        this(id, null);
    }

    @Override
    public CompoundTag tag() {
        return tag == null ? null : tag.copy();
    }

    /** Reads the identity of a non-empty Forge stack. Its amount is ignored. */
    public static FluidKey fromForgeStack(FluidStack stack) {
        Objects.requireNonNull(stack, "stack");
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("Cannot create a fluid key from an empty stack");
        }
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
        return new FluidKey(Objects.requireNonNull(id, "Unregistered fluid"), stack.getTag());
    }
}
