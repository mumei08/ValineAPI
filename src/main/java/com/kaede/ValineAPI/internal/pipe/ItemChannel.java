package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

final class ItemChannel extends PipeChannel {
    private ItemStack pending = ItemStack.EMPTY;
    @Nullable private BlockPos origin;

    ItemChannel(PipeBlockEntity owner) {
        super(owner, "Items");
    }

    @Override
    void tick(Level level) {
        ItemPipeNetwork.tick(level, this);
    }

    @Override
    void bind(Direction face, ResourceCapabilities.Bindings bindings) {
        BlockPos neighbor = owner.getBlockPos().relative(face);
        bindings.add(ForgeCapabilities.ITEM_HANDLER, new IItemHandler() {
            @Override
            public int getSlots() { return 1; }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return extractItem(slot, Integer.MAX_VALUE, true);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return isItemValid(slot, stack) ? ItemPipeNetwork.insert(owner.getLevel(), ItemChannel.this, neighbor, stack, simulate) : stack;
            }

            @Override
            public ItemStack extractItem(int slot, int count, boolean simulate) {
                return slot == 0 && count > 0 && onServer() && usable(PipeMode.PUSH, face)
                      ? ItemPipeNetwork.extract(owner.getLevel(), ItemChannel.this, neighbor, count, simulate) : ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) { return slot == 0 ? Integer.MAX_VALUE : 0; }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return slot == 0 && !stack.isEmpty() && onServer() && (usable(PipeMode.NORMAL, face) || usable(PipeMode.PULL, face));
            }
        });
    }

    private boolean onServer() {
        return owner.getLevel() != null && !owner.getLevel().isClientSide;
    }

    ItemStack pending() {
        return pending;
    }

    @Nullable
    BlockPos origin() {
        return origin;
    }

    void keep(ItemStack stack, @Nullable BlockPos source) {
        pending = stack.copy();
        origin = pending.isEmpty() ? null : source;
        owner.setChanged();
    }

    ItemStack take(BlockPos destination, int count, boolean simulate) {
        if (pending.isEmpty() || destination.equals(origin)) {
            return ItemStack.EMPTY;
        }
        var result = pending.copyWithCount(Math.min(count, pending.getCount()));
        if (!simulate) {
            keep(pending.copyWithCount(pending.getCount() - result.getCount()), origin);
        }
        return result;
    }

    void drop(Level level) {
        BlockPos pos = owner.getBlockPos();
        while (!pending.isEmpty()) {
            var stack = pending.split(Math.max(1, pending.getMaxStackSize()));
            var entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
    }

    @Override
    void save(CompoundTag tag) {
        if (!pending.isEmpty()) {
            // Vanilla saves Count as a byte. Some external handlers extract larger batches.
            var stack = pending.copyWithCount(1).save(new CompoundTag());
            stack.putInt("Count", pending.getCount());
            tag.put("Buffer", stack);
            if (origin != null) {
                tag.putLong("Origin", origin.asLong());
            }
        }
    }

    @Override
    void load(CompoundTag tag) {
        var stack = tag.getCompound("Buffer").copy();
        int count = stack.getInt("Count");
        stack.putByte("Count", (byte) 1);
        pending = count > 0 ? ItemStack.of(stack).copyWithCount(count) : ItemStack.EMPTY;
        origin = tag.contains("Origin") && !pending.isEmpty() ? BlockPos.of(tag.getLong("Origin")) : null;
    }
}
