package com.example.rivalbots;

import net.minecraft.entity.player.PlayerEntity;

public class PlayerPvpTracker {
    private static float skillRating = 1.0f;
    private static long lastHitTime = 0L;

    public static void onPlayerAttack(PlayerEntity player, boolean isCrit) {
        long now = player.getWorld().getTime();
        long delta = now - lastHitTime;
        lastHitTime = now;

        if (delta >= 9 && 18 >= delta) {
            skillRating = Math.min(1.35f, skillRating + (isCrit ? 0.025f : 0.012f));
        } else if (delta > 0 && 8 >= delta) {
            skillRating = Math.max(0.65f, skillRating - 0.015f);
        }
    }

    public static float getPlayerSkill() {
        return skillRating;
    }
}