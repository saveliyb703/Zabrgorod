package ru.zabrgorod.abandonedcity.neoforge;

import java.util.function.Supplier;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister.Entities ENTITY_TYPES =
            DeferredRegister.createEntities(AbandonedCityNeoForge.MOD_ID);

    public static final Supplier<EntityType<CityScavengerEntity>> CITY_SCAVENGER =
            ENTITY_TYPES.registerEntityType("city_scavenger", CityScavengerEntity::new,
                    MobCategory.MONSTER, builder -> builder.sized(0.6F, 1.95F).clientTrackingRange(8));

    public static final Supplier<EntityType<CitySniperEntity>> CITY_SNIPER =
            ENTITY_TYPES.registerEntityType("city_sniper", CitySniperEntity::new,
                    MobCategory.MONSTER, builder -> builder.sized(0.6F, 1.95F).clientTrackingRange(8));

    private ModEntities() {}
}
