package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/** One independently scanned transport network on a physical pipe. */
abstract class PipeChannel {
    final PipeBlockEntity owner;
    final String name;
    long lastScan = Long.MIN_VALUE;
    int connections;
    boolean routing;

    PipeChannel(PipeBlockEntity owner, String name) {
        this.owner = owner;
        this.name = name;
    }

    boolean usable(PipeMode mode, Direction face) {
        return !routing && owner.usable(mode, face);
    }

    abstract void tick(Level level);
    abstract void bind(Direction face, ResourceCapabilities.Bindings bindings);
    abstract void save(CompoundTag tag);
    abstract void load(CompoundTag tag);
}
