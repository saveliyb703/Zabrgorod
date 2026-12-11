package ru.zabrgorod.abandonedcity.fabric;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.level.Level;

/** A registered Abandoned City mob with Vindicator melee AI. */
public final class CityScavengerEntity extends Vindicator {
    public CityScavengerEntity(EntityType<? extends Vindicator> type, Level level) {
        super(type, level);
    }
}
