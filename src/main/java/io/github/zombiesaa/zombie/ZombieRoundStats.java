package io.github.zombiesaa.zombie;

/**
 * Per-round stat adjustments (health) plus the Giant rule tables.
 *
 * <p><b>2026-12-20 xAlign authoritative HP table.</b> The user supplied the
 * late-game (R40+) "关键回合与 HP" table for every Alien Arcadium zombie
 * family. Each kind's anchors are stored in {@link #maxHealth(ZombieKind, int)}
 * and interpolated with one documented rule (see that method): exact at an
 * anchor, linear between anchors, linear from the kind's round-1
 * {@link ZombieKind#maxHealth()} to the first anchor, and held after the last
 * anchor. {@link ZombieKind#maxHealth()} therefore only remains the
 * no-round-context / self-test default (for most late kinds it is their first
 * anchor; early kinds keep a low round-1 default so R1 is not inflated).</p>
 *
 * <p>Alien (普通僵尸, kind id {@code alien}) keeps the older tofix3 anchors:
 * Round 8 = 22, Round 11 = 25, Round 15 = 30, Round 17 = 34, Round 50 = 80 HP,
 * stepping at each anchor round. Space Grunt is not in the xAlign table and
 * keeps its constant {@link ZombieKind#SPACE_GRUNT} health ("初始生命值为25").</p>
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
 * <p>The R31-R60 additions now follow the 2026-12-20 xAlign anchors
 * ({@code the_old_one} R40 250 / R64 650 / R102 900, {@code mega_magma} 900,
 * {@code mini_space_blaster} R60 250, {@code charged_creeper} R48 90 /
 * R83 110 / R93 120). Their appearance's hand item is unchanged.</p>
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

    // ---------------------------------------------------- Attack / Weakness (2026-12-20)

    /** xAlign table: every Giant form's base Attack Power is 50.0. */
    public static final double GIANT_BASE_ATTACK = 50.0;
    /** xAlign table: Giant carries the custom Weakness status level 8 (not 8 flat damage). */
    public static final int GIANT_WEAKNESS_LEVEL = 8;
    /** Vanilla Weakness: each level subtracts 4.0 melee attack damage. */
    public static final double WEAKNESS_DAMAGE_PER_LEVEL = 4.0;
    /**
     * Effective Giant melee damage after the Weakness 8 reduction:
     * {@code 50.0 - 8 * 4.0 = 18.0}. This is the number actually passed to
     * {@code target.damage(...)}; player armour / perks reduce it further.
     */
    public static final double GIANT_MELEE_DAMAGE = GIANT_BASE_ATTACK
            - GIANT_WEAKNESS_LEVEL * WEAKNESS_DAMAGE_PER_LEVEL;

    /**
     * [remake] Independent Iron Golem melee damage. The xAlign table gives
     * Iron Golem Attack Power 0.0 ("高血量，近战判定特殊" — not a base melee
     * attacker), but the vanilla Iron Golem {@code MeleeAttackGoal} still
     * fights through {@code ATTACK_DAMAGE}; keeping the old playable 8.0 as an
     * independent value prevents the golem from becoming harmless, exactly
     * like the Slime/Magma manual melee constants in
     * {@link CubeSplitRules#meleeAttackDamage(ZombieKind)}.
     */
    public static final double IRON_GOLEM_MELEE_DAMAGE = 8.0;

    /**
     * Attack damage actually applied by a kind's melee path / written to the
     * {@code ATTACK_DAMAGE} attribute. Equal to
     * {@link ZombieKind#attackDamage()} except:
     * <ul>
     *   <li>the four Giant kinds: xAlign base 50.0 with Weakness 8 →
     *       {@link #GIANT_MELEE_DAMAGE} (18.0), never raw 50;</li>
     *   <li>Iron Golem: xAlign Attack Power 0.0 but its vanilla melee keeps
     *       {@link #IRON_GOLEM_MELEE_DAMAGE} (8.0) so it stays dangerous.</li>
     * </ul>
     */
    public static double effectiveAttackDamage(final ZombieKind kind) {
        if (isGiantKind(kind)) {
            return GIANT_MELEE_DAMAGE;
        }
        if (kind == ZombieKind.IRON_GOLEM) {
            return IRON_GOLEM_MELEE_DAMAGE;
        }
        return kind.attackDamage();
    }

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

    /**
     * Max health a regular (non-overridden) spawn of {@code kind} has at
     * {@code roundNumber}.
     *
     * <p><b>Interpolation rule (2026-12-20 xAlign anchors).</b> The anchor
     * values below are exact at their rounds. Between two anchors the value is
     * linearly interpolated. Below the first anchor it is linearly
     * interpolated from {@link ZombieKind#maxHealth()} at round 1 (so early
     * kinds keep a low R1 value and ramp up). After the last anchor the last
     * value holds. Rounds are clamped to {@code >= 1}. Kinds with no xAlign
     * row (Space Grunt) and the four Giants keep their previous constant /
     * per-round tables.</p>
     *
     * <p>Anchor summary: Eye Hunter R51 100 / R79 130; Pig Zombie R42 30;
     * Worm Zombie R64 100 / R84 110 / R94 130; Earthworm R64 25 / R84 35 /
     * R94 50; Space Blaster R49 50 / R55 100; Rainbow Zombie R49 40; Slime
     * Blob R47 150; Sentinel R45 40 / R65 80 / R75 100 / R85 110 / R95 120;
     * Clown R45 75 / R69 105 / R82 110 / R92 115; Ghast R40 170 / R45 210;
     * Chagluglu R40 40 / R49 50; Iron Golem R46 250 / R54 300 / R68 400;
     * Magma Blob R47 250 / R81 260 / R91 270; The Old One R40 250 / R64 650 /
     * R102 900 (paper variant); Charged Creeper R48 90 / R83 110 / R93 120;
     * Mini Space Blaster R60 250; Zombie Wolf R61 200 / R71 230 / R81 240 /
     * R91 250; Blaze R64 80; Molten Zombie R65 120 / R75 140 / R85 150 /
     * R95 160; Fire Lord R65 120 / R85 150 / R95 160; Da Bomb R66 50 / R86 75 /
     * R96 100; Guardian Zombie R89 100 / R99 120; Mega Blob 900 / Mega Magma
     * 900; World Ender R101 500.</p>
     *
     * <p><b>Blob caveat:</b> {@code blob} / {@code magma_blob} normally spawn
     * through the growing-cube path, which uses the 2026-12-20 WorldTools
     * capture health (full Size 9 = 140 / 206 HP, see
     * {@link CubeSplitRules#growthHealth(ZombieKind, int)}) instead of this
     * round table. The anchors above therefore only apply to a non-growth
     * spawn (debug / round-table probe).</p>
     */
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
        // ---- 2026-12-20 xAlign authoritative per-round anchors ----
        switch (kind) {
            case EYE_HUNTER:
                return anchoredHealth(kind, roundNumber, 51, 100.0, 79, 130.0);
            case PIG_ZOMBIE:
                return anchoredHealth(kind, roundNumber, 42, 30.0);
            case WORM_ZOMBIE:
                return anchoredHealth(kind, roundNumber, 64, 100.0, 84, 110.0, 94, 130.0);
            case EARTHWORM:
                return anchoredHealth(kind, roundNumber, 64, 25.0, 84, 35.0, 94, 50.0);
            case SPACE_BLASTER:
                return anchoredHealth(kind, roundNumber, 49, 50.0, 55, 100.0);
            case RAINBOW_ZOMBIE:
                return anchoredHealth(kind, roundNumber, 49, 40.0);
            case BLOB:
                return anchoredHealth(kind, roundNumber, 47, 150.0);
            case SENTINEL:
                return anchoredHealth(kind, roundNumber, 45, 40.0, 65, 80.0, 75, 100.0,
                        85, 110.0, 95, 120.0);
            case CLOWN:
                return anchoredHealth(kind, roundNumber, 45, 75.0, 69, 105.0, 82, 110.0,
                        92, 115.0);
            case GHAST:
                return anchoredHealth(kind, roundNumber, 40, 170.0, 45, 210.0);
            case CHAGLUGLU:
                return anchoredHealth(kind, roundNumber, 40, 40.0, 49, 50.0);
            case IRON_GOLEM:
                return anchoredHealth(kind, roundNumber, 46, 250.0, 54, 300.0, 68, 400.0);
            case MAGMA_BLOB:
                return anchoredHealth(kind, roundNumber, 47, 250.0, 81, 260.0, 91, 270.0);
            case THE_OLD_ONE:
                return anchoredHealth(kind, roundNumber, 40, 250.0, 64, 650.0, 102, 900.0);
            case CHARGED_CREEPER:
                return anchoredHealth(kind, roundNumber, 48, 90.0, 83, 110.0, 93, 120.0);
            case MINI_SPACE_BLASTER:
                return anchoredHealth(kind, roundNumber, 60, 250.0);
            case ZOMBIE_WOLF:
                return anchoredHealth(kind, roundNumber, 61, 200.0, 71, 230.0, 81, 240.0,
                        91, 250.0);
            case BLAZE:
                return anchoredHealth(kind, roundNumber, 64, 80.0);
            case MOLTEN_ZOMBIE:
                return anchoredHealth(kind, roundNumber, 65, 120.0, 75, 140.0, 85, 150.0,
                        95, 160.0);
            case FIRE_LORD:
                return anchoredHealth(kind, roundNumber, 65, 120.0, 85, 150.0, 95, 160.0);
            case DA_BOMB:
                return anchoredHealth(kind, roundNumber, 66, 50.0, 86, 75.0, 96, 100.0);
            case GUARDIAN_ZOMBIE:
                return anchoredHealth(kind, roundNumber, 89, 100.0, 99, 120.0);
            case MEGA_BLOB:
                return anchoredHealth(kind, roundNumber, 25, 900.0);
            case MEGA_MAGMA:
                return anchoredHealth(kind, roundNumber, 35, 900.0);
            case WORLD_ENDER:
                return anchoredHealth(kind, roundNumber, 101, 500.0);
            default:
                return kind.maxHealth();
        }
    }

    /**
     * Piecewise-linear anchor evaluation used by {@link #maxHealth}.
     *
     * @param anchors alternating {@code round, HP} pairs (at least one pair,
     *                strictly increasing rounds)
     */
    private static double anchoredHealth(final ZombieKind kind, final int roundNumber,
                                         final double... anchors) {
        final int round = Math.max(1, roundNumber);
        final int firstRound = (int) anchors[0];
        final double firstHp = anchors[1];
        if (round <= firstRound) {
            if (firstRound <= 1) {
                return firstHp;
            }
            final double t = (double) (round - 1) / (firstRound - 1);
            return kind.maxHealth() + (firstHp - kind.maxHealth()) * t;
        }
        for (int i = 2; i < anchors.length; i += 2) {
            final int prevRound = (int) anchors[i - 2];
            final double prevHp = anchors[i - 1];
            final int nextRound = (int) anchors[i];
            final double nextHp = anchors[i + 1];
            if (round < nextRound) {
                final double t = (double) (round - prevRound) / (nextRound - prevRound);
                return prevHp + (nextHp - prevHp) * t;
            }
        }
        return anchors[anchors.length - 1];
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
