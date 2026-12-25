package com.kaede.ValineAPI.internal.registry;

import com.kaede.ValineAPI.ValineMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.MissingMappingsEvent;
import net.minecraftforge.registries.RegisterEvent;

final class LegacyRegistryMigration {
    private static final String OLD_NAMESPACE = "bigmatter";

    private LegacyRegistryMigration() {}

    static void remapMissingEntries(MissingMappingsEvent event) {
        remap(event, ForgeRegistries.BLOCKS);
        remap(event, ForgeRegistries.ITEMS);
    }

    private static <T> void remap(MissingMappingsEvent event, IForgeRegistry<T> registry) {
        for (var mapping : event.getMappings(registry.getRegistryKey(), OLD_NAMESPACE)) {
            var target = new ResourceLocation(ValineMod.ID, mapping.getKey().getPath());
            if (registry.containsKey(target)) {
                mapping.remap(registry.getValue(target));
            }
        }
    }

    static void registerBlockEntityAliases(RegisterEvent event) {
        if (event.getRegistryKey().equals(ForgeRegistries.Keys.BLOCK_ENTITY_TYPES)
              && event.getForgeRegistry() instanceof ForgeRegistry<?> registry) {
            // Forge 1.20.1 does not save this registry in the world's mapping snapshot.
            alias(registry, ValineRegistries.PIPE_ENTITY.getId());
            alias(registry, ValineRegistries.STORAGE_ENTITY.getId());
        }
    }

    private static void alias(ForgeRegistry<?> registry, ResourceLocation target) {
        registry.addAlias(new ResourceLocation(OLD_NAMESPACE, target.getPath()), target);
    }
}
