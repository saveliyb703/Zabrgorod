package ru.zabrgorod.abandonedcity.fabric;

import java.util.Queue;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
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
    private static final Map<ServerLevel, PreGenerationState> PRE_GENERATION = new HashMap<>();
    private static final int REGION_CHUNKS = 8;
    private static final int CITY_RADIUS = 1;
    private static final int PRE_GENERATION_RADIUS = 64;
    private static final int MAX_PRE_GENERATION_IN_FLIGHT = 2;
    private static final int PRE_GENERATION_SCAN_INTERVAL = 20;

    private static final class PreGenerationState {
        final Queue<ChunkPos> queue = new ConcurrentLinkedQueue<>();
        final Set<Long> knownChunks = ConcurrentHashMap.newKeySet();
        final AtomicInteger inFlight = new AtomicInteger();
        int scanCooldown;
    }

    private CityWorldGenerator() {}

    /** Queue generated chunks so city construction never runs inside world-spawn selection. */
    public static void generate(ServerLevel level, LevelChunk chunk) {
        if (level.dimension() == Level.OVERWORLD) {
            PENDING.add(new PendingGeneration(level, chunk));
        }
    }

    /**
     * Gradually request every chunk in a 64-chunk circle around each player.
     * Only two FULL-chunk requests may be active per dimension at once.
     */
    private static void enqueuePlayerRadius(PreGenerationState state, ChunkPos center) {
        // Walk only the perimeter of each square ring. The previous nested-square
        // scan repeated inner coordinates for every ring and wasted over a million
        // checks per player scan.
        for (int ring = 0; ring <= PRE_GENERATION_RADIUS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                enqueueIfInsideRadius(state, center, dx, -ring);
                if (ring > 0) enqueueIfInsideRadius(state, center, dx, ring);
            }
            for (int dz = -ring + 1; dz < ring; dz++) {
                enqueueIfInsideRadius(state, center, -ring, dz);
                if (ring > 0) enqueueIfInsideRadius(state, center, ring, dz);
            }
        }
    }

    private static void enqueueIfInsideRadius(PreGenerationState state, ChunkPos center, int dx, int dz) {
        long distanceSquared = (long) dx * dx + (long) dz * dz;
        long radiusSquared = (long) PRE_GENERATION_RADIUS * PRE_GENERATION_RADIUS;
        if (distanceSquared > radiusSquared) return;

        int chunkX = center.x + dx;
        int chunkZ = center.z + dz;
        long key = chunkKey(chunkX, chunkZ);
        if (state.knownChunks.add(key)) state.queue.add(new ChunkPos(chunkX, chunkZ));
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void processPreGeneration(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension() != Level.OVERWORLD || level.players().isEmpty()) continue;
            PreGenerationState state = PRE_GENERATION.computeIfAbsent(level, ignored -> new PreGenerationState());
            if (state.scanCooldown-- <= 0) {
                for (var player : level.players()) enqueuePlayerRadius(state, player.chunkPosition());
                state.scanCooldown = PRE_GENERATION_SCAN_INTERVAL;
            }
            // Start at most one new request per server tick. A completed future may
            // invoke its callback immediately, so a while-loop here could otherwise
            // drain the entire queue in a single tick.
            if (state.inFlight.get() < MAX_PRE_GENERATION_IN_FLIGHT) {
                ChunkPos next = state.queue.poll();
                if (next != null) {
                    state.inFlight.incrementAndGet();
                    long key = chunkKey(next.x, next.z);
                    try {
                        level.getChunkSource().getChunkFuture(next.x, next.z, ChunkStatus.FULL, true)
                                .whenComplete((result, error) -> {
                                    state.inFlight.decrementAndGet();
                                    if (error != null) state.knownChunks.remove(key);
                                });
                    } catch (RuntimeException exception) {
                        state.inFlight.decrementAndGet();
                        state.knownChunks.remove(key);
                    }
                }
            }
        }
    }

    /** Build one city chunk per tick and advance bounded pre-generation. */
    public static void processPending(MinecraftServer server) {
        PendingGeneration pending = PENDING.peek();
        if (pending != null) {
            if (pending.level().getServer() != server) PENDING.poll();
            else {
                PENDING.poll();
                generateNow(pending.level(), pending.chunk());
            }
        }
        processPreGeneration(server);
    }

    public static void clearPreGeneration() {
        PRE_GENERATION.clear();
        PENDING.clear();
    }

    private static void generateNow(ServerLevel level, LevelChunk chunk) {
        if (level.dimension() != Level.OVERWORLD) return;
        ChunkPos chunkPos = chunk.getPos();
        generateSpawnShelter(level, chunk);

        // The pre-generation queue requests chunks that were not loaded before.
        // Do not discard their city pass just because the player moved meanwhile.
        ChunkPos spawnChunk = new ChunkPos(level.getRespawnData().pos());
        int spawnCityCenterX = spawnChunk.x + 3;
        int spawnCityCenterZ = spawnChunk.z + 3;
        boolean spawnDistrictChunk = Math.abs(chunkPos.x - spawnCityCenterX) <= CITY_RADIUS
                && Math.abs(chunkPos.z - spawnCityCenterZ) <= CITY_RADIUS;
        int regionX = Math.floorDiv(chunkPos.x, REGION_CHUNKS);
        int regionZ = Math.floorDiv(chunkPos.z, REGION_CHUNKS);
        long regionHash = mix(level.getSeed() ^ (long) regionX * 341873128712L
                ^ (long) regionZ * 132897987541L);

        // Every 8x8-chunk region gets its own district. This pattern continues
        // across the entire Overworld; the pre-generation radius is not a world limit.
        int centerX = regionX * REGION_CHUNKS + 2 + (int) Math.floorMod(regionHash >>> 8, 3);
        int centerZ = regionZ * REGION_CHUNKS + 2 + (int) Math.floorMod(regionHash >>> 16, 3);
        if (spawnDistrictChunk) {
            centerX = spawnCityCenterX;
            centerZ = spawnCityCenterZ;
        }
        if (Math.abs(chunkPos.x - centerX) > CITY_RADIUS
                || Math.abs(chunkPos.z - centerZ) > CITY_RADIUS) return;

        int startX = chunkPos.getMinBlockX();
        int startZ = chunkPos.getMinBlockZ();
        long tileHash = mix(regionHash ^ (long) chunkPos.x * 73428767L
                ^ (long) chunkPos.z * 912931L);
        int width = 8 + (int) Math.floorMod(tileHash, 3);
        int depth = 8 + (int) Math.floorMod(tileHash >>> 5, 3);

        // Validate the exact building footprint before clearing trees or placing
        // anything. Every column must have three solid, dry support blocks.
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int totalY = 0;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                int worldX = startX + 5 + x;
                int worldZ = startZ + 5 + z;
                int y = groundSurface(level, chunk, worldX, worldZ);
                if (!hasStableGround(level, worldX, y, worldZ)) return;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                totalY += y;
            }
        }

        // Skip steep or unsupported plots rather than creating floating buildings.
        if (maxY - minY > 4) return;
        int baseY = Math.round(totalY / (float) (width * depth));

        // Trees are cleared only after the plot has passed the terrain checks.
        clearTrees(level, chunk, 0, 0, 16, 16);
        buildRoads(level, chunk, startX, startZ);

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

    /** Remove complete tree canopies and trunks from a generated city chunk. */
    private static void clearTrees(ServerLevel level, LevelChunk chunk, int localX, int localZ, int width, int depth) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        for (int x = localX; x < Math.min(16, localX + width); x++) {
            for (int z = localZ; z < Math.min(16, localZ + depth); z++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                for (int y = top - 1; y >= -64; y--) {
                    BlockPos pos = new BlockPos(startX + x, y, startZ + z);
                    var state = level.getBlockState(pos);
                    if (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    } else if (!state.isAir()) {
                        break;
                    }
                }
            }
        }
    }

    private static int surface(LevelChunk chunk, int x, int z) {
        // Read the heightmap from the chunk currently being generated. Calling
        // ServerLevel.getHeight here can recursively request generation of this chunk.
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) - 1;
    }

    /**
     * A build site must be supported by solid, dry terrain, not a floating block,
     * tree trunk, leaf canopy, or water surface.
     */
    private static int groundSurface(ServerLevel level, LevelChunk chunk, int x, int z) {
        int y = surface(chunk, x, z);
        // Ignore tree trunks when checking the terrain itself. Leaves are already
        // excluded by the heightmap, but logs can otherwise look like a build site.
        while (y > level.getMinBuildHeight()) {
            var state = level.getBlockState(new BlockPos(x, y, z));
            if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)) break;
            y--;
        }
        return y;
    }

    private static boolean hasStableGround(ServerLevel level, int x, int surfaceY, int z) {
        for (int depth = 0; depth < 3; depth++) {
            BlockPos pos = new BlockPos(x, surfaceY - depth, z);
            var state = level.getBlockState(pos);
            if (!state.blocksMotion() || !state.getFluidState().isEmpty()
                    || state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) {
                return false;
            }
        }
        return true;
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
        if (!hasStableGround(level, x, y, z)) return;
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 2);
    }

    private static void buildRuin(ServerLevel level, LevelChunk chunk, int x0, int y, int z0,
                                  int width, int depth, int height, Block wall,
                                  int style, long seed) {
        Block floor = modBlock("rubble_concrete");
        Block roof = modBlock("city_brick");
        Block concrete = modBlock("rubble_concrete");
        int floors = height / 3;
        int middleX = width / 2;

        // Cut the building out of the original terrain and support it on uneven ground.
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                int terrainTop = surface(chunk, x0 + x, z0 + z);
                int clearTop = Math.max(terrainTop, y + height + 3);
                for (int clearY = y + 1; clearY <= clearTop; clearY++) {
                    set(level, x0 + x, clearY, z0 + z, Blocks.AIR);
                }
                for (int supportY = terrainTop + 1; supportY < y; supportY++) {
                    set(level, x0 + x, supportY, z0 + z, concrete);
                }
                Block foundation = Math.floorMod(x * 13 + z * 7 + (int) seed, 7) == 0
                        ? Blocks.GRAVEL : floor;
                set(level, x0 + x, y, z0 + z, foundation);
            }
        }

        // Reinforced outer shell. Windows are planned in pairs instead of random holes.
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (!edge) continue;
                boolean corner = (x == 0 || x == width - 1) && (z == 0 || z == depth - 1);

                for (int h = 1; h <= height; h++) {
                    int localHeight = (h - 1) % 3 + 1;
                    boolean entrance = z == 0 && x >= middleX - 1 && x <= middleX
                            && h <= 2;
                    boolean frontWindow = (z == 0 || z == depth - 1)
                            && x >= 1 && x <= width - 2
                            && (x % 4 == 1 || x % 4 == 2);
                    boolean sideWindow = (x == 0 || x == width - 1)
                            && z >= 1 && z <= depth - 2
                            && (z % 4 == 1 || z % 4 == 2);
                    boolean window = (frontWindow || sideWindow) && localHeight <= 2;
                    Block block;

                    if (entrance) {
                        block = Blocks.AIR;
                    } else if (window) {
                        int damage = Math.floorMod(x * 19 + z * 23 + h * 31 + (int) seed, 10);
                        block = damage < 2 ? Blocks.AIR
                                : damage < 4 ? modBlock("dirty_bricks") : Blocks.GLASS_PANE;
                    } else if (corner || localHeight == 3) {
                        block = concrete;
                    } else {
                        block = wall;
                    }
                    set(level, x0 + x, y + h, z0 + z, block);
                }
            }
        }

        // Solid intermediate floors with a little structural damage.
        for (int story = 1; story < floors; story++) {
            int floorY = y + story * 3;
            for (int x = 1; x < width - 1; x++) {
                for (int z = 1; z < depth - 1; z++) {
                    int damage = Math.floorMod(x * 5 + z * 11 + story * 17 + (int) seed, 11);
                    if (damage > 1) {
                        set(level, x0 + x, floorY, z0 + z,
                                damage == 2 ? modBlock("dirty_bricks") : floor);
                    }
                }
            }
        }

        // Interior partitions create rooms and corridors rather than one empty box.
        for (int story = 0; story < floors; story++) {
            int storyY = y + story * 3;
            int partitionZ = depth / 2;
            for (int x = 2; x < width - 2; x++) {
                if (x == middleX) continue;
                for (int h = 1; h <= 2; h++) {
                    if (Math.floorMod(x * 7 + h * 3 + story + (int) seed, 9) != 0) {
                        set(level, x0 + x, storyY + h, z0 + partitionZ, wall);
                    }
                }
            }
        }

        // A proper entrance threshold and a concrete lintel make the front legible.
        set(level, x0 + middleX - 1, y, z0 - 1, Blocks.STONE_BRICK_SLAB);
        set(level, x0 + middleX, y, z0 - 1, Blocks.STONE_BRICK_SLAB);
        set(level, x0 + middleX - 1, y + 3, z0, concrete);
        set(level, x0 + middleX, y + 3, z0, concrete);

        // Roof slab, broken parapet and a different rooftop silhouette for each building type.
        int roofY = y + height + 1;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                int damage = Math.floorMod(x * 31 + z * 17 + (int) seed, 12);
                if (damage > 1) {
                    set(level, x0 + x, roofY, z0 + z, roof);
                }
                if (edge && Math.floorMod(x * 13 + z * 7 + (int) seed, 5) != 0) {
                    set(level, x0 + x, roofY + 1, z0 + z, concrete);
                }
            }
        }

        if (style == 0) {
            // Apartment block: a rooftop water tank and a narrow service frame.
            int tankX = x0 + width / 2;
            int tankZ = z0 + depth / 2;
            set(level, tankX, roofY + 1, tankZ, Blocks.BARREL);
            set(level, tankX - 1, roofY + 1, tankZ, Blocks.IRON_BARS);
            set(level, tankX + 1, roofY + 1, tankZ, Blocks.IRON_BARS);
            set(level, tankX, roofY + 1, tankZ - 1, Blocks.IRON_BARS);
            set(level, tankX, roofY + 1, tankZ + 1, Blocks.IRON_BARS);
            set(level, x0 + width - 2, roofY + 1, z0 + 1, Blocks.COBBLESTONE_WALL);
            set(level, x0 + width - 2, roofY + 2, z0 + 1, Blocks.IRON_BARS);
        } else if (style == 1) {
            // Shopfront: a projecting dark awning and two metal supports.
            for (int x = 1; x < width - 1; x++) {
                set(level, x0 + x, y + 3, z0 - 1, Blocks.DARK_OAK_SLAB);
            }
            set(level, x0 + 1, y + 2, z0 - 1, Blocks.IRON_BARS);
            set(level, x0 + width - 2, y + 2, z0 - 1, Blocks.IRON_BARS);
        } else if (style == 2) {
            // Factory ruin: two chimneys, one collapsed lower than the other.
            int chimneyX = x0 + width - 2;
            int chimneyZ = z0 + depth - 2;
            for (int h = 1; h <= 5; h++) {
                set(level, chimneyX, roofY + h, chimneyZ, Blocks.BRICKS);
            }
            set(level, chimneyX, roofY + 6, chimneyZ, Blocks.COBBLESTONE_WALL);
            for (int h = 1; h <= 3; h++) {
                set(level, x0 + 1, roofY + h, z0 + depth - 2, Blocks.IRON_BARS);
            }
            set(level, x0 + 1, roofY + 4, z0 + depth - 2, Blocks.CAULDRON);
        } else {
            // Residential ruin: a damaged upper-floor balcony.
            for (int x = 2; x < width - 2; x++) {
                if (Math.floorMod(x + (int) seed, 5) != 0) {
                    set(level, x0 + x, y + 3, z0 - 1, Blocks.DARK_OAK_SLAB);
                    set(level, x0 + x, y + 4, z0 - 1, Blocks.IRON_BARS);
                }
            }
        }

        // A ladder in the rear stairwell connects all surviving floors.
        // Its north-facing side is supported by the solid rear wall.
        for (int h = 1; h < height; h++) {
            set(level, x0 + middleX, y + h, z0 + depth - 2, Blocks.LADDER);
        }

        // Furnish each ruined building so the interior has a readable purpose.
        for (int story = 0; story < floors; story++) {
            int storyY = y + story * 3;
            if (style == 1) {
                set(level, x0 + 2, storyY + 1, z0 + 2, Blocks.BARREL);
                set(level, x0 + 3, storyY + 1, z0 + 2, Blocks.CRAFTING_TABLE);
                set(level, x0 + width - 2, storyY + 1, z0 + depth - 2, Blocks.CHEST);
            } else if (style == 2) {
                set(level, x0 + 2, storyY + 1, z0 + 2, Blocks.FURNACE);
                set(level, x0 + 3, storyY + 1, z0 + 2, Blocks.BLAST_FURNACE);
                set(level, x0 + width - 2, storyY + 1, z0 + depth - 2, Blocks.CAULDRON);
            } else if (style == 0) {
                set(level, x0 + 2, storyY + 1, z0 + 2, Blocks.BOOKSHELF);
                set(level, x0 + width - 2, storyY + 1, z0 + 2, Blocks.BARREL);
                set(level, x0 + width - 2, storyY + 2, z0 + 2, Blocks.COBWEB);
            } else {
                set(level, x0 + 2, storyY + 1, z0 + 2, Blocks.BARREL);
                set(level, x0 + 2, storyY + 1, z0 + 3, Blocks.CHEST);
                set(level, x0 + width - 2, storyY + 2, z0 + depth - 2, Blocks.COBWEB);
            }
            if (story == 0) {
                set(level, x0 + middleX, storyY + 2, z0 + depth / 2, Blocks.LANTERN);
            }
        }

        // Rubble gathers outside broken walls and at the exposed foundation.
        for (int x = -1; x <= width; x++) {
            for (int z = -1; z <= depth; z++) {
                if (x >= 0 && x < width && z >= 0 && z < depth) continue;
                int roll = Math.floorMod(x * 37 + z * 53 + (int) seed, 13);
                if (roll == 0) set(level, x0 + x, y, z0 + z, floor);
                else if (roll == 1) set(level, x0 + x, y, z0 + z, modBlock("dirty_bricks"));
                else if (roll == 2) set(level, x0 + x, y, z0 + z, modBlock("rusted_metal"));
            }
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
        int[][] terrainY = new int[10][10];
        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                int worldX = x0 + x;
                int worldZ = z0 + z;
                int surfaceY = groundSurface(level, chunk, worldX, worldZ);
                if (!hasStableGround(level, worldX, surfaceY, worldZ)) return;
                terrainY[x][z] = surfaceY;
                minY = Math.min(minY, surfaceY);
                maxY = Math.max(maxY, surfaceY);
            }
        }
        if (maxY - minY > 4) return;

        clearTrees(level, chunk, x0 - chunkPos.getMinBlockX(), z0 - chunkPos.getMinBlockZ(), 10, 10);
        int y = Math.round((minY + maxY) / 2.0F);

        for (int x = 0; x < 10; x++) {
            for (int z = 0; z < 10; z++) {
                for (int clearY = y + 1; clearY <= maxY + 6; clearY++) {
                    set(level, x0 + x, clearY, z0 + z, Blocks.AIR);
                }
                // Extend the shelter foundation down to actual terrain on lower columns.
                for (int supportY = terrainY[x][z] + 1; supportY < y; supportY++) {
                    set(level, x0 + x, supportY, z0 + z, modBlock("rubble_concrete"));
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
