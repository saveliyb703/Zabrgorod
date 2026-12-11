package ru.zabrgorod.abandonedcity.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.renderer.entity.PillagerRenderer;
import net.minecraft.client.renderer.entity.VindicatorRenderer;

public final class AbandonedCityClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AbandonedCityFabric.CITY_SCAVENGER, VindicatorRenderer::new);
        EntityRendererRegistry.register(AbandonedCityFabric.CITY_SNIPER, PillagerRenderer::new);
        UpdateChecker.initialize();
        ClientTickEvents.END_CLIENT_TICK.register(UpdateChecker::onClientTick);
    }
}
