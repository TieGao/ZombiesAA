package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rail Gun presentation (Prison-only family).
 *
 * <p>No source or client capture records Rail Gun sounds or particles. This
 * implementation uses a sharp firework-blast shot, the shared orb-pickup hit
 * and a bright end-rod/spark rail; all values are documented {@code [remake]}
 * placeholders.</p>
 */
public final class RailGunFx implements WeaponFx {
    private static final Color RAIL_DUST = Color.fromRGB(185, 220, 255);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, Math.max(0.0f, volumeScale), 1.35f);
        WeaponFx.playWorldShotSound(player, eye, Sound.ITEM_CROSSBOW_SHOOT, Math.max(0.0f, volumeScale) * 0.6f, 1.55f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.58f,
                WeaponFx.hitPitch(1.38f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.END_ROD, flash, 8, 0.10, 0.10, 0.10, 0.02);
        world.spawnParticle(Particle.CRIT, flash, 6, 0.10, 0.10, 0.10, 0.02);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.END_ROD, hit, entity ? 10 : 6, 0.18, 0.18, 0.18, 0.02);
        world.spawnParticle(Particle.CRIT, hit, entity ? 8 : 5, 0.17, 0.17, 0.17, 0.04);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.40, spacing), RAIL_DUST, 0.80f);
        host.drawParticleLine(from, to, Math.max(0.65, spacing * 1.25), Particle.END_ROD);
        host.drawParticleLine(from, to, Math.max(1.30, spacing * 2.0), Particle.CRIT);
    }
}
