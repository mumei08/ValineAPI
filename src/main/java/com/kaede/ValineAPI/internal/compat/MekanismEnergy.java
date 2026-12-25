package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.math.BigInteger;
import java.util.Optional;
import mekanism.api.Action;
import mekanism.api.energy.IEnergyConversionHelper;
import mekanism.api.energy.IStrictEnergyHandler;
import mekanism.api.math.FloatingLong;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Uses Mekanism's fixed-point Joules directly when the mod is loaded. */
public final class MekanismEnergy {
    private static final Capability<IStrictEnergyHandler> ENERGY = CapabilityManager.get(new CapabilityToken<>() {});
    private static final BigInteger JOULE_SCALE = BigInteger.valueOf(10_000);
    private static final BigInteger MAX_TICKS = ticks(FloatingLong.MAX_VALUE);

    private MekanismEnergy() {}

    public static Optional<ResourcePort<ResourcePort.Energy>> neighbor(BlockEntity block, Direction side) {
        return block.getCapability(ENERGY, side).resolve().map(MekanismEnergy::port);
    }

    private static ResourcePort<ResourcePort.Energy> port(IStrictEnergyHandler handler) {
        Scale scale = Scale.configured();
        return new ResourcePort<>(() -> {
            BigInteger stored = BigInteger.ZERO;
            for (int i = 0; i < handler.getEnergyContainerCount(); i++) {
                stored = stored.add(ticks(handler.getEnergy(i)));
            }
            return ResourcePort.single(ResourcePort.Energy.VE, scale.fromTicks(stored));
        }, (key, amount, action) -> {
            FloatingLong request = scale.toJoules(amount);
            if (request.isZero()) {
                return ValineAmount.ZERO;
            }
            BigInteger offered = ticks(request);
            FloatingLong remainder = handler.insertEnergy(request, mode(action));
            return scale.fromTicks(offered.subtract(ticks(remainder)));
        }, (key, amount, action) -> {
            FloatingLong request = scale.toJoules(amount);
            return request.isZero() ? ValineAmount.ZERO : scale.fromTicks(ticks(handler.extractEnergy(request, mode(action))));
        });
    }

    public static void bind(ResourceCapabilities.Bindings bindings, BigEnergyHandler energy,
          ResourceCapabilities.Access<ResourcePort.Energy> access) {
        bindings.add(ENERGY, new IStrictEnergyHandler() {
            @Override
            public int getEnergyContainerCount() {
                return 1;
            }

            @Override
            public FloatingLong getEnergy(int container) {
                return container == 0 ? Scale.configured().toJoules(energy.storedExact()) : FloatingLong.ZERO;
            }

            @Override
            public void setEnergy(int container, FloatingLong energy) {
                throw new UnsupportedOperationException("Use insertion and extraction");
            }

            @Override
            public FloatingLong getMaxEnergy(int container) {
                return container == 0 ? energy.capacityExact().map(Scale.configured()::toJoules).orElse(FloatingLong.MAX_VALUE)
                      : FloatingLong.ZERO;
            }

            @Override
            public FloatingLong getNeededEnergy(int container) {
                return container == 0 && access.canInsert().getAsBoolean() ? needed(Scale.configured()) : FloatingLong.ZERO;
            }

            @Override
            public FloatingLong insertEnergy(int container, FloatingLong amount, Action action) {
                if (container != 0 || amount.isZero() || !access.canInsert().getAsBoolean()) {
                    return amount;
                }
                Scale scale = Scale.configured();
                FloatingLong request = amount.min(needed(scale));
                ValineAmount incoming = scale.fromTicks(ticks(request));
                ValineAmount accepted = access.insert(ResourcePort.Energy.VE, incoming, ForgePorts.action(action.simulate()));
                return amount.subtract(scale.toJoules(accepted));
            }

            @Override
            public FloatingLong extractEnergy(int container, FloatingLong amount, Action action) {
                if (container != 0 || amount.isZero() || !access.canExtract().getAsBoolean()) {
                    return FloatingLong.ZERO;
                }
                Scale scale = Scale.configured();
                BigInteger request = ticks(amount).min(ticks(scale.toJoules(energy.storedExact())));
                ValineAmount moved = access.extract(ResourcePort.Energy.VE, scale.fromTicks(request), ForgePorts.action(action.simulate()));
                return scale.toJoules(moved);
            }

            private FloatingLong needed(Scale scale) {
                return energy.capacityExact().map(capacity -> scale.toJoules(capacity.subtract(energy.storedExact())))
                      .orElse(FloatingLong.MAX_VALUE);
            }
        });
    }

    private static Action mode(TransferAction action) {
        return action == TransferAction.SIMULATE ? Action.SIMULATE : Action.EXECUTE;
    }

    static BigInteger ticks(FloatingLong joules) {
        long unsigned = joules.getValue();
        BigInteger whole = BigInteger.valueOf(unsigned & Long.MAX_VALUE);
        if (unsigned < 0) {
            whole = whole.setBit(Long.SIZE - 1);
        }
        return whole.multiply(JOULE_SCALE).add(BigInteger.valueOf(joules.getDecimal()));
    }

    record Scale(BigInteger ticksPerFe, ValineAmount maximum) {
        static Scale configured() {
            BigInteger rate = ticks(IEnergyConversionHelper.INSTANCE.feConversion().convertFrom(1));
            return new Scale(rate, ValineAmount.fromLegacyRatio(MAX_TICKS, rate));
        }

        ValineAmount fromTicks(BigInteger amount) {
            return ValineAmount.fromLegacyRatio(amount, ticksPerFe);
        }

        FloatingLong toJoules(ValineAmount amount) {
            if (amount.compareTo(maximum) >= 0) {
                return FloatingLong.MAX_VALUE;
            }
            BigInteger[] digits = amount.scaledLegacyFloor(ticksPerFe).divideAndRemainder(JOULE_SCALE);
            return FloatingLong.create(digits[0].longValue(), digits[1].shortValueExact());
        }
    }
}
