package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Rainbow Rifle presentation: colour-transition DUST (never ENTITY_EFFECT /
 * potion particles); one A-level firework-rocket blast per burst round
 * (2026-12-20 capture: vol 1.0, pitch 2.4920635, all three rounds the same
 * pitch). The captured {@code fireworks.largeblast} ID is the old unmapped
 * bug ID; the remake uses {@code ENTITY_FIREWORK_ROCKET_BLAST}.
 */
public final class RainbowRifleFx implements WeaponFx {
    /** 2026-12-20 A-level capture pitch, 157/63; shared by every burst round. */
    private static final float SHOT_PITCH = 2.4920635f;

    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale) {
        player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST,
                Math.max(0.0f, volumeScale), SHOT_PITCH);
    }

    /**
     * Burst variant: the A-level capture has all three rounds at the same
     * pitch, so {@code pitchScale} is intentionally ignored.
     */
    @Override
    public void gunSound(final Player player, final Location eye, final float volumeScale,
                         final float pitchScale) {
        gunSound(player, eye, volumeScale);
    }

    @Override
    public void hitSound(final Player player, final boolean critical) {
        final Location at = player.getLocation();
        // Normal 1.55 -> crit 1.95; layer 1.45 -> crit 1.83 (same ids, higher pitch on crit).
        player.playSound(at, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.22f,
                critical ? WeaponFx.critPitch(1.55f) : 1.55f);
        player.playSound(at, Sound.ITEM_CROSSBOW_HIT, 0.12f,
                critical ? WeaponFx.critPitch(1.45f) : 1.45f);
    }

    @Override
    public void muzzle(final WeaponEffects host, final World world, final Location flash) {
        host.spawnRainbowDustBurst(flash, 6, 0.05);
    }

    @Override
    public float reloadPitch() {
        return WeaponFx.RELOAD_PITCH;
    }

    @Override
    public void impact(final WeaponEffects host, final World world, final Location hit, final boolean entity) {
        host.spawnRainbowDustBurst(hit, entity ? 8 : 5, 0.17);
    }

    @Override
    public void tracer(final WeaponEffects host, final Location from, final Location to, final double spacing) {
        host.drawRainbowDustLine(from, to, Math.max(0.35, spacing * 0.85));
    }
}
