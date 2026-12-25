package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.StringJoiner;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

public final class PipeBlockEntity extends BlockEntity {
    private final PipeMode[] modes = new PipeMode[Direction.values().length];
    private final Map<Direction, ResourceCapabilities.Bindings> sided = new EnumMap<>(Direction.class);
    private boolean capsReady = true;
    private final PipeChannel[] channels;
    @Nullable final ItemChannel items;

    PipeBlockEntity(BlockPos pos, BlockState state, boolean transportItems, ResourceKind<?>... kinds) {
        super(ValineRegistries.PIPE_ENTITY.get(), pos, state);
        Arrays.fill(modes, PipeMode.NORMAL);
        channels = new PipeChannel[kinds.length + (transportItems ? 1 : 0)];
        for (int i = 0; i < kinds.length; i++) {
            channels[i] = new ResourceChannel<>(this, kinds[i]);
        }
        items = transportItems ? new ItemChannel(this) : null;
        if (items != null) {
            channels[kinds.length] = items;
        }
    }

    @Nullable
    <K> ResourceChannel<K> resource(ResourceKind<K> kind) {
        for (PipeChannel channel : channels) {
            if (channel instanceof ResourceChannel<?> resource && resource.kind == kind) {
                // The identity check above fixes the resource key type.
                @SuppressWarnings("unchecked") var typed = (ResourceChannel<K>) resource;
                return typed;
            }
        }
        return null;
    }

    PipeMode mode(Direction side) {
        return modes[side.get3DDataValue()];
    }

    public String modeId(Direction side) {
        return mode(side).id();
    }

    public int bufferedItemCount() {
        return items == null ? 0 : items.pending().getCount();
    }

    public String bufferedResources() {
        var units = new StringJoiner(", ");
        for (PipeChannel channel : channels) {
            if (channel instanceof ResourceChannel<?> resource && resource.hasContents()) {
                units.add(resource.name);
            }
        }
        return units.toString();
    }

    PipeMode cycle(Direction side) {
        PipeMode updated = mode(side).next();
        setMode(side, updated);
        setChanged();
        if (level != null) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
        return updated;
    }

    private void setMode(Direction side, PipeMode updated) {
        if (mode(side) != updated) {
            modes[side.get3DDataValue()] = updated;
            ResourceCapabilities.Bindings old = sided.remove(side);
            if (old != null) {
                old.invalidate();
            }
        }
    }

    void updateConnections(Level level) {
        int connections = 0;
        for (PipeChannel channel : channels) {
            if (channel.lastScan != level.getGameTime()) {
                return;
            }
            connections |= channel.connections;
        }
        BlockState state = getBlockState();
        BlockState updated = PipeBlock.withConnections(state, connections);
        if (state != updated) {
            level.setBlock(worldPosition, updated, Block.UPDATE_CLIENTS);
        }
    }

    static void tick(Level level, BlockPos pos, BlockState state, PipeBlockEntity pipe) {
        for (PipeChannel channel : pipe.channels) {
            if (channel.lastScan != level.getGameTime()) {
                channel.tick(level);
            }
        }
    }

    private ResourceCapabilities.Bindings bind(Direction face) {
        var bindings = new ResourceCapabilities.Bindings();
        for (PipeChannel channel : channels) {
            channel.bind(face, bindings);
        }
        return bindings;
    }

    boolean usable(PipeMode mode, Direction side) {
        return capsReady && !isRemoved() && mode(side) == mode;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (capsReady && !isRemoved() && side != null && mode(side) != PipeMode.NONE) {
            LazyOptional<T> value = sided.computeIfAbsent(side, this::bind).get(cap);
            if (value.isPresent()) {
                return value;
            }
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        capsReady = false;
        super.invalidateCaps();
        sided.values().forEach(ResourceCapabilities.Bindings::invalidate);
        sided.clear();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        capsReady = true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        for (PipeChannel channel : channels) {
            // Single-purpose pipes keep the original NBT layout.
            if (channels.length == 1) {
                channel.save(tag);
            } else {
                var data = new CompoundTag();
                channel.save(data);
                if (!data.isEmpty()) {
                    tag.put(channel.name, data);
                }
            }
        }
        var sides = new CompoundTag();
        for (Direction side : Direction.values()) {
            if (mode(side) != PipeMode.NORMAL) {
                sides.putString(side.getName(), mode(side).id());
            }
        }
        if (!sides.isEmpty()) {
            tag.put("Modes", sides);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        for (PipeChannel channel : channels) {
            channel.load(channels.length == 1 ? tag : tag.getCompound(channel.name));
        }
        CompoundTag sides = tag.getCompound("Modes");
        for (Direction side : Direction.values()) {
            setMode(side, PipeMode.read(sides.getString(side.getName())));
        }
    }
}
