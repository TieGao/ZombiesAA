package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Pistol presentation: CRIT straight trail; the A-level 2026-12-20 capture
 * shot (iron golem hurt, vol 1.0, pitch 2.4920635) is the only firing layer;
 * the old quiet firework accent is deliberately gone.
 */
public final class PistolFx implements WeaponFx {
    /** 2026-12-20 A-level capture pitch, 157/63. */
    private static final float SHOT_PITCH = 2.4920635f;

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        player.playSound(eye, Sound.ENTITY_IRON_GOLEM_HURT,
                Math.max(0.0f, volumeScale), SHOT_PITCH);
    }

    /**
     * Burst-aware variant (2026-12-20 10:53 user feedback: the Ultimate
     * Pistol's second shot must be audible). The A-level sound ID/pitch are
     * kept; only {@code pitchScale} differentiates the follow-up round.
     */
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale,
                         final float pitchScale) {
        player.playSound(eye, Sound.ENTITY_IRON_GOLEM_HURT,
                Math.max(0.0f, volumeScale), SHOT_PITCH * Math.max(0.5f, pitchScale));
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
        return WeaponFx.RELOAD_PITCH;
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
