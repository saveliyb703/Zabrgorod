package ru.zabrgorod.abandonedcity.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.entity.PillagerRenderer;
import net.minecraft.client.renderer.entity.VindicatorRenderer;

public final class AbandonedCityClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AbandonedCityFabric.CITY_SCAVENGER, VindicatorRenderer::new);
        EntityRendererRegistry.register(AbandonedCityFabric.CITY_SNIPER, PillagerRenderer::new);

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof PauseScreen) {
                Screens.getButtons(screen).add(Button.builder(Component.literal("Обновления"),
                                button -> UpdateChecker.openUpdateMenu(client))
                        .bounds(Math.max(4, scaledWidth - 118), 8, 110, 20)
                        .build());
            }
        });

        UpdateChecker.initialize();
        ClientTickEvents.END_CLIENT_TICK.register(UpdateChecker::onClientTick);
    }
}
