package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Zombie Soaker presentation (map-only Standard30 Lucky Chest family).
 *
 * <p>The source only says "like firing a sniper rifle with lots of ammo" and
 * gives no particle ids, colours or volumes. The recorded sound table lists
 * {@code ENTITY_SLIME_ATTACK} for the shot and the shared orb pickup for hits;
 * pitch/volume and the water splash / dripping-water / bubble trail are
 * documented {@code [remake]} choices.</p>
 */
public final class ZombieSoakerFx implements WeaponFx {
    private static final Color WATER_DUST = Color.fromRGB(120, 190, 255);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_SLIME_ATTACK, Math.max(0.0f, volumeScale), 1.55f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.56f,
                WeaponFx.hitPitch(1.35f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.SPLASH, flash, 12, 0.16, 0.14, 0.16, 0.04);
        world.spawnParticle(Particle.DRIPPING_WATER, flash, 6, 0.12, 0.12, 0.12, 0.0);
        world.spawnParticle(Particle.BUBBLE, flash, 3, 0.10, 0.10, 0.10, 0.01);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.SPLASH, hit, entity ? 10 : 6, 0.24, 0.22, 0.24, 0.05);
        world.spawnParticle(Particle.DRIPPING_WATER, hit, entity ? 5 : 3, 0.20, 0.20, 0.20, 0.0);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.50, spacing), WATER_DUST, 0.75f);
        host.drawParticleLine(from, to, Math.max(0.90, spacing * 1.45), Particle.SPLASH);
    }
}
