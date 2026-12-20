package io.github.zombiesaa.zombie;

/**
 * Per-round stat adjustments (health / hand weapon) and the Giant rule tables.
 *
 * <p>Alien (普通僵尸) health anchors given in the tofix3 notes: Round 8 = 22,
 * Round 11 = 25, Round 15 = 30, Round 17 = 34, Round 50 = 80 HP. We use those
 * anchors and the previous value (20, the M2 placeholder) as the base,
 * stepping at each anchor round. Other kinds keep their {@link ZombieKind}
 * placeholder health (Space Grunt's "初始生命值为25" is reflected directly in
 * {@link ZombieKind#SPACE_GRUNT}; Pig Zombie R4 = 20 in
 * {@link ZombieKind#PIG_ZOMBIE}).</p>
 *
 * <p>Round-dependent hand weapons (also from tofix3) are in
 * {@link #mainHandForRound(ZombieKind, int)}: Alien switches wood axe → stone
 * axe at R8 → iron axe at R9; Space Grunt switches stone sword → iron sword at
 * R18 → diamond sword at R29.</p>
 *
 * <h2>Giant tables (user's authoritative spec, 2026-12-20 15:2x)</h2>
 * <p>Every Giant form is restored to the original Alien Arcadium values,
 * keyed by kind and round (the kinds themselves are chosen by the round's
 * {@code aa.yml} entry: R15/R20 {@code giant}, R22/R24 {@code giant_iron},
 * R30–53 {@code giant_diamond}, R54–100 {@code rainbow_giant}):</p>
 * <ul>
 *   <li><b>Base health</b> ({@link #maxHealth(ZombieKind, int)}):
 *       R15/R20 gold = 105; R22/R24 iron = 130; diamond R30 = 170, R36 = 210,
 *       R38 = 260, R42 = 400, R47 = 420; rainbow R54 = 650, R65–80 = 700,
 *       R85–90 = 750, R95 = 700, R100 = 750. Unlisted rounds step at the
 *       nearest lower anchor: gold 105, iron 130, diamond R30–35 170, R36–37
 *       210, R38–41 260, R42–46 400, R47+ 420; rainbow R54–64 650, R65–84 700,
 *       R85–94 750, R95 700, R96+ 750. (Only the rounds listed in aa.yml
 *       actually spawn a Giant, so the stepped defaults only matter for debug
 *       jumps.)</li>
 *   <li><b>Defence points</b> ({@link #defensePoints(ZombieKind)}): gold 9,
 *       iron 15, diamond 20, rainbow leather 7. {@code GameManager
 *       .applySessionArmorRules} feeds these straight into the flat 1.8
 *       formula {@code min(20, defence) / 25}: 36% / 60% / 80% / 28%. The
 *       vanilla {@code ARMOR} attribute (innate + equipment modifiers) is NOT
 *       used for Giants because the gear sums (gold 11 / iron 15 / diamond 19
 *       / leather 8 with the innate 2, or 9 / 13 / 17 / 6 without it) do not
 *       equal the original defence points.</li>
 *   <li><b>Main hand</b> ({@link #mainHandForRound(ZombieKind, int, int, int)}):
 *       the ordinary Giant kinds are empty-handed; a Rainbow Giant holds a
 *       golden sword, except R85's last Giant (wave index 5 / 30 s), R95's
 *       last two Giants (wave indices 4–5 / 26 s and 30 s) and every R90 /
 *       R100 Rainbow Giant, which hold a diamond sword. The wave index is the
 *       0-based index into the round's {@code waves} list; {@code waveAtSeconds}
 *       is that wave's {@code at} value (both are supplied by
 *       {@code ZombieManager.spawnWave} while it releases a wave).</li>
 * </ul>
 *
 * <p>R31-R60 added kinds ({@code the_old_one}, {@code mega_magma},
 * {@code mini_space_blaster}, {@code charged_creeper})
 * have no archived per-round growth data, so they keep the constant
 * {@link ZombieKind} HP and their appearance's hand item (the default branches
 * below) — documented as a known gap in {@code docs/M5_31-60回合刷怪.md}.</p>
 */
public final class ZombieRoundStats {
    private ZombieRoundStats() {
    }

    // ---------------------------------------------------------------- Giant constants

    /** Giant (gold armour, R15/R20) base health and defence points. */
    public static final double GIANT_HEALTH = 105.0;
    public static final double GIANT_DEFENSE = 9.0;
    /** Giant (iron armour, R22/R24) base health and defence points. */
    public static final double GIANT_IRON_HEALTH = 130.0;
    public static final double GIANT_IRON_DEFENSE = 15.0;
    /** Giant (diamond armour, R30–53) defence points; health steps per round below. */
    public static final double GIANT_DIAMOND_DEFENSE = 20.0;
    /** Rainbow Giant (leather armour, R54–100) defence points; health steps per round below. */
    public static final double RAINBOW_GIANT_DEFENSE = 7.0;

    /** Main-hand material ids used by the Giant table (Material names). */
    public static final String RAINBOW_GIANT_SWORD = "GOLDEN_SWORD";
    public static final String RAINBOW_GIANT_DIAMOND_SWORD = "DIAMOND_SWORD";

    /** Sentinel returned by {@link #defensePoints(ZombieKind)} for non-Giant kinds. */
    public static final double NO_GIANT_DEFENSE_TABLE = -1.0;

    /** True for the four Giant kinds (gold / iron / diamond / rainbow). */
    public static boolean isGiantKind(final ZombieKind kind) {
        return kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT;
    }

    /**
     * Original defence points for a Giant kind: 9 gold / 15 iron / 20 diamond /
     * 7 rainbow leather. Non-Giant kinds return {@link #NO_GIANT_DEFENSE_TABLE}
     * ({@code -1}) so callers keep using the {@code ARMOR} attribute for them.
     */
    public static double defensePoints(final ZombieKind kind) {
        if (kind == ZombieKind.GIANT) {
            return GIANT_DEFENSE;
        }
        if (kind == ZombieKind.GIANT_IRON) {
            return GIANT_IRON_DEFENSE;
        }
        if (kind == ZombieKind.GIANT_DIAMOND) {
            return GIANT_DIAMOND_DEFENSE;
        }
        if (kind == ZombieKind.RAINBOW_GIANT) {
            return RAINBOW_GIANT_DEFENSE;
        }
        return NO_GIANT_DEFENSE_TABLE;
    }

    // ---------------------------------------------------------------- Health

    /** Max health a regular (non-overridden) spawn of {@code kind} has at {@code roundNumber}. */
    public static double maxHealth(final ZombieKind kind, final int roundNumber) {
        if (kind == ZombieKind.ALIEN) {
            if (roundNumber >= 50) {
                return 80.0;
            }
            if (roundNumber >= 17) {
                return 34.0;
            }
            if (roundNumber >= 15) {
                return 30.0;
            }
            if (roundNumber >= 11) {
                return 25.0;
            }
            if (roundNumber >= 8) {
                return 22.0;
            }
            return 20.0;
        }
        // ---- Giant forms (authoritative per-round health table, 2026-12-20) ----
        if (kind == ZombieKind.GIANT) {
            // R15 / R20 gold-armour Giant.
            return GIANT_HEALTH;
        }
        if (kind == ZombieKind.GIANT_IRON) {
            // R22 / R24 full-iron Giant.
            return GIANT_IRON_HEALTH;
        }
        if (kind == ZombieKind.GIANT_DIAMOND) {
            // R30 170 / R36 210 / R38 260 / R42 400 / R47 420. Unlisted rounds
            // step at the nearest lower anchor (R30–35 170, R36–37 210,
            // R38–41 260, R42–46 400, R47+ 420).
            if (roundNumber >= 47) {
                return 420.0;
            }
            if (roundNumber >= 42) {
                return 400.0;
            }
            if (roundNumber >= 38) {
                return 260.0;
            }
            if (roundNumber >= 36) {
                return 210.0;
            }
            return 170.0;
        }
        if (kind == ZombieKind.RAINBOW_GIANT) {
            // R54 650; R65–80 700; R85–90 750; R95 700; R100 750. Unlisted
            // rounds step at the nearest anchor (R54–64 650, R65–84 700,
            // R85–94 750, R95 700, R96–100 750).
            if (roundNumber >= 96) {
                return 750.0;
            }
            if (roundNumber == 95) {
                return 700.0;
            }
            if (roundNumber >= 85) {
                return 750.0;
            }
            if (roundNumber >= 65) {
                return 700.0;
            }
            return 650.0;
        }
        return kind.maxHealth();
    }

    // ---------------------------------------------------------------- Main hand

    /**
     * The round-dependent melee weapon material for Alien / Space Grunt /
     * Rainbow Giant, or {@code null} to keep the appearance's own main-hand
     * item.
     *
     * <p>Alien: wood axe below R8, stone axe at R8, iron axe from R9.
     * Space Grunt: stone sword below R18, iron sword R18–28, diamond sword
     * from R29. Rainbow Giant without wave context: golden sword, except the
     * rounds where every Rainbow Giant is diamond (R86–R94 / R96–R100, i.e.
     * R90 / R100); R85 / R95 fall back to the golden default because their
     * upgrade depends on the wave. The ordinary Giant kinds return
     * {@code null}: their appearance has no hand item, so they stay
     * empty-handed.</p>
     */
    public static String mainHandForRound(final ZombieKind kind, final int roundNumber) {
        return mainHandForRound(kind, roundNumber, -1, -1);
    }

    /**
     * Wave-aware variant used at spawn time. {@code waveIndex} is the 0-based
     * index of the wave being released within the round and
     * {@code waveAtSeconds} its scheduled offset from round start (both
     * {@code -1} when there is no wave context, e.g. a debug single spawn).
     *
     * <p>Rainbow Giant: golden sword by default; diamond sword for R85's last
     * Giant (wave index 5 / 30 s), R95's last two Giants (wave indices 4–5 /
     * 26 s, 30 s), R86–R94 and R96–R100 (so every R90 and R100 Rainbow
     * Giant). With {@code -1} wave context, R85 / R95 keep the golden sword
     * default.</p>
     */
    public static String mainHandForRound(final ZombieKind kind, final int roundNumber,
                                          final int waveIndex, final int waveAtSeconds) {
        if (kind == ZombieKind.ALIEN) {
            if (roundNumber >= 9) {
                return "IRON_AXE";
            }
            if (roundNumber >= 8) {
                return "STONE_AXE";
            }
            return "WOODEN_AXE";
        }
        if (kind == ZombieKind.SPACE_GRUNT) {
            if (roundNumber >= 29) {
                return "DIAMOND_SWORD";
            }
            if (roundNumber >= 18) {
                return "IRON_SWORD";
            }
            return "STONE_SWORD";
        }
        if (kind == ZombieKind.RAINBOW_GIANT) {
            return rainbowGiantUsesDiamondSword(roundNumber, waveIndex, waveAtSeconds)
                    ? RAINBOW_GIANT_DIAMOND_SWORD : RAINBOW_GIANT_SWORD;
        }
        // GIANT / GIANT_IRON / GIANT_DIAMOND: empty-handed (no override; the
        // appearance entries carry no main-hand item either).
        return null;
    }

    /**
     * Whether a Rainbow Giant of {@code roundNumber} spawned by the wave with
     * the given 0-based {@code waveIndex} / scheduled {@code waveAtSeconds}
     * holds a diamond sword instead of the golden sword.
     *
     * <p>Spec (2026-12-20): R85 — only the last of its 3 Rainbow Giants
     * (22 s gold, 26 s gold, 30 s diamond); R90 / R100 — all six are diamond;
     * R95 — 22 s gold, 26 s and 30 s diamond. R54/R55/R58/R65/R70/R75/R80 —
     * golden sword. R86–R94 and R96–R100 default to diamond (only R90 / R100
     * actually spawn there).</p>
     */
    public static boolean rainbowGiantUsesDiamondSword(final int roundNumber,
                                                       final int waveIndex, final int waveAtSeconds) {
        if (roundNumber == 85) {
            // aa.yml R85: waves at 10, 14, 18, 22, 26, 30 s -> the Rainbow
            // Giants are waves 3/4/5 (22/26/30 s); only wave 5 is diamond.
            return waveIndex >= 5 || waveAtSeconds >= 30;
        }
        if (roundNumber == 95) {
            // aa.yml R95: Rainbow Giants at waves 3/4/5 (22/26/30 s); the last
            // two (wave index 4 and 5) are diamond.
            return waveIndex >= 4 || waveAtSeconds >= 26;
        }
        if (roundNumber > 85 && roundNumber < 95) {
            return true; // R86–R94, incl. R90 (all six diamond)
        }
        return roundNumber >= 96; // R96–R100, incl. R100 (all six diamond)
    }
}
