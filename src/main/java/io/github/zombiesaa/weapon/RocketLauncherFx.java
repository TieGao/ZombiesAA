package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.RocketLauncherRules;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rocket Launcher presentation (map-only Standard30 family).
 *
 * <p>The source only says that the weapon fires a fireball-like rocket which
 * explodes on impact. No client capture of its exact particle ids, pitches or
 * volumes exists, so all numeric choices here are documented
 * {@code [remake]} values: a firework launch crack for the shot, a thick
 * flame/smoke trail that now follows the moving rocket, and a heavy
 * detonation at the impact point.</p>
 *
 * <p>2026-12-26 user tuning: the detonation is now TNT-equivalent plus two
 * levels ({@link RocketLauncherRules#TNT_EQUIVALENT_FX_LEVEL} + 2):
 * multiple large {@code EXPLOSION_EMITTER} bursts, a visible 3-block blast
 * ring of small explosions/smoke, denser flame/smoke, and three layered
 * explosion sounds (TNT's volume-4 generic explode as the baseline plus two
 * stronger layers). The per-hit {@link #impact} flame burst is intentionally
 * unchanged so hitting monsters still produces the current flame particles.
 * Everything remains presentation-only.</p>
 */
public final class RocketLauncherFx implements WeaponFx {
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float volume = Math.max(0.0f, volumeScale);
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, volume, 0.80f);
        WeaponFx.playWorldShotSound(player, eye, Sound.ENTITY_GENERIC_EXPLODE, volume * 0.55f, 1.65f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Rockets never crit in practice; still use the shared pitch helper
        // so the family follows the current normal/critical convention.
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.60f,
                WeaponFx.hitPitch(1.05f, critical));
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.38f,
                WeaponFx.hitPitch(0.85f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        world.spawnParticle(Particle.FLAME, flash, 10, 0.12, 0.12, 0.12, 0.02);
        world.spawnParticle(Particle.SMOKE, flash, 8, 0.16, 0.16, 0.16, 0.02);
        world.spawnParticle(Particle.LARGE_SMOKE, flash, 4, 0.12, 0.12, 0.12, 0.01);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        world.spawnParticle(Particle.FLAME, hit, entity ? 12 : 7, 0.50, 0.40, 0.50, 0.03);
        world.spawnParticle(Particle.LARGE_SMOKE, hit, entity ? 9 : 6, 0.55, 0.45, 0.55, 0.03);
    }

    @Override
    public void explosion(final WeaponFxHost host, final World world, final Location center) {
        // Presentation only: no vanilla Explosion is created, so no blocks,
        // fire, or player damage. Particle/sound choices are [remake].
        // TNT-equivalent large blast (vanilla TNT uses EXPLOSION_EMITTER with
        // ENTITY_GENERIC_EXPLODE at volume 4 / pitch 1), then one extra large
        // emitter burst per bonus level (+2 -> three bursts total).
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1, 0.0, 0.0, 0.0, 0.0);
        for (int level = 1; level < RocketLauncherRules.EXPLOSION_EMITTER_BURSTS; level++) {
            final double angle = Math.PI * (level - 1);
            final double offset = 0.6 * level;
            final Location extra = center.clone().add(
                    Math.cos(angle) * offset, 0.18 * level, Math.sin(angle) * offset);
            world.spawnParticle(Particle.EXPLOSION_EMITTER, extra, 1, 0.0, 0.0, 0.0, 0.0);
        }
        // Visible circular blast edge: small explosion puffs + smoke every
        // 30 degrees around the radius-3 circle of the actual damage query.
        final int ringPoints = 12;
        for (int i = 0; i < ringPoints; i++) {
            final double angle = (Math.PI * 2.0 * i) / ringPoints;
            final Location onRing = center.clone().add(
                    Math.cos(angle) * RocketLauncherRules.BLAST_RADIUS, 0.0,
                    Math.sin(angle) * RocketLauncherRules.BLAST_RADIUS);
            world.spawnParticle(Particle.EXPLOSION, onRing, 1, 0.0, 0.0, 0.0, 0.0);
            world.spawnParticle(Particle.LARGE_SMOKE, onRing, 1, 0.12, 0.06, 0.12, 0.012);
        }
        // Dense centre plume, still within the old visual vocabulary
        // (explosion / large smoke / flame) with counts scaled for +2 levels.
        world.spawnParticle(Particle.EXPLOSION, center, 6, 1.5, 0.6, 1.5, 0.0);
        world.spawnParticle(Particle.LARGE_SMOKE, center, 32, 1.5, 0.8, 1.5, 0.055);
        world.spawnParticle(Particle.SMOKE, center, 18, 1.9, 0.7, 1.9, 0.035);
        world.spawnParticle(Particle.FLAME, center, 24, 1.1, 0.55, 1.1, 0.035);
        // Layered detonation: TNT-equivalent baseline, then two heavier levels.
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 4.0f, 1.0f);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 2.6f, 0.85f);
        world.playSound(center, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 2.0f, 0.8f);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawParticleLine(from, to, Math.max(0.55, spacing), Particle.FLAME);
        host.drawParticleLine(from, to, Math.max(0.90, spacing), Particle.SMOKE);
        host.drawParticleLine(from, to, Math.max(1.60, spacing * 1.5), Particle.LARGE_SMOKE);
    }
}
