package com.kaede.ValineAPI.internal.pipe;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class PipeBlockItem extends BlockItem {
    private static final String BLOCK_ENTITY_TAG = "BlockEntityTag";

    public PipeBlockItem(Block block) {
        super(block, new Properties());
    }

    @Override
    public void verifyTagAfterLoad(CompoundTag tag) {
        super.verifyTagAfterLoad(tag);
        tag.remove(BLOCK_ENTITY_TAG);
    }

    @Nullable
    @Override
    public CompoundTag getShareTag(ItemStack stack) {
        CompoundTag tag = super.getShareTag(stack);
        if (tag == null || !tag.contains(BLOCK_ENTITY_TAG)) {
            return tag;
        }

        // Creative pick-block can attach data directly to a stack, bypassing verifyTagAfterLoad.
        CompoundTag shared = new CompoundTag();
        for (String key : tag.getAllKeys()) {
            if (!key.equals(BLOCK_ENTITY_TAG)) {
                shared.put(key, tag.get(key).copy());
            }
        }
        return shared.isEmpty() ? null : shared;
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player,
          ItemStack stack, BlockState state) {
        stack.removeTagKey(BLOCK_ENTITY_TAG);
        return false;
    }
}
