package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.chunk.ChunkPos;

/**
 * Deterministic chunk-based city districts. Each tile is generated only when
 * Minecraft creates its chunk, so revisiting saved chunks never rebuilds it.
 */
public final class CityWorldGenerator {
    private static final int REGION_CHUNKS = 16;
    private static final int CITY_RADIUS = 2;

    private CityWorldGenerator() {}

    public static void generate(ServerLevel level, ChunkPos chunkPos) {
        if (level.dimension() != Level.OVERWORLD) return;

        int regionX = Math.floorDiv(chunkPos.x, REGION_CHUNKS);
        int regionZ = Math.floorDiv(chunkPos.z, REGION_CHUNKS);
        long seed = level.getSeed();

        long regionHash = mix(seed ^ (long) regionX * 341873128712L
                ^ (long) regionZ * 132897987541L);
        if (Math.floorMod(regionHash, 4) != 0) return;

        int centerX = regionX * REGION_CHUNKS + 5 + (int) Math.floorMod(regionHash >>> 8, 6);
        int centerZ = regionZ * REGION_CHUNKS + 5 + (int) Math.floorMod(regionHash >>> 16, 6);
        if (Math.abs(chunkPos.x - centerX) > CITY_RADIUS
                || Math.abs(chunkPos.z - centerZ) > CITY_RADIUS) return;

        int startX = chunkPos.getMinBlockX();
        int startZ = chunkPos.getMinBlockZ();
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int totalY = 0;
        for (int x = 4; x <= 13; x++) {
            for (int z = 4; z <= 13; z++) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, startX + x, startZ + z) - 1;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                totalY += y;
            }
        }
        if (maxY - minY > 3) return;
        int baseY = Math.round(totalY / 100.0F);

        // Two-block streets run along chunk borders and connect district tiles.
        for (int i = 0; i < 16; i++) {
            placeRoad(level, startX, startZ, i, 0);
            placeRoad(level, startX, startZ, i, 1);
            placeRoad(level, startX, startZ, 0, i);
            placeRoad(level, startX, startZ, 1, i);
        }

        // Every suitable city chunk contributes one ruined building.
        long tileHash = mix(regionHash ^ (long) chunkPos.x * 73428767L
                ^ (long) chunkPos.z * 912931L);
        int width = 7 + (int) Math.floorMod(tileHash, 3);
        int depth = 7 + (int) Math.floorMod(tileHash >>> 5, 3);
        int height = 3 + (int) Math.floorMod(tileHash >>> 10, 3);
        Block wall = switch ((int) Math.floorMod(tileHash >>> 15, 3)) {
            case 0 -> Blocks.CRACKED_STONE_BRICKS;
            case 1 -> Blocks.MOSSY_STONE_BRICKS;
            default -> Blocks.COBBLED_DEEPSLATE;
        };
        buildRuin(level, startX + 4, baseY, startZ + 4, width, depth, height, wall, tileHash);
    }

    private static void placeRoad(ServerLevel level, int startX, int startZ, int x, int z) {
        int worldX = startX + x;
        int worldZ = startZ + z;
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, worldX, worldZ) - 1;
        level.setBlock(new BlockPos(worldX, y, worldZ), Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
    }

    private static void buildRuin(ServerLevel level, int x0, int y, int z0,
                                  int width, int depth, int height, Block wall, long seed) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                level.setBlock(new BlockPos(x0 + x, y, z0 + z),
                        Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), 2);
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (!edge) continue;
                for (int h = 1; h <= height; h++) {
                    boolean doorway = z == 0 && x == width / 2 && h <= 2;
                    boolean brokenWindow = h == 2 && ((x + z) % 3 == 0);
                    Block block = doorway ? Blocks.AIR : brokenWindow ? Blocks.GLASS_PANE : wall;
                    level.setBlock(new BlockPos(x0 + x, y + h, z0 + z),
                            block.defaultBlockState(), 2);
                }
            }
        }
        int roofY = y + height + 1;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                if (Math.floorMod(x * 31 + z * 17 + (int) seed, 7) != 0) {
                    level.setBlock(new BlockPos(x0 + x, roofY, z0 + z),
                            Blocks.DEEPSLATE_TILES.defaultBlockState(), 2);
                }
            }
        }
        level.setBlock(new BlockPos(x0 + 1, y + 1, z0 + 1), Blocks.GRAVEL.defaultBlockState(), 2);
        level.setBlock(new BlockPos(x0 + width - 2, y + 1, z0 + depth - 2),
                Blocks.COBWEB.defaultBlockState(), 2);
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
