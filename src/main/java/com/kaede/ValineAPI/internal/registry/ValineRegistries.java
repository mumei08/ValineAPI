package com.kaede.ValineAPI.internal.registry;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.api.FluidKey;
import com.kaede.ValineAPI.internal.menu.StorageMenu;
import com.kaede.ValineAPI.internal.pipe.PipeBlockEntity;
import com.kaede.ValineAPI.internal.pipe.PipeBlock;
import com.kaede.ValineAPI.internal.pipe.PipeBlockItem;
import com.kaede.ValineAPI.internal.resource.ResourceKind;
import com.kaede.ValineAPI.internal.resource.ResourcePort;
import com.kaede.ValineAPI.internal.storage.StorageBlock;
import com.kaede.ValineAPI.internal.storage.StorageBlockEntity;
import com.kaede.ValineAPI.internal.storage.StorageBlockItem;
import com.kaede.ValineAPI.internal.storage.StorageUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ValineRegistries {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ValineMod.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ValineMod.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
          DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ValineMod.ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, ValineMod.ID);

    public static final RegistryObject<MenuType<StorageMenu>> STORAGE_MENU = MENUS.register("storage", StorageMenu::type);

    public static final RegistryObject<PipeBlock> FLUID_PIPE = pipe("fluid_pipe", ResourceKind.FLUID);
    public static final RegistryObject<PipeBlock> GAS_PIPE = pipe("gas_pipe", ResourceKind.GAS);
    public static final RegistryObject<PipeBlock> ENERGY_PIPE = pipe("energy_pipe", ResourceKind.ENERGY);
    public static final RegistryObject<PipeBlock> ITEM_PIPE = blockWithItem("item_pipe", PipeBlock::items, PipeBlockItem::new);
    public static final RegistryObject<PipeBlock> UNIVERSAL_PIPE = blockWithItem("universal_pipe", PipeBlock::universal, PipeBlockItem::new);
    public static final RegistryObject<StorageBlock<ResourcePort.Energy>> ENERGY_BATTERY =
          storage("energy_battery", ResourceKind.ENERGY, StorageUnit.VE);
    public static final RegistryObject<StorageBlock<FluidKey>> FLUID_TANK =
          storage("fluid_tank", ResourceKind.FLUID, StorageUnit.VF);
    public static final RegistryObject<StorageBlock<ResourceLocation>> GAS_TANK =
          storage("gas_tank", ResourceKind.GAS, StorageUnit.VG);

    public static final RegistryObject<BlockEntityType<PipeBlockEntity>> PIPE_ENTITY = ENTITIES.register("pipe",
          () -> BlockEntityType.Builder.of((pos, state) -> ((PipeBlock) state.getBlock()).newBlockEntity(pos, state),
                FLUID_PIPE.get(), GAS_PIPE.get(), ENERGY_PIPE.get(), ITEM_PIPE.get(), UNIVERSAL_PIPE.get()).build(null));

    public static final RegistryObject<BlockEntityType<StorageBlockEntity<?>>> STORAGE_ENTITY = ENTITIES.register("storage",
          () -> BlockEntityType.Builder.<StorageBlockEntity<?>>of(
                (pos, state) -> ((StorageBlock<?>) state.getBlock()).newBlockEntity(pos, state),
                ENERGY_BATTERY.get(), FLUID_TANK.get(), GAS_TANK.get()).build(null));

    private ValineRegistries() {}

    private static RegistryObject<PipeBlock> pipe(String name, ResourceKind<?> kind) {
        return blockWithItem(name, () -> new PipeBlock(kind), PipeBlockItem::new);
    }

    private static <K> RegistryObject<StorageBlock<K>> storage(String name, ResourceKind<K> kind, StorageUnit unit) {
        return blockWithItem(name, () -> new StorageBlock<>(kind, unit), StorageBlockItem::new);
    }

    private static <T extends Block> RegistryObject<T> blockWithItem(String name, Supplier<T> factory,
          Function<T, BlockItem> itemFactory) {
        RegistryObject<T> block = BLOCKS.register(name, factory);
        ITEMS.register(name, () -> itemFactory.apply(block.get()));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(LegacyRegistryMigration::registerBlockEntityAliases);
        bus.addListener(ValineRegistries::creativeTab);
        MinecraftForge.EVENT_BUS.addListener(LegacyRegistryMigration::remapMissingEntries);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(FLUID_PIPE.get());
            event.accept(GAS_PIPE.get());
            event.accept(ENERGY_PIPE.get());
            event.accept(ITEM_PIPE.get());
            event.accept(UNIVERSAL_PIPE.get());
            event.accept(ENERGY_BATTERY.get());
            event.accept(FLUID_TANK.get());
            event.accept(GAS_TANK.get());
        }
    }
}
