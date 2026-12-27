package io.github.zombiesaa.weapon;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Nail Gun presentation (Prison-only family).
 *
 * <p>No source or client capture records Nail Gun sounds or particles. This
 * implementation uses the common high-pitched iron-golem shot layer, the
 * shared orb-pickup hit, and a short crit/smoke trail; all values are
 * documented {@code [remake]} placeholders.</p>
 */
public final class NailGunFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_IRON_GOLEM_HURT, Math.max(0.0f, volumeScale), 1.85f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.50f,
                WeaponFx.hitPitch(1.45f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.CRIT, flash, 5, 0.07, 0.07, 0.07, 0.015);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.CRIT, hit, entity ? 7 : 4, 0.12, 0.12, 0.12, 0.03);
        world.spawnParticle(Particle.SMOKE, hit, entity ? 4 : 2, 0.10, 0.10, 0.10, 0.015);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(0.25, spacing * 0.55), Particle.CRIT);
        host.drawParticleLine(from, to, Math.max(0.70, spacing * 1.4), Particle.SMOKE);
    }
}
