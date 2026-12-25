package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import io.netty.buffer.Unpooled;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
public final class PipeItemGameTests {
    @GameTest(template = "pipe_test")
    public static void pipeDropsContainNoBlockEntityData(GameTestHelper test) {
        verifyDrop(test, new BlockPos(2, 1, 1), ValineRegistries.ENERGY_PIPE.get(), "");
        verifyDrop(test, new BlockPos(2, 1, 3), ValineRegistries.FLUID_PIPE.get(), "minecraft:water");
        verifyDrop(test, new BlockPos(2, 1, 5), ValineRegistries.GAS_PIPE.get(), "valineapi:test_gas");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void pipeItemRejectsLegacyAndClonedBlockEntityData(GameTestHelper test) {
        var pipeBlock = ValineRegistries.ENERGY_PIPE.get();
        var storedItem = new ItemStack(pipeBlock, 2);
        CompoundTag serialized = storedItem.save(new CompoundTag());
        serialized.put("tag", new CompoundTag());
        serialized.getCompound("tag").put("BlockEntityTag", pipeData(""));
        test.assertTrue(BlockItem.getBlockEntityData(ItemStack.of(serialized)) == null, "A loaded old pipe still has pipe data");

        // Block pick can attach data directly without calling ItemStack#setTag.
        storedItem.addTagElement("BlockEntityTag", pipeData(""));
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.writeItem(storedItem);
            test.assertTrue(packet.readableBytes() < 32, "Pipe data was included in the inventory packet");
            ItemStack received = packet.readItem();
            test.assertTrue(received.is(pipeBlock.asItem()) && !received.hasTag(), "Inventory packet changed the pipe item");
            packet.clear();
            packet.writeItemStack(storedItem, false);
            test.assertTrue(BlockItem.getBlockEntityData(packet.readItem()) == null, "Creative inventory accepted pipe data");
        } finally {
            packet.release();
        }

        var player = test.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, storedItem);
        BlockPos anchor = new BlockPos(2, 1, 1);
        test.setBlock(anchor, Blocks.IRON_BLOCK);
        BlockPos target = test.absolutePos(anchor);
        var hit = new BlockHitResult(Vec3.atCenterOf(target), Direction.EAST, target, false);
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, storedItem, hit);
        test.assertTrue(((BlockItem) storedItem.getItem()).place(context).consumesAction(), "The pipe did not place");
        var placed = (PipeBlockEntity) test.getBlockEntity(anchor.east());
        test.assertTrue(placed.mode(Direction.WEST) == PipeMode.NORMAL && placed.resource(ResourceKind.ENERGY).input.port().contents().isEmpty(),
              "A placed pipe restored old block-entity data");
        test.assertTrue(BlockItem.getBlockEntityData(storedItem) == null, "The remaining stack still contained pipe data");
        test.succeed();
    }

    private static void verifyDrop(GameTestHelper test, BlockPos pos, Block pipe, String id) {
        test.setBlock(pos, pipe);
        var entity = (PipeBlockEntity) test.getBlockEntity(pos);
        entity.load(pipeData(id));
        CompoundTag worldData = entity.saveWithoutMetadata();
        test.assertTrue(worldData.contains("Buffer") && worldData.contains("Modes") && worldData.contains("Origin"),
              "Placed pipe did not retain its world data");
        var drops = Block.getDrops(test.getBlockState(pos), test.getLevel(), test.absolutePos(pos), entity);
        test.assertTrue(drops.size() == 1 && drops.get(0).is(pipe.asItem()) && !drops.get(0).hasTag(),
              "A dropped pipe item contained NBT");
    }

    private static CompoundTag pipeData(String resourceId) {
        var buffer = new CompoundTag();
        buffer.putByteArray("whole", BigInteger.ONE.shiftLeft(32_767).toByteArray());
        if (!resourceId.isEmpty()) {
            buffer.putString("id", resourceId);
        }
        var modes = new CompoundTag();
        modes.putString("west", "pull");
        var pipe = new CompoundTag();
        pipe.put("Buffer", buffer);
        pipe.put("Modes", modes);
        pipe.putLong("Origin", BlockPos.ZERO.asLong());
        return pipe;
    }
}
