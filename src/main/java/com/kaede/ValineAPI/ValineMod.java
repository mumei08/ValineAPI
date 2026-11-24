package com.kaede.ValineAPI;

import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.BigFluidHandler;
import com.kaede.ValineAPI.api.BigGasHandler;
import com.kaede.ValineAPI.internal.menu.StorageNetwork;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(ValineMod.ID)
public final class ValineMod {
    public static final String ID = "valineapi";

    public ValineMod() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ValineRegistries.register(bus);
        bus.addListener(this::registerCapabilities);
        StorageNetwork.register();
    }

    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.register(BigFluidHandler.class);
        event.register(BigGasHandler.class);
        event.register(BigEnergyHandler.class);
    }
}
