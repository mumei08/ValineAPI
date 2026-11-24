package com.kaede.ValineAPI.internal.client;

import com.kaede.ValineAPI.ValineMod;
import com.kaede.ValineAPI.internal.menu.StorageMenu;
import com.kaede.ValineAPI.internal.menu.StorageNetwork;
import com.kaede.ValineAPI.internal.menu.StorageSnapshot;
import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.storage.StorageUnit;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ValineMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StorageScreen extends AbstractContainerScreen<StorageMenu> {
    private static final int INK = 0xFFE8F5F6;
    private static final int SECONDARY = 0xFFA5BDC3;
    private static final int BORDER = 0xFF3D565E;
    private static final int PANEL = 0xFF18292F;
    private static final int GAUGE_X = 20;
    private static final int GAUGE_TOP = 35;
    private static final int GAUGE_BOTTOM = 91;
    private static final int DETAILS_X = 62;

    private final int accent;
    private Button emptyContainer;
    private Button fillContainer;

    StorageScreen(StorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 222;
        imageHeight = menu.inventoryY() + 82;
        accent = switch (menu.unit()) {
            case VE -> 0xFFF1BC63;
            case VF -> 0xFF64DCEA;
            case VG -> 0xFFC4A1FF;
        };
    }

    @SubscribeEvent
    public static void register(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(ValineRegistries.STORAGE_MENU.get(), StorageScreen::new));
    }

    public static void receive(StorageNetwork.Update update) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu instanceof StorageMenu menu) {
            menu.apply(update);
        }
    }

    @Override
    protected void init() {
        super.init();
        if (menu.unit() == StorageUnit.VF) {
            emptyContainer = addRenderableWidget(containerButton("menu.valineapi.storage.deposit", 12, StorageMenu.EMPTY_CONTAINER));
            fillContainer = addRenderableWidget(containerButton("menu.valineapi.storage.withdraw", 113, StorageMenu.FILL_CONTAINER));
            updateButtons();
        }
    }

    private Button containerButton(String key, int x, int action) {
        return Button.builder(Component.translatable(key), button -> {
            if (minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
            }
        }).bounds(leftPos + x, topPos + 100, 97, 17)
              .tooltip(Tooltip.create(Component.translatable("menu.valineapi.storage.container_help"))).build();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (emptyContainer != null) {
            updateButtons();
        }
    }

    private void updateButtons() {
        boolean ready = minecraft.player != null
              && FluidUtil.getFluidHandler(minecraft.player.getMainHandItem()).isPresent();
        emptyContainer.active = ready;
        fillContainer.active = ready;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float tick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF101B21);
        graphics.renderOutline(x, y, imageWidth, imageHeight, BORDER);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + 3, accent);
        graphics.fill(x + 10, y + 28, x + 212, y + 97, PANEL);
        graphics.renderOutline(x + 10, y + 28, 202, 69, BORDER);
        graphics.fill(x + GAUGE_X, y + GAUGE_TOP, x + 43, y + GAUGE_BOTTOM, 0xFF0C161B);
        int steps = Math.min(StorageSnapshot.GAUGE_STEPS, menu.snapshot().gaugeLevel());
        int gaugeHeight = GAUGE_BOTTOM - GAUGE_TOP - 2;
        int filled = steps == 0 ? 0 : Math.max(1, steps * gaugeHeight / StorageSnapshot.GAUGE_STEPS);
        graphics.fill(x + GAUGE_X + 1, y + GAUGE_BOTTOM - 1 - filled, x + 42, y + GAUGE_BOTTOM - 1, accent);
        for (int mark = 1; mark < 8; mark++) {
            int lineY = y + GAUGE_TOP + 1 + mark * gaugeHeight / 8;
            graphics.fill(x + GAUGE_X + 1, lineY, x + 42, lineY + 1, 0x70111B20);
            graphics.fill(x + 46, lineY, x + (mark % 2 == 0 ? 54 : 50), lineY + 1, SECONDARY);
        }
        graphics.renderOutline(x + GAUGE_X, y + GAUGE_TOP, 23, GAUGE_BOTTOM - GAUGE_TOP, BORDER);

        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            graphics.fill(sx, sy, sx + 18, sy + 18, PANEL);
            boolean selected = minecraft.player != null && i == 27 + minecraft.player.getInventory().selected;
            graphics.renderOutline(sx, sy, 18, 18, selected && menu.unit() == StorageUnit.VF ? accent : BORDER);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        StorageSnapshot view = menu.snapshot();
        graphics.drawString(font, fit(title, 140), 12, 12, INK, false);
        Component unbounded = Component.translatable("menu.valineapi.storage.unbounded");
        graphics.drawString(font, unbounded, 210 - font.width(unbounded), 12, SECONDARY, false);
        Component resource = resource(view);
        graphics.drawString(font, fit(resource, 145), DETAILS_X, 36, SECONDARY, false);
        graphics.drawString(font, fit(view.quantity(menu.unit()), 145), DETAILS_X, 51, accent, false);
        if (view.remainder() != 0 || !view.fraction().isEmpty()) {
            graphics.drawString(font, fit(view.remainderText(menu.unit()), 145), DETAILS_X, 66, INK, false);
        }
        graphics.drawString(font, fit(view.scaleText(menu.unit()), 145), DETAILS_X, 82, SECONDARY, false);
        graphics.drawString(font, playerInventoryTitle, 30, menu.inventoryY() - 11, SECONDARY, false);
    }

    private Component resource(StorageSnapshot view) {
        if (!view.resource().isEmpty()) {
            return Component.literal(view.resource());
        }
        return Component.translatable(view.gaugeLevel() == 0 ? "menu.valineapi.storage.empty" : "menu.valineapi.storage.stored");
    }

    private String fit(Component text, int width) {
        String formatted = text.getString();
        return font.width(formatted) <= width ? formatted
              : font.plainSubstrByWidth(formatted, width - font.width("…")) + "…";
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float tick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, tick);
        renderTooltip(graphics, mouseX, mouseY);
        if (isHovering(17, 32, 193, 63, mouseX, mouseY)) {
            StorageSnapshot view = menu.snapshot();
            graphics.renderComponentTooltip(font, List.of(resource(view), view.quantity(menu.unit()),
                  view.remainderText(menu.unit()), view.scaleText(menu.unit())), mouseX, mouseY);
        }
    }
}
