package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.client.renderer.entity.PillagerRenderer;
import net.minecraft.client.renderer.entity.VindicatorRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = AbandonedCityNeoForge.MOD_ID,
        bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CityEntityClientEvents {
    private CityEntityClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.CITY_SCAVENGER.get(), VindicatorRenderer::new);
        event.registerEntityRenderer(ModEntities.CITY_SNIPER.get(), PillagerRenderer::new);
    }
}
