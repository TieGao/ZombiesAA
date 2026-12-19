package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rifle presentation: white FIREWORK sparks; A-level large firework blast.
 */
public final class RifleFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float shotPitch = 1.62f + (float) (Math.random() * 0.10);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.58f * v, shotPitch);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.26f * v, 1.88f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.58 -> crit 1.99; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.20f,
                critical ? WeaponFx.critPitch(1.58f) : 1.58f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.13f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.FIREWORK, flash, 4, 0.04, 0.04, 0.04, 0.015);
    }

    @Override
    public float reloadPitch() {
        return 1.80f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FIREWORK, hit, entity ? 8 : 5, 0.15, 0.15, 0.15, 0.06);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.90, Particle.FIREWORK);
    }
}
