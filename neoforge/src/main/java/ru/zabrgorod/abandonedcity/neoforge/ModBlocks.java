package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AbandonedCityNeoForge.MOD_ID);

    public static final DeferredBlock<Block> CITY_BRICK = block("city_brick", 2.0F, 6.0F);
    public static final DeferredBlock<Block> RUSTED_METAL = block("rusted_metal", 3.0F, 8.0F);
    public static final DeferredBlock<Block> RUBBLE_CONCRETE = block("rubble_concrete", 1.8F, 6.0F);
    public static final DeferredBlock<Block> DIRTY_BRICKS = block("dirty_bricks", 2.0F, 6.0F);
    public static final DeferredBlock<Block> ASPHALT = block("asphalt", 1.5F, 4.0F);
    public static final DeferredBlock<Block> ROAD_MARKING = block("road_marking", 0.5F, 1.0F);
    public static final DeferredBlock<Block> BARRICADE = block("barricade", 2.5F, 5.0F);
    public static final DeferredBlock<Block> SUPPLY_CRATE = block("supply_crate", 2.0F, 4.0F);

    private static DeferredBlock<Block> block(String name, float hardness, float resistance) {
        return BLOCKS.registerSimpleBlock(name, BlockBehaviour.Properties.of().strength(hardness, resistance));
    }

    private ModBlocks() {}
}
