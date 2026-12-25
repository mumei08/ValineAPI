package com.kaede.ValineAPI.internal.pipe;

import com.kaede.ValineAPI.ValineMod;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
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
        if (!(event.getLevel().getBlockEntity(event.getPos()) instanceof PipeBlockEntity pipe)) {
            return;
        }
        var player = event.getEntity();
        boolean wrench = CONFIGURATOR.equals(ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem()));
        boolean bareHand = pipe.items != null && event.getHand() == InteractionHand.MAIN_HAND
              && event.getItemStack().isEmpty() && (player.isShiftKeyDown() || player.getOffhandItem().isEmpty());
        if (player.isSpectator() || (!wrench && !bareHand)) {
            return;
        }
        Direction clickedFace = event.getHitVec().getDirection();
        if (!event.getLevel().mayInteract(player, event.getPos())
              || !player.mayUseItemAt(event.getPos().relative(clickedFace), clickedFace, event.getItemStack())) {
            return;
        }
        event.setCancellationResult(configure(pipe, player, event.getHitVec()));
        event.setCanceled(true);
    }

    private static InteractionResult configure(PipeBlockEntity pipe, Player player, BlockHitResult hit) {
        if (!player.level().isClientSide) {
            Direction side = PipeBlock.wrenchSide(pipe.getBlockState(), hit);
            PipeMode mode = player.isShiftKeyDown() ? pipe.cycle(side) : pipe.mode(side);
            player.displayClientMessage(Component.translatable("message.valineapi.pipe_mode",
                  Component.translatable("message.valineapi.face." + side.getName()),
                  Component.translatable("message.valineapi.mode." + mode.id())), true);
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }
}
