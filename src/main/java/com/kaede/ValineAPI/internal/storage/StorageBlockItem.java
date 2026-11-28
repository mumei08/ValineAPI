package com.kaede.ValineAPI.internal.storage;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public final class StorageBlockItem extends BlockItem {
    private static final String BLOCK_ENTITY_TAG = "BlockEntityTag";
    // Leave headroom under the vanilla 2 MiB NBT read limit for inventory packets.
    private static final int MAX_SHARED_NBT = 1024 * 1024;

    public StorageBlockItem(Block block) {
        super(block, new Properties());
    }

    @Nullable
    @Override
    public CompoundTag getShareTag(ItemStack stack) {
        CompoundTag tag = super.getShareTag(stack);
        CompoundTag blockEntity = getBlockEntityData(stack);
        if (tag == null || blockEntity == null || !blockEntity.contains(StorageBlockEntity.STORAGE_TAG)
              || tag.sizeInBytes() <= MAX_SHARED_NBT) {
            return tag;
        }

        // The source stack keeps its full contents for server-side persistence and placement.
        CompoundTag shared = copyWithout(tag, BLOCK_ENTITY_TAG);
        CompoundTag sharedBlockEntity = copyWithout(blockEntity, StorageBlockEntity.STORAGE_TAG);
        if (!sharedBlockEntity.isEmpty()) {
            shared.put(BLOCK_ENTITY_TAG, sharedBlockEntity);
        }
        return shared.isEmpty() ? null : shared;
    }

    private static CompoundTag copyWithout(CompoundTag source, String excluded) {
        CompoundTag copy = new CompoundTag();
        for (String key : source.getAllKeys()) {
            if (!key.equals(excluded)) {
                copy.put(key, source.get(key).copy());
            }
        }
        return copy;
    }
}
