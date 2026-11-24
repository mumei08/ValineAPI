package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.gas.Gas;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** This adapter is loaded only when the Mekanism MOD is present. */
public final class MekanismGas {
    private static final Capability<IGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() {});

    private MekanismGas() {}

    public static Optional<ResourcePort<ResourceLocation>> neighbor(BlockEntity block, Direction side) {
        return block.getCapability(GAS, side).resolve().map(handler -> new ResourcePort<>(() -> contents(handler),
              (key, amount, action) -> {
                  GasStack request = stack(key, amount);
                  if (request.isEmpty()) {
                      return ValineAmount.ZERO;
                  }
                  long sent = request.getAmount();
                  return ValineAmount.fromLegacy(sent - handler.insertChemical(request, mode(action)).getAmount());
              }, (key, amount, action) -> {
                  GasStack request = stack(key, amount);
                  return request.isEmpty() ? ValineAmount.ZERO
                        : ValineAmount.fromLegacy(handler.extractChemical(request, mode(action)).getAmount());
              }));
    }

    private static List<ValineStack<ResourceLocation>> contents(IGasHandler handler) {
        List<ValineStack<ResourceLocation>> stacks = new ArrayList<>();
        for (int tank = 0; tank < handler.getTanks(); tank++) {
            GasStack stack = handler.getChemicalInTank(tank);
            if (!stack.isEmpty()) {
                stacks.add(new ValineStack<>(stack.getTypeRegistryName(), ValineAmount.fromLegacy(stack.getAmount())));
            }
        }
        return ResourcePort.aggregate(stacks);
    }

    private static GasStack stack(ResourceLocation id, ValineAmount amount) {
        Gas gas = MekanismAPI.gasRegistry().getValue(id);
        return gas == null || gas.isEmptyType() || amount.isZero() ? GasStack.EMPTY
              : new GasStack(gas, amount.legacyLong());
    }

    private static Action mode(TransferAction action) {
        return action == TransferAction.SIMULATE ? Action.SIMULATE : Action.EXECUTE;
    }

    public static void bind(ResourceCapabilities.Bindings bindings, ResourceCapabilities.Access<ResourceLocation> access) {
        bindings.add(GAS, new IGasHandler() {
            @Override
            public int getTanks() { return 1; }

            @Override
            public GasStack getChemicalInTank(int tank) {
                return tank == 0 ? access.contents().map(content -> stack(content.key(), content.amount()))
                      .orElse(GasStack.EMPTY) : GasStack.EMPTY;
            }

            @Override
            public void setChemicalInTank(int tank, GasStack stack) {
                throw new UnsupportedOperationException("Use insertion and extraction");
            }

            @Override
            public long getTankCapacity(int tank) { return tank == 0 ? Long.MAX_VALUE : 0; }

            @Override
            public boolean isValid(int tank, GasStack stack) { return tank == 0 && !stack.isEmpty(); }

            @Override
            public GasStack insertChemical(int tank, GasStack stack, Action action) {
                if (!isValid(tank, stack)) {
                    return stack;
                }
                long inserted = access.insert(stack.getTypeRegistryName(), ValineAmount.fromLegacy(stack.getAmount()),
                      ForgePorts.action(action.simulate())).legacyLong();
                return inserted == stack.getAmount() ? GasStack.EMPTY : new GasStack(stack, stack.getAmount() - inserted);
            }

            @Override
            public GasStack extractChemical(int tank, long amount, Action action) {
                if (tank != 0 || amount <= 0) {
                    return GasStack.EMPTY;
                }
                return access.contents().map(content -> {
                    ValineAmount requested = ValineAmount.fromLegacy(amount);
                    GasStack request = stack(content.key(), requested);
                    if (request.isEmpty()) {
                        return GasStack.EMPTY;
                    }
                    ValineAmount extracted = access.extract(content.key(), requested,
                          ForgePorts.action(action.simulate()));
                    return extracted.isZero() ? GasStack.EMPTY : new GasStack(request, extracted.legacyLong());
                }).orElse(GasStack.EMPTY);
            }
        });
    }
}
