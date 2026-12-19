package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Shotgun presentation: TNT explosion sound; heavy black smoke muzzle/impact/trail.
 */
public final class ShotgunFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float shotPitch = 1.12f + (float) (Math.random() * 0.10);
        player.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.88f * v, shotPitch);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.24f * v, 1.22f);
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
        return 1.15f;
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
