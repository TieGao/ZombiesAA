package io.github.zombiesaa.components;

/**
 * AA power-ups. Durations and effects follow HANDOFF §4.1 / the armor-perk
 * table: Insta Kill 10s, Max Ammo instant, Double Gold 30s, Shopping Spree
 * 20s, Carpenter instant, Bonus Gold instant once per game.
 */
public enum PowerUpType {
    INSTA_KILL("insta_kill", "Insta Kill", 10_000L, false),
    MAX_AMMO("max_ammo", "Max Ammo", 0L, false),
    DOUBLE_GOLD("double_gold", "Double Gold", 30_000L, false),
    SHOPPING_SPREE("shopping_spree", "Shopping Spree", 20_000L, false),
    CARPENTER("carpenter", "Carpenter", 0L, false),
    BONUS_GOLD("bonus_gold", "Bonus Gold", 0L, true);

    private final String id;
    private final String displayName;
    private final long durationMillis;
    private final boolean oncePerGame;

    PowerUpType(final String id, final String displayName, final long durationMillis,
                final boolean oncePerGame) {
        this.id = id;
        this.displayName = displayName;
        this.durationMillis = durationMillis;
        this.oncePerGame = oncePerGame;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getDurationMillis() {
        return durationMillis;
    }

    public boolean isTimed() {
        return durationMillis > 0L;
    }

    public boolean isOncePerGame() {
        return oncePerGame;
    }

    public static PowerUpType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final PowerUpType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
