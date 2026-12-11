package ru.zabrgorod.abandonedcity.fabric;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Deterministic abandoned-city districts. Chunks are decorated only when
 * first generated; saved chunks are never rebuilt when the player returns.
 */
public final class CityWorldGenerator {
    private record PendingGeneration(ServerLevel level, LevelChunk chunk) {}
    private static final Queue<PendingGeneration> PENDING = new ConcurrentLinkedQueue<>();
    private static final int REGION_CHUNKS = 16;
    private static final int CITY_RADIUS = 1;

    private CityWorldGenerator() {}

    /** Queue generated chunks so city construction never runs inside world-spawn selection. */
    public static void generate(ServerLevel level, LevelChunk chunk) {
        if (level.dimension() == Level.OVERWORLD) {
            PENDING.add(new PendingGeneration(level, chunk));
        }
    }

    /** Build at most one city chunk per server tick to spread block edits over time. */
    public static void processPending(MinecraftServer server) {
        PendingGeneration pending = PENDING.peek();
        if (pending == null) return;
        if (pending.level().getServer() != server) {
            PENDING.poll();
            return;
        }
        PENDING.poll();
        generateNow(pending.level(), pending.chunk());
    }

    private static void generateNow(ServerLevel level, LevelChunk chunk) {
        if (level.dimension() != Level.OVERWORLD) return;
        ChunkPos chunkPos = chunk.getPos();
        generateSpawnShelter(level, chunk);

        // Generate around world spawn before players exist, and near players as they explore.
        ChunkPos spawnChunk = new ChunkPos(level.getRespawnData().pos());
        boolean withinPlayerRange = inRadius(chunkPos, spawnChunk, 64);
        if (!withinPlayerRange) {
            for (var player : level.players()) {
                if (inRadius(chunkPos, player.chunkPosition(), 64)) {
                    withinPlayerRange = true;
                    break;
                }
            }
        }
        if (!withinPlayerRange) return;

        int spawnCityCenterX = spawnChunk.x + 3;
        int spawnCityCenterZ = spawnChunk.z + 3;
        boolean spawnDistrictChunk = Math.abs(chunkPos.x - spawnCityCenterX) <= CITY_RADIUS
                && Math.abs(chunkPos.z - spawnCityCenterZ) <= CITY_RADIUS;
        int regionX = Math.floorDiv(chunkPos.x, REGION_CHUNKS);
        int regionZ = Math.floorDiv(chunkPos.z, REGION_CHUNKS);
        long regionHash = mix(level.getSeed() ^ (long) regionX * 341873128712L
                ^ (long) regionZ * 132897987541L);
        if (Math.floorMod(regionHash, 4) != 0 && !spawnDistrictChunk) return;

        int centerX = regionX * REGION_CHUNKS + 5 + (int) Math.floorMod(regionHash >>> 8, 6);
        int centerZ = regionZ * REGION_CHUNKS + 5 + (int) Math.floorMod(regionHash >>> 16, 6);
        if (spawnDistrictChunk) {
            centerX = spawnCityCenterX;
            centerZ = spawnCityCenterZ;
        }
        if (Math.abs(chunkPos.x - centerX) > CITY_RADIUS
                || Math.abs(chunkPos.z - centerZ) > CITY_RADIUS) return;

        int startX = chunkPos.getMinBlockX();
        int startZ = chunkPos.getMinBlockZ();
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int totalY = 0;
        for (int x = 4; x <= 13; x++) {
            for (int z = 4; z <= 13; z++) {
                int y = surface(chunk, startX + x, startZ + z);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                totalY += y;
            }
        }
        // Avoid carving buildings into steep hillsides or floating them above valleys.
        // Flatten the shelter to the mean local surface instead of skipping uneven spawn terrain.
        int baseY = Math.round(totalY / 100.0F);

        buildRoads(level, chunk, startX, startZ);

        long tileHash = mix(regionHash ^ (long) chunkPos.x * 73428767L
                ^ (long) chunkPos.z * 912931L);
        int width = 8 + (int) Math.floorMod(tileHash, 3);
        int depth = 8 + (int) Math.floorMod(tileHash >>> 5, 3);
        int style = (int) Math.floorMod(tileHash >>> 9, 4);
        int floors = style == 0 ? 3 : style == 2 ? 2 : 1 + (int) Math.floorMod(tileHash >>> 12, 2);
        int height = floors * 3;
        Block wall = switch ((int) Math.floorMod(tileHash >>> 15, 4)) {
            case 0 -> modBlock("dirty_bricks");
            case 1 -> modBlock("city_brick");
            case 2 -> modBlock("rubble_concrete");
            default -> modBlock("rusted_metal");
        };

        buildRuin(level, chunk, startX + 5, baseY, startZ + 5,
                width, depth, height, wall, style, tileHash);
        addStreetDetails(level, chunk, startX, startZ, baseY, tileHash);
    }

    private static Block modBlock(String name) { return AbandonedCityFabric.getModBlock(name); }

    private static boolean inRadius(ChunkPos a, ChunkPos b, int radius) {
        long dx = (long) a.x - b.x, dz = (long) a.z - b.z;
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    private static int surface(LevelChunk chunk, int x, int z) {
        // Read the heightmap from the chunk currently being generated. Calling
        // ServerLevel.getHeight here can recursively request generation of this chunk.
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - 1;
    }

    private static void buildRoads(ServerLevel level, LevelChunk chunk, int startX, int startZ) {
        for (int i = 0; i < 16; i++) {
            for (int lane = 0; lane < 4; lane++) {
                Block road = lane == 0 || lane == 3 ? modBlock("rubble_concrete") : modBlock("asphalt");
                putSurface(level, chunk, startX + i, startZ + lane, road);
                putSurface(level, chunk, startX + lane, startZ + i, road);
            }
            // Faded, broken yellow lane markings.
            if (Math.floorMod(i, 8) < 3) {
                putSurface(level, chunk, startX + i, startZ + 1, modBlock("road_marking"));
                putSurface(level, chunk, startX + 1, startZ + i, Blocks.YELLOW_CONCRETE);
            }
            // Raised, cracked-looking sidewalks around the block.
            putSurface(level, chunk, startX + i, startZ + 4, modBlock("rubble_concrete"));
            putSurface(level, chunk, startX + 4, startZ + i, Blocks.STONE_BRICK_SLAB);
        }
    }

    private static void putSurface(ServerLevel level, LevelChunk chunk, int x, int z, Block block) {
        int y = surface(chunk, x, z);
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 2);
    }

    private static void buildRuin(ServerLevel level, LevelChunk chunk, int x0, int y, int z0,
                                  int width, int depth, int height, Block wall,
                                  int style, long seed) {
        Block floor = modBlock("rubble_concrete");
        Block roof = modBlock("city_brick");

        // Remove the original terrain and vegetation from the full building footprint.
        // The surface heightmap includes trees and other generated vegetation, so this
        // clears hills and foliage that would otherwise remain inside the finished ruin.
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                int terrainTop = surface(chunk, x0 + x, z0 + z);
                int clearTop = Math.max(y + height + 1, terrainTop);
                for (int clearY = y + 1; clearY <= clearTop; clearY++) {
                    set(level, x0 + x, clearY, z0 + z, Blocks.AIR);
                }
            }
        }

        // Broken foundation and interior floors.
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                set(level, x0 + x, y, z0 + z,
                        Math.floorMod(x * 13 + z * 7 + (int) seed, 5) == 0
                                ? Blocks.GRAVEL : floor);
                for (int floorLevel = 1; floorLevel < height; floorLevel += 3) {
                    if (Math.floorMod(x * 5 + z * 11 + floorLevel + (int) seed, 6) != 0) {
                        set(level, x0 + x, y + floorLevel, z0 + z,
                                Math.floorMod(x + z, 4) == 0 ? Blocks.OAK_PLANKS : floor);
                    }
                }
            }
        }

        // Outer shell: windows, missing wall sections and a broken entrance.
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (!edge) continue;
                for (int h = 1; h <= height; h++) {
                    boolean doorway = z == 0 && x >= width / 2 - 1 && x <= width / 2 && h <= 2;
                    boolean windowLevel = h % 3 == 2;
                    boolean windowPosition = (x + z) % 3 == 0;
                    boolean missingWall = Math.floorMod(x * 19 + z * 23 + h * 31 + (int) seed, 17) == 0;
                    Block block;
                    if (doorway || missingWall) {
                        block = Blocks.AIR;
                    } else if (windowLevel && windowPosition) {
                        block = Math.floorMod(x + z + h, 3) == 0
                                ? Blocks.GLASS_PANE : Blocks.AIR;
                    } else {
                        block = wall;
                    }
                    set(level, x0 + x, y + h, z0 + z, block);
                }
            }
        }

        // Roofs are intentionally incomplete, with a collapsed corner.
        int roofY = y + height + 1;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                int pattern = Math.floorMod(x * 31 + z * 17 + (int) seed, 9);
                if (pattern > 1 && !(x > width - 3 && z < 3)) {
                    set(level, x0 + x, roofY, z0 + z, roof);
                }
            }
        }

        // Shopfront awning or factory chimney makes silhouettes less repetitive.
        if (style == 1) {
            for (int x = 1; x < width - 1; x++) {
                set(level, x0 + x, y + 3, z0, x % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
            }
        } else if (style == 2) {
            int chimneyX = x0 + width - 2;
            int chimneyZ = z0 + depth - 2;
            for (int h = 1; h <= 5; h++) {
                set(level, chimneyX, roofY + h, chimneyZ, Blocks.BRICKS);
            }
            set(level, chimneyX, roofY + 6, chimneyZ, Blocks.COBBLESTONE_WALL);
        }

        // Debris gathers at the foot of broken walls; moss and weeds reclaim corners.
        for (int x = -1; x <= width; x++) {
            for (int z = -1; z <= depth; z++) {
                if (x >= 0 && x < width && z >= 0 && z < depth) continue;
                int roll = Math.floorMod(x * 37 + z * 53 + (int) seed, 13);
                if (roll == 0) set(level, x0 + x, y, z0 + z, modBlock("rubble_concrete"));
                else if (roll == 1) set(level, x0 + x, y, z0 + z, modBlock("dirty_bricks"));
                else if (roll == 2) set(level, x0 + x, y, z0 + z, modBlock("rusted_metal"));
            }
        }

        // Interior traces: cobwebs, rubble and a few surviving timber supports.
        set(level, x0 + 1, y + 1, z0 + 1, modBlock("barricade"));
        set(level, x0 + width - 2, y + 1, z0 + depth - 2, modBlock("supply_crate"));
        if (height >= 6) {
            set(level, x0 + 2, y + 4, z0 + 2, Blocks.OAK_LOG);
            set(level, x0 + 2, y + 5, z0 + 2, Blocks.OAK_LOG);
        }

        // A hostile scavenger guards some ruins; no zombie entities are used.
        if (Math.floorMod(seed >>> 3, 5) == 0) {
            var raider = AbandonedCityFabric.CITY_SCAVENGER.create(level, EntitySpawnReason.COMMAND);
            if (raider != null) {
                raider.setPos(x0 + width / 2.0D + 0.5D, y + 1.0D, z0 + depth / 2.0D + 0.5D);
                raider.getAttribute(Attributes.MAX_HEALTH).setBaseValue(36.0D);
                raider.getAttribute(Attributes.ARMOR).setBaseValue(8.0D);
                raider.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(8.0D);
                raider.setHealth(36.0F);
                raider.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                raider.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
                raider.setCustomName(Component.literal("Городской мародёр"));
                raider.setCustomNameVisible(true);
                raider.setPersistenceRequired();
                level.addFreshEntity(raider);
            }
        }

        // A ranged scavenger patrols a smaller number of ruins.
        if (Math.floorMod(seed >>> 5, 7) == 0) {
            var scout = AbandonedCityFabric.CITY_SNIPER.create(level, EntitySpawnReason.COMMAND);
            if (scout != null) {
                scout.setPos(x0 + 2.5D, y + 1.0D, z0 + 2.5D);
                scout.getAttribute(Attributes.MAX_HEALTH).setBaseValue(28.0D);
                scout.getAttribute(Attributes.ARMOR).setBaseValue(4.0D);
                scout.setHealth(28.0F);
                scout.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
                scout.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
                scout.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
                scout.setCustomName(Component.literal("Снайпер-мародёр"));
                scout.setCustomNameVisible(true);
                scout.setPersistenceRequired();
                level.addFreshEntity(scout);
            }
        }

        // About one abandoned supply cache per three generated buildings.
        if (Math.floorMod(seed, 3) == 0) {
            BlockPos chestPos = new BlockPos(x0 + width / 2, y + 1, z0 + depth / 2);
            level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
                int variant = (int) Math.floorMod(seed >>> 7, 4);
                chest.setItem(0, new ItemStack(Items.IRON_INGOT, 3 + variant * 2));
                chest.setItem(1, new ItemStack(Items.EMERALD, 1 + variant));
                chest.setItem(2, new ItemStack(Items.BREAD, 2 + variant));
                if (variant == 0) chest.setItem(3, new ItemStack(Items.DIAMOND, 1));
                if (variant == 1) chest.setItem(3, new ItemStack(Items.GOLD_INGOT, 4));
                if (variant == 2) chest.setItem(3, new ItemStack(Items.GOLDEN_APPLE, 1));
                if (variant == 3) chest.setItem(3, new ItemStack(Items.IRON_PICKAXE, 1));
                chest.setItem(4, new ItemStack(AbandonedCityFabric.getModItem("scrap"), 2 + variant));
                chest.setItem(5, new ItemStack(AbandonedCityFabric.getModItem("canned_food"), 1 + variant));
                chest.setItem(6, new ItemStack(AbandonedCityFabric.getModItem("pistol_ammo"), 6 + variant * 2));
            }
        }
    }

    private static void addStreetDetails(ServerLevel level, LevelChunk chunk, int startX, int startZ,
                                         int baseY, long seed) {
        // A surviving lamp at the corner of selected blocks.
        if (Math.floorMod(seed, 3) == 0) {
            int x = startX + 4;
            int z = startZ + 4;
            int y = surface(chunk, x, z) + 1;
            set(level, x, y, z, Blocks.COBBLESTONE_WALL);
            set(level, x, y + 1, z, Blocks.IRON_BARS);
            set(level, x, y + 2, z, Blocks.LANTERN);
        }

        // Small roadside damage: potholes, gravel and weeds.
        for (int i = 0; i < 5; i++) {
            int x = startX + 5 + (int) Math.floorMod(seed >>> (i * 5), 9);
            int z = startZ + 1 + (int) Math.floorMod(seed >>> (i * 7 + 3), 2);
            if (Math.floorMod(seed >>> (i * 3), 4) == 0) {
                int y = surface(chunk, x, z);
                set(level, x, y, z, Blocks.COARSE_DIRT);
            }
        }
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 2);
    }

    /**
     * Creates the starting shelter exactly once, as part of the world-spawn chunk.
     * The shelter stays inside that chunk so generation never edits unloaded neighbours.
     */
    private static void generateSpawnShelter(ServerLevel level, LevelChunk chunk) {
        ChunkPos chunkPos = chunk.getPos();
        BlockPos worldSpawn = level.getRespawnData().pos();
        if (chunkPos.x != Math.floorDiv(worldSpawn.getX(), 16)
                || chunkPos.z != Math.floorDiv(worldSpawn.getZ(), 16)) return;

        int x0 = chunkPos.getMinBlockX() + 3;
        int z0 = chunkPos.getMinBlockZ() + 3;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                int surfaceY = surface(chunk, x0 + x, z0 + z);
                minY = Math.min(minY, surfaceY);
                maxY = Math.max(maxY, surfaceY);
            }
        }
        int y = minY;

        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                for (int clearY = y + 1; clearY <= maxY + 6; clearY++) {
                    set(level, x0 + x, clearY, z0 + z, Blocks.AIR);
                }
                set(level, x0 + x, y, z0 + z, modBlock("rubble_concrete"));
                boolean edge = x == 0 || z == 0 || x == 9 || z == 9;
                for (int h = 1; h <= 3; h++) {
                    boolean doorway = z == 0 && x >= 4 && x <= 5 && h <= 2;
                    set(level, x0 + x, y + h, z0 + z,
                            edge && !doorway ? modBlock("city_brick") : Blocks.AIR);
                }
                set(level, x0 + x, y + 4, z0 + z, modBlock("rusted_metal"));
            }
        }
        set(level, x0 + 2, y + 1, z0 + 2, Blocks.LANTERN);
        set(level, x0 + 7, y + 1, z0 + 2, Blocks.LANTERN);

        BlockPos chestPos = new BlockPos(x0 + 2, y + 1, z0 + 6);
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
        if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
            chest.setItem(1, new ItemStack(Items.IRON_INGOT, 12));
            chest.setItem(2, new ItemStack(Items.GOLDEN_APPLE, 2));
            chest.setItem(3, new ItemStack(Items.EMERALD, 8));
            chest.setItem(4, new ItemStack(Items.BREAD, 16));
        }

        var trader = EntityType.WANDERING_TRADER.create(level, EntitySpawnReason.COMMAND);
        if (trader != null) {
            trader.setPos(x0 + 6.5D, y + 1.0D, z0 + 6.5D);
            trader.setCustomName(Component.literal("Торговец убежища"));
            trader.setCustomNameVisible(true);
            trader.setPersistenceRequired();
            trader.getOffers().clear();
            trader.getOffers().add(new MerchantOffer(new ItemCost(AbandonedCityFabric.getModItem("scrap"), 8),
                    new ItemStack(Items.EMERALD, 1), 16, 2, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 4),
                    new ItemStack(AbandonedCityFabric.getModItem("canned_food"), 3), 16, 2, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 7),
                    new ItemStack(AbandonedCityFabric.getModItem("pistol_ammo"), 16), 12, 3, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 10),
                    new ItemStack(AbandonedCityFabric.getModItem("rifle_ammo"), 16), 10, 4, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 8),
                    new ItemStack(AbandonedCityFabric.getModItem("shotgun_shell"), 12), 10, 4, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 24),
                    new ItemStack(AbandonedCityFabric.getModItem("kevlar_vest")), 3, 8, 0.05F));
            level.addFreshEntity(trader);
        }
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
