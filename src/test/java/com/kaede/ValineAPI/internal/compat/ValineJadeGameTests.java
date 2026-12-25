package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.api.TransferAction;
import com.kaede.ValineAPI.api.ValineAmount;
import com.kaede.ValineAPI.api.ValineCapabilities;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.ITooltip;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
public final class ValineJadeGameTests {
    @GameTest(template = "pipe_test")
    public static void jadeShowsTargetedPipeModeAndBoundedStorageAmount(GameTestHelper test) {
        if (ModList.get().isLoaded("jade")) {
            WithJade.checkProviders(test);
        }
        test.succeed();
    }

    private static final class WithJade {
        static void checkProviders(GameTestHelper test) {
            BlockPos relative = new BlockPos(2, 1, 1);
            var pipeState = ValineRegistries.UNIVERSAL_PIPE.get().defaultBlockState().setValue(BlockStateProperties.WEST, true);
            test.setBlock(relative, pipeState);
            var pipe = test.getBlockEntity(relative);
            var modes = new CompoundTag();
            modes.putString("west", "pull");
            var pipeNbt = pipe.saveWithoutMetadata();
            pipeNbt.put("Modes", modes);
            pipe.load(pipeNbt);
            BlockPos pos = pipe.getBlockPos();
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(-0.42, 0, 0), Direction.UP, pos, false);
            var data = new CompoundTag();
            var lines = new ArrayList<Component>();
            var tooltip = tooltip(lines);
            var pipeAccessor = accessor(pipe, hit, data);
            var pipeProvider = ValineJadePlugin.PipeProvider.INSTANCE;
            pipeProvider.appendServerData(data, pipeAccessor);
            pipeProvider.appendTooltip(tooltip, pipeAccessor, null);
            test.assertTrue(lines.equals(List.of(Component.translatable("message.valineapi.pipe_mode",
                  Component.translatable("message.valineapi.face.west"), Component.translatable("message.valineapi.mode.pull")))),
                  "Jade did not show the selected joint's mode");

            pipe.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().orElseThrow()
                  .insertItem(0, new ItemStack(Items.DIAMOND, 13), false);
            pipe.getCapability(ValineCapabilities.ENERGY, Direction.NORTH).resolve().orElseThrow()
                  .insert(BigInteger.ONE.shiftLeft(32_767), TransferAction.EXECUTE);
            lines.clear();
            pipeProvider.appendServerData(data, pipeAccessor);
            pipeProvider.appendTooltip(tooltip, pipeAccessor, null);
            test.assertTrue(lines.contains(Component.translatable("jade.valineapi.pipe_items", 13))
                  && lines.contains(Component.translatable("jade.valineapi.pipe_resources", "VE"))
                  && data.toString().length() < 256, "Jade lost a pending channel or sent its full contents");

            relative = relative.east(2);
            test.setBlock(relative, ValineRegistries.ENERGY_BATTERY.get());
            var battery = test.getBlockEntity(relative);
            battery.getCapability(ValineCapabilities.ENERGY).resolve().orElseThrow()
                  .insertExact(new ValineAmount(BigInteger.ONE.shiftLeft(32_767), 17), TransferAction.EXECUTE);
            var storageData = new CompoundTag();
            var storageAccessor = accessor(battery, hit, storageData);
            var storageProvider = ValineJadePlugin.StorageProvider.INSTANCE;
            storageProvider.appendServerData(storageData, storageAccessor);
            lines.clear();
            storageProvider.appendTooltip(tooltip, storageAccessor, null);
            var range = Component.translatable("menu.valineapi.storage.range", 32_767, 32_768);
            var quantity = Component.translatable("menu.valineapi.storage.quantity", range, "VE");
            test.assertTrue(lines.equals(List.of(Component.translatable("jade.valineapi.storage_amount", quantity),
                  Component.translatable("menu.valineapi.storage.remainder", "17", "FE"))),
                  "Jade lost the storage range or its external-unit remainder");
            test.assertTrue(storageData.toString().length() < 256, "Jade synchronized the full BigInteger");
        }

        private static BlockAccessor accessor(BlockEntity entity, BlockHitResult hit, CompoundTag data) {
            return proxy(BlockAccessor.class, (instance, method, args) -> switch (method.getName()) {
                case "getBlockEntity" -> entity;
                case "getBlockState" -> entity.getBlockState();
                case "getBlock" -> entity.getBlockState().getBlock();
                case "getHitResult" -> hit;
                case "getServerData" -> data;
                default -> throw new UnsupportedOperationException(method.getName());
            });
        }

        private static ITooltip tooltip(List<Component> lines) {
            return proxy(ITooltip.class, (instance, method, args) -> {
                if (method.getName().equals("add") && args[0] instanceof Component line) {
                    lines.add(line);
                    return null;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        }

        private static <T> T proxy(Class<T> type, InvocationHandler handler) {
            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
        }
    }
}
