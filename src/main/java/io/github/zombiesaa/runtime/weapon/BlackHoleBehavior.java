package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * BLACK_HOLE: Prison-only Black Hole Gun.
 *
 * <p>The trigger launches a moving black-particle projectile with an initial
 * velocity (ballistic gravity/drag by default) instead of resolving a hitscan
 * ray. On hitting a live target or a
 * blocking block (or when its shared 32-block weapon range runs out), it
 * explodes once for the published 20 HP, then pulls and roots nearby enemies
 * for about seven seconds, bosses included. The pull itself never deals
 * damage-over-time; the official weapon also awards no hit gold.</p>
 *
 * <p>All flight, range, radius and pull-strength choices not published by the
 * sources are documented {@code [remake]} values in
 * {@link io.github.zombiesaa.core.content.BlackHoleRules}. The independent
 * Enhanced {@code BLACK_HOLE_STRAIGHT_TRAJECTORY} option retains the older
 * constant-speed straight-line route. There is no
 * critical hit, no Armour-bypass share, and no Frozen/Flame Bullet application.
 * The presentation is particle/sound only; no vanilla Explosion entity, block
 * damage, fire, or player damage is produced.</p>
 */
public final class BlackHoleBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final BlackHoleShot shot = new BlackHoleShot(ctx, player, type, muzzle, aim);
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = ctx.scheduleWeaponTask(() -> {
            if (shot.tick()) {
                ctx.cancelWeaponTask(task[0]);
            }
        }, 1L);
    }
}
