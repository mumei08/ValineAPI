package com.kaede.ValineAPI.api;

import static com.kaede.ValineAPI.api.TransferAction.EXECUTE;
import static com.kaede.ValineAPI.api.TransferAction.SIMULATE;
import static java.math.BigInteger.ONE;
import static java.math.BigInteger.ZERO;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;

public final class StorageVerification {
    private static final BigInteger HUGE = ONE.shiftLeft(32_767).add(BigInteger.valueOf(31));

    public static void main(String[] args) throws IOException {
        verifyEnergy();
        verifyGas();
        verifyChemicalKeys();
        verifyFluid();
        verifyExactUnitsAndLegacySaves();
        System.out.println("Storage verification passed for VE, VF, VG, and legacy NBT.");
    }

    private static void verifyEnergy() throws IOException {
        AtomicInteger changes = new AtomicInteger();
        BigEnergyStorage energy = new BigEnergyStorage(Optional.of(HUGE), changes::incrementAndGet);
        BigInteger tooMuch = HUGE.add(ONE);
        equal(HUGE, energy.insert(tooMuch, SIMULATE));
        equal(ZERO, energy.stored());
        equal(HUGE, energy.insert(tooMuch, EXECUTE));
        equal(ZERO, energy.insert(ONE, EXECUTE));
        equal(HUGE, energy.extract(tooMuch, SIMULATE));
        equal(1, changes.get());

        BigEnergyStorage restored = new BigEnergyStorage(Optional.empty(), changes::incrementAndGet);
        restored.deserializeNBT(roundTrip(energy.serializeNBT()));
        equal(HUGE, restored.stored());
        equal(1, changes.get());
        equal(HUGE, restored.insert(HUGE, EXECUTE));
        equal(HUGE.shiftLeft(1), restored.stored());
        equal(HUGE, restored.extract(HUGE, EXECUTE));
        equal(HUGE, restored.stored());

        CompoundTag invalid = new CompoundTag();
        invalid.putByteArray("amount", new byte[] {-1});
        rejects(() -> restored.deserializeNBT(invalid));
        rejects(() -> restored.insert(ONE.negate(), EXECUTE));
        rejects(() -> new BigEnergyStorage(Optional.of(ONE.negate()), () -> {}));
        equal(HUGE, restored.stored());
        equal(HUGE, restored.extract(tooMuch, EXECUTE));
        equal(new CompoundTag(), restored.serializeNBT());
        equal(4, changes.get());
    }

    private static void verifyGas() throws IOException {
        ResourceLocation hydrogen = new ResourceLocation("test", "hydrogen");
        ResourceLocation oxygen = new ResourceLocation("test", "oxygen");
        BigGasTank gas = new BigGasTank();
        equal(Optional.empty(), gas.capacity());
        equal(HUGE, gas.insert(hydrogen, HUGE, SIMULATE));
        equal(Optional.empty(), gas.contents());
        equal(HUGE, gas.insert(hydrogen, HUGE, EXECUTE));
        equal(ZERO, gas.insert(oxygen, HUGE, EXECUTE));
        equal(ZERO, gas.extract(oxygen, HUGE, EXECUTE));
        equal(HUGE, gas.extract(hydrogen, HUGE, SIMULATE));
        equal(Optional.of(new BigStack<>(hydrogen, HUGE)), gas.contents());

        CompoundTag saved = roundTrip(gas.serializeNBT());
        BigGasTank restricted = new BigGasTank(Optional.of(ONE), () -> {});
        equal(ONE, restricted.insert(oxygen, HUGE, EXECUTE));
        rejects(() -> restricted.deserializeNBT(saved));
        equal(Optional.of(new BigStack<>(oxygen, ONE)), restricted.contents());

        BigGasTank restored = new BigGasTank();
        restored.deserializeNBT(saved);
        equal(HUGE, restored.extract(hydrogen, HUGE.add(ONE), EXECUTE));
        equal(Optional.empty(), restored.contents());
        equal(HUGE, restored.insert(oxygen, HUGE, EXECUTE));
        restored.deserializeNBT(new CompoundTag());
        equal(Optional.empty(), restored.contents());
    }

    private static void verifyChemicalKeys() throws IOException {
        var id = new ResourceLocation("mekanism", "redstone");
        var infusion = VgChemicalType.INFUSE_TYPE.key(id);
        equal(id, VgChemicalType.GAS.key(id));
        equal(Optional.of(id), VgChemicalType.INFUSE_TYPE.registryId(infusion));
        equal(Optional.empty(), VgChemicalType.GAS.registryId(infusion));

        BigGasTank oldGas = new BigGasTank();
        oldGas.insert(id, ONE, EXECUTE);
        CompoundTag legacy = oldGas.serializeNBT();
        legacy.putString("id", infusion.toString());
        BigGasTank restored = new BigGasTank();
        restored.deserializeNBT(roundTrip(legacy));
        var escapedGas = VgChemicalType.GAS.key(infusion);
        equal(Optional.of(infusion), VgChemicalType.GAS.registryId(escapedGas));
        equal(Optional.of(new BigStack<>(escapedGas, ONE)), restored.contents());
        restored.deserializeNBT(roundTrip(restored.serializeNBT()));
        equal(Optional.of(new BigStack<>(escapedGas, ONE)), restored.contents());
    }

    private static void verifyFluid() throws IOException {
        ResourceLocation water = new ResourceLocation("minecraft", "water");
        CompoundTag variant = new CompoundTag();
        variant.putString("quality", "pure");
        FluidKey key = new FluidKey(water, variant);
        variant.putString("quality", "salty");
        FluidKey salty = new FluidKey(water, variant);
        key.tag().putString("quality", "salty");
        equal("pure", key.tag().getString("quality"));

        BigFluidTank fluid = new BigFluidTank();
        equal(HUGE, fluid.insert(key, HUGE, EXECUTE));
        equal(ZERO, fluid.insert(salty, ONE, EXECUTE));
        equal(ZERO, fluid.extract(new FluidKey(water), ONE, EXECUTE));

        CompoundTag saved = roundTrip(fluid.serializeNBT());
        BigFluidTank restored = new BigFluidTank();
        restored.deserializeNBT(saved);
        saved.getCompound("variant").putString("quality", "salty");
        equal(Optional.of(new BigStack<>(key, HUGE)), restored.contents());
        saved.putString("variant", "bad");
        rejects(() -> restored.deserializeNBT(saved));
        equal(HUGE, restored.extract(key, HUGE, EXECUTE));
        equal(Optional.empty(), restored.contents());
    }

    private static void verifyExactUnitsAndLegacySaves() throws IOException {
        ValineAmount atom = ValineAmount.fromLegacy(1);
        ValineAmount nearOne = ValineAmount.fromLegacy(Long.MAX_VALUE - 1);
        equal(ValineAmount.ONE, ValineAmount.fromLegacy(Long.MAX_VALUE));
        equal(ValineAmount.ONE, nearOne.add(atom));
        equal(nearOne, ValineAmount.ONE.subtract(atom));
        equal(new ValineAmount(ONE, Long.MAX_VALUE - 2), nearOne.add(nearOne));
        equal(Integer.MAX_VALUE, ValineAmount.ONE.legacyInt());
        equal(Long.MAX_VALUE, ValineAmount.of(HUGE).legacyLong());

        ValineAmount third = ValineAmount.fromLegacyRatio(ONE, BigInteger.valueOf(3));
        ValineAmount sixth = ValineAmount.fromLegacyRatio(ONE, BigInteger.valueOf(6));
        ValineAmount half = ValineAmount.fromLegacyRatio(ONE, BigInteger.TWO);
        equal(half, third.add(sixth));
        equal(sixth, half.subtract(third));
        equal(BigInteger.valueOf(2), half.scaledLegacyFloor(BigInteger.valueOf(5)));
        equal(ValineAmount.ONE, nearOne.add(third).add(half).add(sixth));
        equal(nearOne.add(half), ValineAmount.ONE.subtract(half));

        BigEnergyStorage energy = new BigEnergyStorage(Optional.of(ONE), () -> {});
        equal(atom, energy.insertExact(atom, EXECUTE));
        equal(ZERO, energy.insert(ONE, EXECUTE));
        equal(ZERO, energy.extract(ONE, EXECUTE));
        equal(atom, energy.storedExact());
        equal(nearOne, energy.insertExact(ValineAmount.ONE, EXECUTE));
        equal(ONE, energy.stored());

        CompoundTag legacy = new CompoundTag();
        BigInteger oldAmount = BigInteger.valueOf(Long.MAX_VALUE).multiply(HUGE).add(BigInteger.valueOf(19));
        legacy.putByteArray("amount", oldAmount.toByteArray());
        ValineAmount migrated = new ValineAmount(HUGE, 19);
        BigEnergyStorage oldEnergy = new BigEnergyStorage();
        oldEnergy.deserializeNBT(legacy);
        equal(migrated, oldEnergy.storedExact());

        ResourceLocation gasId = new ResourceLocation("test", "hydrogen");
        legacy.putString("id", gasId.toString());
        BigGasTank gas = new BigGasTank();
        gas.deserializeNBT(legacy);
        equal(new ValineStack<>(gasId, migrated), gas.contentsExact().orElseThrow());
        gas.deserializeNBT(roundTrip(gas.serializeNBT()));
        equal(migrated, gas.contentsExact().orElseThrow().amount());

        FluidKey fluidKey = new FluidKey(new ResourceLocation("minecraft", "water"));
        legacy.putString("id", fluidKey.id().toString());
        BigFluidTank fluid = new BigFluidTank();
        fluid.deserializeNBT(legacy);
        equal(new ValineStack<>(fluidKey, migrated), fluid.contentsExact().orElseThrow());
        fluid.deserializeNBT(roundTrip(fluid.serializeNBT()));
        equal(HUGE, fluid.extract(fluidKey, HUGE.add(ONE), EXECUTE));
        equal(ValineAmount.fromLegacy(19), fluid.contentsExact().orElseThrow().amount());
        equal(Optional.empty(), fluid.contents());
    }

    private static CompoundTag roundTrip(CompoundTag data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data, bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static void rejects(Runnable operation) {
        try {
            operation.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected IllegalArgumentException");
    }
}
