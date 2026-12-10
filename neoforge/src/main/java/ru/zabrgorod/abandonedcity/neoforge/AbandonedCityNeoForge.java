package ru.zabrgorod.abandonedcity.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(AbandonedCityNeoForge.MOD_ID)
public final class AbandonedCityNeoForge {
    public static final String MOD_ID = "abandonedcity";

    public AbandonedCityNeoForge(IEventBus modEventBus) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
    }
}
