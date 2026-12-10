package ru.zabrgorod.abandonedcity.fabric;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
        registerItem("pistol_ammo", new Item.Properties());
        registerItem("rifle_ammo", new Item.Properties());
        registerItem("shotgun_shell", new Item.Properties());
        registerItem("rifle_magazine", new Item.Properties().stacksTo(1));
        registerItem("field_pistol", new Item.Properties().stacksTo(1).durability(420));
        registerItem("city_rifle", new Item.Properties().stacksTo(1).durability(900));
        registerItem("combat_shotgun", new Item.Properties().stacksTo(1).durability(600));
        registerItem("gas_mask", new Item.Properties().stacksTo(1).durability(240));
        registerItem("kevlar_vest", new Item.Properties().stacksTo(1).durability(500));
        registerBlock("city_brick", 2.0F, 6.0F);
        registerBlock("rusted_metal", 3.0F, 8.0F);
        registerBlock("rubble_concrete", 1.8F, 6.0F);
        registerBlock("dirty_bricks", 2.0F, 6.0F);
        registerBlock("asphalt", 1.5F, 4.0F);
        registerBlock("road_marking", 0.5F, 1.0F);
        registerBlock("barricade", 2.5F, 5.0F);
        registerBlock("supply_crate", 2.0F, 4.0F);
    }

    private static void registerItem(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }

    private static void registerBlock(String name, float hardness, float resistance) {
        Identifier identifier = id(name);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, identifier);
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .setId(blockKey)
                .strength(hardness, resistance);
        Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new Block(properties));

        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, identifier);
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey)));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}