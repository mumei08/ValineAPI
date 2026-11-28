package com.kaede.ValineAPI.api;

import net.minecraftforge.common.capabilities.Capability;

/** @deprecated Use {@link ValineCapabilities}. */
@Deprecated(since = "2.0.0")
public final class BigMatterCapabilities {
    public static final Capability<BigFluidHandler> FLUID = ValineCapabilities.FLUID;
    public static final Capability<BigGasHandler> GAS = ValineCapabilities.GAS;
    public static final Capability<BigEnergyHandler> ENERGY = ValineCapabilities.ENERGY;

    private BigMatterCapabilities() {}
}
