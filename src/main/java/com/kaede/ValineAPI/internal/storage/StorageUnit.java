package com.kaede.ValineAPI.internal.storage;

public enum StorageUnit {
    VE("FE"), VF("mB"), VG("mB");

    private final String externalUnit;

    StorageUnit(String externalUnit) {
        this.externalUnit = externalUnit;
    }

    public String externalUnit() {
        return externalUnit;
    }
}
