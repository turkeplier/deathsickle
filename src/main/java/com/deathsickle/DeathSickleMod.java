package com.deathsickle;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.item.v1.FabricItemSettings;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class DeathSickleMod implements ModInitializer {
    public static final String MOD_ID = "deathsickle";

    public static final Item DEATH_SICKLE = Registry.register(
            Registries.ITEM,
            new Identifier(MOD_ID, "death_sickle"),
            new DeathSickleItem(new FabricItemSettings().maxCount(1))
    );

    @Override
    public void onInitialize() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(DEATH_SICKLE));
    }
}
