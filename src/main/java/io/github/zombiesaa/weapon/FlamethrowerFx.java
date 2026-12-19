package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Flamethrower presentation: fire ambient + blaze shot; pure FLAME particles
 * only ("单纯火焰粒子") with no hit ping and no DAMAGE_INDICATOR.
 */
public final class FlamethrowerFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float flicker = 1.18f + (float) (Math.random() * 0.14);
        player.playSound(eye, Sound.BLOCK_FIRE_AMBIENT, 0.72f * v, flicker);
        player.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 0.30f * v, 1.52f + (float) (Math.random() * 0.08));
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        // Pure flame particles carry the feedback; no hit ping.
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.FLAME, flash, 10, 0.09, 0.09, 0.09, 0.02);
    }

    @Override
    public float reloadPitch() {
        return 0.95f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FLAME, hit, 5, 0.16, 0.20, 0.16, 0.02);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.60, Particle.FLAME);
    }

    @Override
    public boolean damageIndicator() {
        return false;
    }
}
