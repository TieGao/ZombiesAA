package io.github.zombiesaa.weapon;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;

/**
 * Shared particle-line helpers a {@link WeaponFx} strategy may call (R4-04).
 *
 * <p>Kept in the {@code weapon} package so the Fx implementations never need
 * to import {@code runtime.weapon} (which would introduce a weapon ↔ runtime
 * package cycle). The single implementation is {@code runtime.weapon.WeaponFxService}.</p>
 */
public interface WeaponFxHost {

    /** Draws any particle along a line between two points. */
    void drawParticleLine(Location from, Location to, double spacing, Particle particle);

    /** DUST line with a fixed colour. */
    void drawDustLine(Location from, Location to, double spacing, Color color, float size);

    /** Colour-transition DUST line (Rainbow Rifle trail). */
    void drawRainbowDustLine(Location from, Location to, double spacing);

    /** Compact burst of fixed-colour DUST. */
    void spawnDustBurst(Location at, Color color, float size, int count, double spread);

    /** Compact burst of colour-transition DUST. */
    void spawnRainbowDustBurst(Location at, int count, double spread);
}
