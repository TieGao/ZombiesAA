package io.github.zombiesaa.weapon;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Blow Dart presentation (map-only Standard30 Lucky Chest family).
 *
 * <p>Recorded sound table: shot {@code ENTITY_ARROW_SHOOT}, hit the shared
 * orb pickup, trail particles {@code SLIME}. The particle set is implemented
 * as {@link Particle#ITEM_SLIME}; volumes, pitches and the exact thickness of
 * the dart trail are documented {@code [remake]} choices (no client capture).</p>
 */
public final class BlowDartFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_ARROW_SHOOT, Math.max(0.0f, volumeScale), 1.20f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f,
                WeaponFx.hitPitch(1.35f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.ITEM_SLIME, flash, 6, 0.10, 0.10, 0.10, 0.02);
        world.spawnParticle(Particle.CRIT, flash, 4, 0.08, 0.08, 0.08, 0.02);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.ITEM_SLIME, hit, entity ? 10 : 5, 0.18, 0.18, 0.18, 0.03);
        world.spawnParticle(Particle.CRIT, hit, entity ? 6 : 3, 0.14, 0.14, 0.14, 0.03);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(0.55, spacing), Particle.ITEM_SLIME);
        host.drawParticleLine(from, to, Math.max(1.10, spacing * 1.6), Particle.CRIT);
    }
}
