package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Zombie Zapper presentation: ENCHANTED_HIT particles everywhere; firework +
 * lightning shot sound, thunder hit sound (CPS hit row).
 */
public final class ZapperFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.48f * v, 1.48f);
        player.playSound(eye, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.32f * v, 1.58f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.55 -> crit 1.95; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.26f,
                critical ? WeaponFx.critPitch(1.55f) : 1.55f);
        player.playSound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.18f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.ENCHANTED_HIT, flash, 8, 0.08, 0.08, 0.08, 0.05);
    }

    @Override
    public float reloadPitch() {
        return 1.25f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.ENCHANTED_HIT, hit, entity ? 10 : 6, 0.16, 0.18, 0.16, 0.08);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.80, Particle.ENCHANTED_HIT);
    }
}
