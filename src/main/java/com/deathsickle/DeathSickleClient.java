package com.deathsickle;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.item.ModelPredicateProviderRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;

/**
 * Çevirme animasyonu: "spin" değeri 0'dan 1'e çıkarken modeldeki override'lar
 * elde dönen kareleri seçer. Başlangıç anı, oyuncu tıkladığı anda istemcide
 * kaydedilir (gecikme olmasın diye); diğer oyuncular için eşyanın NBT'si kullanılır.
 */
public class DeathSickleClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ModelPredicateProviderRegistry.register(
                DeathSickleMod.DEATH_SICKLE,
                new Identifier(DeathSickleMod.MOD_ID, "spin"),
                (stack, world, entity, seed) -> {
                    if (world == null) return 0.0f;

                    long start = Long.MIN_VALUE;
                    NbtCompound nbt = stack.getNbt();
                    if (nbt != null && nbt.contains(DeathSickleItem.SPIN_KEY)) {
                        start = nbt.getLong(DeathSickleItem.SPIN_KEY);
                    }
                    if (entity != null) {
                        Long local = DeathSickleItem.SPIN_STARTS.get(entity.getUuid());
                        if (local != null) start = Math.max(start, local);
                    }
                    if (start == Long.MIN_VALUE) return 0.0f;

                    long elapsed = world.getTime() - start;
                    if (elapsed < 0 || elapsed >= DeathSickleItem.SPIN_TICKS) return 0.0f;
                    return elapsed / (float) DeathSickleItem.SPIN_TICKS;
                }
        );
    }
}
