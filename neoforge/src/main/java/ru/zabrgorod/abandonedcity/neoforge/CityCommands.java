package ru.zabrgorod.abandonedcity.neoforge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class CityCommands {
    private CityCommands() {}

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("abandonedcity")
                .then(Commands.literal("city").executes(context ->
                        spawnCity(context.getSource().getPlayerOrException())))
                .then(Commands.literal("kit").executes(context ->
                        giveStarterKit(context.getSource().getPlayerOrException()))));
    }

    private static int spawnCity(ServerPlayer player) {
        ServerLevel level = player.level();
        BlockPos origin = player.blockPosition().relative(player.getDirection(), 12).below();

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

    private static void buildBuilding(ServerLevel level, BlockPos base, int width, int depth,
                                      int wallHeight, Block wall, Block roof) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                set(level, base.offset(x, 0, z), Blocks.CRACKED_STONE_BRICKS);
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (!edge) continue;

                for (int y = 1; y <= wallHeight; y++) {
                    boolean entrance = z == 0 && x == width / 2 && y <= 2;
                    boolean window = y == 2 && (
                            ((z == 0 || z == depth - 1) && (x == 2 || x == width - 3))
                            || ((x == 0 || x == width - 1) && (z == 2 || z == depth - 3)));
                    set(level, base.offset(x, y, z), entrance ? Blocks.AIR : window ? Blocks.GLASS_PANE : wall);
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
        give(player, ModItems.SCRAP.get(), 16);
        give(player, ModItems.CANNED_FOOD.get(), 8);
        give(player, ModItems.EXPIRED_CANNED_FOOD.get(), 2);
        give(player, ModItems.PISTOL_AMMO.get(), 32);
        give(player, ModItems.RIFLE_AMMO.get(), 32);
        give(player, ModItems.SHOTGUN_SHELL.get(), 16);
        give(player, ModItems.FIELD_PISTOL.get(), 1);
        give(player, ModItems.CITY_RIFLE.get(), 1);
        give(player, ModItems.COMBAT_SHOTGUN.get(), 1);
        give(player, ModItems.FRAG_GRENADE.get(), 3);
        give(player, ModItems.GAS_MASK.get(), 1);
        give(player, ModItems.KEVLAR_VEST.get(), 1);
        player.sendSystemMessage(Component.literal(
                "Abandoned City: выдан полный боевой набор. Shift + ПКМ — перезарядка оружия."));
        return 1;
    }

    private static void give(ServerPlayer player, net.minecraft.world.item.Item item, int count) {
        player.getInventory().add(new ItemStack(item, count));
    }
}
