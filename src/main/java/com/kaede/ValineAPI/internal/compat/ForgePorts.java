package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

public final class ForgePorts {
    private ForgePorts() {}

    public static ResourcePort<ResourcePort.Energy> energy(IEnergyStorage access) {
        return new ResourcePort<>(() -> ResourcePort.single(ResourcePort.Energy.VE, ValineAmount.fromLegacy(access.getEnergyStored())),
              (key, amount, action) -> ValineAmount.fromLegacy(access.receiveEnergy(amount.legacyInt(), action == TransferAction.SIMULATE)),
              (key, amount, action) -> ValineAmount.fromLegacy(access.extractEnergy(amount.legacyInt(), action == TransferAction.SIMULATE)));
    }

    public static ResourcePort<FluidKey> fluid(IFluidHandler access) {
        return new ResourcePort<>(() -> fluidContents(access), (key, amount, action) -> {
            FluidStack stack = stack(key, amount);
            return stack.isEmpty() ? ValineAmount.ZERO : ValineAmount.fromLegacy(access.fill(stack, action(action)));
        }, (key, amount, action) -> {
            FluidStack request = stack(key, amount);
            if (request.isEmpty()) {
                return ValineAmount.ZERO;
            }
            return ValineAmount.fromLegacy(access.drain(request, action(action)).getAmount());
        });
    }

    public static void bindFluid(ResourceCapabilities.Bindings bindings, ResourceCapabilities.Access<FluidKey> access) {
        bindings.add(ForgeCapabilities.FLUID_HANDLER, new IFluidHandler() {
            @Override
            public int getTanks() { return 1; }

            @Override
            public FluidStack getFluidInTank(int tank) {
                return tank == 0 ? access.contents().map(stack -> stack(stack.key(), stack.amount()))
                      .orElse(FluidStack.EMPTY) : FluidStack.EMPTY;
            }

            @Override
            public int getTankCapacity(int tank) { return tank == 0 ? Integer.MAX_VALUE : 0; }

            @Override
            public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0 && !stack.isEmpty(); }

            @Override
            public int fill(FluidStack stack, FluidAction action) {
                return stack.isEmpty() ? 0 : access.insert(FluidKey.fromForgeStack(stack),
                      ValineAmount.fromLegacy(stack.getAmount()), action(action.simulate())).legacyInt();
            }

            @Override
            public FluidStack drain(FluidStack stack, FluidAction action) {
                if (stack.isEmpty()) {
                    return FluidStack.EMPTY;
                }
                ValineAmount amount = access.extract(FluidKey.fromForgeStack(stack),
                      ValineAmount.fromLegacy(stack.getAmount()), action(action.simulate()));
                return amount.isZero() ? FluidStack.EMPTY : new FluidStack(stack, amount.legacyInt());
            }

            @Override
            public FluidStack drain(int amount, FluidAction action) {
                return amount <= 0 ? FluidStack.EMPTY : access.contents()
                      .map(stack -> drain(stack(stack.key(), ValineAmount.fromLegacy(amount)), action))
                      .orElse(FluidStack.EMPTY);
            }
        });
    }

    public static void bindEnergy(ResourceCapabilities.Bindings bindings, BigEnergyHandler energy,
          ResourceCapabilities.Access<ResourcePort.Energy> access) {
        bindings.add(ForgeCapabilities.ENERGY, new IEnergyStorage() {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                int request = energy.capacityExact()
                      .map(capacity -> Math.min(amount, capacity.subtract(energy.storedExact()).legacyInt())).orElse(amount);
                return request <= 0 ? 0 : energy.insertExact(ValineAmount.fromLegacy(request), action(simulate)).legacyInt();
            }

            @Override
            public int extractEnergy(int amount, boolean simulate) {
                int request = Math.min(amount, getEnergyStored());
                return request <= 0 ? 0 : energy.extractExact(ValineAmount.fromLegacy(request), action(simulate)).legacyInt();
            }

            @Override
            public int getEnergyStored() { return energy.storedExact().legacyInt(); }

            @Override
            public int getMaxEnergyStored() { return energy.capacityExact().map(ValineAmount::legacyInt).orElse(Integer.MAX_VALUE); }

            @Override
            public boolean canExtract() { return access.canExtract().getAsBoolean(); }

            @Override
            public boolean canReceive() { return access.canInsert().getAsBoolean(); }
        });
    }

    private static List<ValineStack<FluidKey>> fluidContents(IFluidHandler access) {
        List<ValineStack<FluidKey>> stacks = new ArrayList<>();
        for (int tank = 0; tank < access.getTanks(); tank++) {
            FluidStack stack = access.getFluidInTank(tank);
            if (!stack.isEmpty()) {
                stacks.add(new ValineStack<>(FluidKey.fromForgeStack(stack), ValineAmount.fromLegacy(stack.getAmount())));
            }
        }
        return ResourcePort.aggregate(stacks);
    }

    private static FluidStack stack(FluidKey key, ValineAmount amount) {
        var fluid = ForgeRegistries.FLUIDS.getValue(key.id());
        if (fluid == null || fluid == Fluids.EMPTY || amount.isZero()) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(fluid, amount.legacyInt(), key.tag());
    }

    static TransferAction action(boolean simulate) {
        return simulate ? TransferAction.SIMULATE : TransferAction.EXECUTE;
    }

    private static FluidAction action(TransferAction action) {
        return action == TransferAction.SIMULATE ? FluidAction.SIMULATE : FluidAction.EXECUTE;
    }
}
