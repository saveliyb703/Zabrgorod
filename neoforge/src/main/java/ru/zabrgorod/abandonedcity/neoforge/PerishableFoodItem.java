package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Canned food expires after seven in-game days while carried by an entity. */
public final class PerishableFoodItem extends Item {
    private static final String PACKED_AT = "abandonedcity:packed_at";
    private static final String EXPIRED = "abandonedcity:expired";
    private static final long SHELF_LIFE_TICKS = 7L * 24L * 60L * 60L * 20L;
    private final FoodProperties expiredFood;

    public PerishableFoodItem(Properties properties, FoodProperties expiredFood) {
        super(properties);
        this.expiredFood = expiredFood;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        super.inventoryTick(stack, level, entity, slot);
        CustomData existing = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = existing.copyTag();
        long now = level.getGameTime();
        if (!tag.contains(PACKED_AT)) {
            tag.putLong(PACKED_AT, now);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            return;
        }
        if (tag.contains(EXPIRED)) return;
        long packedAt = tag.getLong(PACKED_AT).orElse(now);
        if (now - packedAt < SHELF_LIFE_TICKS) return;

        tag.putByte(EXPIRED, (byte) 1);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.FOOD, expiredFood);
        stack.set(DataComponents.ITEM_NAME, Component.literal("Просроченные консервы"));
    }
}
