package com.kaede.ValineAPI.internal.resource;

import com.kaede.ValineAPI.api.BigEnergyStorage;
import com.kaede.ValineAPI.api.BigFluidTank;
import com.kaede.ValineAPI.api.BigGasTank;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.internal.compat.ForgePorts;
import com.kaede.ValineAPI.internal.compat.MekanismChemicals;
import com.kaede.ValineAPI.internal.compat.MekanismEnergy;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.INBTSerializable;
import net.minecraftforge.fml.ModList;

/** Storage and connection rules shared by pipes and storage blocks. */
public final class ResourceKind<K> {
    public static final ResourceKind<FluidKey> FLUID = new ResourceKind<>(changed -> {
        var tank = new BigFluidTank(Optional.empty(), changed);
        return new Storage<>(ResourcePort.tank(tank), tank);
    }, (block, side) -> block.getCapability(ValineCapabilities.FLUID, side).resolve()
          .map(ResourcePort::tank).or(() -> block.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().map(ForgePorts::fluid)),
          ResourceCapabilities::fluid);

    public static final ResourceKind<ResourceLocation> GAS = new ResourceKind<>(changed -> {
        var tank = new BigGasTank(Optional.empty(), changed);
        return new Storage<>(ResourcePort.tank(tank), tank);
    }, (block, side) -> block.getCapability(ValineCapabilities.GAS, side).resolve()
          .map(ResourcePort::tank).or(() -> ModList.get().isLoaded("mekanism") ? MekanismChemicals.neighbor(block, side) : Optional.empty()),
          ResourceCapabilities::gas);

    public static final ResourceKind<ResourcePort.Energy> ENERGY = new ResourceKind<>(changed -> {
        var energy = new BigEnergyStorage(Optional.empty(), changed);
        return new Storage<>(ResourcePort.energy(energy), energy);
    }, (block, side) -> block.getCapability(ValineCapabilities.ENERGY, side).resolve()
          .map(ResourcePort::energy)
          .or(() -> ModList.get().isLoaded("mekanism") ? MekanismEnergy.neighbor(block, side) : Optional.empty())
          .or(() -> block.getCapability(ForgeCapabilities.ENERGY, side).resolve().map(ForgePorts::energy)),
          ResourceCapabilities::energy);

    private final Function<Runnable, Storage<K>> storageFactory;
    private final BiFunction<BlockEntity, Direction, Optional<ResourcePort<K>>> portFinder;
    private final Function<ResourceCapabilities.Access<K>, ResourceCapabilities.Bindings> capabilityFactory;

    private ResourceKind(Function<Runnable, Storage<K>> storageFactory,
          BiFunction<BlockEntity, Direction, Optional<ResourcePort<K>>> portFinder,
          Function<ResourceCapabilities.Access<K>, ResourceCapabilities.Bindings> capabilityFactory) {
        this.storageFactory = storageFactory;
        this.portFinder = portFinder;
        this.capabilityFactory = capabilityFactory;
    }

    public Storage<K> createStorage(Runnable onChanged) {
        return storageFactory.apply(onChanged);
    }

    public Optional<ResourcePort<K>> findPort(BlockEntity neighbor, Direction side) {
        return portFinder.apply(neighbor, side);
    }

    public ResourceCapabilities.Bindings bind(ResourceCapabilities.Access<K> access) {
        return capabilityFactory.apply(access);
    }

    public record Storage<K>(ResourcePort<K> port, INBTSerializable<CompoundTag> nbt) {}
}
