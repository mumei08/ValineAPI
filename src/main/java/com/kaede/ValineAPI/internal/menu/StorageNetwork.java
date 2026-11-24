package com.kaede.ValineAPI.internal.menu;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.client.StorageScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class StorageNetwork {
    private static final String PROTOCOL = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
          new ResourceLocation(ValineMod.ID, "storage_ui"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private StorageNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(Update.class, 0, NetworkDirection.PLAY_TO_CLIENT)
              .encoder(Update::write).decoder(Update::read)
              .consumerMainThread((packet, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> StorageScreen.receive(packet)))
              .add();
    }

    static void send(ServerPlayer player, Update update) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), update);
    }

    public record Update(int id, BlockPos pos, StorageSnapshot snapshot) {
        public void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(id);
            buffer.writeBlockPos(pos);
            snapshot.write(buffer);
        }

        public static Update read(FriendlyByteBuf buffer) {
            return new Update(buffer.readVarInt(), buffer.readBlockPos(), StorageSnapshot.read(buffer));
        }
    }
}
