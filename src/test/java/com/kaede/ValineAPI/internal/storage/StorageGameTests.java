package com.kaede.ValineAPI.internal.storage;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.internal.compat.MekanismEnergyVerification;
import com.kaede.ValineAPI.internal.menu.StorageMenu;
import com.kaede.ValineAPI.internal.menu.StorageNetwork;
import com.kaede.ValineAPI.internal.menu.StorageSnapshot;
import com.kaede.ValineAPI.internal.pipe.PipeBlockEntity;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import io.netty.buffer.Unpooled;
import java.math.BigInteger;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
public final class StorageGameTests {
    private static final ValineAmount HUGE = new ValineAmount(BigInteger.ONE.shiftLeft(32_767), 19);

    @GameTest(template = "pipe_test")
    public static void tanksAndBatteryTransferExactAmounts(GameTestHelper test) {
        PipeBlockEntity<?> energyPipe = line(test, 1, ValineRegistries.ENERGY_BATTERY.get(), ValineRegistries.ENERGY_PIPE.get());
        PipeBlockEntity<?> fluidPipe = line(test, 3, ValineRegistries.FLUID_TANK.get(), ValineRegistries.FLUID_PIPE.get());
        PipeBlockEntity<?> gasPipe = line(test, 5, ValineRegistries.GAS_TANK.get(), ValineRegistries.GAS_PIPE.get());
        var water = FluidKey.fromForgeStack(new FluidStack(Fluids.WATER, 1));
        var gas = new ResourceLocation(ValineMod.ID, "test_gas");

        var sourceEnergy = capability(test, new BlockPos(1, 1, 1), ValineCapabilities.ENERGY, Direction.EAST);
        var sourceFluid = capability(test, new BlockPos(1, 1, 3), ValineCapabilities.FLUID, Direction.EAST);
        var sourceGas = capability(test, new BlockPos(1, 1, 5), ValineCapabilities.GAS, Direction.EAST);
        test.assertTrue(sourceEnergy.capacity().isEmpty() && sourceFluid.capacity().isEmpty()
              && sourceGas.capacity().isEmpty(), "A storage has an artificial capacity ceiling");
        sourceEnergy.insertExact(HUGE, TransferAction.EXECUTE);
        sourceFluid.insertExact(water, HUGE, TransferAction.EXECUTE);
        sourceGas.insertExact(gas, HUGE, TransferAction.EXECUTE);
        tick(test, energyPipe);
        tick(test, fluidPipe);
        tick(test, gasPipe);

        var destEnergy = capability(test, new BlockPos(4, 1, 1), ValineCapabilities.ENERGY, null);
        var destFluid = capability(test, new BlockPos(4, 1, 3), ValineCapabilities.FLUID, null);
        var destGas = capability(test, new BlockPos(4, 1, 5), ValineCapabilities.GAS, null);
        test.assertTrue(destEnergy.storedExact().equals(HUGE) && sourceEnergy.storedExact().isZero(),
              "The VE battery did not transfer its complete charge");
        test.assertTrue(destFluid.contentsExact().orElseThrow().amount().equals(HUGE) && sourceFluid.contentsExact().isEmpty(),
              "The VF tank did not transfer its complete contents");
        test.assertTrue(destGas.contentsExact().orElseThrow().amount().equals(HUGE) && sourceGas.contentsExact().isEmpty(),
              "The VG tank did not transfer its complete contents");

        for (BlockPos pos : new BlockPos[]{new BlockPos(4, 1, 1), new BlockPos(4, 1, 3), new BlockPos(4, 1, 5)}) {
            var storage = (StorageBlockEntity<?>) test.getBlockEntity(pos);
            storage.load(storage.saveWithoutMetadata());
            test.assertTrue(storage.contents().orElseThrow().amount().equals(HUGE), "Saved storage lost its exact quantity");
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void fluidTankAcceptsAndFillsBuckets(GameTestHelper test) {
        BlockPos relative = new BlockPos(2, 1, 1);
        BlockPos pos = test.absolutePos(relative);
        test.setBlock(relative, ValineRegistries.FLUID_TANK.get());
        var player = test.makeMockPlayer();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var tank = capability(test, relative, ValineCapabilities.FLUID, Direction.UP);

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        test.getBlockState(relative).use(test.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(tank.contentsExact().orElseThrow().amount().equals(ValineAmount.fromLegacy(1000)),
              "A water bucket did not add exactly 1,000 mB");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        test.getBlockState(relative).use(test.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(tank.contentsExact().isEmpty(), "An empty bucket did not retrieve the stored water");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void batteryKeepsNativeJoulePrecision(GameTestHelper test) {
        BlockPos relative = new BlockPos(2, 1, 1);
        test.setBlock(relative, ValineRegistries.ENERGY_BATTERY.get());
        if (ModList.get().isLoaded("mekanism")) {
            MekanismEnergyVerification.checkBattery(test, test.getBlockEntity(relative));
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void storageMenuUsesBoundedLiveQuantities(GameTestHelper test) {
        BlockPos relative = new BlockPos(2, 1, 1);
        BlockPos pos = test.absolutePos(relative);
        test.setBlock(relative, ValineRegistries.FLUID_TANK.get());
        var storage = (StorageBlockEntity<?>) test.getBlockEntity(relative);
        var player = test.makeMockSurvivalPlayer();
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var menu = new StorageMenu(1, player.getInventory(), storage, StorageUnit.VF);
        test.assertTrue(menu.stillValid(player) && menu.slots.size() == 36, "Storage menu did not bind the player inventory");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        test.assertTrue(menu.clickMenuButton(player, StorageMenu.EMPTY_CONTAINER), "The tank UI did not empty a bucket");
        var snapshot = StorageMenu.capture(storage);
        test.assertTrue(snapshot.remainder() == 1000 && snapshot.externalScale() && snapshot.scaleExponent() == 10,
              "A bucket did not update the live gauge and its scale");
        test.assertTrue(menu.clickMenuButton(player, StorageMenu.FILL_CONTAINER), "The tank UI did not fill a bucket");
        test.assertTrue(StorageMenu.capture(storage).equals(StorageSnapshot.EMPTY), "The live gauge did not become empty");
        player.setPos(pos.getX() + 12, pos.getY(), pos.getZ());
        test.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, StorageMenu.EMPTY_CONTAINER),
              "The menu permitted a remote transfer");

        var tank = capability(test, relative, ValineCapabilities.FLUID, null);
        tank.insertExact(FluidKey.fromForgeStack(new FluidStack(Fluids.WATER, 1)), HUGE, TransferAction.EXECUTE);
        var update = new StorageNetwork.Update(menu.containerId, pos, StorageMenu.capture(storage));
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            update.write(packet);
            test.assertTrue(packet.readableBytes() < 128, "A huge tank synchronized its entire amount");
            test.assertTrue(StorageNetwork.Update.read(packet).equals(update), "The snapshot did not survive network encoding");
            menu.apply(update);
            test.assertTrue(menu.snapshot().wholeBits() == HUGE.whole().bitLength(), "The menu lost the large amount's scale");
        } finally {
            packet.release();
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void batteryDropRetainsChargeOnPlacement(GameTestHelper test) {
        ValineAmount charge = new ValineAmount(BigInteger.ONE.shiftLeft(2 * 1024 * 1024 * Byte.SIZE), 19);
        BlockPos relative = new BlockPos(2, 1, 1);
        BlockPos oldPos = test.absolutePos(relative);
        test.setBlock(relative, ValineRegistries.ENERGY_BATTERY.get());
        var oldBattery = test.getBlockEntity(relative);
        var oldCap = oldBattery.getCapability(ValineCapabilities.ENERGY);
        oldCap.resolve().orElseThrow().insertExact(charge, TransferAction.EXECUTE);
        var drops = Block.getDrops(test.getBlockState(relative), test.getLevel(), oldPos, oldBattery);
        test.assertTrue(drops.size() == 1 && drops.get(0).is(ValineRegistries.ENERGY_BATTERY.get().asItem()),
              "The VE battery did not drop as a block item");
        var item = drops.get(0);
        var data = BlockItem.getBlockEntityData(item);
        test.assertTrue(data != null && data.contains(StorageBlockEntity.STORAGE_TAG), "The block drop lost its charge");
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.writeItem(item);
            ItemStack preview = packet.readItem();
            test.assertTrue(preview.is(item.getItem()), "The large battery could not be sent in an inventory packet");
            test.assertTrue(BlockItem.getBlockEntityData(preview) == null, "Oversized charge was sent to the client");
        } finally {
            packet.release();
        }
        test.setBlock(relative, Blocks.AIR);
        test.assertTrue(!oldCap.isPresent(), "The broken battery still exposes a capability");

        BlockPos anchor = relative.east();
        test.setBlock(anchor, Blocks.IRON_BLOCK);
        var player = test.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        BlockPos target = test.absolutePos(anchor);
        var hit = new BlockHitResult(Vec3.atCenterOf(target), Direction.EAST, target, false);
        var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, hit);
        test.assertTrue(((BlockItem) item.getItem()).place(context).consumesAction(), "The carried battery could not be placed");
        var placedBattery = capability(test, anchor.east(), ValineCapabilities.ENERGY, null);
        test.assertTrue(placedBattery.storedExact().equals(charge), "The carried battery did not restore its charge");
        test.succeed();
    }

    private static PipeBlockEntity<?> line(GameTestHelper test, int z, Block storage, Block pipe) {
        test.setBlock(1, 1, z, storage);
        test.setBlock(2, 1, z, pipe);
        test.setBlock(3, 1, z, pipe);
        test.setBlock(4, 1, z, storage);
        var inlet = (PipeBlockEntity<?>) test.getBlockEntity(new BlockPos(2, 1, z));
        CompoundTag saved = inlet.saveWithoutMetadata();
        CompoundTag modes = new CompoundTag();
        modes.putString("west", "pull");
        saved.put("Modes", modes);
        inlet.load(saved);
        return inlet;
    }

    private static void tick(GameTestHelper test, PipeBlockEntity<?> inlet) {
        var level = test.getLevel();
        var state = inlet.getBlockState();
        state.getTicker(level, ValineRegistries.PIPE_ENTITY.get()).tick(level, inlet.getBlockPos(), state, inlet);
    }

    private static <T> T capability(GameTestHelper test, BlockPos pos, Capability<T> cap, @Nullable Direction side) {
        return test.getBlockEntity(pos).getCapability(cap, side).resolve().orElseThrow();
    }
}
