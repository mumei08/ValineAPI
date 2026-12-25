package com.kaede.ValineAPI.internal.resource;

import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.BigFluidHandler;
import com.kaede.ValineAPI.api.BigGasHandler;
import com.kaede.ValineAPI.api.BigStack;
import com.kaede.ValineAPI.api.BigTankHandler;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.compat.ForgePorts;
import com.kaede.ValineAPI.internal.compat.MekanismChemicals;
import com.kaede.ValineAPI.internal.compat.MekanismEnergy;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;

public final class ResourceCapabilities {
    private ResourceCapabilities() {}

    public record Access<K>(ResourcePort<K> port, BooleanSupplier canInsert, BooleanSupplier canExtract) {
        public Optional<ValineStack<K>> contents() {
            return port.contents().stream().findFirst();
        }

        public ValineAmount insert(K key, ValineAmount amount, TransferAction action) {
            return canInsert.getAsBoolean() ? port.insert(key, amount, action) : ValineAmount.ZERO;
        }

        public ValineAmount extract(K key, ValineAmount amount, TransferAction action) {
            return canExtract.getAsBoolean() ? port.extract(key, amount, action) : ValineAmount.ZERO;
        }

        BigInteger extractWhole(K key, BigInteger amount, TransferAction action) {
            BigInteger stored = contents().filter(stack -> stack.key().equals(key))
                  .map(stack -> stack.amount().whole()).orElse(BigInteger.ZERO);
            return extract(key, ValineAmount.of(amount.min(stored)), action).whole();
        }
    }

    public static final class Bindings {
        private final Map<Capability<?>, LazyOptional<?>> caps = new HashMap<>();

        public <T> void add(Capability<T> cap, T handler) {
            caps.put(cap, LazyOptional.of(() -> handler));
        }

        public void addAll(Bindings bindings) {
            caps.putAll(bindings.caps);
        }

        public <T> LazyOptional<T> get(Capability<T> cap) {
            return caps.getOrDefault(cap, LazyOptional.empty()).cast();
        }

        public void invalidate() {
            caps.values().forEach(LazyOptional::invalidate);
        }
    }

    private static class TankView<K> implements BigTankHandler<K> {
        private final Access<K> access;

        TankView(Access<K> access) {
            this.access = access;
        }

        @Override
        public Optional<BigStack<K>> contents() {
            return contentsExact().filter(stack -> stack.amount().whole().signum() > 0)
                  .map(stack -> new BigStack<>(stack.key(), stack.amount().whole()));
        }

        @Override
        public Optional<ValineStack<K>> contentsExact() {
            return access.contents();
        }

        @Override
        public Optional<BigInteger> capacity() {
            return Optional.empty();
        }

        @Override
        public BigInteger insert(K key, BigInteger amount, TransferAction action) {
            return insertExact(key, ValineAmount.of(amount), action).whole();
        }

        @Override
        public ValineAmount insertExact(K key, ValineAmount amount, TransferAction action) {
            return access.insert(key, amount, action);
        }

        @Override
        public BigInteger extract(K key, BigInteger amount, TransferAction action) {
            return access.extractWhole(key, amount, action);
        }

        @Override
        public ValineAmount extractExact(K key, ValineAmount amount, TransferAction action) {
            return access.extract(key, amount, action);
        }
    }

    static Bindings fluid(Access<FluidKey> access) {
        class FluidView extends TankView<FluidKey> implements BigFluidHandler {
            FluidView() { super(access); }
        }
        Bindings bindings = new Bindings();
        bindings.add(ValineCapabilities.FLUID, new FluidView());
        ForgePorts.bindFluid(bindings, access);
        return bindings;
    }

    static Bindings gas(Access<ResourceLocation> access) {
        class GasView extends TankView<ResourceLocation> implements BigGasHandler {
            GasView() { super(access); }
        }
        Bindings bindings = new Bindings();
        bindings.add(ValineCapabilities.GAS, new GasView());
        if (ModList.get().isLoaded("mekanism")) {
            MekanismChemicals.bind(bindings, access);
        }
        return bindings;
    }

    static Bindings energy(Access<ResourcePort.Energy> access) {
        return energy(access, Optional.empty());
    }

    public static Bindings energy(Access<ResourcePort.Energy> access, Optional<ValineAmount> capacity) {
        BigEnergyHandler energy = new BigEnergyHandler() {
            @Override
            public BigInteger stored() { return storedExact().whole(); }

            @Override
            public ValineAmount storedExact() { return access.contents().map(ValineStack::amount).orElse(ValineAmount.ZERO); }

            @Override
            public Optional<BigInteger> capacity() { return capacity.map(ValineAmount::whole); }

            @Override
            public Optional<ValineAmount> capacityExact() { return capacity; }

            @Override
            public BigInteger insert(BigInteger amount, TransferAction action) {
                ValineAmount requested = ValineAmount.of(amount);
                if (capacity.isPresent()) {
                    requested = ValineAmount.of(requested.min(capacity.get().subtract(storedExact())).whole());
                }
                return insertExact(requested, action).whole();
            }

            @Override
            public ValineAmount insertExact(ValineAmount amount, TransferAction action) {
                return access.insert(ResourcePort.Energy.VE, amount, action);
            }

            @Override
            public BigInteger extract(BigInteger amount, TransferAction action) {
                return access.extractWhole(ResourcePort.Energy.VE, amount, action);
            }

            @Override
            public ValineAmount extractExact(ValineAmount amount, TransferAction action) {
                return access.extract(ResourcePort.Energy.VE, amount, action);
            }
        };
        Bindings bindings = new Bindings();
        bindings.add(ValineCapabilities.ENERGY, energy);
        if (ModList.get().isLoaded("mekanism")) {
            MekanismEnergy.bind(bindings, energy, access);
        }
        ForgePorts.bindEnergy(bindings, energy, access);
        return bindings;
    }
}
