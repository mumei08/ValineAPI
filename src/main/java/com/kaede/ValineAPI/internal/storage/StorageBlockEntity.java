package com.kaede.ValineAPI.internal.storage;

import com.kaede.ValineAPI.api.ValineStack;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

public final class StorageBlockEntity<K> extends BlockEntity {
    static final String STORAGE_TAG = "Storage";

    private final ResourceKind<K> kind;
    private final ResourceKind.Storage<K> storage;
    @Nullable private ResourceCapabilities.Bindings bindings;
    private boolean capsReady = true;

    StorageBlockEntity(BlockPos pos, BlockState state, ResourceKind<K> kind) {
        super(ValineRegistries.STORAGE_ENTITY.get(), pos, state);
        this.kind = kind;
        storage = kind.createStorage(this::setChanged);
    }

    public Optional<ValineStack<K>> contents() {
        return storage.port().contents().stream().findFirst();
    }

    private boolean canTransfer() {
        return capsReady && !isRemoved() && level != null && !level.isClientSide;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (capsReady && !isRemoved()) {
            if (bindings == null) {
                bindings = kind.bind(
                      new ResourceCapabilities.Access<>(storage.port(), this::canTransfer, this::canTransfer));
            }
            LazyOptional<T> capability = bindings.get(cap);
            if (capability.isPresent()) {
                return capability;
            }
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        capsReady = false;
        super.invalidateCaps();
        if (bindings != null) {
            bindings.invalidate();
            bindings = null;
        }
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        capsReady = true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        CompoundTag data = storage.nbt().serializeNBT();
        if (!data.isEmpty()) {
            tag.put(STORAGE_TAG, data);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        storage.nbt().deserializeNBT(tag.getCompound(STORAGE_TAG));
    }
}
