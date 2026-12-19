package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Gold Digger presentation: golden DUST trail/muzzle/impact (a documented
 * [remake] placeholder -- no source particle evidence) with a low boom +
 * crossbow shot sound.
 */
public final class GoldDiggerFx implements WeaponFx {
    private static final Color GOLD_DIGGER_DUST = Color.fromRGB(255, 199, 44);

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        final float v = Math.max(0.0f, volumeScale);
        final float shotPitch = 1.10f + (float) (Math.random() * 0.10);
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.48f * v, shotPitch);
        player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.68f * v, 1.30f);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        final float crit = critical ? 0.30f : 0.0f;
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.25f, 1.60f + crit);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.15f, 1.45f + crit * 0.5f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        host.spawnDustBurst(flash, GOLD_DIGGER_DUST, 0.85f, 4, 0.04);
    }

    @Override
    public float reloadPitch() {
        return 1.45f;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        host.spawnDustBurst(hit, GOLD_DIGGER_DUST, 0.9f, entity ? 7 : 4, 0.15);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawDustLine(from, to, Math.max(0.40, spacing), GOLD_DIGGER_DUST, 0.9f);
    }
}
