package ru.zabrgorod.abandonedcity.fabric;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class AbandonedCityFabric implements ModInitializer {
    public static final String MOD_ID = "abandonedcity";

    @Override
    public void onInitialize() {
        registerItem("scrap", new Item.Properties());
        registerItem("canned_food", new Item.Properties().food(
                new FoodProperties.Builder().nutrition(6).saturationModifier(0.6F).build()));
        registerItem("expired_canned_food", new Item.Properties().food(
                new FoodProperties.Builder().nutrition(2).saturationModifier(0.1F).build()));

        ResourceLocation id = id("city_brick");
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
        Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                new Block(BlockBehaviour.Properties.of().strength(2.0F, 6.0F)));
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey)));
    }

    private static void registerItem(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
