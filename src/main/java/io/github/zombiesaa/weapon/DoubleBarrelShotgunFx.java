package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Double Barrel Shotgun presentation: FLAME + LAVA + black smoke; A-level
 * large firework blast, low/heavy, with an explosion weight layer.
 */
public final class DoubleBarrelShotgunFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.86f * v, 0.82f);
        player.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.34f * v, 1.08f);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.20f * v, 1.04f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.00 -> crit 1.26; layer 0.95 -> crit 1.20 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.32f,
                critical ? WeaponFx.critPitch(1.00f) : 1.00f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.25f,
                critical ? WeaponFx.critPitch(0.95f) : 0.95f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.FLAME, flash, 7, 0.10, 0.10, 0.10, 0.015);
        world.spawnParticle(Particle.LAVA, flash, 5, 0.11, 0.11, 0.11, 0.01);
        world.spawnParticle(Particle.SMOKE, flash, 10, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, flash, 5, 0.13, 0.13, 0.13, 0.012);
    }

    @Override
    public float reloadPitch() {
        return 1.05f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FLAME, hit, entity ? 5 : 3, 0.18, 0.20, 0.18, 0.015);
        world.spawnParticle(Particle.LAVA, hit, entity ? 4 : 2, 0.18, 0.20, 0.18, 0.01);
        world.spawnParticle(Particle.SMOKE, hit, entity ? 8 : 5, 0.22, 0.24, 0.22, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, hit, entity ? 3 : 2, 0.18, 0.20, 0.18, 0.012);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(1.00, spacing * 1.15), Particle.FLAME);
        host.drawParticleLine(from, to, Math.max(1.40, spacing * 1.60), Particle.LAVA);
        host.drawParticleLine(from, to, Math.max(1.30, spacing * 1.45), Particle.SMOKE);
        host.drawParticleLine(from, to, Math.max(2.20, spacing * 2.60), Particle.LARGE_SMOKE);
    }
}
