package io.github.zombiesaa.weapon;

import org.bukkit.Location;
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
     * Critical-hit pitch multiplier for the hit/gold "ding" layers. The
     * original plays the <b>same</b> hit sound at a higher pitch on a
     * headshot / critical hit (2017 forum: "the pitch is higher if you get a
     * headshot", "sound already exists, slightly higher pitch"); the exact
     * value was never published. 1.26 is about +4 semitones — a documented
     * {@code [remake]} value kept below the client's 2.0 pitch clamp: the old
     * additive {@code +0.30} pushed 1.9–2.0 bases onto the clamp, so crit and
     * normal hits sounded identical.
     */
    float CRIT_PITCH_RATIO = 1.26f;

    /** Hit-sound pitch for a critical hit: same layer, {@link #CRIT_PITCH_RATIO} higher (capped at 2.0). */
    static float critPitch(final float normalPitch) {
        return Math.min(2.0f, normalPitch * CRIT_PITCH_RATIO);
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
     * family-specific hit layer. On a critical hit the same sound ids play at
     * {@link #critPitch(float)} instead of the normal pitch.
     */
    void hitSound(Player player, boolean critical);

    /** Muzzle flash particles at {@code flash}. */
    void muzzle(WeaponEffects host, World world, Location flash);

    /** Pitch used for reload start/end sounds (unified A-level capture value). */
    float reloadPitch();

    /** Impact particles at {@code hit} (entity or block). */
    void impact(WeaponEffects host, World world, Location hit, boolean entity);

    /** Bullet trail from {@code from} to {@code to} (spacing already clamped >= 0.25). */
    void tracer(WeaponEffects host, Location from, Location to, double spacing);

    /** Whether the generic DAMAGE_INDICATOR particle is added on entity hits. */
    default boolean damageIndicator() {
        return true;
    }
}
