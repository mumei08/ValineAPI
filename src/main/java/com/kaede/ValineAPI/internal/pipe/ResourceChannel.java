package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

final class ResourceChannel<K> extends PipeChannel {
    final ResourceKind<K> kind;
    final Buffer<K> input;
    // A rejected delivery must never mix with new input that still needs to visit storage.
    @Nullable Buffer<K> output;

    ResourceChannel(PipeBlockEntity owner, ResourceKind<K> kind) {
        super(owner, kind == ResourceKind.ENERGY ? "VE" : kind == ResourceKind.FLUID ? "VF" : "VG");
        this.kind = kind;
        input = new Buffer<>(this);
    }

    boolean hasContents() {
        return !input.port().contents().isEmpty() || (output != null && !output.port().contents().isEmpty());
    }

    Buffer<K> outputBuffer() {
        if (output == null) {
            output = new Buffer<>(this);
        }
        return output;
    }

    @Override
    void tick(Level level) {
        PipeNetwork.tick(level, this, kind);
    }

    @Override
    void bind(Direction face, ResourceCapabilities.Bindings bindings) {
        PipeMode boundMode = owner.mode(face);
        if (!boundMode.delivers()) {
            return;
        }
        ResourcePort<K> port = input.port();
        if (boundMode == PipeMode.PUSH) {
            BlockPos destination = owner.getBlockPos().relative(face);
            port = new ResourcePort<>(() -> PipeNetwork.outputPort(this, destination).contents(),
                  (key, amount, action) -> ValineAmount.ZERO,
                  (key, amount, action) -> PipeNetwork.outputPort(this, destination).extract(key, amount, action));
        }
        // A machine may keep a reference after its LazyOptional was invalidated.
        bindings.addAll(kind.bind(new ResourceCapabilities.Access<>(port,
              () -> boundMode == PipeMode.NORMAL && usable(PipeMode.NORMAL, face),
              () -> boundMode == PipeMode.PUSH && usable(PipeMode.PUSH, face))));
    }

    @Override
    void save(CompoundTag tag) {
        input.save(tag);
        if (output != null) {
            var data = new CompoundTag();
            output.save(data);
            if (!data.isEmpty()) {
                tag.put("FromStorage", data);
            }
        }
    }

    @Override
    void load(CompoundTag tag) {
        output = null;
        if (tag.getBoolean("AutomaticBatteryOutput")) {
            input.load(new CompoundTag());
            outputBuffer().load(tag);
        } else {
            input.load(tag);
            if (tag.contains("FromStorage", Tag.TAG_COMPOUND)) {
                outputBuffer().load(tag.getCompound("FromStorage"));
            }
        }
    }

    static final class Buffer<K> {
        private final ResourceKind.Storage<K> storage;
        @Nullable BlockPos origin;

        Buffer(ResourceChannel<K> channel) {
            storage = channel.kind.createStorage(() -> {
                if (port().contents().isEmpty()) {
                    origin = null;
                }
                channel.owner.setChanged();
            });
        }

        ResourcePort<K> port() {
            return storage.port();
        }

        void store(K key, ValineAmount amount, BlockPos source) {
            origin = source;
            port().insert(key, amount, TransferAction.EXECUTE);
        }

        void save(CompoundTag tag) {
            CompoundTag stored = storage.nbt().serializeNBT();
            if (!stored.isEmpty()) {
                tag.put("Buffer", stored);
                if (origin != null) {
                    tag.putLong("Origin", origin.asLong());
                }
            }
        }

        void load(CompoundTag tag) {
            storage.nbt().deserializeNBT(tag.getCompound("Buffer"));
            origin = tag.contains("Origin", Tag.TAG_LONG) && !port().contents().isEmpty()
                  ? BlockPos.of(tag.getLong("Origin")) : null;
        }
    }
}
