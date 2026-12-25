package com.kaede.ValineAPI.internal.compat;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.menu.StorageMenu;
import com.kaede.ValineAPI.internal.menu.StorageSnapshot;
import com.kaede.ValineAPI.internal.pipe.PipeBlockEntity;
import com.kaede.ValineAPI.internal.pipe.PipeBlock;
import com.kaede.ValineAPI.internal.storage.StorageBlock;
import com.kaede.ValineAPI.internal.storage.StorageBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class ValineJadePlugin implements IWailaPlugin {
    private static final ResourceLocation PIPE = new ResourceLocation(ValineMod.ID, "pipe_mode");
    private static final ResourceLocation STORAGE = new ResourceLocation(ValineMod.ID, "storage_amount");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(PipeProvider.INSTANCE, PipeBlockEntity.class);
        registration.registerBlockDataProvider(StorageProvider.INSTANCE, StorageBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(PipeProvider.INSTANCE, PipeBlock.class);
        registration.registerBlockComponent(StorageProvider.INSTANCE, StorageBlock.class);
    }

    enum PipeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override public ResourceLocation getUid() { return PIPE; }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof PipeBlockEntity pipe) {
                var modes = new CompoundTag();
                for (Direction face : Direction.values()) {
                    modes.putString(face.getName(), pipe.modeId(face));
                }
                int count = pipe.bufferedItemCount();
                if (count > 0) {
                    modes.putInt("items", count);
                }
                String resources = pipe.bufferedResources();
                if (!resources.isEmpty()) {
                    modes.putString("resources", resources);
                }
                data.put(PIPE.toString(), modes);
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            Direction face = PipeBlock.wrenchSide(accessor.getBlockState(), accessor.getHitResult());
            CompoundTag modes = accessor.getServerData().getCompound(PIPE.toString());
            String mode = modes.getString(face.getName());
            if (!mode.isEmpty()) {
                tooltip.add(Component.translatable("message.valineapi.pipe_mode",
                      Component.translatable("message.valineapi.face." + face.getName()),
                      Component.translatable("message.valineapi.mode." + mode)));
            }
            if (modes.contains("resources")) {
                tooltip.add(Component.translatable("jade.valineapi.pipe_resources", modes.getString("resources")));
            }
            if (modes.contains("items")) {
                tooltip.add(Component.translatable("jade.valineapi.pipe_items", modes.getInt("items")));
            }
        }
    }

    enum StorageProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override public ResourceLocation getUid() { return STORAGE; }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof StorageBlockEntity<?> storage) {
                data.put(STORAGE.toString(), StorageMenu.capture(storage).toTag());
            }
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            if (!data.contains(STORAGE.toString(), Tag.TAG_COMPOUND) || !(accessor.getBlock() instanceof StorageBlock<?> block)) {
                return;
            }
            StorageSnapshot snapshot = StorageSnapshot.fromTag(data.getCompound(STORAGE.toString()));
            if (!snapshot.resource().isEmpty()) {
                tooltip.add(Component.literal(snapshot.resource()));
            }
            tooltip.add(Component.translatable("jade.valineapi.storage_amount", snapshot.quantity(block.unit())));
            if (snapshot.remainder() != 0 || !snapshot.fraction().isEmpty()) {
                tooltip.add(snapshot.remainderText(block.unit()));
            }
        }
    }
}
