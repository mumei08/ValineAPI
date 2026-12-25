package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import java.math.BigInteger;
import mekanism.api.Action;
import mekanism.api.energy.IStrictEnergyHandler;
import mekanism.api.math.FloatingLong;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

public final class MekanismEnergyVerification {
    private static final Capability<IStrictEnergyHandler> ENERGY = CapabilityManager.get(new CapabilityToken<>() {});

    private MekanismEnergyVerification() {}

    public static void transferMaximum(GameTestHelper test, ResourceCapabilities.Bindings source,
          ResourceCapabilities.Bindings sink, Runnable tick) {
        NativeStore outbound = new NativeStore(FloatingLong.MAX_VALUE);
        NativeStore inbound = new NativeStore(FloatingLong.ZERO);
        source.add(ENERGY, outbound);
        sink.add(ENERGY, inbound);
        tick.run();
        test.assertTrue(outbound.stored.isZero(), "The source could not transfer FloatingLong.MAX_VALUE in one tick");
        test.assertTrue(inbound.stored.equals(FloatingLong.MAX_VALUE), "The native Mekanism value lost precision");
    }

    public static void checkBattery(GameTestHelper test, BlockEntity entity) {
        IStrictEnergyHandler nativeCap = entity.getCapability(ENERGY).resolve().orElseThrow();
        var valineCap = entity.getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow();
        FloatingLong atom = FloatingLong.create(0L, (short) 1);
        test.assertTrue(nativeCap.insertEnergy(FloatingLong.MAX_VALUE, Action.EXECUTE).isZero(), "Battery rejected the native maximum");
        test.assertTrue(nativeCap.getEnergy(0).equals(FloatingLong.MAX_VALUE), "Battery did not expose full Joules");
        test.assertTrue(nativeCap.extractEnergy(FloatingLong.MAX_VALUE, Action.EXECUTE).equals(FloatingLong.MAX_VALUE),
              "Battery lost Joules while extracting");
        test.assertTrue(valineCap.storedExact().isZero(), "A remainder was introduced after a complete native round trip");
        test.assertTrue(nativeCap.insertEnergy(atom, Action.EXECUTE).isZero(), "Battery rejected a fractional Joule");
        test.assertTrue(!valineCap.storedExact().isZero(), "A sub-FE quantity disappeared");
        entity.load(entity.saveWithoutMetadata());
        test.assertTrue(nativeCap.extractEnergy(FloatingLong.MAX_VALUE, Action.EXECUTE).equals(atom),
              "Saving a sub-FE amount changed its Joules");
    }

    public static void checkMachineSupply(GameTestHelper test, BlockEntity battery, BlockEntity machine) {
        var source = battery.getCapability(ENERGY, Direction.EAST).resolve().orElseThrow();
        var sink = machine.getCapability(ENERGY, Direction.WEST).resolve().orElseThrow();
        FloatingLong charge = FloatingLong.create(0L, (short) 1);
        test.assertTrue(source.insertEnergy(charge, Action.EXECUTE).isZero(), "The battery rejected the test charge");
        test.succeedWhen(() -> {
            test.assertTrue(sink.getEnergy(0).equals(charge), "The smelter did not receive the original fractional Joule charge");
            test.assertTrue(source.getEnergy(0).isZero(), "The charge remained in the battery after delivery");
        });
    }

    public static void checkFiniteMachineBuffer(GameTestHelper test, BlockEntity machine) {
        var input = machine.getCapability(ENERGY, Direction.WEST).resolve().orElseThrow();
        var output = machine.getCapability(ENERGY, Direction.EAST).resolve().orElseThrow();
        var ve = machine.getCapability(ValineCapabilities.ENERGY, Direction.WEST).resolve().orElseThrow();
        var scale = MekanismEnergy.Scale.configured();
        var capacity = ve.capacityExact().orElseThrow();
        var halfQuantum = ValineAmount.fromLegacyRatio(BigInteger.ONE, scale.ticksPerFe().shiftLeft(1));
        var initial = capacity.subtract(halfQuantum);
        var atom = FloatingLong.create(0L, (short) 1);
        test.assertTrue(input.getMaxEnergy(0).equals(scale.toJoules(capacity)), "Mekanism read the wrong machine capacity");
        ve.insertExact(initial, TransferAction.EXECUTE);
        test.assertTrue(input.getNeededEnergy(0).isZero(), "Mekanism headroom was rounded up");
        test.assertTrue(input.insertEnergy(atom, Action.EXECUTE).equals(atom) && ve.storedExact().equals(initial),
              "Inserting Joules consumed unrepresentable headroom");
        test.assertTrue(output.extractEnergy(atom, Action.EXECUTE).equals(atom), "The machine could not output one native quantum");
        test.assertTrue(input.insertEnergy(atom, Action.EXECUTE).isZero() && ve.storedExact().equals(initial),
              "The native round trip changed the exact amount");
    }

    private static final class NativeStore implements IStrictEnergyHandler {
        private FloatingLong stored;

        NativeStore(FloatingLong stored) {
            this.stored = stored;
        }

        @Override public int getEnergyContainerCount() { return 1; }
        @Override public FloatingLong getEnergy(int index) { return stored; }
        @Override public void setEnergy(int index, FloatingLong energy) { stored = energy; }
        @Override public FloatingLong getMaxEnergy(int index) { return FloatingLong.MAX_VALUE; }
        @Override public FloatingLong getNeededEnergy(int index) { return FloatingLong.MAX_VALUE.subtract(stored); }

        @Override
        public FloatingLong insertEnergy(int index, FloatingLong offered, Action action) {
            FloatingLong accepted = offered.min(getNeededEnergy(index));
            if (action.execute()) {
                stored = stored.add(accepted);
            }
            return offered.subtract(accepted);
        }

        @Override
        public FloatingLong extractEnergy(int index, FloatingLong request, Action action) {
            FloatingLong moved = request.min(stored);
            if (action.execute()) {
                stored = stored.subtract(moved);
            }
            return moved;
        }
    }
}
