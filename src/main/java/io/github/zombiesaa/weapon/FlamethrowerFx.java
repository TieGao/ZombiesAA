package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Flamethrower presentation: one A-level fire ambient shot (2026-12-20
 * capture: vol 5.0, pitch 2.0); pure FLAME particles only ("单纯火焰粒子")
 * with no hit ping and no DAMAGE_INDICATOR.
 */
public final class FlamethrowerFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.BLOCK_FIRE_AMBIENT,
                5.0f * Math.max(0.0f, volumeScale), 2.0f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        // Pure flame particles carry the feedback; no hit ping.
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.FLAME, flash, 10, 0.09, 0.09, 0.09, 0.02);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FLAME, hit, 5, 0.16, 0.20, 0.16, 0.02);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.60, Particle.FLAME);
    }

    @Override
    public boolean damageIndicator() {
        return false;
    }
}
