package com.kaede.ValineAPI.api;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/** Block entity base that saves machine energy and exposes VE, FE and optional Mekanism Joules. */
public abstract class VeMachineBlockEntity extends BlockEntity {
    private static final String ENERGY_TAG = "valineapi:energy";
    private final MachineEnergy energy;

    protected VeMachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, MachineEnergy.Settings settings) {
        super(type, pos, state);
        energy = new MachineEnergy(this, settings, face -> energySide(face, settings.defaultSide()));
    }

    protected final MachineEnergy energy() {
        return energy;
    }

    /** Override to derive port modes from block orientation or the machine's side configuration. */
    protected MachineEnergy.Side energySide(Direction face, MachineEnergy.Side defaultSide) {
        return defaultSide;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (energy != null) {
            LazyOptional<T> exposed = energy.getCapability(capability, side);
            if (exposed.isPresent()) {
                return exposed;
            }
        }
        return super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        if (energy != null) {
            energy.invalidateCaps();
        }
        super.invalidateCaps();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        if (energy != null) {
            energy.reviveCaps();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        CompoundTag stored = energy.serializeNBT();
        if (!stored.isEmpty()) {
            tag.put(ENERGY_TAG, stored);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        energy.deserializeNBT(tag.getCompound(ENERGY_TAG));
    }
}
