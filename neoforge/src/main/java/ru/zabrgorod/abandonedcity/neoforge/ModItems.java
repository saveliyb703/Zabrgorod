package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AbandonedCityNeoForge.MOD_ID);
    public static final DeferredItem<Item> SCRAP = ITEMS.register("scrap", () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> CANNED_FOOD = ITEMS.register("canned_food", () -> new Item(
            new Item.Properties().food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.6F).build())));
    public static final DeferredItem<Item> EXPIRED_CANNED_FOOD = ITEMS.register("expired_canned_food", () -> new Item(
            new Item.Properties().food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.1F).build())));
    public static final DeferredItem<BlockItem> CITY_BRICK_ITEM = ITEMS.register("city_brick",
            () -> new BlockItem(ModBlocks.CITY_BRICK.get(), new Item.Properties()));
    private ModItems() {}
}
