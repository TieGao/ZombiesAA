package io.github.zombiesaa.weapon;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rocket Launcher presentation (map-only Standard30 family).
 *
 * <p>The source only says that the weapon fires a fireball-like rocket which
 * explodes on impact. No client capture of its exact particle ids, pitches or
 * volumes exists, so all numeric choices here are documented
 * {@code [remake]} values: a firework launch crack for the shot, a heavy
 * generic explosion at the impact point (spawned by
 * {@code ExplosiveBehavior}), and a thick flame/smoke trail.</p>
 */
public final class RocketLauncherFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float volume = Math.max(0.0f, volumeScale);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, volume, 0.80f);
        player.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, volume * 0.55f, 1.65f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Rockets never crit in practice; still use the shared pitch helper
        // so the family follows the current normal/critical convention.
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.60f,
                WeaponFx.hitPitch(1.05f, critical));
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.38f,
                WeaponFx.hitPitch(0.85f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.FLAME, flash, 10, 0.12, 0.12, 0.12, 0.02);
        world.spawnParticle(Particle.SMOKE, flash, 8, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, flash, 4, 0.12, 0.12, 0.12, 0.01);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FLAME, hit, entity ? 12 : 7, 0.50, 0.40, 0.50, 0.03);
        world.spawnParticle(Particle.LARGE_SMOKE, hit, entity ? 9 : 6, 0.55, 0.45, 0.55, 0.03);
    }

    @Override
    public void explosion(final WeaponFxHost host, final World world, final Location center) {
        // Presentation only: no vanilla Explosion is created, so no blocks,
        // fire, or player damage. Particle/sound choices are [remake].
        world.spawnParticle(Particle.EXPLOSION, center, 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.LARGE_SMOKE, center, 12, 0.9, 0.6, 0.9, 0.04);
        world.spawnParticle(Particle.FLAME, center, 8, 0.55, 0.45, 0.55, 0.03);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.15f);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(0.55, spacing), Particle.FLAME);
        host.drawParticleLine(from, to, Math.max(0.90, spacing), Particle.SMOKE);
        host.drawParticleLine(from, to, Math.max(1.60, spacing * 1.5), Particle.LARGE_SMOKE);
    }
}
