package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = ValineMod.ID)
public final class PipeConfigurator {
    private static final ResourceLocation CONFIGURATOR = new ResourceLocation("mekanism", "configurator");

    private PipeConfigurator() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClick(PlayerInteractEvent.RightClickBlock event) {
        if (!CONFIGURATOR.equals(ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem()))
              || !(event.getLevel().getBlockEntity(event.getPos()) instanceof PipeBlockEntity<?> pipe)) {
            return;
        }
        var player = event.getEntity();
        Direction clickedFace = event.getHitVec().getDirection();
        if (!event.getLevel().mayInteract(player, event.getPos())
              || !player.mayUseItemAt(event.getPos().relative(clickedFace), clickedFace, event.getItemStack())) {
            return;
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
        if (!event.getLevel().isClientSide) {
            Direction side = PipeBlock.wrenchSide(pipe.getBlockState(), event.getHitVec());
            PipeMode mode = player.isShiftKeyDown() ? pipe.cycle(side) : pipe.mode(side);
            player.displayClientMessage(Component.translatable("message.valineapi.pipe_mode",
                  Component.translatable("message.valineapi.face." + side.getName()),
                  Component.translatable("message.valineapi.mode." + mode.id())), true);
        }
    }
}
