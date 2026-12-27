package io.github.zombiesaa.weapon;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Per-family weapon presentation strategy: one implementation per
 * {@link WeaponFamily} (Pistol, Rifle, Shotgun, Flamethrower, Gold Digger,
 * Puncher, Zapper, Rainbow Rifle, Double Barrel Shotgun, Knife). All the
 * family-specific sound/particle/tracer choices live in these classes; the
 * shared particle-line helpers stay in {@link WeaponEffects}.
 */
public interface WeaponFx {
    /**
     * Unified reload-start pitch from the 2026-12-20 A-level capture: all 15
     * left-click (reload) captures are {@code ENTITY_HORSE_GALLOP} at volume
     * 1.0 and pitch 0.4920635 (31/63), across every gun.
     */
    float RELOAD_PITCH = 0.4920635f;

    /**
     * Pitch multiplier for the higher-pitched hit variant. 2026-12-24 user
     * correction: the original game plays this raised pitch on a NORMAL hit
     * and the captured base pitch on a critical hit; the previous
     * implementation had the two reversed. The constant keeps its historical
     * name for compatibility.
     */
    float CRIT_PITCH_RATIO = 1.26f;

    /** Legacy helper returning the raised hit variant; kept for compatible callers. */
    static float critPitch(final float basePitch) {
        return Math.min(2.0f, basePitch * CRIT_PITCH_RATIO);
    }

    /**
     * Pitch for a hit sound: normal hits use the raised variant, critical
     * hits use the captured base pitch (2026-12-24 user correction).
     */
    static float hitPitch(final float basePitch, final boolean critical) {
        return critical ? basePitch : critPitch(basePitch);
    }

    /**
     * Broadcasts a weapon firing sound in the world at {@code eye} so nearby
     * teammates hear shots fired by other players and AI companions (falling
     * back to personal playSound only if the world is unavailable).
     */
    static void playWorldShotSound(final Player player, final Location eye,
                                   final Sound sound, final float volume, final float pitch) {
        final World world = eye != null && eye.getWorld() != null
                ? eye.getWorld()
                : (player != null ? player.getWorld() : null);
        if (world != null && eye != null) {
            world.playSound(eye, sound, volume, pitch);
        } else if (player != null) {
            player.playSound(eye != null ? eye : player.getLocation(), sound, volume, pitch);
        }
    }

    /** Firing sound layer(s). {@code volumeScale} lets burst follow-ups reuse the family sound. */
    void gunSound(Player player, Location eye, float volumeScale);

    /**
     * Firing sound with an additional pitch multiplier — used by the
     * follow-up rounds of a multi-round burst so every shot of one trigger
     * pull is heard separately (2026-12-20 10:53 user feedback: the Ultimate
     * Pistol's second shot was inaudible). The default implementation ignores
     * {@code pitchScale} (families that do not need distinct burst shots keep
     * their old sound); Pistol overrides it, and Rainbow Rifle overrides it to
     * keep the captured constant burst pitch.
     */
    default void gunSound(final Player player, final Location eye, final float volumeScale,
                          final float pitchScale) {
        gunSound(player, eye, volumeScale);
    }

    /**
     * Hit/gold "ding" ({@code ENTITY_EXPERIENCE_ORB_PICKUP}) plus any
     * family-specific hit layer. Normal hits play the raised pitch variant and
     * critical hits play the base pitch (see {@link #hitPitch(float, boolean)}).
     */
    void hitSound(Player player, boolean critical);

    /** Muzzle flash particles at {@code flash}. */
    void muzzle(WeaponFxHost host, World world, Location flash);

    /** Pitch used for reload start/end sounds (unified A-level capture value). */
    float reloadPitch();

    /** Impact particles at {@code hit} (entity or block). */
    void impact(WeaponFxHost host, World world, Location hit, boolean entity);

    /**
     * Detonation presentation at an explosion center (Rocket Launcher).
     * Presentation only: no Explosion entity, block damage, or player damage.
     */
    default void explosion(final WeaponFxHost host, final World world, final Location center) {
    }

    /** Moving projectile trail sampled by the runtime each collision substep. */
    default void projectile(final WeaponFxHost host, final World world, final Location at) {
    }

    /** Ongoing gravity-well particle pulse (the Black Hole Gun's seven-second field). */
    default void field(final WeaponFxHost host, final World world, final Location center) {
    }

    /** Bullet trail from {@code from} to {@code to} (spacing already clamped >= 0.25). */
    void tracer(WeaponFxHost host, Location from, Location to, double spacing);

    /** Whether the generic DAMAGE_INDICATOR particle is added on entity hits. */
    default boolean damageIndicator() {
        return true;
    }
}
