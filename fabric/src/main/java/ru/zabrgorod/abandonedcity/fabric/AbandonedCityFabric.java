package ru.zabrgorod.abandonedcity.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class AbandonedCityFabric implements ModInitializer {
    public static final String MOD_ID = "abandonedcity";
    public static EntityType<CityScavengerEntity> CITY_SCAVENGER;
    public static EntityType<CitySniperEntity> CITY_SNIPER;

    private static final List<Item> CREATIVE_ITEMS = new ArrayList<>();
    private static final List<Item> BLOCK_ITEMS = new ArrayList<>();
    private static final Map<String, Item> MOD_ITEMS = new HashMap<>();

    @Override
    public void onInitialize() {
        CITY_SCAVENGER = registerMob("city_scavenger", CityScavengerEntity::new, Vindicator.createAttributes());
        CITY_SNIPER = registerMob("city_sniper", CitySniperEntity::new, Pillager.createAttributes());
        registerItem("scrap", new Item.Properties());
        FoodProperties freshCannedFood = new FoodProperties.Builder()
                .nutrition(6).saturationModifier(0.6F).build();
        FoodProperties spoiledCannedFood = new FoodProperties.Builder()
                .nutrition(2).saturationModifier(0.1F).build();
        registerCustomItem("canned_food", new PerishableFoodItem(
                new Item.Properties().setId(itemKey("canned_food")).food(freshCannedFood),
                spoiledCannedFood));
        registerItem("expired_canned_food", new Item.Properties().food(
                new FoodProperties.Builder().nutrition(2).saturationModifier(0.1F).build()));
        registerItem("pistol_ammo", new Item.Properties());
        registerItem("rifle_ammo", new Item.Properties());
        registerItem("shotgun_shell", new Item.Properties());
        registerItem("rifle_magazine", new Item.Properties().stacksTo(1));
        registerFirearm("field_pistol", MOD_ITEMS.get("pistol_ammo"), 12, 6.0F, 35.0D, 8, 0.07F, 1, 0.002F);
        registerFirearm("city_rifle", MOD_ITEMS.get("rifle_ammo"), 30, 9.0F, 70.0D, 3, 0.11F, 1, 0.004F);
        registerFirearm("combat_shotgun", MOD_ITEMS.get("shotgun_shell"), 8, 12.5F, 18.0D, 18, 0.18F, 5, 0.075F);
        registerCustomItem("frag_grenade", new FragGrenadeItem(new Item.Properties().setId(itemKey("frag_grenade"))));
        registerItem("gas_mask", new Item.Properties().stacksTo(1).durability(240));
        registerCustomItem("kevlar_vest", new Item(new Item.Properties().setId(itemKey("kevlar_vest"))
                .humanoidArmor(ArmorMaterials.IRON, ArmorType.CHESTPLATE).durability(500)));

        registerBlock("city_brick", 2.0F, 6.0F);
        registerBlock("rusted_metal", 3.0F, 8.0F);
        registerBlock("rubble_concrete", 1.8F, 6.0F);
        registerBlock("dirty_bricks", 2.0F, 6.0F);
        registerBlock("asphalt", 1.5F, 4.0F);
        registerBlock("road_marking", 0.5F, 1.0F);
        registerBlock("barricade", 2.5F, 5.0F);
        registerBlock("supply_crate", 2.0F, 4.0F);

        // Always expose placeable blocks in the vanilla Building Blocks tab.
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.BUILDING_BLOCKS)
                .register(entries -> BLOCK_ITEMS.forEach(entries::accept));

        // Keep survival items easy to find in the vanilla Ingredients tab.
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS)
                .register(entries -> CREATIVE_ITEMS.stream()
                        .filter(item -> !BLOCK_ITEMS.contains(item))
                        .forEach(entries::accept));

        ResourceKey<CreativeModeTab> tabKey =
                ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("main"));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tabKey,
                FabricItemGroup.builder()
                        .title(Component.translatable("itemGroup.abandonedcity.main"))
                        .icon(() -> new ItemStack(MOD_ITEMS.get("scrap")))
                        .displayItems((parameters, output) ->
                                CREATIVE_ITEMS.forEach(output::accept))
                        .build());

        // Remove zombies and all vanilla zombie variants as soon as they enter a server world.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof Zombie
                    || entity.getType() == EntityType.ZOMBIE_HORSE
                    || entity.getType() == EntityType.ZOMBIE_NAUTILUS) {
                entity.discard();
            }
        });

        // Chunk generation only queues work; actual city construction is spread over server ticks.
        ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) ->
                CityWorldGenerator.generate(level, chunk));
        ServerTickEvents.END_SERVER_TICK.register(CityWorldGenerator::processPending);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CityWorldGenerator.clearPreGeneration());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                registerCommands(dispatcher));
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("abandonedcity")
                .then(Commands.literal("city").executes(context ->
                        spawnCity(context.getSource().getPlayerOrException())))
                .then(Commands.literal("kit").executes(context ->
                        giveStarterKit(context.getSource().getPlayerOrException())))
                .then(Commands.literal("base").executes(context ->
                        buildBase(context.getSource().getPlayerOrException()))));
    }

    private static int spawnCity(ServerPlayer player) {
        ServerLevel level = player.level();
        BlockPos origin = player.blockPosition().relative(player.getDirection(), 12).below();

        // A compact test district: roads, three ruined buildings and street lamps.
        for (int x = -13; x <= 16; x++) {
            for (int z = -11; z <= 18; z++) {
                if ((z >= 0 && z <= 3) || (x >= 0 && x <= 3)) {
                    set(level, origin.offset(x, 0, z), Blocks.GRAY_CONCRETE);
                }
            }
        }

        for (int x = -13; x <= 16; x += 6) {
            set(level, origin.offset(x, 0, 1), Blocks.YELLOW_CONCRETE);
            set(level, origin.offset(x, 0, 2), Blocks.YELLOW_CONCRETE);
        }

        buildBuilding(level, origin.offset(-11, 0, -9), 8, 8, 4,
                Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
        buildBuilding(level, origin.offset(6, 0, -9), 8, 9, 5,
                Blocks.CRACKED_STONE_BRICKS, Blocks.DEEPSLATE_TILES);
        buildBuilding(level, origin.offset(-11, 0, 8), 9, 7, 3,
                Blocks.COBBLESTONE, Blocks.DARK_OAK_PLANKS);

        buildStreetLamp(level, origin.offset(-2, 0, -2));
        buildStreetLamp(level, origin.offset(5, 0, 5));
        set(level, origin.offset(-5, 0, 4), Blocks.GRAVEL);
        set(level, origin.offset(-6, 0, 4), Blocks.COARSE_DIRT);
        set(level, origin.offset(5, 0, -4), Blocks.COBWEB);

        player.sendSystemMessage(Component.literal(
                "Abandoned City: тестовый городской квартал построен примерно в 12 блоках впереди."));
        return 1;
    }

    private static int buildBase(ServerPlayer player) {
        ServerLevel level = player.level();
        BlockPos base = player.blockPosition().relative(player.getDirection(), 5).below();
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                set(level, base.offset(x, 0, z), Blocks.POLISHED_DEEPSLATE);
                boolean edge = Math.abs(x) == 5 || Math.abs(z) == 5;
                if (edge) {
                    for (int y = 1; y <= 3; y++) {
                        boolean doorway = z == -5 && x == 0 && y <= 2;
                        set(level, base.offset(x, y, z), doorway ? Blocks.AIR : Blocks.DEEPSLATE_BRICKS);
                    }
                } else if ((x != 0 || z != 0) && (x + z) % 3 != 0) {
                    set(level, base.offset(x, 4, z), Blocks.DEEPSLATE_TILES);
                }
            }
        }
        BlockPos chestPos = base.offset(2, 1, 2);
        set(level, chestPos, Blocks.CHEST);
        if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
            chest.setItem(1, new ItemStack(Items.IRON_INGOT, 12));
            chest.setItem(2, new ItemStack(Items.GOLDEN_APPLE, 2));
            chest.setItem(3, new ItemStack(Items.EMERALD, 8));
        }
        var trader = EntityType.WANDERING_TRADER.create(level, EntitySpawnReason.COMMAND);
        if (trader != null) {
            trader.setPos(base.getX() + 0.5D, base.getY() + 1.0D, base.getZ() + 0.5D);
            trader.setCustomName(Component.literal("Торговец убежища"));
            trader.setCustomNameVisible(true);
            trader.setPersistenceRequired();
            trader.getOffers().clear();
            trader.getOffers().add(new MerchantOffer(new ItemCost(MOD_ITEMS.get("scrap"), 8),
                    new ItemStack(Items.EMERALD, 1), 16, 2, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 4),
                    new ItemStack(MOD_ITEMS.get("canned_food"), 3), 16, 2, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 7),
                    new ItemStack(MOD_ITEMS.get("pistol_ammo"), 16), 12, 3, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 10),
                    new ItemStack(MOD_ITEMS.get("rifle_ammo"), 16), 10, 4, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 8),
                    new ItemStack(MOD_ITEMS.get("shotgun_shell"), 12), 10, 4, 0.05F));
            trader.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 24),
                    new ItemStack(MOD_ITEMS.get("kevlar_vest"), 1), 3, 8, 0.05F));
            level.addFreshEntity(trader);
        }
        player.sendSystemMessage(Component.literal("Убежище построено: внутри сундук с припасами, рядом торговец."));
        return 1;
    }
    private static void buildBuilding(ServerLevel level, BlockPos base, int width, int depth,
                                      int wallHeight, Block wall, Block roof) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                set(level, base.offset(x, 0, z), Blocks.CRACKED_STONE_BRICKS);
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (!edge) {
                    continue;
                }

                for (int y = 1; y <= wallHeight; y++) {
                    boolean entrance = z == 0 && x == width / 2 && y <= 2;
                    boolean window = y == 2 && (
                            ((z == 0 || z == depth - 1) && (x == 2 || x == width - 3))
                            || ((x == 0 || x == width - 1) && (z == 2 || z == depth - 3)));
                    Block block = entrance ? Blocks.AIR : window ? Blocks.GLASS_PANE : wall;
                    set(level, base.offset(x, y, z), block);
                }
                set(level, base.offset(x, wallHeight + 1, z), roof);
            }
        }

        for (int x = 1; x < width - 1; x++) {
            for (int z = 1; z < depth - 1; z++) {
                set(level, base.offset(x, wallHeight + 1, z), roof);
            }
        }

        set(level, base.offset(1, 1, 1), Blocks.GRAVEL);
        set(level, base.offset(width - 2, 1, depth - 2), Blocks.COBWEB);
    }

    private static void buildStreetLamp(ServerLevel level, BlockPos base) {
        set(level, base, Blocks.COBBLESTONE_WALL);
        set(level, base.above(), Blocks.IRON_BARS);
        set(level, base.above(2), Blocks.IRON_BARS);
        set(level, base.above(3), Blocks.LANTERN);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    private static int giveStarterKit(ServerPlayer player) {
        give(player, "scrap", 16);
        give(player, "canned_food", 8);
        give(player, "expired_canned_food", 2);
        give(player, "pistol_ammo", 32);
        give(player, "rifle_ammo", 32);
        give(player, "shotgun_shell", 16);
        give(player, "field_pistol", 1);
        give(player, "city_rifle", 1);
        give(player, "combat_shotgun", 1);
        give(player, "frag_grenade", 3);
        give(player, "gas_mask", 1);
        give(player, "kevlar_vest", 1);

        // Include placeable construction blocks in the test kit.
        give(player, "city_brick", 32);
        give(player, "rusted_metal", 32);
        give(player, "rubble_concrete", 32);
        give(player, "dirty_bricks", 32);
        give(player, "asphalt", 32);
        give(player, "road_marking", 32);
        give(player, "barricade", 16);
        give(player, "supply_crate", 1);

        player.sendSystemMessage(Component.literal(
                "Abandoned City: стартовый набор и строительные блоки выданы."));
        return 1;
    }

    private static void give(ServerPlayer player, String name, int count) {
        Item item = MOD_ITEMS.get(name);
        if (item != null) {
            player.getInventory().add(new ItemStack(item, count));
        }
    }

    public static Item getModItem(String name) { return MOD_ITEMS.get(name); }

    public static Block getModBlock(String name) {
        Item item = MOD_ITEMS.get(name);
        return item instanceof BlockItem blockItem ? blockItem.getBlock() : Blocks.AIR;
    }

    private static <T extends Mob> EntityType<T> registerMob(
            String name, EntityType.EntityFactory<T> factory, AttributeSupplier.Builder attributes) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        EntityType<T> type = EntityType.Builder.of(factory, MobCategory.MONSTER)
                .sized(0.6F, 1.95F).clientTrackingRange(8).build(key);
        Registry.register(BuiltInRegistries.ENTITY_TYPE, key, type);
        FabricDefaultAttributeRegistry.register(type, attributes);
        return type;
    }

    private static ResourceKey<Item> itemKey(String name) {
        return ResourceKey.create(Registries.ITEM, id(name));
    }

    private static Item registerFirearm(String name, Item ammunition, int magazine, float damage,
                                        double range, int cooldown, float recoil, int pellets, float spread) {
        Item item = new FirearmItem(new Item.Properties().setId(itemKey(name)), ammunition,
                magazine, damage, range, cooldown, recoil, pellets, spread);
        return registerCustomItem(name, item);
    }

    private static Item registerCustomItem(String name, Item item) {
        Registry.register(BuiltInRegistries.ITEM, itemKey(name), item);
        CREATIVE_ITEMS.add(item);
        MOD_ITEMS.put(name, item);
        return item;
    }

    private static Item registerItem(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
        CREATIVE_ITEMS.add(item);
        MOD_ITEMS.put(name, item);
        return item;
    }

    private static Item registerBlock(String name, float hardness, float resistance) {
        Identifier identifier = id(name);
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, identifier);
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                .setId(blockKey)
                .strength(hardness, resistance);
        Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new Block(properties));

        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, identifier);
        Item blockItem = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey)));
        CREATIVE_ITEMS.add(blockItem);
        BLOCK_ITEMS.add(blockItem);
        MOD_ITEMS.put(name, blockItem);
        return blockItem;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
