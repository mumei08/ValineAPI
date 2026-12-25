package com.kaede.ValineAPI.api;

import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;

/** Energy buffer for a machine. Access and configure it on the owner's game thread. */
public final class MachineEnergy implements ICapabilitySerializable<CompoundTag> {
    public enum Side {
        INPUT, OUTPUT, INPUT_OUTPUT, DISABLED
    }

    public record Settings(ValineAmount capacity, ValineAmount energyPerTick, Side defaultSide) {
        public Settings {
            Objects.requireNonNull(capacity, "capacity");
            Objects.requireNonNull(energyPerTick, "energyPerTick");
            Objects.requireNonNull(defaultSide, "defaultSide");
            if (energyPerTick.compareTo(capacity) > 0) {
                throw new IllegalArgumentException("Energy per tick exceeds the machine buffer");
            }
        }

        public static Settings consumer(ValineAmount capacity, ValineAmount energyPerTick) {
            return new Settings(capacity, energyPerTick, Side.INPUT);
        }

        public static Settings generator(ValineAmount capacity) {
            return new Settings(capacity, ValineAmount.ZERO, Side.OUTPUT);
        }
    }

    private final BlockEntity owner;
    private final Settings settings;
    private final BigEnergyStorage storage;
    private final ResourcePort<ResourcePort.Energy> port;
    private final Function<Direction, Side> sideMode;
    private final EnumMap<Direction, ResourceCapabilities.Bindings> sides = new EnumMap<>(Direction.class);
    private boolean capsReady = true;
    private int generation;

    public MachineEnergy(BlockEntity owner, Settings settings) {
        this(owner, settings, side -> settings.defaultSide());
    }

    /** The side rule receives a world-facing direction. Call refreshSides when the rule's result changes. */
    public MachineEnergy(BlockEntity owner, Settings settings, Function<Direction, Side> sideMode) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.sideMode = Objects.requireNonNull(sideMode, "sideMode");
        storage = BigEnergyStorage.withCapacity(settings.capacity(), owner::setChanged);
        port = ResourcePort.energy(storage);
    }

    public ValineAmount stored() {
        return storage.storedExact();
    }

    public ValineAmount capacity() {
        return settings.capacity();
    }

    /** Pays the configured cost once. Call only when the machine can make progress during this tick. */
    public boolean consumeForTick() {
        return consume(settings.energyPerTick());
    }

    /** Pays the entire cost, or leaves the buffer unchanged if it cannot pay. */
    public boolean consume(ValineAmount amount) {
        Objects.requireNonNull(amount, "amount");
        if (!onServer() || stored().compareTo(amount) < 0) {
            return false;
        }
        storage.extractExact(amount, TransferAction.EXECUTE);
        return true;
    }

    /** Adds generated energy, returning the amount accepted under the configured capacity. */
    public ValineAmount generate(ValineAmount amount, TransferAction action) {
        return onServer() ? storage.insertExact(amount, action) : ValineAmount.ZERO;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (!capsReady || owner.isRemoved() || side == null || sideMode.apply(side) == Side.DISABLED) {
            return LazyOptional.empty();
        }
        return sides.computeIfAbsent(side, this::bind).get(capability);
    }

    private ResourceCapabilities.Bindings bind(Direction side) {
        int current = generation;
        return ResourceCapabilities.energy(new ResourceCapabilities.Access<>(port,
              () -> canTransfer(side, Side.INPUT, current), () -> canTransfer(side, Side.OUTPUT, current)), storage.capacityExact());
    }

    private boolean canTransfer(Direction face, Side operation, int current) {
        if (!capsReady || generation != current || !onServer()) {
            return false;
        }
        Side mode = sideMode.apply(face);
        return mode == operation || mode == Side.INPUT_OUTPUT;
    }

    private boolean onServer() {
        var level = owner.getLevel();
        return level != null && !level.isClientSide && !owner.isRemoved();
    }

    /** Use when the owner changes its side rules, for example after rotating the block. */
    public void refreshSides() {
        clearSides();
        if (capsReady && onServer()) {
            owner.getLevel().updateNeighborsAt(owner.getBlockPos(), owner.getBlockState().getBlock());
        }
    }

    public void invalidateCaps() {
        capsReady = false;
        clearSides();
    }

    public void reviveCaps() {
        capsReady = true;
    }

    private void clearSides() {
        generation++;
        var previous = List.copyOf(sides.values());
        sides.clear();
        previous.forEach(ResourceCapabilities.Bindings::invalidate);
    }

    @Override
    public CompoundTag serializeNBT() {
        return storage.serializeNBT();
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        storage.deserializeNBT(tag);
    }
}
