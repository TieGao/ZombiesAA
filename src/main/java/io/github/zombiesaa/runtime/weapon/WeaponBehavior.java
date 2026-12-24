package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.GamePlayer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * One shot-delivery model, dispatched by {@link ShotBehavior}:
 * HITSCAN, SHOTGUN_PELLETS, MULTI_HITSCAN, CHAIN_LIGHTNING and FLAME_STREAM each
 * have their own implementation class in this package. Melee/Puncher forms are
 * resolved by the entity-damage handler in {@code WeaponCombat} instead.
 */
public interface WeaponBehavior {
    /**
     * Delivers one trigger pull.
     *
     * @param ctx         weapon runtime context (session, zombies, feedback, rays)
     * @param player      shooter
     * @param gp          pure player state
     * @param type        weapon form that was fired
     * @param eye         shooter eye location at the moment of firing
     * @param aim         normalised aim direction
     * @param muzzle      muzzle location (0.75 blocks ahead of the eye)
     * @param now         trigger timestamp (ms)
     * @param firedRounds rounds paid for by this trigger (multi-shot bursts)
     */
    void fire(WeaponContext ctx, Player player, GamePlayer gp, WeaponType type,
              Location eye, Vector aim, Location muzzle, long now, int firedRounds);
}
