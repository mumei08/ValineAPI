package com.kaede.ValineAPI.api;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/** Maps Mekanism chemical registries to keys for the VG API. */
public enum VgChemicalType {
    GAS("gas"), INFUSE_TYPE("infuse_type"), PIGMENT("pigment"), SLURRY("slurry");

    private static final String KEY_NAMESPACE = "valineapi";
    private static final VgChemicalType[] TYPES = values();
    private final String prefix;

    VgChemicalType(String path) {
        prefix = "mekanism/" + path + "/";
    }

    /** Gas keeps its original ID except in the reserved key prefixes. */
    public ResourceLocation key(ResourceLocation registryId) {
        if (this == GAS && encodedType(registryId) == null) {
            return registryId;
        }
        return new ResourceLocation(KEY_NAMESPACE, prefix + registryId.getNamespace() + "/" + registryId.getPath());
    }

    public static VgChemicalType ofKey(ResourceLocation key) {
        VgChemicalType type = encodedType(key);
        return type == null ? GAS : type;
    }

    /** Returns the original registry ID if the key belongs to this chemical type. */
    public Optional<ResourceLocation> registryId(ResourceLocation key) {
        VgChemicalType encoded = encodedType(key);
        if (encoded == null) {
            return this == GAS ? Optional.of(key) : Optional.empty();
        }
        if (encoded != this) {
            return Optional.empty();
        }
        String path = key.getPath();
        int separator = path.indexOf('/', prefix.length());
        if (separator <= prefix.length() || separator == path.length() - 1) {
            return Optional.empty();
        }
        return Optional.ofNullable(ResourceLocation.tryParse(path.substring(prefix.length(), separator) + ":" + path.substring(separator + 1)));
    }

    @Nullable
    static VgChemicalType encodedType(ResourceLocation key) {
        if (key.getNamespace().equals(KEY_NAMESPACE)) {
            for (VgChemicalType type : TYPES) {
                if (key.getPath().startsWith(type.prefix)) {
                    return type;
                }
            }
        }
        return null;
    }
}
