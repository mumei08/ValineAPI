package com.kaede.ValineAPI.api;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.compat.MekanismEnergyVerification;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = ValineMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VeMachineGameTests {
    private static final ResourceLocation MACHINE = new ResourceLocation(ValineMod.ID, "test_ve_machine");
    private static final ValineAmount CAPACITY = ValineAmount.fromLegacy(256);
    private static final ValineAmount COST = ValineAmount.fromLegacy(80);

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.BLOCKS, MACHINE, TestMachineBlock::new);
        event.register(ForgeRegistries.Keys.BLOCK_ENTITY_TYPES, MACHINE, () ->
              BlockEntityType.Builder.of(TestMachine::new, ForgeRegistries.BLOCKS.getValue(MACHINE)).build(null));
    }

    @GameTest(template = "pipe_test")
    public static void veMachineReceivesPowerAndPaysForWork(GameTestHelper test) {
        BlockPos batteryPos = new BlockPos(1, 1, 1);
        test.setBlock(batteryPos, ValineRegistries.ENERGY_BATTERY.get());
        test.setBlock(batteryPos.east(), ValineRegistries.ENERGY_PIPE.get());
        test.setBlock(batteryPos.east(2), ValineRegistries.ENERGY_PIPE.get());
        TestMachine machine = placeMachine(test, batteryPos.east(3));
        var battery = test.getBlockEntity(batteryPos).getCapability(ValineCapabilities.ENERGY, Direction.EAST).resolve().orElseThrow();
        battery.insertExact(ValineAmount.fromLegacy(500), TransferAction.EXECUTE);

        test.succeedWhen(() -> {
            var component = machine.energy();
            test.assertTrue(component.stored().equals(CAPACITY), "The VE cable did not fill the machine buffer");
            test.assertTrue(battery.storedExact().equals(ValineAmount.fromLegacy(244)), "The battery lost more than the buffer accepted");
            var input = machine.getCapability(ValineCapabilities.ENERGY, Direction.WEST).resolve().orElseThrow();
            test.assertTrue(input.capacityExact().orElseThrow().equals(CAPACITY), "The VE capability did not report finite capacity");
            test.assertTrue(!machine.getCapability(ValineCapabilities.ENERGY, Direction.UP).isPresent(), "A closed face exposed energy");
            test.assertTrue(input.extractExact(COST, TransferAction.EXECUTE).isZero(), "A machine input permitted extraction");

            for (int tick = 0; tick < 3; tick++) {
                test.assertTrue(component.consumeForTick(), "A powered machine could not pay its work cost");
            }
            ValineAmount remaining = ValineAmount.fromLegacy(16);
            test.assertTrue(!component.consumeForTick() && component.stored().equals(remaining),
                  "A machine with too little energy consumed a partial work cost");
            test.assertTrue(input.insert(BigInteger.ONE, TransferAction.EXECUTE).signum() == 0 && component.stored().equals(remaining),
                  "A whole-VE caller changed a buffer that cannot accept a whole VE");

            var saved = machine.saveWithoutMetadata();
            input.insertExact(COST, TransferAction.EXECUTE);
            machine.load(saved);
            test.assertTrue(component.stored().equals(remaining), "The saved machine lost the energy remainder");
        });
    }

    @GameTest(template = "pipe_test")
    public static void veMachineSidesAndFeKeepSubUnitBalances(GameTestHelper test) {
        var machine = placeMachine(test, new BlockPos(2, 1, 1));
        var component = machine.energy();
        var west = machine.getCapability(ForgeCapabilities.ENERGY, Direction.WEST);
        var input = west.resolve().orElseThrow();
        var output = machine.getCapability(ForgeCapabilities.ENERGY, Direction.EAST).resolve().orElseThrow();
        test.assertTrue(input.canReceive() && !input.canExtract() && output.canExtract() && !output.canReceive(),
              "The Forge Energy view did not respect the configured sides");
        test.assertTrue(input.getMaxEnergyStored() == 256, "The Forge Energy view reported the wrong capacity");

        ValineAmount halfFe = ValineAmount.fromLegacyRatio(BigInteger.ONE, BigInteger.TWO);
        ValineAmount initial = CAPACITY.subtract(halfFe);
        test.assertTrue(component.generate(initial, TransferAction.SIMULATE).equals(initial) && component.stored().isZero(),
              "A simulated generation changed the energy buffer");
        component.generate(initial, TransferAction.EXECUTE);
        test.assertTrue(input.receiveEnergy(1, false) == 0 && component.stored().equals(initial), "FE insertion spent fractional headroom");
        test.assertTrue(output.extractEnergy(256, false) == 255 && component.stored().equals(halfFe), "FE extraction discarded a sub-FE balance");

        machine.inputEnabled = false;
        component.refreshSides();
        test.assertTrue(!west.isPresent() && !machine.getCapability(ForgeCapabilities.ENERGY, Direction.WEST).isPresent(),
              "Changing the side mode did not invalidate the old capability");
        machine.inputEnabled = true;
        component.refreshSides();
        var refreshed = machine.getCapability(ForgeCapabilities.ENERGY, Direction.WEST);
        test.assertTrue(input.receiveEnergy(1, false) == 0 && refreshed.isPresent(), "An obsolete FE handler was still active");
        machine.invalidateCaps();
        test.assertTrue(!refreshed.isPresent() && !machine.getCapability(ForgeCapabilities.ENERGY, Direction.WEST).isPresent(),
              "The machine did not invalidate its views");
        machine.reviveCaps();
        test.assertTrue(machine.getCapability(ForgeCapabilities.ENERGY, Direction.WEST).isPresent(), "The machine did not revive its views");
        test.succeed();
    }

    @GameTest(template = "pipe_test")
    public static void veMachineNativeJoulesRespectExactCapacity(GameTestHelper test) {
        if (ModList.get().isLoaded("mekanism")) {
            MekanismEnergyVerification.checkFiniteMachineBuffer(test, placeMachine(test, new BlockPos(2, 1, 1)));
        }
        test.succeed();
    }

    private static TestMachine placeMachine(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, ForgeRegistries.BLOCKS.getValue(MACHINE));
        return (TestMachine) test.getBlockEntity(pos);
    }

    private static final class TestMachineBlock extends BaseEntityBlock {
        TestMachineBlock() {
            super(Properties.of());
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new TestMachine(pos, state);
        }
    }

    private static final class TestMachine extends VeMachineBlockEntity {
        boolean inputEnabled = true;

        TestMachine(BlockPos pos, BlockState state) {
            super(ForgeRegistries.BLOCK_ENTITY_TYPES.getValue(MACHINE), pos, state, MachineEnergy.Settings.consumer(CAPACITY, COST));
        }

        @Override
        protected MachineEnergy.Side energySide(Direction face, MachineEnergy.Side defaultSide) {
            return switch (face) {
                case WEST -> inputEnabled ? defaultSide : MachineEnergy.Side.DISABLED;
                case EAST -> MachineEnergy.Side.OUTPUT;
                default -> MachineEnergy.Side.DISABLED;
            };
        }
    }
}
