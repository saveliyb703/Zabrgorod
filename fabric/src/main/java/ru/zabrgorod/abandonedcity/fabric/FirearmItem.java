package ru.zabrgorod.abandonedcity.fabric;

import java.util.Optional;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class FirearmItem extends Item {
    private final Item ammunition;
    private final int magazineSize;
    private final float damage;
    private final double range;
    private final int cooldown;
    private final float recoil;
    private final int pellets;
    private final float spread;

    public FirearmItem(Properties properties, Item ammunition, int magazineSize, float damage,
                       double range, int cooldown, float recoil, int pellets, float spread) {
        super(properties.stacksTo(1).durability(magazineSize));
        this.ammunition = ammunition;
        this.magazineSize = magazineSize;
        this.damage = damage;
        this.range = range;
        this.cooldown = cooldown;
        this.recoil = recoil;
        this.pellets = pellets;
        this.spread = spread;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack weapon = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            // Reuse the vanilla arm swing as a visible reload motion on the client.
            player.swing(hand);
            if (!level.isClientSide() && reload(player, weapon)) {
                player.getCooldowns().addCooldown(weapon, 8);
            }
            return InteractionResult.SUCCESS;
        }
        if (weapon.getDamageValue() >= magazineSize) {
            if (!level.isClientSide()) {
                player.displayClientMessage(Component.literal("Магазин пуст. Зажми Shift и нажми ПКМ для перезарядки."), true);
            }
            return InteractionResult.SUCCESS;
        }
        // The vanilla swing animates the held 3D weapon during each shot.
        player.swing(hand);
        if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
            Vec3 look = player.getLookAngle().normalize();
            for (int i = 0; i < pellets; i++) {
                Vec3 shot = look.add(
                        (player.getRandom().nextDouble() - 0.5D) * spread,
                        (player.getRandom().nextDouble() - 0.5D) * spread,
                        (player.getRandom().nextDouble() - 0.5D) * spread).normalize();
                hitScan(serverLevel, player, shot, damage / pellets);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_SHOOT,
                    SoundSource.PLAYERS, 0.85F, 0.82F + player.getRandom().nextFloat() * 0.22F);
            weapon.setDamageValue(Math.min(magazineSize, weapon.getDamageValue() + 1));
            player.getCooldowns().addCooldown(weapon, cooldown);
            player.setDeltaMovement(player.getDeltaMovement().subtract(look.scale(recoil)));
            player.setXRot(player.getXRot() - (pellets > 1 ? 2.4F : 1.1F));
            serverLevel.sendParticles(ParticleTypes.SMOKE, player.getX() + look.x * 0.7,
                    player.getEyeY() - 0.1, player.getZ() + look.z * 0.7,
                    2, 0.025, 0.025, 0.025, 0.005);
        }
        return InteractionResult.SUCCESS;
    }

    private boolean reload(Player player, ItemStack weapon) {
        if (weapon.getDamageValue() == 0) {
            player.displayClientMessage(Component.literal("Магазин уже полный."), true);
            return false;
        }
        int needed = weapon.getDamageValue();
        int available = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(ammunition)) available += stack.getCount();
        }
        if (available <= 0) {
            player.displayClientMessage(Component.literal("Нет подходящих патронов для перезарядки."), true);
            return false;
        }
        int loaded = Math.min(available, needed);
        int remaining = loaded;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(ammunition)) {
                int taken = Math.min(stack.getCount(), remaining);
                stack.shrink(taken);
                remaining -= taken;
            }
        }
        weapon.setDamageValue(needed - loaded);
        String status = loaded == needed
                ? "Перезарядка завершена: " + magazineSize + " выстр."
                : "Частичная перезарядка: +" + loaded + " выстр. В магазине " + (magazineSize - needed + loaded) + "/" + magazineSize + ".";
        player.displayClientMessage(Component.literal(status), true);
        return true;
    }

    private void hitScan(ServerLevel level, Player shooter, Vec3 direction, float hitDamage) {
        Vec3 start = shooter.getEyePosition();
        Vec3 end = start.add(direction.scale(range));
        BlockHitResult blockHit = level.clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        Vec3 visibleEnd = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        LivingEntity closest = null;
        Vec3 closestPoint = null;
        double closestDistance = start.distanceTo(visibleEnd);
        AABB searchBox = shooter.getBoundingBox().expandTowards(direction.scale(range)).inflate(1.5D);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, searchBox,
                entity -> entity != shooter && entity.isAlive() && entity.isPickable())) {
            Optional<Vec3> intersection = target.getBoundingBox().inflate(0.25D).clip(start, visibleEnd);
            if (intersection.isPresent()) {
                double distance = start.distanceTo(intersection.get());
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = target;
                    closestPoint = intersection.get();
                }
            }
        }
        if (closest != null) {
            closest.hurtServer(level, level.damageSources().playerAttack(shooter), hitDamage);
            Vec3 knockback = direction.scale(0.18D);
            closest.push(knockback.x, 0.06D, knockback.z);
            level.sendParticles(ParticleTypes.CRIT, closestPoint.x, closestPoint.y, closestPoint.z,
                    5, 0.08, 0.08, 0.08, 0.04);
        } else if (blockHit.getType() != HitResult.Type.MISS) {
            Vec3 point = blockHit.getLocation();
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z,
                    3, 0.04, 0.04, 0.04, 0.02);
        }
    }
}
