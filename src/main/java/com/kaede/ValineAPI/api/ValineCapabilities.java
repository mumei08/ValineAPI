package com.kaede.ValineAPI.api;

import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Capabilities for VF liquids, VG gases, and VE energy. */
public final class ValineCapabilities {
    public static final Capability<BigFluidHandler> FLUID = CapabilityManager.get(new CapabilityToken<>() {});
    public static final Capability<BigGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() {});
    public static final Capability<BigEnergyHandler> ENERGY = CapabilityManager.get(new CapabilityToken<>() {});

    private ValineCapabilities() {}
}
