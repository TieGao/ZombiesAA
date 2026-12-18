package io.github.zombiesaa.zombie;

import java.util.Locale;

/**
 * M2's two round-1 enemy kinds. The local archive documents only their names
 * and behaviours (Alien = melee fodder, Eye Hunter = archer); it has no
 * numeric HP/damage table for them. The numbers below are therefore explicit
 * M2 playability placeholders, not official AA values, and are kept here so
 * later data-driven monster tables (M5) can replace them.
 */
public enum ZombieKind {
    ALIEN("alien", "Alien", 20.0, 3.0, 0.23, false),
    EYE_HUNTER("eye_hunter", "Eye Hunter", 20.0, 2.0, 0.25, true);

    private final String id;
    private final String displayName;
    private final double maxHealth;
    private final double attackDamage;
    private final double movementSpeed;
    private final boolean ranged;

    ZombieKind(final String id, final String displayName, final double maxHealth,
               final double attackDamage, final double movementSpeed, final boolean ranged) {
        this.id = id;
        this.displayName = displayName;
        this.maxHealth = maxHealth;
        this.attackDamage = attackDamage;
        this.movementSpeed = movementSpeed;
        this.ranged = ranged;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double attackDamage() {
        return attackDamage;
    }

    public double movementSpeed() {
        return movementSpeed;
    }

    public boolean ranged() {
        return ranged;
    }

    /** Accepts {@code alien}, {@code eye_hunter}, {@code eye-hunter}, {@code Eye Hunter}. */
    public static ZombieKind byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(Locale.ROOT)
                .replace(' ', '_').replace('-', '_');
        for (final ZombieKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
