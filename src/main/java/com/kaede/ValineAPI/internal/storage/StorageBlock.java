package com.kaede.ValineAPI.internal.storage;

import com.kaede.ValineAPI.internal.menu.StorageMenu;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidUtil;

public final class StorageBlock<K> extends BaseEntityBlock {
    private final ResourceKind<K> kind;
    private final StorageUnit unit;

    public StorageBlock(ResourceKind<K> kind, StorageUnit unit) {
        super(Properties.of().strength(3.0f, 6.0f).sound(SoundType.METAL));
        this.kind = kind;
        this.unit = unit;
    }

    public StorageUnit unit() {
        return unit;
    }

    @Override
    public StorageBlockEntity<K> newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageBlockEntity<>(pos, state, kind);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
          InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (kind == ResourceKind.FLUID && !held.isEmpty() && FluidUtil.getFluidHandler(held).isPresent()) {
            if (!level.isClientSide) {
                FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (held.isEmpty() && level.getBlockEntity(pos) instanceof StorageBlockEntity<?> storage) {
            if (player instanceof ServerPlayer server) {
                StorageMenu.open(server, storage, unit, getName());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }
}
