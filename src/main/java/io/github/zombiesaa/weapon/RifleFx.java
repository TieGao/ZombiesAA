package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rifle presentation: white FIREWORK sparks; one A-level firework-rocket blast
 * shot (2026-12-20 capture: vol 1.0, pitch 2.4920635). The captured
 * {@code fireworks.largeblast} ID is the old unmapped bug ID, so the remake
 * uses its modern replacement {@code ENTITY_FIREWORK_ROCKET_BLAST}.
 */
public final class RifleFx implements WeaponFx {
    /** 2026-12-20 A-level capture pitch, 157/63. */
    private static final float SHOT_PITCH = 2.4920635f;

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST,
                Math.max(0.0f, volumeScale), SHOT_PITCH);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.58 -> crit 1.99; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.20f,
                critical ? WeaponFx.critPitch(1.58f) : 1.58f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.13f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.FIREWORK, flash, 4, 0.04, 0.04, 0.04, 0.015);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FIREWORK, hit, entity ? 8 : 5, 0.15, 0.15, 0.15, 0.06);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.90, Particle.FIREWORK);
    }
}
