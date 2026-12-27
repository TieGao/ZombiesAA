package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Gold Digger presentation: golden DUST trail/muzzle/impact (a documented
 * [remake] placeholder -- no source particle evidence) with one A-level stone
 * break shot (2026-12-20 capture: vol 1.0, pitch 2.0).
 */
public final class GoldDiggerFx implements WeaponFx {
    private static final Color GOLD_DIGGER_DUST = Color.fromRGB(255, 199, 44);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        WeaponFx.playWorldShotSound(player, eye, Sound.BLOCK_STONE_BREAK,
                Math.max(0.0f, volumeScale), 2.0f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Critical = base pitch; normal = raised variant (2026-12-24 swap).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.50f,
                WeaponFx.hitPitch(1.50f, critical));
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.30f,
                WeaponFx.hitPitch(1.40f, critical));
    }

    @Override
    public void muzzle(final WeaponFxHost host, final World world, final Location flash) {
        host.spawnDustBurst(flash, GOLD_DIGGER_DUST, 0.85f, 4, 0.04);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponFxHost host, final World world, final Location hit, final boolean entity) {
        host.spawnDustBurst(hit, GOLD_DIGGER_DUST, 0.9f, entity ? 7 : 4, 0.15);
    }

    @Override
    public void tracer(final WeaponFxHost host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.40, spacing), GOLD_DIGGER_DUST, 0.9f);
    }
}
