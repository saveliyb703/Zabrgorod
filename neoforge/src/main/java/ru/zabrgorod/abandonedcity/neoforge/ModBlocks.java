package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AbandonedCityNeoForge.MOD_ID);
    public static final DeferredBlock<Block> CITY_BRICK = BLOCKS.registerSimpleBlock(
            "city_brick", BlockBehaviour.Properties.of().strength(2.0F, 6.0F));
    private ModBlocks() {}
}
