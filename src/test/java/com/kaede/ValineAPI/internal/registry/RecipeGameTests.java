package com.kaede.ValineAPI.internal.registry;

import com.kaede.ValineAPI.ValineMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.ItemLike;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ValineMod.ID)
@PrefixGameTestTemplate(false)
public final class RecipeGameTests {
    @GameTest(template = "pipe_test")
    public static void allRecipesUseTheNewNamespace(GameTestHelper test) {
        verifyPipe(test, ValineRegistries.FLUID_PIPE.getId(), ValineRegistries.FLUID_PIPE.get(), Items.BUCKET);
        verifyPipe(test, ValineRegistries.GAS_PIPE.getId(), ValineRegistries.GAS_PIPE.get(), Items.GLASS);
        verifyPipe(test, ValineRegistries.ENERGY_PIPE.getId(), ValineRegistries.ENERGY_PIPE.get(), Items.REDSTONE);
        verifyPipe(test, ValineRegistries.ITEM_PIPE.getId(), ValineRegistries.ITEM_PIPE.get(), Items.CHEST);
        var combined = grid();
        combined.setItem(0, new ItemStack(ValineRegistries.GAS_PIPE.get()));
        combined.setItem(2, new ItemStack(ValineRegistries.ITEM_PIPE.get()));
        combined.setItem(5, new ItemStack(ValineRegistries.ENERGY_PIPE.get()));
        combined.setItem(6, new ItemStack(ValineRegistries.FLUID_PIPE.get()));
        verifyOutput(test, recipe(test, ValineRegistries.UNIVERSAL_PIPE.getId()), combined, ValineRegistries.UNIVERSAL_PIPE.get(), 1);
        verifyStorage(test, ValineRegistries.ENERGY_BATTERY.getId(), ValineRegistries.ENERGY_BATTERY.get(),
              ValineRegistries.ENERGY_PIPE.get());
        verifyStorage(test, ValineRegistries.FLUID_TANK.getId(), ValineRegistries.FLUID_TANK.get(),
              ValineRegistries.FLUID_PIPE.get());
        verifyStorage(test, ValineRegistries.GAS_TANK.getId(), ValineRegistries.GAS_TANK.get(),
              ValineRegistries.GAS_PIPE.get());
        test.succeed();
    }

    private static void verifyPipe(GameTestHelper test, ResourceLocation id, ItemLike output, ItemLike component) {
        var grid = grid();
        grid.setItem(1, new ItemStack(Items.IRON_INGOT));
        grid.setItem(3, new ItemStack(Items.COPPER_INGOT));
        grid.setItem(4, new ItemStack(component));
        grid.setItem(5, new ItemStack(Items.COPPER_INGOT));
        grid.setItem(7, new ItemStack(Items.IRON_INGOT));
        verifyOutput(test, recipe(test, id), grid, output, 8);
    }

    private static void verifyStorage(GameTestHelper test, ResourceLocation id, ItemLike output, ItemLike pipe) {
        var grid = grid();
        for (int i = 0; i < grid.getContainerSize(); i++) {
            grid.setItem(i, new ItemStack(Items.IRON_INGOT));
        }
        grid.setItem(4, new ItemStack(pipe));
        CraftingRecipe recipe = recipe(test, id);
        test.assertTrue(!recipe.matches(grid, test.getLevel()), "Storage recipe accepted iron in place of diamond: " + id);
        grid.setItem(1, new ItemStack(Items.DIAMOND));
        verifyOutput(test, recipe, grid, output, 1);
    }

    private static CraftingRecipe recipe(GameTestHelper test, ResourceLocation id) {
        test.assertTrue(id.getNamespace().equals(ValineMod.ID), "Outdated recipe namespace: " + id);
        var unlock = new ResourceLocation(ValineMod.ID, "recipes/redstone/" + id.getPath());
        test.assertTrue(test.getLevel().getServer().getAdvancements().getAdvancement(unlock) != null,
              "Missing recipe book unlock: " + id);
        return (CraftingRecipe) test.getLevel().getRecipeManager().byKey(id).orElseThrow();
    }

    private static void verifyOutput(GameTestHelper test, CraftingRecipe recipe, TransientCraftingContainer grid,
          ItemLike output, int count) {
        test.assertTrue(recipe.matches(grid, test.getLevel()), "Ingredients did not match " + recipe.getId());
        ItemStack result = recipe.assemble(grid, test.getLevel().registryAccess());
        test.assertTrue(result.is(output.asItem()) && result.getCount() == count, "Wrong crafting result for " + recipe.getId());
    }

    private static TransientCraftingContainer grid() {
        var menu = new AbstractContainerMenu(null, 0) {
            @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        };
        return new TransientCraftingContainer(menu, 3, 3);
    }
}
