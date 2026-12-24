package io.github.zombiesaa.core.content;

/**
 * How a weapon form delivers its damage. Pure catalog metadata; the runtime
 * decides how to resolve targets for each behavior.
 *
 * <ul>
 *   <li>{@link #MELEE} - single-target melee swing (Knife).</li>
 *   <li>{@link #HITSCAN} - one precise ray per trigger pull (Rifle, Gold
 *       Digger, and the base Pistol).</li>
 *   <li>{@link #SHOTGUN_PELLETS} - several pellets fired as independent rays
 *       inside a spread fan (Shotgun, Double Barrel Shotgun).</li>
 *   <li>{@link #MULTI_HITSCAN} - several hitscan projectiles per trigger pull
 *       (Ultimate Pistol, Rainbow Rifle).</li>
 *   <li>{@link #CHAIN_LIGHTNING} - primary hit plus chain jumps to nearby
 *       targets (Zombie Zapper).</li>
 *   <li>{@link #FLAME_STREAM} - short-range single-target flame jet that
 *       ignites one target (Flamethrower). Deliberately NOT a shotgun-style
 *       multi-target cone: only the nearest aimed zombie is burned per tick,
 *       matching its status as the weakest AA weapon.</li>
 *   <li>{@link #PUNCHER} - melee-area hit with a knockback cooldown
 *       (The Puncher).</li>
 *   <li>{@link #EXPLOSIVE} - a single rocket that detonates at its impact
 *       point, damaging every visible zombie in a small blast radius
 *       (Rocket Launcher). Never scores a critical hit.</li>
 *   <li>{@link #BLACK_HOLE} - a projectile with initial velocity explodes
 *       once, then creates a temporary gravity well that pulls and roots
 *       nearby enemies, including bosses (Black Hole Gun).</li>
 * </ul>
 *
 * <p>Source for the behaviors: {@code 02_数值表/武器资料与机制全解.md}
 * (special-effects table) and the weapon rows in
 * {@code 02_数值表/武器数值表.md}. This enum contains no Bukkit/Paper types.</p>
 */
public enum ShotBehavior {
    /** Single-target melee swing (Knife). */
    MELEE,
    /** One precise ray per trigger pull (base Pistol, Rifle, Gold Digger). */
    HITSCAN,
    /** Several pellets fired as independent rays inside a spread fan (Shotgun, Double Barrel Shotgun). */
    SHOTGUN_PELLETS,
    /** Several hitscan projectiles per trigger pull (Ultimate Pistol, Rainbow Rifle). */
    MULTI_HITSCAN,
    /** Primary hit plus chain jumps to nearby targets (Zombie Zapper). */
    CHAIN_LIGHTNING,
    /** Short-range cone that ignites targets (Flamethrower). */
    FLAME_STREAM,
    /** Melee-area hit with a knockback cooldown (The Puncher). */
    PUNCHER,
    /** One rocket that detonates at the impact point (Rocket Launcher). */
    EXPLOSIVE,
    /**
     * A moving projectile explodes once for 20 HP, then pulls and roots
     * nearby enemies around the impact point for about seven seconds
     * (Black Hole Gun).
     */
    BLACK_HOLE
}
