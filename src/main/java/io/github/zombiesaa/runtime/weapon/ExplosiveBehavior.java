package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * EXPLOSIVE: Rocket Launcher / Ultimate Rocket Launcher.
 *
 * <p>The trigger launches a real moving rocket ({@link RocketShot}) instead of
 * resolving a hitscan ray. It travels straight along the aim direction at
 * {@link io.github.zombiesaa.core.content.RocketLauncherRules#PROJECTILE_SPEED}
 * (30% slower than the reference speed) in collision substeps, draws the
 * family's flame/smoke trail while flying, and detonates once on the first
 * live target, blocking block or at the 32-block weapon range.</p>
 *
 * <p>The explosion hurts every live tracked zombie / practice dummy inside the
 * circular blast of radius 3 blocks (with a 3-block vertical band and line of
 * sight to the impact point). The entity directly struck takes the published
 * ×2 damage; other targets take base damage with a linear center-to-edge
 * falloff down to 25%. All feedback and presentation constants are documented
 * {@code [remake]} values in
 * {@link io.github.zombiesaa.core.content.RocketLauncherRules} and
 * {@code RocketLauncherFx}.</p>
 *
 * <p>Rockets are deliberately outside the critical-hit system: every hit uses
 * the non-critical path and zero armour bypass. They also never call
 * {@code applyBulletEffects}, so Frozen Bullets / Flame Bullets do not attach
 * to an explosion. The vanilla explosion entity is never created, so there is
 * no block destruction, fire, or player damage. The current flame-particle
 * hit burst on every damaged monster is kept via
 * {@code ctx.spawnImpactParticles(type, targetCenter(target), true)}.</p>
 */
public final class ExplosiveBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final RocketShot shot = new RocketShot(ctx, player, type, muzzle, aim);
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = ctx.scheduleWeaponTask(() -> {
            if (shot.tick()) {
                ctx.cancelWeaponTask(task[0]);
            }
        }, 1L);
    }
}
