package com.kaede.ValineAPI.internal.pipe;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import static com.kaede.ValineAPI.internal.pipe.PipeConnections.rotate;

final class ItemPipeNetwork {
    private final List<Source> sources = new ArrayList<>();
    private final List<Endpoint> sinks = new ArrayList<>();

    private record Endpoint(BlockEntity block, LazyOptional<IItemHandler> capability) {
        @Nullable
        IItemHandler handler() {
            return block.isRemoved() ? null : capability.orElse(null);
        }
    }

    private record Source(ItemChannel inlet, Endpoint endpoint) {}

    static void tick(Level level, ItemChannel root) {
        var network = new ItemPipeNetwork();
        var pipes = PipeConnections.scan(level, root, pipe -> pipe.items, network::connect);
        if (network.sinks.isEmpty() || !tryRoute(pipes)) {
            return;
        }
        try {
            long tick = level.getGameTime();
            rotate(network.sinks, tick);
            rotate(network.sources, tick);
            rotate(pipes, tick);
            for (ItemChannel pipe : pipes) {
                ItemStack pending = pipe.pending();
                if (!pending.isEmpty()) {
                    ItemStack remaining = network.deliver(pending, pipe.origin(), false);
                    if (remaining.getCount() != pending.getCount()) {
                        pipe.keep(remaining, pipe.origin());
                    }
                }
            }
            for (Source source : network.sources) {
                if (source.inlet().pending().isEmpty()) {
                    network.pull(source, tick);
                }
            }
        } finally {
            finishRoute(pipes);
        }
    }

    static ItemStack insert(Level level, ItemChannel root, BlockPos origin, ItemStack stack, boolean simulate) {
        var network = new ItemPipeNetwork();
        var pipes = PipeConnections.inspect(level, root, pipe -> pipe.items, network::connect);
        if (!tryRoute(pipes)) {
            return stack;
        }
        try {
            rotate(network.sinks, level.getGameTime());
            ItemStack remaining = network.deliver(stack, origin, simulate);
            if (remaining.isEmpty() || !root.pending().isEmpty() || root.owner.isRemoved()) {
                return remaining;
            }
            int keep = Math.min(remaining.getCount(), remaining.getMaxStackSize());
            if (!simulate) {
                root.keep(remaining.copyWithCount(keep), origin);
            }
            return remaining.copyWithCount(remaining.getCount() - keep);
        } finally {
            finishRoute(pipes);
        }
    }

    static ItemStack extract(Level level, ItemChannel root, BlockPos destination, int count, boolean simulate) {
        var network = new ItemPipeNetwork();
        var pipes = PipeConnections.inspect(level, root, pipe -> pipe.items, network::connect);
        if (!tryRoute(pipes)) {
            return ItemStack.EMPTY;
        }
        try {
            long tick = level.getGameTime();
            for (ItemChannel pipe : pipes) {
                ItemStack buffered = pipe.take(destination, count, simulate);
                if (!buffered.isEmpty()) {
                    return buffered;
                }
            }
            rotate(network.sources, tick);
            for (Source source : network.sources) {
                IItemHandler handler = source.endpoint().handler();
                if (handler == null || source.endpoint().block().getBlockPos().equals(destination)) {
                    continue;
                }
                int slots = handler.getSlots();
                for (int index = 0; index < slots; index++) {
                    int slot = Math.floorMod(tick + index, slots);
                    ItemStack result = handler.extractItem(slot, count, simulate);
                    if (!result.isEmpty()) {
                        return result;
                    }
                }
            }
            return ItemStack.EMPTY;
        } finally {
            finishRoute(pipes);
        }
    }

    private static boolean tryRoute(List<ItemChannel> pipes) {
        for (ItemChannel pipe : pipes) {
            if (pipe.routing) {
                return false;
            }
        }
        pipes.forEach(pipe -> pipe.routing = true);
        return true;
    }

    private static void finishRoute(List<ItemChannel> pipes) {
        pipes.forEach(pipe -> pipe.routing = false);
    }

    private boolean connect(ItemChannel pipe, BlockEntity neighbor, Direction facing, PipeMode mode) {
        var capability = neighbor.getCapability(ForgeCapabilities.ITEM_HANDLER, facing);
        if (!capability.isPresent()) {
            return false;
        }
        var endpoint = new Endpoint(neighbor, capability);
        if (mode == PipeMode.PULL) {
            sources.add(new Source(pipe, endpoint));
        } else {
            sinks.add(endpoint);
        }
        return true;
    }

    private void pull(Source source, long tick) {
        ItemChannel pipe = source.inlet();
        IItemHandler handler = source.endpoint().handler();
        if (handler == null || pipe.owner.isRemoved()) {
            return;
        }
        BlockPos origin = source.endpoint().block().getBlockPos();
        int slots = handler.getSlots();
        for (int index = 0; index < slots; index++) {
            int slot = Math.floorMod(tick + index, slots);
            int visible = handler.getStackInSlot(slot).getCount();
            // A virtual output can hide its stock, so budget one simulated batch for it.
            int available = visible > 0 ? visible : Integer.MAX_VALUE;
            while (available > 0 && !pipe.owner.isRemoved() && source.endpoint().handler() == handler) {
                ItemStack offered = handler.extractItem(slot, available, true);
                if (offered.isEmpty()) {
                    break;
                }
                if (visible == 0) {
                    available = Math.min(available, offered.getCount());
                }
                int accepted = offered.getCount() - deliver(offered, origin, true).getCount();
                if (accepted <= 0 || source.endpoint().handler() != handler || pipe.owner.isRemoved()) {
                    break;
                }
                ItemStack extracted = handler.extractItem(slot, accepted, false);
                if (extracted.isEmpty()) {
                    break;
                }
                available -= extracted.getCount();
                ItemStack remainder = deliver(extracted, origin, false);
                if (!remainder.isEmpty()) {
                    pipe.keep(remainder, origin);
                    return;
                }
            }
            if (pipe.owner.isRemoved() || source.endpoint().handler() != handler) {
                return;
            }
        }
    }

    private ItemStack deliver(ItemStack stack, @Nullable BlockPos origin, boolean simulate) {
        ItemStack remaining = stack.copy();
        for (Endpoint sink : sinks) {
            if (sink.block().getBlockPos().equals(origin)) {
                continue;
            }
            IItemHandler handler = sink.handler();
            if (handler != null) {
                remaining = ItemHandlerHelper.insertItem(handler, remaining, simulate);
                if (remaining.isEmpty()) {
                    break;
                }
            }
        }
        return remaining;
    }
}
