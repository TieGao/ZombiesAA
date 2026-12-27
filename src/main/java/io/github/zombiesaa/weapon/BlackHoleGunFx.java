package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Black Hole Gun presentation (Prison-only secret weapon).
 *
 * <p>The source explicitly says black particles are fired and surrounding
 * enemies are drawn into them, but gives no particle ids, colours, pitches or
 * volumes. All numeric choices here are documented {@code [remake]}
 * placeholders using squid-ink / reverse-portal / smoke visual layers. The
 * runtime calls {@link #projectile} while the shot travels and {@link #field}
 * while the seven-second gravity well is active.</p>
 */
public final class BlackHoleGunFx implements WeaponFx {
    private static final Color HOLE_DUST = Color.fromRGB(24, 22, 36);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float volume = Math.max(0.0f, volumeScale);
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_ENDERMAN_TELEPORT, volume, 0.70f);
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_ENDERMAN_AMBIENT, volume * 0.5f, 0.55f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f,
                WeaponFx.hitPitch(1.10f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.SQUID_INK, flash, 10, 0.12, 0.12, 0.12, 0.02);
        world.spawnParticle(Particle.REVERSE_PORTAL, flash, 6, 0.10, 0.10, 0.10, 0.015);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.SQUID_INK, hit, entity ? 8 : 5, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.SMOKE, hit, entity ? 6 : 3, 0.15, 0.15, 0.15, 0.02);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.40, spacing), HOLE_DUST, 0.85f);
        host.drawParticleLine(from, to, Math.max(0.70, spacing * 1.3), Particle.SQUID_INK);
        host.drawParticleLine(from, to, Math.max(1.25, spacing * 1.9), Particle.REVERSE_PORTAL);
    }

    @Override
    public void explosion(final WeaponFxHost host, final World world, final Location center) {
        // Presentation only: no vanilla Explosion entity and no block/player damage.
        world.spawnParticle(Particle.SQUID_INK, center, 26, 1.8, 1.0, 1.8, 0.06);
        world.spawnParticle(Particle.REVERSE_PORTAL, center, 20, 1.4, 0.8, 1.4, 0.04);
        world.spawnParticle(Particle.LARGE_SMOKE, center, 14, 1.2, 0.6, 1.2, 0.03);
        world.playSound(center, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.55f);
    }

    @Override
    public void projectile(final WeaponFxHost host, final World world, final Location at) {
        // Moving black-particle trail [remake]: ids/counts/spreads are placeholders.
        world.spawnParticle(Particle.SQUID_INK, at, 2, 0.05, 0.05, 0.05, 0.0);
        world.spawnParticle(Particle.REVERSE_PORTAL, at, 1, 0.04, 0.04, 0.04, 0.0);
    }

    @Override
    public void field(final WeaponFxHost host, final World world, final Location center) {
        // Light five-tick pulse around the persistent well [remake].
        world.spawnParticle(Particle.SQUID_INK, center, 2, 0.9, 0.35, 0.9, 0.01);
        world.spawnParticle(Particle.REVERSE_PORTAL, center, 1, 0.65, 0.3, 0.65, 0.01);
    }
}
