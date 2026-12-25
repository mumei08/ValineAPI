package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import mekanism.api.NBTConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = ValineMod.ID)
public final class ItemPipeGameTests {
    private static final Map<BlockEntity, HiddenInventory> OUTLETS = Collections.synchronizedMap(new WeakHashMap<>());

    @SubscribeEvent
    public static void attachOutput(AttachCapabilitiesEvent<BlockEntity> event) {
        if (event.getObject() instanceof SkullBlockEntity) {
            var output = new HiddenInventory();
            OUTLETS.put(event.getObject(), output);
            LazyOptional<IItemHandler> cap = LazyOptional.of(() -> output);
            event.addCapability(new ResourceLocation(ValineMod.ID, "test_hidden_item_output"), new ICapabilityProvider() {
                @Override
                public <T> LazyOptional<T> getCapability(Capability<T> requested, Direction side) {
                    return ForgeCapabilities.ITEM_HANDLER.orEmpty(requested, cap);
                }
            });
            event.addListener(cap::invalidate);
        }
    }

    private static final class HiddenInventory extends ItemStackHandler {
        boolean processingInput;
        boolean refuseSimulation;
        boolean overestimate;
        boolean outputOnly;
        int freeSpace;
        int received;

        @Override
        public ItemStack getStackInSlot(int slot) {
            return processingInput && !refuseSimulation ? new ItemStack(Items.COAL) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (outputOnly) {
                return stack;
            }
            if (!processingInput) {
                return super.insertItem(slot, stack, simulate);
            }
            if (simulate && refuseSimulation) {
                return stack;
            }
            if (simulate && overestimate) {
                return ItemStack.EMPTY;
            }
            int accepted = Math.min(freeSpace, stack.getCount());
            if (!simulate) {
                freeSpace -= accepted;
                received += accepted;
            }
            return stack.copyWithCount(stack.getCount() - accepted);
        }
    }

    @GameTest(template = "pipe_test")
    public static void itemPipeMovesTaggedStacksWhenChestHasSpace(GameTestHelper test) {
        BlockPos source = new BlockPos(1, 1, 1);
        BlockPos inlet = source.east();
        BlockPos target = inlet.east(2);
        test.setBlock(source, Blocks.CHEST);
        var pipe = placePipe(test, inlet);
        placePipe(test, inlet.east());
        test.setBlock(target, Blocks.CHEST);
        var from = (ChestBlockEntity) test.getBlockEntity(source);
        var to = (ChestBlockEntity) test.getBlockEntity(target);
        ItemStack books = taggedBooks();
        from.setItem(0, books.copy());

        test.runAfterDelay(2, () -> {
            test.assertTrue(from.getItem(0).getCount() == books.getCount(), "NORMAL unexpectedly pulled from a chest");
            for (int slot = 0; slot < to.getContainerSize(); slot++) {
                to.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            var player = test.makeMockPlayer();
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            player.setShiftKeyDown(true);
            BlockPos pos = pipe.getBlockPos();
            var joint = new BlockHitResult(Vec3.atCenterOf(pos).add(-0.42, 0, 0), Direction.UP, pos, false);
            for (int click = 0; click < 2; click++) {
                MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, joint));
            }
            test.assertTrue(pipe.mode(Direction.WEST) == PipeMode.PULL, "Empty hand did not configure the clicked joint");
            test.runAfterDelay(2, () -> {
                test.assertTrue(from.getItem(0).getCount() == books.getCount() && !pipe.saveWithoutMetadata().contains("Buffer"),
                      "A full destination caused items to be extracted");
                to.setItem(0, ItemStack.EMPTY);
                test.succeedWhen(() -> {
                    test.assertTrue(ItemStack.matches(books, to.getItem(0)), "The item count or NBT changed in transit");
                    test.assertTrue(from.getItem(0).isEmpty() && !pipe.saveWithoutMetadata().contains("Buffer"), "The transfer duplicated items");
                });
            });
        });
    }

    @GameTest(template = "pipe_test")
    public static void pullUsesTheActualOutputOfAVirtualSlot(GameTestHelper test) {
        BlockPos source = new BlockPos(1, 1, 1);
        BlockPos target = source.east(3);
        test.setBlock(source, Blocks.PLAYER_HEAD);
        var pipe = placePipe(test, source.east());
        pipe.cycle(Direction.WEST);
        pipe.cycle(Direction.WEST);
        placePipe(test, source.east(2));
        test.setBlock(target, Blocks.CHEST);
        var output = OUTLETS.get(test.getBlockEntity(source));
        ItemStack books = taggedBooks();
        output.setStackInSlot(0, books.copy());
        var chest = (ChestBlockEntity) test.getBlockEntity(target);

        test.succeedWhen(() -> {
            test.assertTrue(ItemStack.matches(books, chest.getItem(0)), "The pipe ignored an extractable item hidden by the slot view");
            test.assertTrue(output.extractItem(0, 1, true).isEmpty(), "The virtual slot was not drained");
        });
    }

    @GameTest(template = "pipe_test")
    public static void pullBuffersAutoEjectedItemsUntilDestinationOpens(GameTestHelper test) {
        BlockPos inlet = new BlockPos(2, 1, 1);
        var pipe = placePipe(test, inlet);
        var outlet = placePipe(test, inlet.east());
        test.setBlock(inlet.east(2), Blocks.CHEST);
        pipe.cycle(Direction.WEST);
        pipe.cycle(Direction.WEST);
        for (int i = 0; i < 3; i++) {
            outlet.cycle(Direction.EAST);
        }
        ItemStack books = taggedBooks();
        var port = pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow();
        long scanBefore = pipe.items.lastScan;
        test.assertTrue(port.insertItem(0, books, true).isEmpty() && pipe.items.pending().isEmpty() && pipe.items.lastScan == scanBefore,
              "Simulation occupied the buffer or marked the network as ticked");
        test.assertTrue(port.insertItem(0, books, false).isEmpty() && ItemStack.matches(books, pipe.items.pending()),
              "The pipe did not retain auto-ejected items while disconnected");
        test.assertTrue(port.extractItem(0, books.getCount(), false).isEmpty(), "The source could pull its items back from the pipe");
        test.assertTrue(ItemStack.matches(books, port.insertItem(0, books, false)), "A second batch overwrote the buffer");
        var target = (ChestBlockEntity) test.getBlockEntity(inlet.east(2));
        outlet.cycle(Direction.EAST);
        test.succeedWhen(() -> {
            test.assertTrue(ItemStack.matches(books, target.getItem(0)) && pipe.items.pending().isEmpty(),
                  "The PULL face did not forward the pending stack after reconnection");
        });
    }

    @GameTest(template = "pipe_test")
    public static void directInsertionUsesMachineSlotsDespiteTheirDisplayedContents(GameTestHelper test) {
        checkProcessingInput(test, false);
    }

    @GameTest(template = "pipe_test")
    public static void directInsertionReachesMachineThatOnlyAcceptsOnExecution(GameTestHelper test) {
        checkProcessingInput(test, true);
    }

    private static void checkProcessingInput(GameTestHelper test, boolean refuseSimulation) {
        BlockPos inlet = new BlockPos(2, 1, 1);
        var pipe = placePipe(test, inlet);
        placePipe(test, inlet.east());
        BlockPos target = inlet.east(2);
        test.setBlock(target, Blocks.PLAYER_HEAD);
        var machine = OUTLETS.get(test.getBlockEntity(target));
        machine.processingInput = true;
        machine.refuseSimulation = refuseSimulation;
        machine.freeSpace = 7;
        ItemStack books = taggedBooks();
        var port = pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow();
        var remainder = port.insertItem(0, books, false);
        test.assertTrue(machine.received == 7 && remainder.isEmpty() && ItemStack.matches(pipe.items.pending(), books.copyWithCount(10)),
              "The pipe did not retain the part rejected by the machine");
        test.assertTrue(ItemStack.matches(books, port.insertItem(0, books, false)) && machine.received == 7,
              "A full receiver consumed or lost the pending stack");
        machine.freeSpace = 10;
        test.succeedWhen(() -> test.assertTrue(machine.received == 17 && pipe.items.pending().isEmpty(),
              "The machine did not receive the remaining items on retry"));
    }

    @GameTest(template = "pipe_test")
    public static void directBioFuelReachesEverythingGenerator(GameTestHelper test) {
        if (!ModList.get().isLoaded("mek_everything_generator")) {
            test.succeed();
            return;
        }
        BlockPos inlet = new BlockPos(2, 1, 1);
        var pipe = placePipe(test, inlet);
        placePipe(test, inlet.east());
        var fuel = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mekanism", "bio_fuel"));
        var port = pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow();
        BlockPos target = inlet.east(2);
        var generator = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mek_everything_generator", "everything_generator"));
        test.setBlock(target, generator);
        var entity = test.getBlockEntity(target);
        var before = entity.saveWithoutMetadata().getCompound("scrapItemHandler");
        test.assertTrue(port.insertItem(0, new ItemStack(fuel, 64), false).isEmpty()
              && !before.equals(entity.saveWithoutMetadata().getCompound("scrapItemHandler")),
              "Mekanism Everything Generator did not consume the directly delivered biofuel on its west face");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void bufferedBioFuelReachesEverythingGenerator(GameTestHelper test) {
        if (!ModList.get().isLoaded("mek_everything_generator")) {
            test.succeed();
            return;
        }
        BlockPos inlet = new BlockPos(2, 1, 1);
        test.setBlock(inlet, ValineRegistries.UNIVERSAL_PIPE.get());
        var pipe = (PipeBlockEntity) test.getBlockEntity(inlet);
        var outlet = placePipe(test, inlet.east());
        outlet.cycle(Direction.EAST);
        var fuel = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mekanism", "bio_fuel"));
        var port = pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow();
        test.assertTrue(port.insertItem(0, new ItemStack(fuel, 64), false).isEmpty() && pipe.bufferedItemCount() == 64,
              "The disconnected line failed to retain the biofuel");
        pipe.load(pipe.saveWithoutMetadata());
        BlockPos target = inlet.east(2);
        test.setBlock(target, ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mek_everything_generator", "everything_generator")));
        var entity = test.getBlockEntity(target);
        var before = entity.saveWithoutMetadata().getCompound("scrapItemHandler");
        PipeBlockEntity.tick(test.getLevel(), pipe.getBlockPos(), pipe.getBlockState(), pipe);
        test.assertTrue(pipe.bufferedItemCount() == 0 && !before.equals(entity.saveWithoutMetadata().getCompound("scrapItemHandler")),
              "The saved biofuel did not reach Everything Generator via the PUSH face");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void pullsFromMekanismMachineOutput(GameTestHelper test) {
        if (!ModList.get().isLoaded("mekanism")) {
            test.succeed();
            return;
        }
        BlockPos machinePos = new BlockPos(4, 1, 1);
        var machineBlock = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mekanism", "pressurized_reaction_chamber"));
        test.setBlock(machinePos, machineBlock.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        var machine = test.getBlockEntity(machinePos);
        var substrate = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mekanism", "substrate"));
        var slot = new CompoundTag();
        slot.putByte(NBTConstants.SLOT, (byte) 1);
        slot.put(NBTConstants.ITEM, new ItemStack(substrate, 12).serializeNBT());
        var slots = new ListTag();
        slots.add(slot);
        var saved = machine.saveWithoutMetadata();
        saved.put(NBTConstants.ITEMS, slots);
        machine.load(saved);
        var output = machine.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow();
        test.assertTrue(output.extractItem(0, 12, true).getCount() == 12, "The test did not target a Mekanism item output face");

        var inlet = placePipe(test, machinePos.west());
        inlet.cycle(Direction.EAST);
        inlet.cycle(Direction.EAST);
        placePipe(test, machinePos.west(2));
        test.setBlock(machinePos.west(3), Blocks.CHEST);
        var chest = (ChestBlockEntity) test.getBlockEntity(machinePos.west(3));
        test.succeedWhen(() -> {
            test.assertTrue(chest.getItem(0).is(substrate) && chest.getItem(0).getCount() == 12,
                  "The pipe did not pull from the Mekanism output slot");
            test.assertTrue(output.getStackInSlot(0).isEmpty(), "The Mekanism output was not drained");
        });
    }

    @GameTest(template = "pipe_test")
    public static void itemPipeUsesTheFurnaceInputFace(GameTestHelper test) {
        BlockPos source = new BlockPos(1, 2, 1);
        BlockPos inlet = source.east();
        BlockPos target = inlet.east().below();
        test.setBlock(source, Blocks.BARREL);
        var pipe = placePipe(test, inlet);
        pipe.cycle(Direction.WEST);
        pipe.cycle(Direction.WEST);
        placePipe(test, inlet.east());
        test.setBlock(target, Blocks.FURNACE);
        var inventory = test.getBlockEntity(source).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.EAST).resolve().orElseThrow();
        var furnace = (FurnaceBlockEntity) test.getBlockEntity(target);
        inventory.insertItem(0, new ItemStack(Items.RAW_IRON, 5), false);
        test.succeedWhen(() -> {
            test.assertTrue(furnace.getItem(0).is(Items.RAW_IRON) && furnace.getItem(0).getCount() == 5,
                  "The furnace did not receive items into its top input slot");
            test.assertTrue(furnace.getItem(1).isEmpty() && inventory.getStackInSlot(0).isEmpty(),
                  "The item pipe did not honor the furnace input side");
        });
    }

    @GameTest(template = "pipe_test")
    public static void itemPipeDrainsMultipleStacksInOneTick(GameTestHelper test) {
        BlockPos source = new BlockPos(1, 1, 1);
        BlockPos target = source.east(3);
        test.setBlock(source, Blocks.CHEST);
        var pipe = placePipe(test, source.east());
        pipe.cycle(Direction.WEST);
        pipe.cycle(Direction.WEST);
        placePipe(test, source.east(2));
        test.setBlock(target, Blocks.CHEST);
        var from = (ChestBlockEntity) test.getBlockEntity(source);
        var to = (ChestBlockEntity) test.getBlockEntity(target);
        for (int slot = 0; slot < from.getContainerSize(); slot++) {
            from.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }

        PipeBlockEntity.tick(test.getLevel(), pipe.getBlockPos(), pipe.getBlockState(), pipe);
        test.assertTrue(from.isEmpty() && !pipe.saveWithoutMetadata().contains("Buffer"), "The item pipe did not move the entire inventory in one tick");
        for (int slot = 0; slot < to.getContainerSize(); slot++) {
            test.assertTrue(to.getItem(slot).is(Items.COBBLESTONE) && to.getItem(slot).getCount() == 64,
                  "The destination lost items during bulk transfer");
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void oldItemPipeKeepsLegacyContentsUntilBroken(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 1);
        var pipe = placePipe(test, pos);
        var capability = pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST);
        placePipe(test, pos.east());
        ItemStack books = taggedBooks();
        var saved = pipe.saveWithoutMetadata();
        saved.put("Buffer", books.save(new CompoundTag()));
        saved.putLong("Origin", pipe.getBlockPos().west().asLong());
        pipe.load(saved);
        test.assertTrue(ItemStack.matches(books, ItemStack.of(pipe.saveWithoutMetadata().getCompound("Buffer"))),
              "Unticked chunks lost their legacy items");

        BlockPos absolute = test.absolutePos(pos);
        var neighbor = (PipeBlockEntity) test.getBlockEntity(pos.east());
        PipeBlockEntity.tick(test.getLevel(), neighbor.getBlockPos(), neighbor.getBlockState(), neighbor);
        test.assertTrue(ItemStack.matches(books, pipe.items.pending()), "Legacy contents were not retained");
        test.getLevel().destroyBlock(absolute, true);
        test.assertTrue(!capability.isPresent(), "The removed pipe still exposed its item handler");
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(absolute).inflate(1));
        test.assertTrue(drops.stream().filter(drop -> ItemStack.matches(books, drop.getItem())).count() == 1,
              "Buffered items did not drop once with their data intact");
        test.assertTrue(drops.stream().filter(drop -> drop.getItem().is(ValineRegistries.ITEM_PIPE.get().asItem())
              && !drop.getItem().hasTag()).count() == 1, "The pipe did not drop as a separate clean item");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void pushPortLetsMachinesExtractDirectlyFromSource(GameTestHelper test) {
        BlockPos source = new BlockPos(1, 1, 1);
        test.setBlock(source, Blocks.CHEST);
        var chest = (ChestBlockEntity) test.getBlockEntity(source);
        ItemStack books = taggedBooks();
        chest.setItem(0, books.copy());
        var inlet = placePipe(test, source.east());
        inlet.cycle(Direction.WEST);
        inlet.cycle(Direction.WEST);
        var outlet = placePipe(test, source.east(2));
        outlet.cycle(Direction.EAST);
        var port = outlet.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.EAST).resolve().orElseThrow();
        test.assertTrue(ItemStack.matches(books, port.getStackInSlot(0)) && ItemStack.matches(books, chest.getItem(0)),
              "The PUSH preview did not show the source without modifying it");
        test.assertTrue(ItemStack.matches(books.copyWithCount(3), port.extractItem(0, 3, false))
              && ItemStack.matches(books.copyWithCount(14), chest.getItem(0)),
              "The PUSH face did not extract directly from the source");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void partiallyRejectedPullRemainsBuffered(GameTestHelper test) {
        checkRejectedPull(test, false);
    }

    @GameTest(template = "pipe_test")
    public static void partiallyRejectedOutputOnlyPullRemainsBuffered(GameTestHelper test) {
        checkRejectedPull(test, true);
    }

    private static void checkRejectedPull(GameTestHelper test, boolean outputOnly) {
        BlockPos source = new BlockPos(1, 1, 1);
        BlockPos inlet = source.east();
        BlockPos target = inlet.east(2);
        test.setBlock(source, Blocks.PLAYER_HEAD);
        var machine = OUTLETS.get(test.getBlockEntity(source));
        machine.outputOnly = outputOnly;
        ItemStack books = taggedBooks();
        machine.setStackInSlot(0, books.copy());
        var pipe = placePipe(test, inlet);
        pipe.cycle(Direction.WEST);
        pipe.cycle(Direction.WEST);
        placePipe(test, inlet.east());
        test.setBlock(target, Blocks.PLAYER_HEAD);
        var receiver = OUTLETS.get(test.getBlockEntity(target));
        receiver.processingInput = true;
        receiver.overestimate = true;
        receiver.freeSpace = 7;

        PipeBlockEntity.tick(test.getLevel(), pipe.getBlockPos(), pipe.getBlockState(), pipe);
        ItemStack returned = machine.extractItem(0, 64, true);
        var dropped = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pipe.getBlockPos()).inflate(1));
        int droppedCount = dropped.stream().filter(entity -> ItemStack.isSameItemSameTags(entity.getItem(), books))
              .mapToInt(entity -> entity.getItem().getCount()).sum();
        test.assertTrue(receiver.received == 7 && returned.isEmpty() && droppedCount == 0,
              "Items rejected during delivery were returned, dropped or duplicated");
        pipe.load(pipe.saveWithoutMetadata());
        test.assertTrue(ItemStack.matches(books.copyWithCount(10), pipe.items.pending()),
              "Rejected items did not survive the reload");
        receiver.freeSpace = 10;
        test.succeedWhen(() -> test.assertTrue(receiver.received == 17 && pipe.items.pending().isEmpty(),
              "The pipe did not retry exactly the rejected portion"));
    }

    @GameTest(template = "pipe_test")
    public static void pushPortCanRecoverABufferAcrossMixedPipes(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 1);
        test.setBlock(pos, ValineRegistries.UNIVERSAL_PIPE.get());
        var inlet = (PipeBlockEntity) test.getBlockEntity(pos);
        var outlet = placePipe(test, pos.east());
        outlet.cycle(Direction.EAST);
        var port = outlet.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.EAST).resolve().orElseThrow();
        var books = taggedBooks().copyWithCount(256);
        inlet.items.keep(books, inlet.getBlockPos().west());
        inlet.load(inlet.saveWithoutMetadata());
        test.assertTrue(ItemStack.matches(books, port.getStackInSlot(0)), "An oversized batch was truncated");
        test.assertTrue(ItemStack.matches(books.copyWithCount(3), port.extractItem(0, 3, false))
              && ItemStack.matches(books.copyWithCount(253), inlet.items.pending()), "PUSH miscounted the pending batch");
        test.succeed();
    }

    private static PipeBlockEntity placePipe(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, ValineRegistries.ITEM_PIPE.get());
        return (PipeBlockEntity) test.getBlockEntity(pos);
    }

    private static ItemStack taggedBooks() {
        var books = new ItemStack(Items.BOOK, 17);
        books.getOrCreateTag().putString("ValineTest", "Keep this item data");
        return books;
    }
}
