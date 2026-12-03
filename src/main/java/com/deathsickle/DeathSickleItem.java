package com.deathsickle;

import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.recipe.Ingredient;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ölümün Orağı
 *  - Hasar: elmas kılıçla aynı (7). Dayanıklılık: sonsuz.
 *  - 1. sağ tık: elde çevirme animasyonu + Hız II & Güç I (20 sn)
 *  - Aktifken yerde koşarsan kıvılcım çıkar
 *  - 2. sağ tık (aktifken): baktığın yöne ~8 blok ileri atılma, çarptığın oyuncuya hasar
 *  - Elindeyken en yakın kaçanı action bar'da gösterir (pusula)
 *  - Kaçan yaklaşınca ıslık sesi çalar
 */
public class DeathSickleItem extends SwordItem {
    public static final String ACTIVE_KEY = "ActiveUntil";
    public static final String SPIN_KEY = "SpinStart";
    public static final int SPIN_TICKS = 12;

    private static final int ACTIVE_TICKS = 400;      // 20 saniye
    private static final int CLICK_COOLDOWN = 20;
    private static final int DASH_COOLDOWN = 40;
    private static final double WHISTLE_RANGE = 48.0;

    /** İstemci tarafı: oyuncunun çevirmeyi başlattığı an (anında, ağ gecikmesi olmadan oynasın diye). */
    public static final Map<UUID, Long> SPIN_STARTS = new ConcurrentHashMap<>();
    /** Sunucu tarafı: oyuncunun bir önceki tick'teki konumu (sunucu oyuncu hızını tutmaz, biz hesaplıyoruz). */
    private static final Map<UUID, Vec3d> LAST_POS = new ConcurrentHashMap<>();

    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    /** Elmas kılıçla aynı hasar, dayanıklılık 0 = kırılmaz. */
    private static final ToolMaterial MATERIAL = new ToolMaterial() {
        @Override public int getDurability() { return 0; }
        @Override public float getMiningSpeedMultiplier() { return 8.0f; }
        @Override public float getAttackDamage() { return 3.0f; }
        @Override public int getMiningLevel() { return 3; }
        @Override public int getEnchantability() { return 10; }
        @Override public Ingredient getRepairIngredient() { return Ingredient.EMPTY; }
    };

    public DeathSickleItem(Settings settings) {
        super(MATERIAL, 3, -2.4f, settings);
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

        if (world.isClient && !isActive(stack, world)) {
            SPIN_STARTS.put(player.getUuid(), world.getTime());
        }

        if (!world.isClient && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity sp) {
            if (isActive(stack, world)) {
                dash(sw, sp, stack);
            } else {
                activate(sw, sp, stack);
            }
        }

        player.swingHand(hand);
        return TypedActionResult.success(stack, world.isClient());
    }

    private void activate(ServerWorld world, ServerPlayerEntity player, ItemStack stack) {
        NbtCompound nbt = stack.getOrCreateNbt();
        nbt.putLong(ACTIVE_KEY, world.getTime() + ACTIVE_TICKS);
        nbt.putLong(SPIN_KEY, world.getTime()); // istemci bunu görüp animasyonu oynatır

        player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, ACTIVE_TICKS, 1));
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, ACTIVE_TICKS, 0));
        player.getItemCooldownManager().set(this, CLICK_COOLDOWN);

        Vec3d c = player.getPos().add(0, 1.0, 0);
        for (int i = 0; i < 8; i++) {
            double a = (Math.PI * 2 / 8) * i;
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK,
                    c.x + Math.cos(a) * 1.3, c.y, c.z + Math.sin(a) * 1.3, 1, 0, 0, 0, 0);
        }
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.6f);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_TRIDENT_RIPTIDE_1, SoundCategory.PLAYERS, 0.4f, 1.4f);
    }

    private void dash(ServerWorld world, ServerPlayerEntity player, ItemStack stack) {
        // Tam baktığı yön: yukarı bakarsan havaya, aşağı bakarsan yere doğru atılır
        DashHandler.start(player, player.getRotationVector());

        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 0.8f);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 0.6f, 1.5f);

        stack.getOrCreateNbt().remove(ACTIVE_KEY);
        player.getItemCooldownManager().set(this, DASH_COOLDOWN);
    }

    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, world, entity, slot, selected);

        if (world.isClient || !(world instanceof ServerWorld sw) || !(entity instanceof ServerPlayerEntity player)) return;

        long time = world.getTime();
        NbtCompound nbt = stack.getNbt();

        // Aktiflik süresi dolduysa temizle
        if (nbt != null && nbt.contains(ACTIVE_KEY) && nbt.getLong(ACTIVE_KEY) <= time) {
            nbt.remove(ACTIVE_KEY);
        }

        // Islık: yakında kaçan varsa, yaklaştıkça sıklaşır
        if (time % 20 == 0) {
            ServerPlayerEntity runner = nearestRunner(sw, player);
            if (runner != null) {
                double dist = runner.distanceTo(player);
                if (dist < WHISTLE_RANGE) {
                    int periodSeconds = dist < 16 ? 3 : (dist < 32 ? 5 : 8);
                    if ((time / 20) % periodSeconds == 0) {
                        sw.playSound(null, player.getX(), player.getY(), player.getZ(),
                                DeathSickleMod.WHISTLE, SoundCategory.HOSTILE, 3.0f, 1.0f);
                    }
                }
            }
        }

        boolean inHand = selected || player.getOffHandStack() == stack;
        if (!inHand) return;

        // Pusula: en yakın kaçanı action bar'da göster
        if (time % 5 == 0) {
            long left = (nbt != null && nbt.contains(ACTIVE_KEY)) ? nbt.getLong(ACTIVE_KEY) - time : 0;
            showCompass(sw, player, left > 0 ? (int) Math.ceil(left / 20.0) : 0);
        }

        // Kıvılcım: aktifken yerde koşuyorsan orak yere sürtünür
        Vec3d now = player.getPos();
        Vec3d last = LAST_POS.put(player.getUuid(), now);
        if (nbt == null || !nbt.contains(ACTIVE_KEY) || !player.isOnGround() || last == null) return;

        double dx = now.x - last.x;
        double dz = now.z - last.z;
        double sq = dx * dx + dz * dz;
        if (sq < 0.0009 || sq > 16) return; // duruyorsa ya da ışınlandıysa yok

        Vec3d fwd = Vec3d.fromPolar(0, player.getYaw()).normalize();
        Vec3d right = new Vec3d(-fwd.z, 0, fwd.x);
        Vec3d p = now.add(fwd.multiply(0.7)).add(right.multiply(0.35)).add(0, 0.05, 0);
        sw.spawnParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 3, 0.12, 0.02, 0.12, 0.03);
        sw.spawnParticles(ParticleTypes.CRIT, p.x, p.y + 0.05, p.z, 6, 0.15, 0.03, 0.15, 0.2);
        if (time % 3 == 0) {
            sw.spawnParticles(ParticleTypes.LAVA, p.x, p.y + 0.05, p.z, 1, 0.1, 0.0, 0.1, 0.0);
        }
        if (time % 5 == 0) {
            sw.playSound(null, p.x, p.y, p.z, SoundEvents.BLOCK_GRINDSTONE_USE,
                    SoundCategory.PLAYERS, 0.25f, 1.6f);
        }
    }

    // ---------- Pusula / kaçan bulma ----------

    private static boolean holdsSickle(PlayerEntity p) {
        return p.getMainHandStack().isOf(DeathSickleMod.DEATH_SICKLE)
                || p.getOffHandStack().isOf(DeathSickleMod.DEATH_SICKLE);
    }

    /** Aynı boyuttaki en yakın "kaçan": orağı elinde tutmayan, izleyici olmayan oyuncu. */
    private static ServerPlayerEntity nearestRunner(ServerWorld world, ServerPlayerEntity hunter) {
        ServerPlayerEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p == hunter || p.isSpectator() || !p.isAlive() || holdsSickle(p)) continue;
            double d = p.squaredDistanceTo(hunter);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private static void showCompass(ServerWorld world, ServerPlayerEntity hunter, int secondsLeft) {
        String timer = secondsLeft > 0 ? " §8| §6⚡ " + secondsLeft + " sn" : "";
        ServerPlayerEntity target = nearestRunner(world, hunter);

        if (target == null) {
            // Aynı boyutta yoksa başka boyutta var mı?
            for (ServerPlayerEntity p : world.getServer().getPlayerManager().getPlayerList()) {
                if (p != hunter && !p.isSpectator() && !holdsSickle(p) && p.getServerWorld() != world) {
                    hunter.sendMessage(Text.literal("§e" + p.getName().getString() + " §7başka bir boyutta" + timer), true);
                    return;
                }
            }
            hunter.sendMessage(Text.literal("§7Kaçan bulunamadı" + timer), true);
            return;
        }

        double dx = target.getX() - hunter.getX();
        double dz = target.getZ() - hunter.getZ();
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = MathHelper.wrapDegrees(targetYaw - hunter.getYaw());
        int idx = (((int) Math.round(rel / 45.0)) + 8) % 8;

        int dist = (int) Math.round(hunter.distanceTo(target));
        double dy = target.getY() - hunter.getY();
        String vertical = dy > 8 ? " §b▲" : (dy < -8 ? " §b▼" : "");

        hunter.sendMessage(Text.literal("§c" + ARROWS[idx] + " §f" + target.getName().getString()
                + " §7· " + dist + " blok" + vertical + timer), true);
    }

    // Aktifken parıltı
    @Override
    public boolean hasGlint(ItemStack stack) {
        NbtCompound nbt = stack.getNbt();
        return super.hasGlint(stack) || (nbt != null && nbt.contains(ACTIVE_KEY));
    }

    // NBT değişince (aktif olunca) el "yeniden kaldırma" animasyonu oynamasın, çevirme bozulmasın.
    // Fabric Item API'nin FabricItem arayüzündeki kanca.
    public boolean allowNbtUpdateAnimation(PlayerEntity player, Hand hand, ItemStack oldStack, ItemStack newStack) {
        return false;
    }
}
