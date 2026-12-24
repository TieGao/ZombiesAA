package io.github.zombiesaa.core.map;

import java.util.Locale;
import java.util.Optional;

/**
 * The power-up kinds known to the pure map-rule layer. Pure JDK; the runtime
 * {@code io.github.zombiesaa.core.content.PowerUpType} enum is mapped by the
 * wiring layer through {@link #id()}, so this package never imports the
 * legacy {@code components} package.
 *
 * <p>The ids are the stable keys shared with {@code PowerUpType#getId()}
 * ({@code insta_kill}, {@code max_ammo}, {@code double_gold},
 * {@code shopping_spree}, {@code carpenter}, {@code bonus_gold}). The
 * display names are the English labels used by the AA archive; the runtime
 * continues to use its existing i18n tables for player-facing text.</p>
 */
public enum PowerUpKind {
    INSTA_KILL("insta_kill", "Insta Kill"),
    MAX_AMMO("max_ammo", "Max Ammo"),
    DOUBLE_GOLD("double_gold", "Double Gold"),
    SHOPPING_SPREE("shopping_spree", "Shopping Spree"),
    CARPENTER("carpenter", "Carpenter"),
    BONUS_GOLD("bonus_gold", "Bonus Gold");

    private final String id;
    private final String displayName;

    PowerUpKind(final String id, final String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    /** Stable lowercase id, identical to the legacy {@code PowerUpType} id. */
    public String id() {
        return id;
    }

    /** English power-up name used in documentation and diagnostics. */
    public String displayName() {
        return displayName;
    }

    /** Case/whitespace tolerant id lookup; empty for null or unknown ids. */
    public static Optional<PowerUpKind> find(final String rawId) {
        if (rawId == null) {
            return Optional.empty();
        }
        final String normalized = rawId.trim().toLowerCase(Locale.ROOT);
        for (final PowerUpKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
