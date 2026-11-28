package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.api.VgChemicalType;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.api.chemical.gas.IGasHandler;
import mekanism.api.chemical.infuse.IInfusionHandler;
import mekanism.api.chemical.infuse.InfusionStack;
import mekanism.api.chemical.pigment.IPigmentHandler;
import mekanism.api.chemical.slurry.ISlurryHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
public final class MekanismChemicalGameTests {
    @GameTest(template = "pipe_test", timeoutTicks = 300)
    public static void vgSuppliesMetallurgicInfuser(GameTestHelper test) {
        if (ModList.get().isLoaded("mekanism")) {
            WithMekanism.checkInfusing(test, "metallurgic_infuser");
        } else {
            test.succeed();
        }
    }

    @GameTest(template = "pipe_test", timeoutTicks = 300)
    public static void vgSuppliesInfusingFactory(GameTestHelper test) {
        if (ModList.get().isLoaded("mekanism")) {
            WithMekanism.checkInfusing(test, "basic_infusing_factory");
        } else {
            test.succeed();
        }
    }

    @GameTest(template = "pipe_test")
    public static void vgMovesPigmentAndSlurryThroughMekanismTanks(GameTestHelper test) {
        if (ModList.get().isLoaded("mekanism")) {
            WithMekanism.checkOtherChemicals(test);
        } else {
            test.succeed();
        }
    }

    private static final class WithMekanism {
        private static final Capability<IInfusionHandler> INFUSE = CapabilityManager.get(new CapabilityToken<>() {});
        private static final Capability<IGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() {});
        private static final Capability<IPigmentHandler> PIGMENT = CapabilityManager.get(new CapabilityToken<>() {});
        private static final Capability<ISlurryHandler> SLURRY = CapabilityManager.get(new CapabilityToken<>() {});

        static void checkInfusing(GameTestHelper test, String machine) {
            BlockPos sourcePos = new BlockPos(1, 1, 1);
            BlockPos vgTankPos = new BlockPos(3, 1, 1);
            BlockPos infuserPos = new BlockPos(5, 1, 1);
            placeMekanismBlock(test, sourcePos, "basic_chemical_tank", Direction.EAST);
            placePullPipe(test, sourcePos.east());
            test.setBlock(vgTankPos, ValineRegistries.GAS_TANK.get());

            ResourceLocation redstone = id("redstone");
            var stack = new InfusionStack(MekanismAPI.infuseTypeRegistry().getValue(redstone), 10);
            var source = port(test, sourcePos, INFUSE, Direction.WEST);
            var vg = port(test, vgTankPos, ValineCapabilities.GAS, Direction.WEST);
            test.assertTrue(source.insertChemical(stack, Action.EXECUTE).isEmpty(), "The Mekanism tank rejected redstone infusion");

            test.runAfterDelay(3, () -> {
                test.assertTrue(vg.contentsExact().orElseThrow().key().equals(VgChemicalType.INFUSE_TYPE.key(redstone)),
                      "The tank did not store the redstone as an infusion type");
                test.assertTrue(vg.contentsExact().orElseThrow().amount().equals(ValineAmount.fromLegacy(10)),
                      "The transfer from the Mekanism tank lost infusion units");
                test.assertTrue(source.getChemicalInTank(0).isEmpty(), "The Mekanism source still contains the transferred infusion");
                test.assertTrue(port(test, vgTankPos, GAS, Direction.EAST).getChemicalInTank(0).isEmpty(),
                      "The infusion also appeared on the gas capability");
                var tank = test.getBlockEntity(vgTankPos);
                tank.load(tank.saveWithoutMetadata());
                test.assertTrue(port(test, vgTankPos, INFUSE, Direction.EAST).getChemicalInTank(0).isStackIdentical(stack),
                      "Reloading lost the infusion type or amount");

                placePullPipe(test, vgTankPos.east());
                placeMekanismBlock(test, infuserPos, machine, Direction.SOUTH);
                var input = port(test, infuserPos, ForgeCapabilities.ITEM_HANDLER, Direction.UP);
                var output = port(test, infuserPos, ForgeCapabilities.ITEM_HANDLER, Direction.EAST);
                var energy = port(test, infuserPos, ForgeCapabilities.ENERGY, Direction.UP);
                test.assertTrue(ItemHandlerHelper.insertItem(input, new ItemStack(Items.IRON_INGOT), false).isEmpty(),
                      "The infuser did not accept the iron ingot");
                test.assertTrue(energy.receiveEnergy(Integer.MAX_VALUE, false) > 0, "The infuser did not accept energy");

                var alloy = ForgeRegistries.ITEMS.getValue(id("alloy_infused"));
                test.succeedWhen(() -> {
                    int produced = 0;
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        ItemStack extracted = output.extractItem(slot, 1, true);
                        if (extracted.is(alloy)) {
                            produced += extracted.getCount();
                        }
                    }
                    test.assertTrue(produced == 1, "The infuser did not produce one infused alloy");
                    test.assertTrue(vg.contentsExact().isEmpty(), "The processed infusion remained in VG storage");
                });
            });
        }

        static void checkOtherChemicals(GameTestHelper test) {
            Runnable pigment = roundTrip(test, 1, PIGMENT, VgChemicalType.PIGMENT, id("magenta"));
            Runnable slurry = roundTrip(test, 3, SLURRY, VgChemicalType.SLURRY, id("dirty_osmium"));
            test.succeedWhen(() -> {
                pigment.run();
                slurry.run();
            });
        }

        private static <C extends Chemical<C>, S extends ChemicalStack<C>, H extends IChemicalHandler<C, S>> Runnable
              roundTrip(GameTestHelper test, int z, Capability<H> capability, VgChemicalType type, ResourceLocation chemical) {
            BlockPos vgSource = new BlockPos(1, 1, z);
            BlockPos mekTank = new BlockPos(3, 1, z);
            BlockPos vgSink = new BlockPos(5, 1, z);
            test.setBlock(vgSource, ValineRegistries.GAS_TANK.get());
            placePullPipe(test, vgSource.east());
            placeMekanismBlock(test, mekTank, "basic_chemical_tank", Direction.EAST);
            placePullPipe(test, mekTank.east());
            test.setBlock(vgSink, ValineRegistries.GAS_TANK.get());
            var key = type.key(chemical);
            var amount = ValineAmount.fromLegacy(123);
            var source = port(test, vgSource, ValineCapabilities.GAS, Direction.EAST);
            source.insertExact(key, amount, TransferAction.EXECUTE);
            return () -> {
                S received = port(test, vgSink, capability, Direction.WEST).getChemicalInTank(0);
                test.assertTrue(received.getAmount() == 123 && received.getTypeRegistryName().equals(chemical),
                      "The chemical type or amount changed on the round trip through Mekanism");
                test.assertTrue(source.contentsExact().isEmpty(), "The VG source did not drain");
            };
        }

        private static void placePullPipe(GameTestHelper test, BlockPos pos) {
            test.setBlock(pos, ValineRegistries.GAS_PIPE.get());
            var pipe = (PipeBlockEntity<?>) test.getBlockEntity(pos);
            pipe.cycle(Direction.WEST);
            pipe.cycle(Direction.WEST);
        }

        private static void placeMekanismBlock(GameTestHelper test, BlockPos pos, String name, Direction facing) {
            var state = ForgeRegistries.BLOCKS.getValue(id(name)).defaultBlockState();
            var property = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                  ? BlockStateProperties.HORIZONTAL_FACING : BlockStateProperties.FACING;
            test.setBlock(pos, state.setValue(property, facing));
        }

        private static <T> T port(GameTestHelper test, BlockPos pos, Capability<T> capability, Direction side) {
            return test.getBlockEntity(pos).getCapability(capability, side).resolve().orElseThrow();
        }

        private static ResourceLocation id(String name) {
            return new ResourceLocation("mekanism", name);
        }
    }
}
