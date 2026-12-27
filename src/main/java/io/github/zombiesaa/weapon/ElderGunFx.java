package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Elder Gun presentation (map-only Standard30 Lucky Chest family).
 *
 * <p>The weapon guides describe a straight long beam; no client capture
 * records its exact particle ids, colour, sound pitches or volumes. The
 * lightning-thunder shot sound follows the recorded sound table
 * ({@code 10_武器音效与特效/逐武器音效对照表.md}), the hit layer is the shared
 * orb pickup, and every particle choice below is a documented
 * {@code [remake]} placeholder: a pale end-rod beam with a light spark trail.</p>
 */
public final class ElderGunFx implements WeaponFx {
    private static final Color BEAM_DUST = Color.fromRGB(225, 235, 255);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, Math.max(0.0f, volumeScale), 1.25f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.58f,
                WeaponFx.hitPitch(1.30f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.END_ROD, flash, 8, 0.10, 0.10, 0.10, 0.015);
        world.spawnParticle(Particle.CRIT, flash, 5, 0.12, 0.12, 0.12, 0.02);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.END_ROD, hit, entity ? 10 : 5, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.CRIT, hit, entity ? 8 : 4, 0.16, 0.16, 0.16, 0.04);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(0.35, spacing), Particle.END_ROD);
        host.drawDustLine(from, to, Math.max(0.60, spacing * 1.5), BEAM_DUST, 0.65f);
    }
}
