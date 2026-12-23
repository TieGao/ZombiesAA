package io.github.zombiesaa.weapon;

import org.bukkit.Location;
import org.bukkit.util.Vector;

/**
 * Static weapon geometry helpers kept for the RuntimeSelfTest / tests (R4-04).
 * No instance state and not part of the runtime chain: the FX instance logic
 * lives in {@code runtime.weapon.WeaponFxService}.
 */
public final class WeaponEffects {

    private WeaponEffects() {
    }

    public static Location jitterLocation(final Location center, final double radius) {
        return center.clone().add(
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius);
    }

    public static Vector randomConeDirection(final Vector aim, final double coneAngleRadians) {
        final double angle = coneAngleRadians * Math.sqrt(Math.random());
        final double roll = Math.random() * Math.PI * 2.0;
        final Vector reference = Math.abs(aim.getY()) > 0.99
                ? new Vector(1.0, 0.0, 0.0) : new Vector(0.0, 1.0, 0.0);
        final Vector right = aim.clone().crossProduct(reference).normalize();
        final Vector up = right.clone().crossProduct(aim).normalize();
        return aim.clone().multiply(Math.cos(angle))
                .add(right.multiply(Math.cos(roll) * Math.sin(angle)))
                .add(up.multiply(Math.sin(roll) * Math.sin(angle)))
                .normalize();
    }
}
