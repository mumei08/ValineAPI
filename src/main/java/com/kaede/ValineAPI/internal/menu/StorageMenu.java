package com.kaede.ValineAPI.internal.menu;

import com.kaede.ValineAPI.internal.registry.ValineRegistries;
import com.kaede.ValineAPI.internal.storage.StorageBlockEntity;
import com.kaede.ValineAPI.internal.storage.StorageUnit;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;
import net.minecraftforge.network.NetworkHooks;

public final class StorageMenu extends AbstractContainerMenu {
    public static final int EMPTY_CONTAINER = 0;
    public static final int FILL_CONTAINER = 1;

    private final Player player;
    private final BlockPos pos;
    private final StorageUnit unit;
    @Nullable private final StorageBlockEntity<?> storage;
    private StorageSnapshot snapshot;
    private StorageSnapshot sent;

    public static MenuType<StorageMenu> type() {
        return IForgeMenuType.create((id, inventory, buffer) -> new StorageMenu(id, inventory,
              buffer.readBlockPos(), buffer.readEnum(StorageUnit.class), null, StorageSnapshot.read(buffer)));
    }

    public static void open(ServerPlayer player, StorageBlockEntity<?> storage, StorageUnit unit, Component title) {
        var provider = new SimpleMenuProvider((id, inventory, viewer) -> new StorageMenu(id, inventory, storage, unit), title);
        NetworkHooks.openScreen(player, provider, buffer -> {
            buffer.writeBlockPos(storage.getBlockPos());
            buffer.writeEnum(unit);
            capture(storage).write(buffer);
        });
    }

    public StorageMenu(int id, Inventory inventory, StorageBlockEntity<?> storage, StorageUnit unit) {
        this(id, inventory, storage.getBlockPos(), unit, storage, capture(storage));
    }

    private StorageMenu(int id, Inventory inventory, BlockPos pos, StorageUnit unit,
          @Nullable StorageBlockEntity<?> storage, StorageSnapshot initial) {
        super(ValineRegistries.STORAGE_MENU.get(), id);
        this.player = inventory.player;
        this.pos = pos;
        this.unit = unit;
        this.storage = storage;
        this.snapshot = initial;
        this.sent = initial;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, 9 + row * 9 + col, 30 + col * 18, inventoryY() + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 30 + col * 18, inventoryY() + 58));
        }
    }

    public int inventoryY() {
        return unit == StorageUnit.VF ? 131 : 110;
    }

    public StorageUnit unit() {
        return unit;
    }

    public StorageSnapshot snapshot() {
        return snapshot;
    }

    public void apply(StorageNetwork.Update update) {
        if (update.id() == containerId && update.pos().equals(pos)) {
            snapshot = update.snapshot();
        }
    }

    public static StorageSnapshot capture(StorageBlockEntity<?> storage) {
        return storage.contents().map(StorageSnapshot::capture).orElse(StorageSnapshot.EMPTY);
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (storage != null && player instanceof ServerPlayer server && stillValid(server)) {
            StorageSnapshot current = capture(storage);
            if (!current.equals(sent)) {
                sent = current;
                StorageNetwork.send(server, new StorageNetwork.Update(containerId, pos, current));
            }
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return storage == null || (!storage.isRemoved() && player.level().getBlockEntity(pos) == storage
              && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64);
    }

    @Override
    public boolean clickMenuButton(Player player, int action) {
        if (storage == null || unit != StorageUnit.VF || (action != EMPTY_CONTAINER && action != FILL_CONTAINER)
              || !stillValid(player) || !player.level().mayInteract(player, pos) || player.isSpectator()) {
            return false;
        }
        return storage.getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().map(tank -> {
            Inventory inventory = player.getInventory();
            var handler = new PlayerMainInvWrapper(inventory);
            var outcome = action == EMPTY_CONTAINER
                  ? FluidUtil.tryEmptyContainerAndStow(inventory.getSelected(), tank, handler, Integer.MAX_VALUE, player, true)
                  : FluidUtil.tryFillContainerAndStow(inventory.getSelected(), tank, handler, Integer.MAX_VALUE, player, true);
            if (outcome.isSuccess()) {
                inventory.setItem(inventory.selected, outcome.getResult());
            }
            return outcome.isSuccess();
        }).orElse(false);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack original = stack.copy();
        boolean moved = index < 27 ? moveItemStackTo(stack, 27, 36, false) : moveItemStackTo(stack, 0, 27, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return original;
    }
}
