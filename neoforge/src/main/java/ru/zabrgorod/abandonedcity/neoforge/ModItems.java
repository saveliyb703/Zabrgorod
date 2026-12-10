package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.level.block.Block;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AbandonedCityNeoForge.MOD_ID);

    public static final DeferredItem<Item> SCRAP = simple("scrap");
    public static final DeferredItem<Item> CANNED_FOOD = ITEMS.register("canned_food", () -> new Item(
            new Item.Properties().food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.6F).build())));
    public static final DeferredItem<Item> EXPIRED_CANNED_FOOD = ITEMS.register("expired_canned_food", () -> new Item(
            new Item.Properties().food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.1F).build())));

    public static final DeferredItem<Item> PISTOL_AMMO = simple("pistol_ammo");
    public static final DeferredItem<Item> RIFLE_AMMO = simple("rifle_ammo");
    public static final DeferredItem<Item> SHOTGUN_SHELL = simple("shotgun_shell");
    public static final DeferredItem<Item> RIFLE_MAGAZINE = ITEMS.register("rifle_magazine",
            () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> FIELD_PISTOL = durable("field_pistol", 420);
    public static final DeferredItem<Item> CITY_RIFLE = durable("city_rifle", 900);
    public static final DeferredItem<Item> COMBAT_SHOTGUN = durable("combat_shotgun", 600);
    public static final DeferredItem<Item> GAS_MASK = durable("gas_mask", 240);
    public static final DeferredItem<Item> KEVLAR_VEST = durable("kevlar_vest", 500);

    public static final DeferredItem<BlockItem> CITY_BRICK_ITEM = blockItem("city_brick", ModBlocks.CITY_BRICK);
    public static final DeferredItem<BlockItem> RUSTED_METAL_ITEM = blockItem("rusted_metal", ModBlocks.RUSTED_METAL);
    public static final DeferredItem<BlockItem> RUBBLE_CONCRETE_ITEM = blockItem("rubble_concrete", ModBlocks.RUBBLE_CONCRETE);
    public static final DeferredItem<BlockItem> DIRTY_BRICKS_ITEM = blockItem("dirty_bricks", ModBlocks.DIRTY_BRICKS);
    public static final DeferredItem<BlockItem> ASPHALT_ITEM = blockItem("asphalt", ModBlocks.ASPHALT);
    public static final DeferredItem<BlockItem> ROAD_MARKING_ITEM = blockItem("road_marking", ModBlocks.ROAD_MARKING);
    public static final DeferredItem<BlockItem> BARRICADE_ITEM = blockItem("barricade", ModBlocks.BARRICADE);
    public static final DeferredItem<BlockItem> SUPPLY_CRATE_ITEM = blockItem("supply_crate", ModBlocks.SUPPLY_CRATE);

    private static DeferredItem<Item> simple(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    private static DeferredItem<Item> durable(String name, int durability) {
        return ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(1).durability(durability)));
    }

    private static DeferredItem<BlockItem> blockItem(String name, DeferredBlock<Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private ModItems() {}
}
