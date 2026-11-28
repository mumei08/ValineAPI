package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

public final class PipeBlockEntity<K> extends BlockEntity {
    private final ResourceKind<K> kind;
    private final ResourceKind.Storage<K> buffer;
    private final PipeMode[] modes = new PipeMode[Direction.values().length];
    private final Map<Direction, ResourceCapabilities.Bindings> sided = new EnumMap<>(Direction.class);
    private boolean capsReady = true;
    boolean routing;
    long lastScan = Long.MIN_VALUE;
    @Nullable BlockPos origin;
    boolean automaticBatteryOutput;

    PipeBlockEntity(BlockPos pos, BlockState state, ResourceKind<K> kind) {
        super(ValineRegistries.PIPE_ENTITY.get(), pos, state);
        this.kind = kind;
        buffer = kind.createStorage(this::contentsChanged);
        Arrays.fill(modes, PipeMode.NORMAL);
    }

    PipeMode mode(Direction side) {
        return modes[side.get3DDataValue()];
    }

    PipeMode cycle(Direction side) {
        PipeMode updated = mode(side).next();
        modes[side.get3DDataValue()] = updated;
        ResourceCapabilities.Bindings old = sided.remove(side);
        if (old != null) {
            old.invalidate();
        }
        setChanged();
        if (level != null) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
        return updated;
    }

    ResourcePort<K> port() {
        return buffer.port();
    }

    void storePulled(K key, ValineAmount amount, BlockPos source, boolean automaticBatteryOutput) {
        origin = source;
        this.automaticBatteryOutput = automaticBatteryOutput;
        port().insert(key, amount, TransferAction.EXECUTE);
    }

    private void contentsChanged() {
        if (port().contents().isEmpty()) {
            origin = null;
            automaticBatteryOutput = false;
        }
        setChanged();
    }

    @SuppressWarnings("unchecked") // A ResourceKind instance fixes K for every pipe of that kind.
    @Nullable
    <T> PipeBlockEntity<T> asKind(ResourceKind<T> requested) {
        return kind == requested ? (PipeBlockEntity<T>) this : null;
    }

    void updateConnections(Level level, int connections) {
        BlockState state = getBlockState();
        BlockState updated = PipeBlock.withConnections(state, connections);
        if (state != updated) {
            level.setBlock(worldPosition, updated, Block.UPDATE_CLIENTS);
        }
    }

    static void tick(Level level, BlockPos pos, BlockState state, PipeBlockEntity<?> pipe) {
        if (pipe.lastScan != level.getGameTime()) {
            pipe.tickNetwork(level);
        }
    }

    private void tickNetwork(Level level) {
        PipeNetwork.tick(level, this, kind);
    }

    private boolean usable(PipeMode mode, Direction side) {
        return capsReady && !isRemoved() && !routing && mode(side) == mode;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (capsReady && !isRemoved() && side != null && mode(side).delivers()) {
            LazyOptional<T> value = sided.computeIfAbsent(side, face -> kind.bind(
                  new ResourceCapabilities.Access<>(port(), () -> usable(PipeMode.NORMAL, face),
                        () -> usable(PipeMode.PUSH, face)))).get(cap);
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
        var sides = new CompoundTag();
        for (Direction side : Direction.values()) {
            if (mode(side) != PipeMode.NORMAL) {
                sides.putString(side.getName(), mode(side).id());
            }
        }
        if (!sides.isEmpty()) {
            tag.put("Modes", sides);
        }
        CompoundTag stored = buffer.nbt().serializeNBT();
        if (!stored.isEmpty()) {
            tag.put("Buffer", stored);
        }
        if (origin != null) {
            tag.putLong("Origin", origin.asLong());
            if (automaticBatteryOutput) {
                tag.putBoolean("AutomaticBatteryOutput", true);
            }
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        buffer.nbt().deserializeNBT(tag.getCompound("Buffer"));
        CompoundTag sides = tag.getCompound("Modes");
        for (Direction side : Direction.values()) {
            modes[side.get3DDataValue()] = PipeMode.read(sides.getString(side.getName()));
        }
        origin = tag.contains("Origin", Tag.TAG_LONG) && !port().contents().isEmpty()
              ? BlockPos.of(tag.getLong("Origin")) : null;
        automaticBatteryOutput = origin != null && tag.getBoolean("AutomaticBatteryOutput");
    }
}
