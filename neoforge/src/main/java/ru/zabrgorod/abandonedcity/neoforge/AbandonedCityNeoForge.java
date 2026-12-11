package ru.zabrgorod.abandonedcity.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.world.level.chunk.LevelChunk;

@Mod(AbandonedCityNeoForge.MOD_ID)
public final class AbandonedCityNeoForge {
    public static final String MOD_ID = "abandonedcity";

    public AbandonedCityNeoForge(IEventBus modEventBus) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(CityCommands::register);
        modEventBus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) -> {
            event.put(ModEntities.CITY_SCAVENGER.get(), net.minecraft.world.entity.monster.illager.Vindicator.createAttributes().build());
            event.put(ModEntities.CITY_SNIPER.get(), net.minecraft.world.entity.monster.illager.Pillager.createAttributes().build());
        });
        // Cancel zombies, husks, drowned and other Zombie subclasses at spawn/load time.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof Zombie
                    || event.getEntity().getType() == EntityType.ZOMBIE_HORSE
                    || event.getEntity().getType() == EntityType.ZOMBIE_NAUTILUS) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level)
                    || !(event.getChunk() instanceof LevelChunk chunk)
                    || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
                return;
            }
            // ChunkEvent.Load fires before FULL status; defer world edits to the server thread.
            level.getServer().execute(() -> CityWorldGenerator.generate(level, chunk.getPos()));
        });
    }
}
