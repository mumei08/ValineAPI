package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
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
        test.assertTrue(line.input.port().contents().get(0).amount().equals(ValineAmount.of(HUGE.subtract(BigInteger.valueOf(7)))),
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
                test.assertTrue(line.input.port().contents().isEmpty(), "Buffer still contains energy");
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
        var inlet = (PipeBlockEntity<?>) test.getBlockEntity(new BlockPos(2, 1, 1));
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
        test.assertTrue(inlet.port().contents().get(0).amount().equals(ValineAmount.ONE), "Undelivered charge was not buffered");
        inlet.load(inlet.saveWithoutMetadata());
        sink.limit = BigInteger.ZERO;
        test.runAfterDelay(2, () -> {
            test.assertTrue(extraBattery.storedExact().isZero(), "Buffered charge went to another battery after reloading");
            sink.limit = null;
            test.succeedWhen(() -> {
                test.assertTrue(sink.energy.stored().equals(charge), "The machine did not receive the buffered charge");
                test.assertTrue(inlet.port().contents().isEmpty(), "Delivered charge remained in the buffer");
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
        test.assertTrue(line.input.port().contents().isEmpty(), "Unaccounted FE remained in the pipe");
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

    private static Line line(GameTestHelper test, Block pipe) {
        test.setBlock(1, 1, 1, Blocks.BARREL);
        test.setBlock(2, 1, 1, pipe);
        test.setBlock(3, 1, 1, pipe);
        test.setBlock(4, 1, 1, Blocks.BARREL);
        var input = (PipeBlockEntity<?>) test.getBlockEntity(new BlockPos(2, 1, 1));
        var output = (PipeBlockEntity<?>) test.getBlockEntity(new BlockPos(3, 1, 1));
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

    private record Line(GameTestHelper test, PipeBlockEntity<?> input, PipeBlockEntity<?> output,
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
