package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.api.VgChemicalType;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.chemical.gas.Gas;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import mekanism.api.chemical.infuse.IInfusionHandler;
import mekanism.api.chemical.infuse.InfuseType;
import mekanism.api.chemical.infuse.InfusionStack;
import mekanism.api.chemical.pigment.IPigmentHandler;
import mekanism.api.chemical.pigment.Pigment;
import mekanism.api.chemical.pigment.PigmentStack;
import mekanism.api.chemical.slurry.ISlurryHandler;
import mekanism.api.chemical.slurry.Slurry;
import mekanism.api.chemical.slurry.SlurryStack;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.registries.IForgeRegistry;

/** Bridges the four chemical capabilities of Mekanism 10.4 to a VG port. */
public final class MekanismChemicals {
    private static final Adapter<Gas, GasStack, IGasHandler> GAS = new Adapter<>(VgChemicalType.GAS,
          CapabilityManager.get(new CapabilityToken<>() {}), MekanismAPI::gasRegistry, GasStack.EMPTY, GasStack::new);
    private static final Adapter<InfuseType, InfusionStack, IInfusionHandler> INFUSE_TYPE = new Adapter<>(VgChemicalType.INFUSE_TYPE,
          CapabilityManager.get(new CapabilityToken<>() {}), MekanismAPI::infuseTypeRegistry, InfusionStack.EMPTY, InfusionStack::new);
    private static final Adapter<Pigment, PigmentStack, IPigmentHandler> PIGMENT = new Adapter<>(VgChemicalType.PIGMENT,
          CapabilityManager.get(new CapabilityToken<>() {}), MekanismAPI::pigmentRegistry, PigmentStack.EMPTY, PigmentStack::new);
    private static final Adapter<Slurry, SlurryStack, ISlurryHandler> SLURRY = new Adapter<>(VgChemicalType.SLURRY,
          CapabilityManager.get(new CapabilityToken<>() {}), MekanismAPI::slurryRegistry, SlurryStack.EMPTY, SlurryStack::new);
    private static final List<Adapter<?, ?, ?>> ADAPTERS = List.of(GAS, INFUSE_TYPE, PIGMENT, SLURRY);

    private MekanismChemicals() {}

    public static Optional<ResourcePort<ResourceLocation>> neighbor(BlockEntity block, Direction side) {
        var ports = new EnumMap<VgChemicalType, ResourcePort<ResourceLocation>>(VgChemicalType.class);
        for (var adapter : ADAPTERS) {
            adapter.neighbor(block, side).ifPresent(port -> ports.put(adapter.type(), port));
        }
        if (ports.size() <= 1) {
            return ports.values().stream().findFirst();
        }
        return Optional.of(new ResourcePort<>(() -> {
            var contents = new ArrayList<ValineStack<ResourceLocation>>();
            ports.values().forEach(port -> contents.addAll(port.contents()));
            return contents;
        }, (key, amount, action) -> {
            var port = ports.get(VgChemicalType.ofKey(key));
            return port == null ? ValineAmount.ZERO : port.insert(key, amount, action);
        }, (key, amount, action) -> {
            var port = ports.get(VgChemicalType.ofKey(key));
            return port == null ? ValineAmount.ZERO : port.extract(key, amount, action);
        }));
    }

    private static Action mode(TransferAction action) {
        return action == TransferAction.SIMULATE ? Action.SIMULATE : Action.EXECUTE;
    }

    @FunctionalInterface
    private interface StackFactory<C, S> {
        S create(C chemical, long amount);
    }

    private record Adapter<C extends Chemical<C>, S extends ChemicalStack<C>, H extends IChemicalHandler<C, S>>(
          VgChemicalType type, Capability<H> capability, Supplier<IForgeRegistry<C>> registry, S empty, StackFactory<C, S> factory) {

        Optional<ResourcePort<ResourceLocation>> neighbor(BlockEntity block, Direction side) {
            return block.getCapability(capability, side).resolve().map(handler -> new ResourcePort<>(() -> contents(handler),
                  (key, amount, action) -> {
                      S request = stack(key, amount.legacyLong());
                      if (request.isEmpty()) {
                          return ValineAmount.ZERO;
                      }
                      long offered = request.getAmount();
                      return ValineAmount.fromLegacy(offered - handler.insertChemical(request, mode(action)).getAmount());
                  }, (key, amount, action) -> {
                      S request = stack(key, amount.legacyLong());
                      return request.isEmpty() ? ValineAmount.ZERO
                            : ValineAmount.fromLegacy(handler.extractChemical(request, mode(action)).getAmount());
                  }));
        }

        private List<ValineStack<ResourceLocation>> contents(H handler) {
            var stacks = new ArrayList<ValineStack<ResourceLocation>>();
            for (int tank = 0; tank < handler.getTanks(); tank++) {
                S stack = handler.getChemicalInTank(tank);
                if (!stack.isEmpty()) {
                    stacks.add(new ValineStack<>(key(stack), ValineAmount.fromLegacy(stack.getAmount())));
                }
            }
            return ResourcePort.aggregate(stacks);
        }

        ResourceLocation key(S stack) {
            return type.key(stack.getTypeRegistryName());
        }

        S stack(ResourceLocation key, long amount) {
            if (amount <= 0) {
                return empty;
            }
            C chemical = type.registryId(key).map(id -> registry.get().getValue(id)).orElse(null);
            return chemical == null || chemical.isEmptyType() ? empty : factory.create(chemical, amount);
        }
    }

    public static void bind(ResourceCapabilities.Bindings bindings, ResourceCapabilities.Access<ResourceLocation> access) {
        class GasView extends View<Gas, GasStack> implements IGasHandler {
            GasView() { super(GAS, access); }
        }
        class InfusionView extends View<InfuseType, InfusionStack> implements IInfusionHandler {
            InfusionView() { super(INFUSE_TYPE, access); }
        }
        class PigmentView extends View<Pigment, PigmentStack> implements IPigmentHandler {
            PigmentView() { super(PIGMENT, access); }
        }
        class SlurryView extends View<Slurry, SlurryStack> implements ISlurryHandler {
            SlurryView() { super(SLURRY, access); }
        }
        bindings.add(GAS.capability(), new GasView());
        bindings.add(INFUSE_TYPE.capability(), new InfusionView());
        bindings.add(PIGMENT.capability(), new PigmentView());
        bindings.add(SLURRY.capability(), new SlurryView());
    }

    private abstract static class View<C extends Chemical<C>, S extends ChemicalStack<C>> implements IChemicalHandler<C, S> {
        private final Adapter<C, S, ?> adapter;
        private final ResourceCapabilities.Access<ResourceLocation> access;

        View(Adapter<C, S, ?> adapter, ResourceCapabilities.Access<ResourceLocation> access) {
            this.adapter = adapter;
            this.access = access;
        }

        @Override
        public int getTanks() { return 1; }

        @Override
        public S getChemicalInTank(int tank) {
            return tank == 0 ? access.contents().map(content -> adapter.stack(content.key(), content.amount().legacyLong()))
                  .orElse(adapter.empty()) : adapter.empty();
        }

        @Override
        public void setChemicalInTank(int tank, S stack) {
            throw new UnsupportedOperationException("Use insertion and extraction");
        }

        @Override
        public long getTankCapacity(int tank) { return tank == 0 ? Long.MAX_VALUE : 0; }

        @Override
        public boolean isValid(int tank, S stack) { return tank == 0 && !stack.isEmpty(); }

        @Override
        public S insertChemical(int tank, S stack, Action action) {
            if (!isValid(tank, stack)) {
                return stack;
            }
            long inserted = access.insert(adapter.key(stack), ValineAmount.fromLegacy(stack.getAmount()),
                  ForgePorts.action(action.simulate())).legacyLong();
            long remaining = stack.getAmount() - inserted;
            return remaining == 0 ? adapter.empty() : adapter.factory().create(stack.getType(), remaining);
        }

        @Override
        public S extractChemical(int tank, long amount, Action action) {
            if (tank != 0 || amount <= 0) {
                return adapter.empty();
            }
            S stored = getChemicalInTank(tank);
            if (stored.isEmpty()) {
                return adapter.empty();
            }
            ValineAmount extracted = access.extract(adapter.key(stored), ValineAmount.fromLegacy(amount),
                  ForgePorts.action(action.simulate()));
            long moved = extracted.legacyLong();
            return moved == 0 ? adapter.empty() : adapter.factory().create(stored.getType(), moved);
        }
    }
}
