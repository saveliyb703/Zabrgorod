package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AbandonedCityNeoForge.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.abandonedcity.main"))
                    .icon(() -> new ItemStack(ModItems.SCRAP.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.SCRAP.get());
                        output.accept(ModItems.CANNED_FOOD.get());
                        output.accept(ModItems.EXPIRED_CANNED_FOOD.get());
                        output.accept(ModItems.PISTOL_AMMO.get());
                        output.accept(ModItems.RIFLE_AMMO.get());
                        output.accept(ModItems.SHOTGUN_SHELL.get());
                        output.accept(ModItems.RIFLE_MAGAZINE.get());
                        output.accept(ModItems.FIELD_PISTOL.get());
                        output.accept(ModItems.CITY_RIFLE.get());
                        output.accept(ModItems.COMBAT_SHOTGUN.get());
                        output.accept(ModItems.FRAG_GRENADE.get());
                        output.accept(ModItems.GAS_MASK.get());
                        output.accept(ModItems.KEVLAR_VEST.get());
                        output.accept(ModItems.CITY_BRICK_ITEM.get());
                        output.accept(ModItems.RUSTED_METAL_ITEM.get());
                        output.accept(ModItems.RUBBLE_CONCRETE_ITEM.get());
                        output.accept(ModItems.DIRTY_BRICKS_ITEM.get());
                        output.accept(ModItems.ASPHALT_ITEM.get());
                        output.accept(ModItems.ROAD_MARKING_ITEM.get());
                        output.accept(ModItems.BARRICADE_ITEM.get());
                        output.accept(ModItems.SUPPLY_CRATE_ITEM.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
