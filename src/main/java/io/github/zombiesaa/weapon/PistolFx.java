package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Pistol presentation: CRIT straight trail; CPS main = iron golem hurt with a
 * quiet high firework layer.
 */
public final class PistolFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float shotPitch = 1.50f + (float) (Math.random() * 0.12);
        player.playSound(eye, Sound.ENTITY_IRON_GOLEM_HURT, 0.82f * v, shotPitch);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.22f * v, 1.80f);
    }

    /**
     * Burst-aware variant (2026-12-20 10:53 user feedback: the Ultimate
     * Pistol's second shot must be audible). Every layer is pitched by
     * {@code pitchScale} (clamped to the client's [0.5, 2.0] pitch range) so
     * the two shots of one trigger pull are heard as two distinct bangs.
     */
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale,
                         final float pitchScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float scale = Math.max(0.5f, pitchScale);
        final float shotPitch = Math.min(2.0f, (1.50f + (float) (Math.random() * 0.12)) * scale);
        player.playSound(eye, Sound.ENTITY_IRON_GOLEM_HURT, 0.82f * v, shotPitch);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.22f * v,
                Math.min(2.0f, 1.80f * scale));
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.58 -> crit 1.99; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.26f,
                critical ? WeaponFx.critPitch(1.58f) : 1.58f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.16f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        world.spawnParticle(Particle.CRIT, flash, 4, 0.025, 0.025, 0.025, 0.02);
    }

    @Override
    public float reloadPitch() {
        return 1.55f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.CRIT, hit, entity ? 8 : 5, 0.15, 0.15, 0.15, 0.10);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, spacing * 0.80, Particle.CRIT);
    }
}
