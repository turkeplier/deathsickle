package com.deathsickle;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * İleri atılma: oyuncu birkaç tick boyunca baktığı yöne (yukarı/aşağı dahil)
 * sabit hızla uçar. Toplam mesafe yaklaşık 8 blok.
 * Yol üstündeki oyunculara bir kez, ölçülü hasar verir.
 */
public class DashHandler {
    public static final int DASH_TICKS = 10;
    public static final double DASH_SPEED = 8.0 / DASH_TICKS; // tick başına blok -> toplam ~8 blok
    public static final float DASH_DAMAGE = 6.0f;              // 3 kalp

    private static class State {
        final Vec3d dir;
        int left = DASH_TICKS;
        final Set<UUID> hit = new HashSet<>();
        State(Vec3d dir) { this.dir = dir; }
    }

    private static final Map<UUID, State> ACTIVE = new HashMap<>();

    public static void start(ServerPlayerEntity player, Vec3d dir) {
        State s = new State(dir.normalize());
        ACTIVE.put(player.getUuid(), s);
        apply(player, s.dir.multiply(DASH_SPEED));
    }

    private static void apply(ServerPlayerEntity player, Vec3d velocity) {
        player.setVelocity(velocity);
        player.velocityModified = true;
        player.fallDistance = 0;
    }

    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;

        Iterator<Map.Entry<UUID, State>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, State> entry = it.next();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            State s = entry.getValue();

            if (player == null || !player.isAlive()) {
                it.remove();
                continue;
            }

            ServerWorld world = player.getServerWorld();
            apply(player, s.dir.multiply(DASH_SPEED));

            // İz efekti
            world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.5, player.getZ(),
                    3, 0.2, 0.3, 0.2, 0.02);
            world.spawnParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(),
                    4, 0.3, 0.3, 0.3, 0.1);

            // Çarptığı oyunculara hasar
            Box box = player.getBoundingBox().expand(1.0);
            for (PlayerEntity target : world.getEntitiesByClass(PlayerEntity.class, box,
                    p -> p != player && p.isAlive() && !p.isSpectator())) {
                if (s.hit.add(target.getUuid())) {
                    target.damage(world.getDamageSources().playerAttack(player), DASH_DAMAGE);
                    target.takeKnockback(0.6, -s.dir.x, -s.dir.z);
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1.0,
                            target.getZ(), 1, 0, 0, 0, 0);
                }
            }

            s.left--;
            if (s.left <= 0) {
                apply(player, s.dir.multiply(0.3)); // biraz momentum kalsın
                it.remove();
            }
        }
    }
}
