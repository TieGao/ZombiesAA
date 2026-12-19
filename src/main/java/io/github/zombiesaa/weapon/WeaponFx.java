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
    /** Firing sound layer(s). {@code volumeScale} lets burst follow-ups reuse the family sound. */
    void gunSound(Player player, Location eye, float volumeScale);

    /** Hit/gold "ding" plus any family-specific hit layer. */
    void hitSound(Player player, boolean critical);

    /** Muzzle flash particles at {@code flash}. */
    void muzzle(WeaponEffects host, World world, Location flash);

    /** Pitch used for reload start/end sounds. */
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
