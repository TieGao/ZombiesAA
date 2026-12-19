package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * The Puncher presentation: melee form; its swing/hit sounds are played in
 * the melee handler, so the ranged FX hooks stay empty.
 */
public final class PuncherFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        // Melee form: no gunshot.
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        // Melee hits are acknowledged in handleEntityDamageByEntity.
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        // Melee form: no muzzle.
    }

    @Override
    public float reloadPitch() {
        return 1.30f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        // Melee form: no projectile impact particles.
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        // Melee form: no projectile trail.
    }
}
