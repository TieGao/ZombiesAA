package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rainbow Rifle presentation: colour-transition DUST (never ENTITY_EFFECT /
 * potion particles); high firework/crossbow + tiny orb accent [remake].
 */
public final class RainbowRifleFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float shotPitch = 1.82f + (float) (Math.random() * 0.10);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.46f * v, shotPitch);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.70f * v, shotPitch);
        player.playSound(eye, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.14f * v, 1.85f);
    }

    /**
     * Burst-aware variant (2026-12-20 10:53): the Rainbow Rifle's 3-4 round
     * burst pitches each round down by {@code pitchScale} so the individual
     * shots are distinguishable.
     */
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale,
                         final float pitchScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float scale = Math.max(0.5f, pitchScale);
        final float shotPitch = Math.min(2.0f, (1.82f + (float) (Math.random() * 0.10)) * scale);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.46f * v, shotPitch);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.70f * v, shotPitch);
        player.playSound(eye, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.14f * v,
                Math.min(2.0f, 1.85f * scale));
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.55 -> crit 1.95; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.22f,
                critical ? WeaponFx.critPitch(1.55f) : 1.55f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.12f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        host.spawnRainbowDustBurst(flash, 6, 0.05);
    }

    @Override
    public float reloadPitch() {
        return 1.70f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        host.spawnRainbowDustBurst(hit, entity ? 8 : 5, 0.17);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawRainbowDustLine(from, to, Math.max(0.35, spacing * 0.85));
    }
}
