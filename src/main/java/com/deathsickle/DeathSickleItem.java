package com.deathsickle;

import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Ölümün Orağı
 *  - Hasar/dayanıklılık: elmas kılıçla aynı (ToolMaterials.DIAMOND, 3, -2.4)
 *  - 1. sağ tık: çevrilme efekti + Hız II + Güç I (10 sn), orak "aktif" olur
 *  - Aktifken yerde koşarsan orak yere sürtünüp kıvılcım çıkarır
 *  - 2. sağ tık (aktifken): 8 blok ileri atılma, aktiflik biter
 */
public class DeathSickleItem extends SwordItem {
    private static final String ACTIVE_KEY = "ActiveUntil";
    private static final int ACTIVE_TICKS = 200;   // 10 saniye
    private static final int DASH_DISTANCE = 8;    // blok
    private static final int CLICK_COOLDOWN = 20;  // tık basılı tutulunca yanlışlıkla dash olmasın
    private static final int DASH_COOLDOWN = 40;

    public DeathSickleItem(Settings settings) {
        super(ToolMaterials.DIAMOND, 3, -2.4f, settings);
    }

    private static boolean isActive(ItemStack stack, World world) {
        NbtCompound nbt = stack.getNbt();
        return nbt != null && nbt.contains(ACTIVE_KEY) && nbt.getLong(ACTIVE_KEY) > world.getTime();
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);

        if (player.getItemCooldownManager().isCoolingDown(this)) {
            return TypedActionResult.fail(stack);
        }

        if (!world.isClient && world instanceof ServerWorld sw) {
            if (isActive(stack, world)) {
                dash(sw, player, stack, hand);
            } else {
                activate(sw, player, stack);
            }
        }

        player.swingHand(hand);
        return TypedActionResult.success(stack, world.isClient());
    }

    private void activate(ServerWorld world, PlayerEntity player, ItemStack stack) {
        stack.getOrCreateNbt().putLong(ACTIVE_KEY, world.getTime() + ACTIVE_TICKS);

        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, ACTIVE_TICKS, 1));
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, ACTIVE_TICKS, 0));
        player.getItemCooldownManager().set(this, CLICK_COOLDOWN);

        // Çevirme efekti: oyuncunun etrafında dönen süpürme parçacıkları
        Vec3d c = player.getPos().add(0, 1.0, 0);
        for (int i = 0; i < 16; i++) {
            double a = (Math.PI * 2 / 16) * i;
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK,
                    c.x + Math.cos(a) * 1.3, c.y, c.z + Math.sin(a) * 1.3,
                    1, 0, 0, 0, 0);
        }
        world.spawnParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 12, 0.6, 0.4, 0.6, 0.2);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.6f);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_TRIDENT_RIPTIDE_1, SoundCategory.PLAYERS, 0.4f, 1.4f);
    }

    private void dash(ServerWorld world, PlayerEntity player, ItemStack stack, Hand hand) {
        // Yatay bakış yönü (yukarı/aşağı bakınca bile düz ileri atılır)
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d dir = new Vec3d(look.x, 0, look.z);
        if (dir.lengthSquared() < 1.0E-4) {
            dir = Vec3d.fromPolar(0, player.getYaw());
        }
        dir = dir.normalize();

        Vec3d start = player.getPos();
        Box box = player.getBoundingBox();

        // 0.25'lik adımlarla ilerle, duvara çarparsan dur
        double traveled = 0;
        for (double d = 0.25; d <= DASH_DISTANCE; d += 0.25) {
            Box moved = box.offset(dir.x * d, 0, dir.z * d);
            if (!world.isSpaceEmpty(player, moved)) break;
            traveled = d;
        }

        if (traveled > 0) {
            Vec3d end = start.add(dir.multiply(traveled));

            // Yol boyunca iz bırak
            for (double d = 0; d <= traveled; d += 0.5) {
                Vec3d p = start.add(dir.multiply(d));
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y + 1.0, p.z, 1, 0, 0, 0, 0);
                world.spawnParticles(ParticleTypes.CLOUD, p.x, p.y + 0.2, p.z, 2, 0.1, 0.05, 0.1, 0.01);
            }

            player.requestTeleport(end.x, end.y, end.z);
            player.fallDistance = 0;
        }

        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.8f);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 0.6f, 1.5f);

        // Aktiflik biter
        stack.getOrCreateNbt().remove(ACTIVE_KEY);
        player.getItemCooldownManager().set(this, DASH_COOLDOWN);
        stack.damage(1, player, p -> p.sendToolBreakStatus(hand));
    }

    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, world, entity, slot, selected);

        if (world.isClient || !(world instanceof ServerWorld sw) || !(entity instanceof PlayerEntity player)) return;

        NbtCompound nbt = stack.getNbt();
        if (nbt == null || !nbt.contains(ACTIVE_KEY)) return;

        // Süre dolduysa temizle
        if (nbt.getLong(ACTIVE_KEY) <= world.getTime()) {
            nbt.remove(ACTIVE_KEY);
            return;
        }

        boolean inHand = selected || player.getOffHandStack() == stack;
        if (!inHand || !player.isOnGround()) return;

        Vec3d vel = player.getVelocity();
        double horizSq = vel.x * vel.x + vel.z * vel.z;
        if (horizSq < 0.003) return; // durunca kıvılcım yok

        // Orak yerde sürtünüyor: ayağın biraz önünde kıvılcım
        Vec3d fwd = Vec3d.fromPolar(0, player.getYaw()).normalize();
        Vec3d p = player.getPos().add(fwd.multiply(0.6)).add(0, 0.05, 0);
        sw.spawnParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 2, 0.1, 0.02, 0.1, 0.03);
        sw.spawnParticles(ParticleTypes.CRIT, p.x, p.y + 0.05, p.z, 3, 0.12, 0.03, 0.12, 0.15);

        if (world.getTime() % 6 == 0) {
            sw.playSound(null, p.x, p.y, p.z, SoundEvents.BLOCK_GRINDSTONE_USE,
                    SoundCategory.PLAYERS, 0.15f, 1.7f);
        }
    }

    // Aktifken parıltı efekti
    @Override
    public boolean hasGlint(ItemStack stack) {
        NbtCompound nbt = stack.getNbt();
        return super.hasGlint(stack) || (nbt != null && nbt.contains(ACTIVE_KEY));
    }
}
