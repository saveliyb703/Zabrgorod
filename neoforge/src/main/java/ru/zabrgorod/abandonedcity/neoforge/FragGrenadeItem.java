package ru.zabrgorod.abandonedcity.neoforge;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FragGrenadeItem extends Item {
    public FragGrenadeItem(Properties properties) {
        super(properties.stacksTo(16));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            Vec3 look = player.getLookAngle();
            PrimedTnt grenade = new PrimedTnt(level, player.getX(),
                    player.getEyeY() - 0.15D, player.getZ(), player);
            grenade.setFuse(45);
            grenade.setDeltaMovement(look.scale(0.9D).add(0.0D, 0.22D, 0.0D));
            level.addFreshEntity(grenade);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            level.playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED,
                    SoundSource.PLAYERS, 0.8F, 1.15F);
        }
        return InteractionResult.SUCCESS;
    }
}
