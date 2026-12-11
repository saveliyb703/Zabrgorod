package ru.zabrgorod.abandonedcity.fabric;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.level.Level;

/** A registered Abandoned City ranged mob with Pillager crossbow AI. */
public final class CitySniperEntity extends Pillager {
    public CitySniperEntity(EntityType<? extends Pillager> type, Level level) {
        super(type, level);
    }
}
