package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Shotgun presentation: one A-level TNT explosion shot (2026-12-20 capture:
 * vol 1.0, pitch 2.4920635); heavy black smoke muzzle/impact/trail.
 */
public final class ShotgunFx implements WeaponFx {
    /** 2026-12-20 A-level capture pitch, 157/63. */
    private static final float SHOT_PITCH = 2.4920635f;

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        player.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE,
                Math.max(0.0f, volumeScale), SHOT_PITCH);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.30 -> crit 1.64; layer 1.10 -> crit 1.39 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.32f,
                critical ? WeaponFx.critPitch(1.30f) : 1.30f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.20f,
                critical ? WeaponFx.critPitch(1.10f) : 1.10f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.SMOKE, flash, 10, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, flash, 5, 0.13, 0.13, 0.13, 0.012);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.SMOKE, hit, entity ? 9 : 5, 0.22, 0.24, 0.22, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, hit, entity ? 4 : 2, 0.18, 0.20, 0.18, 0.012);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(1.20, spacing * 1.05), Particle.SMOKE);
        host.drawParticleLine(from, to, Math.max(2.00, spacing * 1.80), Particle.LARGE_SMOKE);
    }
}
