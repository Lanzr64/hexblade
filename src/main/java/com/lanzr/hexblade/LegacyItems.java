package com.lanzr.hexblade;

import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;

/** Keep existing stacks and their infusion NBT when upgrading from the combined mod. */
@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class LegacyItems {
    private LegacyItems() {}

    @SubscribeEvent
    public static void remap(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(ForgeRegistries.Keys.ITEMS, "hex_ranthought")) {
            switch (mapping.getKey().getPath()) {
                case "katana" -> mapping.remap(HexBlade.KATANA.get());
                case "cursebound_blade" -> mapping.remap(HexBlade.CURSEBOUND_BLADE.get());
                case "pythagorean_blade" -> mapping.remap(HexBlade.PYTHAGOREAN_BLADE.get());
            }
        }
    }
}
