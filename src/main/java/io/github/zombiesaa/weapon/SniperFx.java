package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Sniper presentation (P7 R7-02, map-only Standard30 family).
 *
 * <p>No original client capture exists for the Dead End / Bad Blood / Prison
 * Sniper, so every sound and particle choice here is a documented
 * {@code [remake]} placeholder: a sharp firework large-blast crack for the
 * shot, the shared orb-pickup + crossbow-hit hit layers, a white-blue dust
 * tracer and crit particles at the muzzle / impact.</p>
 */
public final class SniperFx implements WeaponFx {
    private static final Color SNIPER_DUST = Color.fromRGB(205, 225, 255);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST,
                Math.max(0.0f, volumeScale), 1.70f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.24f,
                critical ? WeaponFx.critPitch(1.50f) : 1.50f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.16f,
                critical ? WeaponFx.critPitch(1.40f) : 1.40f);
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.CRIT, flash, 6, 0.05, 0.05, 0.05, 0.02);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.CRIT, hit, entity ? 10 : 5, 0.15, 0.15, 0.15, 0.06);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.40, spacing), SNIPER_DUST, 0.7f);
    }
}
