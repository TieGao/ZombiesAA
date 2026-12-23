package io.github.zombiesaa.core.map;

/**
 * One locked power-up pattern for a whole game (pure JDK value object).
 *
 * <p>A pattern is rolled once at game start and never changes during that
 * game. The three fields mirror the AA archive's three <b>independent</b>
 * locks — Insta Kill 1–2, Max Ammo 1–2, Shopping Spree 1–3 — while also
 * expressing the Standard30 rule set, which rolls a single number 1–2 for
 * both Insta Kill and Max Ammo and has no Shopping Spree at all
 * ({@link #NO_SHOPPING_SPREE}).</p>
 *
 * <p>The record only validates the generic numeric domain (Insta Kill/Max
 * Ammo 1–2, Shopping Spree 0–3). Whether a concrete combination is legal for
 * a given rule set is decided by that rule set's
 * {@link PowerUpPolicy#isLegalPattern(PowerUpPattern)}:</p>
 * <ul>
 *   <li>AA: Insta Kill 1–2 × Max Ammo 1–2 × Shopping Spree 1–3 = all 12
 *       combinations (Shopping Spree is mandatory, never 0).</li>
 *   <li>Standard30: only {@code (1,1,0)} and {@code (2,2,0)}.</li>
 * </ul>
 *
 * @param instaKillPattern 1 or 2 — which Insta Kill round table is locked
 * @param maxAmmoPattern   1 or 2 — which Max Ammo round table is locked
 * @param shoppingPattern  1–3 for the AA Shopping Spree variants; 0
 *                         ({@link #NO_SHOPPING_SPREE}) when the rule set has
 *                         no Shopping Spree (Standard30)
 */
public record PowerUpPattern(int instaKillPattern, int maxAmmoPattern, int shoppingPattern) {
    /** Sentinel {@link #shoppingPattern()} value for a rule set without Shopping Spree. */
    public static final int NO_SHOPPING_SPREE = 0;

    public PowerUpPattern {
        if (instaKillPattern < 1 || instaKillPattern > 2) {
            throw new IllegalArgumentException(
                    "instaKillPattern must be 1 or 2: " + instaKillPattern);
        }
        if (maxAmmoPattern < 1 || maxAmmoPattern > 2) {
            throw new IllegalArgumentException(
                    "maxAmmoPattern must be 1 or 2: " + maxAmmoPattern);
        }
        if (shoppingPattern < NO_SHOPPING_SPREE || shoppingPattern > 3) {
            throw new IllegalArgumentException(
                    "shoppingPattern must be 0 (none), 1, 2 or 3: " + shoppingPattern);
        }
    }

    /** Whether this pattern schedules Shopping Spree at all. */
    public boolean hasShoppingSpree() {
        return shoppingPattern != NO_SHOPPING_SPREE;
    }
}
