package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.api.BigEnergyHandler;
import com.kaede.ValineAPI.api.BigEnergyStorage;
import com.kaede.ValineAPI.api.BigFluidTank;
import com.kaede.ValineAPI.api.BigGasTank;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.internal.compat.MekanismEnergyVerification;
import com.kaede.ValineAPI.internal.compat.MekanismChemicals;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.resource.ResourceCapabilities;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import java.math.BigInteger;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = ValineMod.ID)
public final class PipeGameTests {
    private static final BigInteger HUGE = BigInteger.ONE.shiftLeft(32_767);
    private static final Map<BlockEntity, Machine> MACHINES = Collections.synchronizedMap(new WeakHashMap<>());

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<BlockEntity> event) {
        if (event.getObject() instanceof BarrelBlockEntity) {
            Machine machine = new Machine();
            MACHINES.put(event.getObject(), machine);
            event.addCapability(new ResourceLocation(ValineMod.ID, "test_machine"), machine);
            event.addListener(machine::invalidate);
        }
    }

    @GameTest(template = "pipe_test")
    public static void hugeEnergyAndDeferredDelivery(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        line.source.energy.insert(HUGE, TransferAction.EXECUTE);
        line.sink.limit = BigInteger.valueOf(7);
        line.tick();
        test.assertTrue(line.source.energy.stored().signum() == 0, "Did not extract the full BigInteger in one tick");
        test.assertTrue(line.sink.energy.stored().equals(BigInteger.valueOf(7)), "Unexpected delivered amount");
        test.assertTrue(line.input.resource(ResourceKind.ENERGY).input.port().contents().get(0).amount().equals(ValineAmount.of(HUGE.subtract(BigInteger.valueOf(7)))),
              "Transfer remainder was not retained");

        line.input.load(line.input.saveWithoutMetadata());
        test.assertTrue(line.input.mode(Direction.WEST) == PipeMode.PULL, "Did not restore the face mode");
        line.output.cycle(Direction.EAST);
        line.output.cycle(Direction.EAST);
        line.output.cycle(Direction.EAST);
        line.sink.limit = null;
        test.runAfterDelay(2, () -> {
            test.assertTrue(line.sink.energy.stored().equals(BigInteger.valueOf(7)), "Delivered to a disconnected face");
            line.output.cycle(Direction.EAST);
            test.succeedWhen(() -> {
                test.assertTrue(line.sink.energy.stored().equals(HUGE), "Deferred energy did not arrive");
                test.assertTrue(line.input.resource(ResourceKind.ENERGY).input.port().contents().isEmpty(), "Buffer still contains energy");
            });
        });
    }

    @GameTest(template = "pipe_test")
    public static void forgeEnergyAtIntLimit(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        line.source.nativeEnergy = true;
        line.sink.nativeEnergy = true;
        line.source.forgeEnergy.receiveEnergy(Integer.MAX_VALUE, false);
        line.tick();
        test.assertTrue(line.source.forgeEnergy.getEnergyStored() == 0, "Forge source was not drained");
        test.assertTrue(line.sink.forgeEnergy.getEnergyStored() == Integer.MAX_VALUE, "FE transfer was capped below int range");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void oneVeProducesFeAtNativeRate(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        line.source.exactEnergy = true;
        line.sink.nativeEnergy = true;
        line.source.energy.insert(BigInteger.ONE, TransferAction.EXECUTE);
        line.tick();
        test.assertTrue(line.sink.forgeEnergy.getEnergyStored() == Integer.MAX_VALUE, "One VE did not supply the native FE limit");
        test.assertTrue(line.source.energy.storedExact().equals(ValineAmount.fromLegacy(Long.MAX_VALUE - Integer.MAX_VALUE)),
              "FE transfer changed the remaining quantity");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void normalCablePowersForgeMachineFromBattery(GameTestHelper test) {
        var battery = placeBatteryLine(test, Blocks.BARREL);
        BlockPos extraBatteryPos = new BlockPos(2, 1, 2);
        test.setBlock(extraBatteryPos, ValineRegistries.ENERGY_BATTERY.get());
        var extraBattery = test.getBlockEntity(extraBatteryPos).getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow();
        var sink = MACHINES.get(test.getBlockEntity(new BlockPos(4, 1, 1)));
        sink.nativeEnergy = true;
        battery.insert(BigInteger.ONE, TransferAction.EXECUTE);

        test.succeedWhen(() -> {
            test.assertTrue(sink.forgeEnergy.getEnergyStored() == Integer.MAX_VALUE, "The normal cables did not power the FE machine");
            test.assertTrue(extraBattery.storedExact().isZero(), "The cable automatically moved charge to another battery");
            test.assertTrue(battery.storedExact().equals(ValineAmount.fromLegacy(Long.MAX_VALUE - Integer.MAX_VALUE)),
                  "The battery lost more than the FE machine received");
        });
    }

    @GameTest(template = "pipe_test")
    public static void normalCablePowersMekanismSmelterFromBattery(GameTestHelper test) {
        if (!ModList.get().isLoaded("mekanism")) {
            test.succeed();
            return;
        }
        var smelter = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("mekanism", "energized_smelter"));
        placeBatteryLine(test, smelter);
        MekanismEnergyVerification.checkMachineSupply(test, test.getBlockEntity(new BlockPos(1, 1, 1)),
              test.getBlockEntity(new BlockPos(4, 1, 1)));
    }

    @GameTest(template = "pipe_test")
    public static void automaticBatteryOutputRetainsUndeliveredCharge(GameTestHelper test) {
        var battery = placeBatteryLine(test, Blocks.BARREL);
        var inlet = (PipeBlockEntity) test.getBlockEntity(new BlockPos(2, 1, 1));
        var sink = MACHINES.get(test.getBlockEntity(new BlockPos(4, 1, 1)));
        BlockPos extraBatteryPos = new BlockPos(2, 1, 2);
        test.setBlock(extraBatteryPos, ValineRegistries.ENERGY_BATTERY.get());
        var extraBattery = test.getBlockEntity(extraBatteryPos).getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow();
        BigInteger charge = BigInteger.TWO;
        sink.limit = BigInteger.ONE;
        battery.insert(charge, TransferAction.EXECUTE);

        PipeBlockEntity.tick(test.getLevel(), inlet.getBlockPos(), inlet.getBlockState(), inlet);
        test.assertTrue(sink.energy.stored().equals(BigInteger.ONE) && battery.storedExact().isZero(),
              "The machine did not accept part of the automatic transfer");
        test.assertTrue(inlet.resource(ResourceKind.ENERGY).output.port().contents().get(0).amount().equals(ValineAmount.ONE), "Undelivered charge was not buffered");
        inlet.load(inlet.saveWithoutMetadata());
        sink.limit = BigInteger.ZERO;
        test.runAfterDelay(2, () -> {
            test.assertTrue(extraBattery.storedExact().isZero(), "Buffered charge went to another battery after reloading");
            sink.limit = null;
            test.succeedWhen(() -> {
                test.assertTrue(sink.energy.stored().equals(charge), "The machine did not receive the buffered charge");
                test.assertTrue(inlet.resource(ResourceKind.ENERGY).output.port().contents().isEmpty(), "Delivered charge remained in the buffer");
            });
        });
    }

    @GameTest(template = "pipe_test")
    public static void combinesFeForWholeVeReceiver(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        line.source.nativeEnergy = true;
        line.source.forgeEnergy.receiveEnergy(19, false);
        var input = line.input.getCapability(ValineCapabilities.ENERGY, Direction.UP).resolve().orElseThrow();
        input.insertExact(ValineAmount.fromLegacy(Long.MAX_VALUE - 19), TransferAction.EXECUTE);
        line.tick();
        test.assertTrue(line.sink.energy.stored().equals(BigInteger.ONE), "One whole VE was not assembled from FE");
        test.assertTrue(line.input.resource(ResourceKind.ENERGY).input.port().contents().isEmpty(), "Unaccounted FE remained in the pipe");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void forgeFluidAtIntLimit(GameTestHelper test) {
        Line line = line(test, ValineRegistries.FLUID_PIPE.get());
        var water = new FluidStack(Fluids.WATER, Integer.MAX_VALUE);
        line.source.fluid.fill(water, FluidAction.EXECUTE);
        line.tick();
        test.assertTrue(line.source.fluid.getFluidAmount() == 0, "Forge fluid source was not drained");
        test.assertTrue(line.sink.fluid.getFluid().isFluidEqual(water), "Liquid identity changed");
        test.assertTrue(line.sink.fluid.getFluidAmount() == Integer.MAX_VALUE, "Liquid transfer was capped below int range");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void oneVfProducesMbAtNativeRate(GameTestHelper test) {
        Line line = line(test, ValineRegistries.FLUID_PIPE.get());
        line.source.exactFluid = true;
        var water = FluidKey.fromForgeStack(new FluidStack(Fluids.WATER, 1));
        line.source.valineFluid.insert(water, BigInteger.ONE, TransferAction.EXECUTE);
        line.tick();
        test.assertTrue(line.sink.fluid.getFluidAmount() == Integer.MAX_VALUE, "One VF did not supply the native liquid limit");
        var remaining = line.source.valineFluid.contentsExact().orElseThrow().amount();
        test.assertTrue(remaining.equals(ValineAmount.fromLegacy(Long.MAX_VALUE - Integer.MAX_VALUE)),
              "Liquid transfer changed the remaining quantity");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void mekanismGasAndConfigurator(GameTestHelper test) {
        if (!ModList.get().isLoaded("mekanism")) {
            test.succeed();
            return;
        }
        Line line = line(test, ValineRegistries.GAS_PIPE.get());
        line.input.cycle(Direction.WEST);
        line.input.cycle(Direction.WEST);
        var wrench = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mekanism", "configurator"));
        var player = test.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(wrench));
        player.setShiftKeyDown(true);
        BlockPos pos = line.input.getBlockPos();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false);
        for (int click = 0; click < 2; click++) {
            var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit);
            test.assertTrue(MinecraftForge.EVENT_BUS.post(event), "Configurator click did not reach the pipe");
        }
        test.assertTrue(line.input.mode(Direction.WEST) == PipeMode.PULL, "Configurator did not select PULL");

        var hydrogen = new ResourceLocation("mekanism", "hydrogen");
        line.sink.exactGas = true;
        line.source.gas.insert(hydrogen, BigInteger.TWO, TransferAction.EXECUTE);
        line.tick();
        test.assertTrue(line.source.gas.contents().orElseThrow().amount().equals(BigInteger.ONE), "Gas draw exceeded one native long");
        test.assertTrue(line.sink.gas.contents().orElseThrow().amount().equals(BigInteger.ONE), "Long.MAX_VALUE gas mB did not yield one VG");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void configuratorTargetsTheJointFromAbove(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        line.tick();
        BlockPos pos = line.input.getBlockPos();
        Vec3 ray = Vec3.atCenterOf(pos).add(0.42, 0, 0);
        BlockHitResult hit = line.input.getBlockState().getShape(test.getLevel(), pos)
              .clip(ray.add(0, 1, 0), ray.add(0, -1, 0), pos);
        test.assertTrue(hit != null && hit.getDirection() == Direction.UP, "Test ray did not hit the arm from above");
        test.assertTrue(PipeBlock.wrenchSide(line.input.getBlockState(), hit) == Direction.EAST,
              "The top face of the eastern joint did not target EAST");
        var centerHit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 3.0 / 16.0, 0), Direction.UP, pos, false);
        test.assertTrue(PipeBlock.wrenchSide(line.input.getBlockState(), centerHit) == Direction.UP,
              "The pipe center did not retain physical-face targeting");
        if (ModList.get().isLoaded("mekanism")) {
            var player = test.makeMockPlayer();
            var configurator = ForgeRegistries.ITEMS.getValue(new ResourceLocation("mekanism", "configurator"));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(configurator));
            player.setShiftKeyDown(true);
            var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit);
            test.assertTrue(MinecraftForge.EVENT_BUS.post(event), "Configurator did not handle the joint");
            test.assertTrue(line.input.mode(Direction.EAST) == PipeMode.PUSH && line.input.mode(Direction.UP) == PipeMode.NORMAL,
                  "The wrench changed a face other than the joint");
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void transfersMaximumMekanismJoules(GameTestHelper test) {
        if (ModList.get().isLoaded("mekanism")) {
            Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
            line.source.nativeEnergy = true;
            line.sink.nativeEnergy = true;
            line.source.forgeEnergy.receiveEnergy(Integer.MAX_VALUE, false);
            MekanismEnergyVerification.transferMaximum(test, line.source.nativeCaps, line.sink.nativeCaps, line::tick);
            test.assertTrue(line.source.forgeEnergy.getEnergyStored() == Integer.MAX_VALUE, "The FE path was used for a native endpoint");
        }
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void universalPipeMovesFourResourcesInOneTick(GameTestHelper test) {
        Line line = line(test, ValineRegistries.UNIVERSAL_PIPE.get());
        line.source.exactGas = line.sink.exactGas = true;
        var gas = new ResourceLocation(ValineMod.ID, "test_gas");
        line.source.gas.insert(gas, BigInteger.TWO, TransferAction.EXECUTE);
        line.source.energy.insert(HUGE, TransferAction.EXECUTE);
        line.source.fluid.fill(new FluidStack(Fluids.WATER, 125), FluidAction.EXECUTE);
        var from = (BarrelBlockEntity) test.getBlockEntity(new BlockPos(1, 1, 1));
        var to = (BarrelBlockEntity) test.getBlockEntity(new BlockPos(4, 1, 1));
        from.setItem(0, new ItemStack(Items.IRON_INGOT, 54));
        line.tick();
        test.assertTrue(line.sink.energy.stored().equals(HUGE) && line.source.energy.storedExact().isZero(), "VE was skipped");
        test.assertTrue(line.sink.fluid.getFluidAmount() == 125 && line.source.fluid.isEmpty(), "VF was skipped");
        test.assertTrue(line.sink.gas.contents().orElseThrow().amount().equals(BigInteger.TWO)
              && line.source.gas.contents().isEmpty(), "VG was skipped");
        test.assertTrue(to.getItem(0).getCount() == 54 && from.isEmpty(), "Items were skipped");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void universalPipePersistsAndSeparatesAllFourBuffers(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos, ValineRegistries.UNIVERSAL_PIPE.get());
        var pipe = (PipeBlockEntity) test.getBlockEntity(pos);
        var gas = new ResourceLocation(ValineMod.ID, "test_gas");
        var water = FluidKey.fromForgeStack(new FluidStack(Fluids.WATER, 1));
        var side = Direction.WEST;
        pipe.getCapability(ValineCapabilities.ENERGY, side).resolve().orElseThrow().insert(HUGE, TransferAction.EXECUTE);
        pipe.getCapability(ValineCapabilities.FLUID, side).resolve().orElseThrow().insert(water, BigInteger.ONE, TransferAction.EXECUTE);
        pipe.getCapability(ValineCapabilities.GAS, side).resolve().orElseThrow().insert(gas, BigInteger.TWO, TransferAction.EXECUTE);
        pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve().orElseThrow().insertItem(0, new ItemStack(Items.DIAMOND, 5), false);
        pipe.load(pipe.saveWithoutMetadata());
        test.setBlock(pos.east(), ValineRegistries.ENERGY_PIPE.get());
        test.setBlock(pos.east(2), ValineRegistries.ENERGY_BATTERY.get());
        test.setBlock(pos.south(), ValineRegistries.FLUID_PIPE.get());
        test.setBlock(pos.south(2), ValineRegistries.FLUID_TANK.get());
        test.setBlock(pos.north(), ValineRegistries.GAS_TANK.get());
        test.setBlock(pos.above(), Blocks.CHEST);
        var branch = (PipeBlockEntity) test.getBlockEntity(pos.east());
        PipeBlockEntity.tick(test.getLevel(), branch.getBlockPos(), branch.getBlockState(), branch);
        PipeBlockEntity.tick(test.getLevel(), pipe.getBlockPos(), pipe.getBlockState(), pipe);
        var state = pipe.getBlockState();
        test.assertTrue(state.getValue(BlockStateProperties.EAST) && state.getValue(BlockStateProperties.SOUTH)
              && state.getValue(BlockStateProperties.NORTH) && state.getValue(BlockStateProperties.UP),
              "The last scanned channel erased other connections");
        test.assertTrue(test.getBlockEntity(pos.east(2)).getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow()
              .stored().equals(HUGE), "VE did not cross the dedicated branch");
        test.assertTrue(test.getBlockEntity(pos.south(2)).getCapability(ValineCapabilities.FLUID).resolve().orElseThrow()
              .contents().orElseThrow().key().equals(water), "VF did not cross the dedicated branch");
        test.assertTrue(test.getBlockEntity(pos.north()).getCapability(ValineCapabilities.GAS).resolve().orElseThrow()
              .contents().orElseThrow().amount().equals(BigInteger.TWO), "VG was lost after saving");
        test.assertTrue(test.getBlockEntity(pos.above()).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN)
              .resolve().orElseThrow().getStackInSlot(0).getCount() == 5, "The item buffer was lost after saving");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void pushOnlyBatteryBlocksAllBypasses(GameTestHelper test) {
        Line line = line(test, ValineRegistries.ENERGY_PIPE.get());
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos, ValineRegistries.ENERGY_BATTERY.get());
        line.input.cycle(Direction.SOUTH);
        var cachedInput = line.input.getCapability(ValineCapabilities.ENERGY, Direction.UP).resolve().orElseThrow();
        line.input.cycle(Direction.UP);
        var push = line.input.getCapability(ValineCapabilities.ENERGY, Direction.UP).resolve().orElseThrow();
        line.input.getCapability(ValineCapabilities.ENERGY, Direction.NORTH).resolve().orElseThrow()
              .insert(BigInteger.ONE, TransferAction.EXECUTE);
        test.assertTrue(cachedInput.extract(BigInteger.ONE, TransferAction.EXECUTE).signum() == 0,
              "A cached NORMAL handler became an extractor after changing the mode");
        test.assertTrue(push.extract(BigInteger.ONE, TransferAction.EXECUTE).signum() == 0, "PUSH bypassed storage before tick");
        line.source.energy.insert(BigInteger.TWO, TransferAction.EXECUTE);
        line.tick();
        var battery = test.getBlockEntity(pos).getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow();
        test.assertTrue(battery.stored().intValueExact() == 3 && line.sink.energy.storedExact().isZero(),
              "A machine received VE without passing through the battery");
        test.assertTrue(push.extract(BigInteger.ONE, TransferAction.EXECUTE).signum() == 0, "PUSH drained an input-only battery");
        line.input.cycle(Direction.SOUTH);
        test.assertTrue(push.extract(BigInteger.ONE, TransferAction.EXECUTE).equals(BigInteger.ONE),
              "PUSH could not draw from a connected storage output");
        test.succeedWhen(() -> test.assertTrue(battery.storedExact().isZero() && line.sink.energy.stored().equals(BigInteger.TWO),
              "Enabling battery output did not restore delivery"));
    }

    @GameTest(template = "pipe_test")
    public static void conflictingTankPreventsDirectSupplyAndStillDrains(GameTestHelper test) {
        Line line = line(test, ValineRegistries.FLUID_PIPE.get());
        BlockPos tankPos = new BlockPos(2, 1, 2);
        test.setBlock(tankPos, ValineRegistries.FLUID_TANK.get());
        var tank = test.getBlockEntity(tankPos).getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().orElseThrow();
        tank.fill(new FluidStack(Fluids.LAVA, 100), FluidAction.EXECUTE);
        line.input.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).resolve().orElseThrow()
              .fill(new FluidStack(Fluids.WATER, 27), FluidAction.EXECUTE);
        line.source.fluid.fill(new FluidStack(Fluids.WATER, 50), FluidAction.EXECUTE);
        line.tick();
        test.assertTrue(line.source.fluid.getFluidAmount() == 50 && line.sink.fluid.getFluid().getFluid() == Fluids.LAVA
              && line.sink.fluid.getFluidAmount() == 100, "The incompatible fluid bypassed or blocked the tank");
        line.sink.fluid.drain(100, FluidAction.EXECUTE);
        test.succeedWhen(() -> test.assertTrue(line.sink.fluid.getFluidAmount() == 77 && line.source.fluid.isEmpty()
              && tank.getFluidInTank(0).isEmpty(), "Pending fluid was not routed after storage became available"));
    }

    @GameTest(template = "pipe_test")
    public static void outputOnlyVgTankBlocksDirectGasSupply(GameTestHelper test) {
        Line line = line(test, ValineRegistries.UNIVERSAL_PIPE.get());
        line.source.exactGas = line.sink.exactGas = true;
        var gas = new ResourceLocation(ValineMod.ID, "test_gas");
        line.source.gas.insert(gas, BigInteger.TWO, TransferAction.EXECUTE);
        line.source.energy.insert(BigInteger.ONE, TransferAction.EXECUTE);
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos, ValineRegistries.GAS_TANK.get());
        line.input.cycle(Direction.SOUTH);
        line.input.cycle(Direction.SOUTH);
        line.tick();
        test.assertTrue(line.sink.gas.contentsExact().isEmpty() && line.source.gas.contents().orElseThrow().amount().equals(BigInteger.TWO),
              "An output-only VG tank allowed the source to bypass storage");
        test.assertTrue(line.sink.energy.stored().equals(BigInteger.ONE), "A VG tank incorrectly blocked VE");
        line.input.cycle(Direction.SOUTH);
        line.input.cycle(Direction.SOUTH);
        test.succeedWhen(() -> test.assertTrue(line.source.gas.contentsExact().isEmpty()
              && line.sink.gas.contents().orElseThrow().amount().equals(BigInteger.TWO), "NORMAL VG storage did not supply the machine"));
    }

    @GameTest(template = "pipe_test")
    public static void pushReadsRemoteBuffersWithoutBypassingStorage(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 1);
        test.setBlock(pos, ValineRegistries.ENERGY_PIPE.get());
        test.setBlock(pos.east(), ValineRegistries.UNIVERSAL_PIPE.get());
        var inlet = (PipeBlockEntity) test.getBlockEntity(pos);
        var outlet = (PipeBlockEntity) test.getBlockEntity(pos.east());
        outlet.cycle(Direction.EAST);
        var push = outlet.getCapability(ValineCapabilities.ENERGY, Direction.EAST).resolve().orElseThrow();
        var input = inlet.getCapability(ValineCapabilities.ENERGY, Direction.WEST).resolve().orElseThrow();
        input.insert(BigInteger.TWO, TransferAction.EXECUTE);
        test.assertTrue(push.extract(BigInteger.ONE, TransferAction.SIMULATE).equals(BigInteger.ONE)
              && input.stored().equals(BigInteger.TWO), "A remote preview changed the pending amount");
        test.setBlock(pos.south(), ValineRegistries.ENERGY_BATTERY.get());
        test.assertTrue(push.extract(BigInteger.ONE, TransferAction.EXECUTE).signum() == 0,
              "The remote PUSH port bypassed a newly connected battery");
        var storage = test.getBlockEntity(pos.south()).getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow();
        storage.insert(BigInteger.ONE, TransferAction.EXECUTE);
        test.assertTrue(push.extract(BigInteger.TWO, TransferAction.EXECUTE).equals(BigInteger.ONE)
              && storage.storedExact().isZero() && input.stored().equals(BigInteger.TWO),
              "The PUSH port did not exclusively draw from storage");
        inlet.cycle(Direction.SOUTH);
        inlet.cycle(Direction.SOUTH);
        inlet.cycle(Direction.SOUTH);
        test.assertTrue(push.extract(BigInteger.TWO, TransferAction.EXECUTE).equals(BigInteger.TWO)
              && input.storedExact().isZero(), "A disconnected battery still blocked the remote buffer");
        test.succeed();
    }

    private static Line line(GameTestHelper test, Block pipe) {
        test.setBlock(1, 1, 1, Blocks.BARREL);
        test.setBlock(2, 1, 1, pipe);
        test.setBlock(3, 1, 1, pipe);
        test.setBlock(4, 1, 1, Blocks.BARREL);
        var input = (PipeBlockEntity) test.getBlockEntity(new BlockPos(2, 1, 1));
        var output = (PipeBlockEntity) test.getBlockEntity(new BlockPos(3, 1, 1));
        input.cycle(Direction.WEST);
        input.cycle(Direction.WEST);
        return new Line(test, input, output, MACHINES.get(test.getBlockEntity(new BlockPos(1, 1, 1))),
              MACHINES.get(test.getBlockEntity(new BlockPos(4, 1, 1))));
    }

    private static BigEnergyHandler placeBatteryLine(GameTestHelper test, Block sink) {
        BlockPos batteryPos = new BlockPos(1, 1, 1);
        test.setBlock(batteryPos, ValineRegistries.ENERGY_BATTERY.get());
        test.setBlock(2, 1, 1, ValineRegistries.ENERGY_PIPE.get());
        test.setBlock(3, 1, 1, ValineRegistries.ENERGY_PIPE.get());
        test.setBlock(4, 1, 1, sink);
        return test.getBlockEntity(batteryPos).getCapability(ValineCapabilities.ENERGY, Direction.EAST).resolve().orElseThrow();
    }

    private record Line(GameTestHelper test, PipeBlockEntity input, PipeBlockEntity output,
                        Machine source, Machine sink) {
        void tick() {
            PipeBlockEntity.tick(test.getLevel(), input.getBlockPos(), input.getBlockState(), input);
        }
    }

    private static final class Machine implements ICapabilityProvider {
        final BigEnergyStorage energy = new BigEnergyStorage();
        final EnergyStorage forgeEnergy = new EnergyStorage(Integer.MAX_VALUE);
        final FluidTank fluid = new FluidTank(Integer.MAX_VALUE);
        final BigFluidTank valineFluid = new BigFluidTank();
        final BigGasTank gas = new BigGasTank();
        final ResourceCapabilities.Bindings nativeCaps = new ResourceCapabilities.Bindings();
        boolean nativeEnergy;
        boolean exactEnergy;
        boolean exactFluid;
        boolean exactGas;
        BigInteger limit;

        private final LazyOptional<BigEnergyHandler> bigCap = LazyOptional.of(() -> new BigEnergyHandler() {
            @Override public BigInteger stored() { return energy.stored(); }
            @Override public Optional<BigInteger> capacity() { return energy.capacity(); }
            @Override public BigInteger extract(BigInteger amount, TransferAction action) { return energy.extract(amount, action); }
            @Override public BigInteger insert(BigInteger amount, TransferAction action) {
                return energy.insert(limit != null && action == TransferAction.EXECUTE ? amount.min(limit) : amount, action);
            }
        });
        private final LazyOptional<EnergyStorage> forgeCap = LazyOptional.of(() -> forgeEnergy);
        private final LazyOptional<BigEnergyStorage> exactCap = LazyOptional.of(() -> energy);
        private final LazyOptional<FluidTank> fluidCap = LazyOptional.of(() -> fluid);
        private final LazyOptional<BigFluidTank> valineFluidCap = LazyOptional.of(() -> valineFluid);
        private final LazyOptional<BigGasTank> valineGasCap = LazyOptional.of(() -> gas);

        Machine() {
            if (ModList.get().isLoaded("mekanism")) {
                MekanismChemicals.bind(nativeCaps, new ResourceCapabilities.Access<>(ResourcePort.tank(gas), () -> true, () -> true));
            }
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            if (nativeEnergy && cap == ForgeCapabilities.ENERGY) {
                return forgeCap.cast();
            }
            if (!nativeEnergy && cap == ValineCapabilities.ENERGY) {
                return exactEnergy ? exactCap.cast() : bigCap.cast();
            }
            if (exactFluid && cap == ValineCapabilities.FLUID) {
                return valineFluidCap.cast();
            }
            if (!exactFluid && cap == ForgeCapabilities.FLUID_HANDLER) {
                return fluidCap.cast();
            }
            if (exactGas && cap == ValineCapabilities.GAS) {
                return valineGasCap.cast();
            }
            return nativeCaps.get(cap);
        }

        void invalidate() {
            bigCap.invalidate();
            forgeCap.invalidate();
            exactCap.invalidate();
            fluidCap.invalidate();
            valineFluidCap.invalidate();
            valineGasCap.invalidate();
            nativeCaps.invalidate();
        }
    }
}
