package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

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
 * no-round-context default (for most late kinds it is their first
 * anchor; early kinds keep a low round-1 default so R1 is not inflated).</p>
 *
 * <p><b>Iron Golem exception (user-authoritative table, 2026-12-21 18:30).</b>
 * Iron Golem HP, speed and Strength no longer interpolate. They come from an
 * 18-row per-round / per-wave carry-forward table in {@link StrengthRules}:
 * {@link #maxHealth(ZombieKind, int)} is Wave 1, while
 * {@link #maxHealth(ZombieKind, int, int, int)} takes the spawn wave context
 * (see that overload and {@link StrengthRules} for the row lookup).</p>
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
 *
 * <p><b>Movement speed (2026-12-20 task-51, xAlign staircase table).</b>
 * Spawn movement speed comes from {@link #movementSpeed(ZombieKind, int, int, int)}:
 * each value is held until the next recorded round (a staircase — never
 * interpolated). The handoff only preserves anchors, not the complete
 * per-round table; the implemented anchors and the explicitly reconstructed
 * transition rounds are documented on that method. Kinds without a speed row
 * keep their {@link ZombieKind#movementSpeed()} value [remake/pending].</p>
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
    /** Task-21 authoritative Chagluglu defence points (2.0). */
    public static final double CHAGLUGLU_DEFENSE = 2.0;
    /** Task-21 authoritative Clown defence points (8.0 leather chest/legs/boots). */
    public static final double CLOWN_DEFENSE = 8.0;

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
 * Legacy fallback outside AA. See AaDamageRules for the AA attack written to the
 * {@code ATTACK_DAMAGE} attribute. Equal to
 * {@link ZombieKind#attackDamage()} except:
 * <ul>
 *   <li>the four Giant kinds: xAlign base 50.0 with Weakness 8 →
 *       {@link #GIANT_MELEE_DAMAGE} (18.0), never raw 50;</li>
 *   <li>Iron Golem: xAlign Attack Power 0.0. Task-22 authoritative data keeps
 *       the attribute at 0.0 and drives the real 1.0–2.0 HP melee manually from
 *       {@link StrengthRules#ironGolemMeleeDamage(int, int, int)}.</li>
 * </ul>
 */
public static double effectiveAttackDamage(final ZombieKind kind) {
    if (isGiantKind(kind)) {
        return GIANT_MELEE_DAMAGE;
    }
    if (kind == ZombieKind.IRON_GOLEM) {
        return 0.0;
    }
    return kind.attackDamage();
}

    /** True for the four Giant kinds (gold / iron / diamond / rainbow). */
    public static boolean isGiantKind(final ZombieKind kind) {
        return kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT;
    }

    /**
     * Task-38: kinds that are immune to <b>gun / skill / Puncher knockback</b>.
     *
     * <ul>
     *   <li>the four Giant kinds — task-29; they also carry
     *       {@code KNOCKBACK_RESISTANCE=1.0} at spawn;</li>
     *   <li>{@link ZombieKind#THE_OLD_ONE} — task-38; <b>plugin-side only</b>:
     *       {@code RuntimeSupport.applyKnockback} early-returns and
     *       {@code damageZombieFromSession} snapshots / restores its velocity
     *       around the hit. It is deliberately <b>not</b> given
     *       {@code KNOCKBACK_RESISTANCE=1.0}, so explosions and melee knockback
     *       still move it (the source only says "resistant to gun knockback").</li>
     * </ul>
     *
     * <p>This predicate must not be used for Giant-only rules (defence
     * points, step height, follow range, heavy-chaser targeting): those keep
     * using {@link #isGiantKind(ZombieKind)}.</p>
     */
    public static boolean isGunKnockbackImmune(final ZombieKind kind) {
        return isGiantKind(kind) || kind == ZombieKind.THE_OLD_ONE;
    }

    // ---------------------------------------------------------------- Movement speed

    /**
     * [remake] Transition rounds reconstructed for endpoint-only handoff rows
     * (the authoritative full table was not available; see
     * {@link #movementSpeed(ZombieKind, int, int, int)}). They only select the
     * step; values are held, never interpolated.
     */
    private static final int EYE_HUNTER_FINAL_SPEED_ROUND = 50;
    /** Pig Zombie R16 waves alternate 0.33 / 0.32 (CSV waves 2..6). */
    private static final int PIG_ZOMBIE_ALTERNATING_SPEED_ROUND = 16;

    /**
     * Pig Zombie authoritative per-round table (user CSV
     * {@code alien_arcadium_pig_zombie_speeds.csv}, 2026-12-23): step /
     * hold-previous, never interpolated.
     *
     * <ul>
     *   <li><b>Movement_Speed</b> (base attribute; the vanilla angry modifier
     *       {@code minecraft:attacking} +0.05 applies while angry):
     *       R2 0.31, R7 0.33, R11 0.32, R17 0.32, R20 0.35, R32 0.36
     *       (R34/38/42 also 0.36). R16 alternates per wave: CSV waves 2..6 =
     *       0.33 / 0.32 / 0.33 / 0.32 / 0.33 (0-based waveIndex 1..5; wave 0
     *       defaults to 0.32).</li>
     *   <li><b>Health</b>: R2 18, R7 20, R34 30, R38 20, R42 30.</li>
     *   <li><b>Strength_Power</b> (AA-specific Strength level, NOT a vanilla
     *       Strength potion amplifier): R2 0, R11 2, R16 0, R17 2, R20 7,
     *       R32 9, R34 15, R38 9, R42 15.</li>
     * </ul>
     */
    private static final int[] PIG_ZOMBIE_SPEED_ROUNDS = {2, 7, 11, 17, 20, 32};
    private static final double[] PIG_ZOMBIE_SPEED_VALUES = {0.31, 0.33, 0.32, 0.32, 0.35, 0.36};
    private static final int[] PIG_ZOMBIE_HEALTH_ROUNDS = {2, 7, 34, 38, 42};
    private static final double[] PIG_ZOMBIE_HEALTH_VALUES = {18.0, 20.0, 30.0, 20.0, 30.0};
    private static final int[] PIG_ZOMBIE_STRENGTH_ROUNDS = {2, 11, 16, 17, 20, 32, 34, 38, 42};
    private static final double[] PIG_ZOMBIE_STRENGTH_VALUES = {0.0, 2.0, 0.0, 2.0, 7.0, 9.0, 15.0, 9.0, 15.0};

    /**
     * RIP-only half-health enrage: base MOVEMENT_SPEED +0.05 (ADD_VALUE, the
     * same +0.05 as the vanilla angry modifier). This is a base-attribute bump
     * on top of the CSV base speed, not a replacement for being angry: Pig
     * Zombies are always angry/attacking in every difficulty.
     */
    public static final double PIG_ZOMBIE_RIP_ENRAGE_BASE_SPEED_BONUS = 0.05;

    /**
     * Vanilla ZombifiedPiglin angry modifier ({@code minecraft:attacking},
     * ADD_VALUE +0.05) that the server adds automatically while the pig is
     * angry. Pig Zombies must be angry to attack in every difficulty, so
     * {@code ZombieManager} cancels this with a -0.05 compensation modifier:
     * non-RIP (and RIP above half health) move at the CSV base speed; RIP
     * at/below half health gets the +0.05 base bump only.
     */
    public static final double PIG_ZOMBIE_VANILLA_ANGRY_SPEED_MODIFIER = 0.05;

    /**
     * Worm Zombie / Baby Worm (Earthworm) <b>exact per-round movement speed</b>
     * — user-authoritative tables 2026-12-21 21:2x–21:3x ("精确的移速表" from
     * {@code lf details.txt}, then the corrected CSV
     * {@code movement speed final.csv}). Values apply from the listed round
     * onward (step, hold previous, never interpolated); rounds below the first
     * row clamp to it and rounds above the last keep it. The CSV supersedes the
     * lf-table row at R64 for the baby variant (R64 baby is 0.29 base / 0.435
     * final, not 0.45) and adds the R74 / R84 steps.
     *
     * <ul>
     *   <li><b>Worm Zombie</b> (adult; Base = Final, no modifier): R5 0.30,
     *       R28 0.31, R38 0.32, R64 0.35, R74 0.36.</li>
     *   <li><b>Baby Worm</b> / Earthworm (summon; "+50% add_multiplied_base",
     *       i.e. the vanilla {@code minecraft:baby} modifier): <b>base</b>
     *       0.28 (R5, R28) / 0.29 (R38, R64) / 0.30 (R74, R84) / 0.31 (R94);
     *       <b>final</b> 0.42 (R5-37) / 0.435 (R38-73) / 0.45 (R74-93) /
     *       0.465 (R94+). {@code ZombieManager.spawnZombieAt} writes the base
     *       (this table) and leaves the vanilla baby modifier in place, so the
     *       final attribute is the CSV's Final_Movement_Speed column.</li>
     * </ul>
     *
     * <p>The earlier 0.3450000062584877 constant (generic vanilla Baby Zombie
     * reference) is superseded by this exact table. Worm Zombie ({@link
     * ZombieKind#WORM_ZOMBIE}) keeps its own speed column; only the per-round
     * rows above apply. {@link ZombieKind#EARTHWORM}'s enum field 0.465 remains
     * only the no-round-context fallback.</p>
     */
    private static final int[] WORM_SPEED_ROUNDS = {5, 28, 38, 64, 74};
    private static final double[] WORM_SPEED_VALUES = {0.30, 0.31, 0.32, 0.35, 0.36};
    /**
     * Baby Worm / Earthworm <b>base</b> movement speed (generic.movementSpeed
     * base NBT) — user CSV 2026-12-21 21:3x: 0.28 (R5, R28) / 0.29 (R38, R64) /
     * 0.30 (R74, R84) / 0.31 (R94+). The body is a baby Zombie (applyBody →
     * setBaby()), so the vanilla {@code minecraft:baby} ADD_MULTIPLIED_BASE +50%
     * modifier applies on top and the <b>final</b> speed attribute becomes
     * 0.42 (R5-37) / 0.435 (R38-73) / 0.45 (R74-93) / 0.465 (R94+) — the CSV's
     * Final_Movement_Speed column. (The earlier 0.345 generic Baby Zombie
     * reference and the temporary "remove the baby modifier" workaround are
     * superseded by this table.)
     */
    private static final int[] BABY_WORM_BASE_SPEED_ROUNDS = {5, 38, 74, 94};
    private static final double[] BABY_WORM_BASE_SPEED_VALUES = {0.28, 0.29, 0.30, 0.31};

    /** Step (hold-previous) anchor lookup: before first = first, after last = last. */
    private static double steppedValue(final int roundNumber, final int[] rounds, final double[] values) {
        double value = values[0];
        for (int i = 0; i < rounds.length; i++) {
            if (roundNumber >= rounds[i]) {
                value = values[i];
            }
        }
        return value;
    }

    /**
     * Worm Zombie / Baby Worm (Earthworm) health — user CSV 2026-12-21 21:3x
     * (step: value applies from the Effective_Round onward until the next row):
     * Worm Zombie 17 / 28 / 35 / 100 / 100 / 110 / 130 at R5 / 28 / 38 / 64 /
     * 74 / 84 / 94; Baby Worm 8 / 15 / 18 / 25 / 30 / 35 / 50 at the same
     * rounds. Replaces the old piecewise-linear anchors (which clamped R5-63
     * to 100 / 25 HP).
     */
    private static final int[] WORM_HEALTH_ROUNDS = {5, 28, 38, 64, 74, 84, 94};
    private static final double[] WORM_HEALTH_VALUES = {17.0, 28.0, 35.0, 100.0, 100.0, 110.0, 130.0};
    private static final int[] BABY_WORM_HEALTH_ROUNDS = {5, 28, 38, 64, 74, 84, 94};
    private static final double[] BABY_WORM_HEALTH_VALUES = {8.0, 15.0, 18.0, 25.0, 30.0, 35.0, 50.0};

    /**
     * Strength Power (Alien Arcadium-specific attack-scaling level, NOT the
     * vanilla Strength potion effect) for Worm Zombie / Baby Worm — user CSV
     * 2026-12-21 21:3x (step, same rounds as the health table):
     * Worm Zombie 0 / 15 / 25 / 100 / 130 / 150 / 200 at R5 / 28 / 38 / 64 /
     * 74 / 84 / 94; Baby Worm 0 / 0 / 30 / 100 / 120 / 140 / 160.
     * Base attack damage is 3.0 and defence 8.0 for both variants.
     *
     * The AA attack budget consumes these values without applying potion effects.
     */
    private static final int[] WORM_STRENGTH_ROUNDS = {5, 28, 38, 64, 74, 84, 94};
    private static final double[] WORM_STRENGTH_VALUES = {0.0, 15.0, 25.0, 100.0, 130.0, 150.0, 200.0};
    private static final int[] BABY_WORM_STRENGTH_ROUNDS = {5, 28, 38, 64, 74, 84, 94};
    private static final double[] BABY_WORM_STRENGTH_VALUES = {0.0, 0.0, 30.0, 100.0, 120.0, 140.0, 160.0};

    /** Strength Power table for {@link ZombieKind#WORM_ZOMBIE} / {@link ZombieKind#EARTHWORM}; 0 for other kinds. */
    public static double wormStrengthPower(final ZombieKind kind, final int roundNumber) {
        if (kind == ZombieKind.WORM_ZOMBIE) {
            return steppedValue(roundNumber, WORM_STRENGTH_ROUNDS, WORM_STRENGTH_VALUES);
        }
        if (kind == ZombieKind.EARTHWORM) {
            return steppedValue(roundNumber, BABY_WORM_STRENGTH_ROUNDS, BABY_WORM_STRENGTH_VALUES);
        }
        return 0.0;
    }

    /**
     * Strength_Power (AA-specific attack-scaling Strength level, NOT a vanilla
     * Strength potion amplifier — applying it as a potion level would one-shot
     * players) for Pig Zombie, from the 2026-12-23 CSV. 0 for other kinds.
     * AaDamageRules converts the table to damage without applying a potion.
     */
    public static double pigZombieStrengthPower(final ZombieKind kind, final int roundNumber) {
        if (kind != ZombieKind.PIG_ZOMBIE) {
            return 0.0;
        }
        return steppedValue(roundNumber, PIG_ZOMBIE_STRENGTH_ROUNDS, PIG_ZOMBIE_STRENGTH_VALUES);
    }

    /**
     * Movement speed of a freshly spawned {@code kind} at {@code roundNumber}.
     * Equivalent to {@code movementSpeed(kind, roundNumber, -1, -1)}.
     */
    public static double movementSpeed(final ZombieKind kind, final int roundNumber) {
        return movementSpeed(kind, roundNumber, -1, -1);
    }

    /**
     * xAlign movement-speed staircase for task-51 (2026-12-20): values are
     * <b>held until the next anchor</b>, never interpolated. Rounds are clamped
     * to {@code >= 1}.
     *
     * <p><b>Recorded anchors (HANDOFF §45.1 task-51):</b></p>
     * <ul>
     *   <li>Alien: R1 {@code 0.25} → R50 {@code 0.38} (R1–49 hold 0.25; R50+
     *       hold 0.38).</li>
     *   <li>Eye Hunter: {@code 0.33} → {@code 0.37}. The handoff gives only the
     *       endpoints, so the step round 50 is a documented [remake]
     *       reconstruction.</li>
     *   <li>Pig Zombie (2026-12-23 user CSV): step table R2 0.31, R7 0.33,
     *       R11 0.32, R17 0.32, R20 0.35, R32+ 0.36. R16 waves alternate
     *       {@code 0.32} (even 0-based {@code waveIndex}, starting with wave 0)
     *       and {@code 0.33} (odd waveIndex) — CSV waves 2..6 = 0.33/0.32/
     *       0.33/0.32/0.33. With no wave index, {@code waveAtSeconds} maps
     *       onto the R16 schedule (10/16/22/27/33/38 s); with neither, wave 0
     *       (0.32) is assumed.</li>
     *   <li>Giant (all four kinds): its own vanilla Giant base {@code 0.5}
     *       ({@code Giant#createAttributes}); NOT the zombie staircase and no
     *       per-round step (2026-12-22 user).</li>
     *   <li>Ghast {@code 0.70}; The Old One {@code 0.495}; Mega Blob
     *       {@code 0.70}; Mega Magma {@code 0.42}; World Ender {@code 0.25} —
     *       constant rows at every round. Blaze uses vanilla {@code 0.23}
     *       (2026-12-22, replacing the old 0.70).</li>
     *   <li>Da Bomb: 2026-12-22 user — same per-round base speed as
     *       {@link ZombieKind#EARTHWORM} (and the same baby +50% final speed),
     *       replacing the old {@code 0.45} → {@code 0.495} row.</li>
     *   <li>Iron Golem: authoritative per-round / per-wave carry-forward table
     *       (user 2026-12-21 18:30) resolved by
     *       {@link StrengthRules#ironGolemSpeed(int, int, int)}: R20 W2
     *       {@code 0.35}, R31 W2 {@code 0.36}, R41 W1 {@code 0.35}, R41 W2
     *       {@code 0.36}, R46 {@code 0.36}, R54 {@code 0.37}, R68 {@code 0.37};
     *       no interpolation. Wave rules match HP / Strength (0-based waveIndex,
     *       waveAtSeconds fallback, otherwise Wave 1); see {@link StrengthRules}.</li>
     *   <li>Worm Zombie / Baby Worm (2026-12-21 exact speed table + CSV):
     *       Worm Zombie speed 0.30 (R5-27) / 0.31 (R28-37) / 0.32 (R38-63) /
     *       0.35 (R64-73) / 0.36 (R74+); Baby Worm base speed 0.28 (R5-37) /
     *       0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+) and, with the vanilla
     *       baby +50% modifier, final 0.42 / 0.435 / 0.45 / 0.465. Worm health
     *       and Baby Worm health/Strength Power follow the same user CSV
     *       (stepped); the generic 0.345 baby-zombie reference is superseded.</li>
     * </ul>
     *
     * <p>All other kinds keep {@link ZombieKind#movementSpeed()}
     * [remake/pending full table].</p>
     *
     * @param waveIndex      0-based wave index within the round (same convention
     *                       as {@link #mainHandForRound(ZombieKind, int, int, int)}),
     *                       or {@code -1} when there is no wave context
     * @param waveAtSeconds  scheduled wave offset from round start, or {@code -1};
     *                       fallback when {@code waveIndex < 0} (Pig Zombie R16
     *                       waves and the Iron Golem authoritative table)
     */
    public static double movementSpeed(final ZombieKind kind, final int roundNumber,
                                       final int waveIndex, final int waveAtSeconds) {
        final int round = Math.max(1, roundNumber);
        switch (kind) {
            case ALIEN:
                return round >= 50 ? 0.38 : 0.25;
            case EYE_HUNTER:
                return round >= EYE_HUNTER_FINAL_SPEED_ROUND ? 0.37 : 0.33;
            case PIG_ZOMBIE:
                if (round == PIG_ZOMBIE_ALTERNATING_SPEED_ROUND) {
                    final int wave = pigZombieRound16Wave(waveIndex, waveAtSeconds);
                    return (wave & 1) == 0 ? 0.32 : 0.33;
                }
                return steppedValue(round, PIG_ZOMBIE_SPEED_ROUNDS, PIG_ZOMBIE_SPEED_VALUES);
            case GHAST:
                return 0.70;
            case THE_OLD_ONE:
                return 0.495;
            case DA_BOMB:
                // 2026-12-22 user: reuse Earthworm's speed - the attribute is
                // the baby-worm base speed, and the shared baby-zombie +50%
                // modifier then gives Da Bomb the same slower final speed as
                // Earthworm (0.42..0.465 by round).
                return movementSpeed(ZombieKind.EARTHWORM, round, waveIndex, waveAtSeconds);
            case MEGA_BLOB:
                return 0.70;
            case MEGA_MAGMA:
                return 0.42;
            case WORLD_ENDER:
                return 0.25;
            case CHAGLUGLU:
                // Task-21: 0.37→0.38→0.39 (step rounds aligned to HP anchors
                // R19/R40/R49; the user gave the sequence only — documented).
                return StrengthRules.chaglugluSpeed(round);
            case CLOWN:
                // Task-21: 0.35→0.36 (step round R45 documented assumption).
                return StrengthRules.clownSpeed(round);
            case IRON_GOLEM:
                // User-authoritative per-round/per-wave carry-forward table
                // (2026-12-21 18:30); see StrengthRules#ironGolemSpeed.
                return StrengthRules.ironGolemSpeed(round, waveIndex, waveAtSeconds);
            case BLAZE:
                // 2026-12-22 user: 0.70 was >3x the vanilla Blaze MOVEMENT_SPEED
                // (0.23) and made it rush the player as soon as it left the
                // window. Use the vanilla attribute; its own hover MoveControl
                // and normal chase speed then apply both before and after
                // breaking out of the window.
                return 0.23;
            case GIANT:
            case GIANT_IRON:
            case GIANT_DIAMOND:
            case RAINBOW_GIANT:
                // 2026-12-22 user: a Giant is not a Zombie and does not inherit
                // the zombie speed staircase; it keeps its own vanilla Giant
                // base MOVEMENT_SPEED 0.5 (Giant#createAttributes).
                return HeavyMobRules.GIANT_VANILLA_MOVEMENT_SPEED;
            case WORM_ZOMBIE:
                // 2026-12-21 21:2x exact speed table: 0.30 (R5-27) / 0.31
                // (R28-37) / 0.32 (R38-63) / 0.35 (R64-73) / 0.36 (R74+).
                return steppedValue(round, WORM_SPEED_ROUNDS, WORM_SPEED_VALUES);
            case EARTHWORM:
                // 2026-12-21 21:3x user CSV: Baby Worm BASE speed 0.28 (R5-37) /
                // 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+); the vanilla baby
                // body adds the +50% `minecraft:baby` modifier -> final 0.42 /
                // 0.435 / 0.45 / 0.465 (CSV Final_Movement_Speed column).
                return steppedValue(round, BABY_WORM_BASE_SPEED_ROUNDS, BABY_WORM_BASE_SPEED_VALUES);
            default:
                // Every kind without a speed anchor keeps its ZombieKind value.
                return kind.movementSpeed();
        }
    }

    /**
     * Resolves Pig Zombie's R16 wave index for the 0.32/0.33 alternation.
     * The R16 wave schedule in {@code aa.yml} is 10/16/22/27/33/38 s.
     */
    private static int pigZombieRound16Wave(final int waveIndex, final int waveAtSeconds) {
        if (waveIndex >= 0) {
            return waveIndex;
        }
        if (waveAtSeconds < 0) {
            return 0;
        }
        if (waveAtSeconds >= 38) {
            return 5;
        }
        if (waveAtSeconds >= 33) {
            return 4;
        }
        if (waveAtSeconds >= 27) {
            return 3;
        }
        if (waveAtSeconds >= 22) {
            return 2;
        }
        if (waveAtSeconds >= 16) {
            return 1;
        }
        return 0;
    }

    /**
     * Kinds that stay fixed in place (task-51): Ghast (hovering statue),
     * Mega Blob (arena-centre stage-1 king) and World Ender (R101 stationary
     * wipe boss). {@code ZombieManager} disables their AI/target/navigation/
     * board-breaking (and the cube walk driver for Mega Blob); their health,
     * armour, hit-taking, death handling and special schedulers remain active.
     * <b>Task-21:</b> Blaze was removed from this set — it behaves like a
     * vanilla Blaze (AI / movement / hover) and walks itself out of a window.
     */
    public static boolean isStationaryKind(final ZombieKind kind) {
        return kind == ZombieKind.GHAST
                || kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.WORLD_ENDER;
    }

    /**
     * Permanent fire immunity (task-36): Pig Zombie and the ordinary Magma
     * Blob family. {@link ZombieKind#MAGMA_BLOB} covers ordinary growing Magma
     * Blobs, the fixed small Magma Cubes summoned by Molten Zombie (flagged in
     * {@code ZombieManager.fixedMagmaCubes}) and Mega Magma chain children
     * (same kind); the {@code MEGA_MAGMA} king is left to task-40's scope.
     *
     * <p>Fire immunity means flamethrower/attack ignition is refused, fire
     * ticks are cleared instead of burning, and FIRE / FIRE_TICK / LAVA /
     * HOT_FLOOR / CAMPFIRE damage is cancelled. Direct gun / melee / generic
     * impact damage still applies normally. Pure JDK rule, shared by
     * {@code GameManager} and {@code ZombieManager}.</p>
     */
    public static boolean isFireImmune(final ZombieKind kind) {
        return kind == ZombieKind.PIG_ZOMBIE || kind == ZombieKind.MAGMA_BLOB;
    }

    /**
     * Original defence points for a kind. Giants: 9 gold / 15 iron / 20 diamond
     * / 7 rainbow leather. Task-21 adds the user-supplied Chagluglu 2.0 and
     * Clown 8.0 (their armour gear does not equal those points, so the flat 1.8
     * formula must read this table instead of the ARMOR attribute). Every other
     * kind returns {@link #NO_GIANT_DEFENSE_TABLE} ({@code -1}) so callers keep
     * using the {@code ARMOR} attribute.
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
        if (kind == ZombieKind.CHAGLUGLU) {
            return CHAGLUGLU_DEFENSE;
        }
        if (kind == ZombieKind.CLOWN) {
            return CLOWN_DEFENSE;
        }
        return NO_GIANT_DEFENSE_TABLE;
    }

    // ---------------------------------------------------------------- Health

    /**
     * Max health a regular (non-overridden) spawn of {@code kind} has at
     * {@code roundNumber}, with no wave context. Equivalent to
     * {@code maxHealth(kind, roundNumber, -1, -1)} (Iron Golem → Wave 1).
     */
    public static double maxHealth(final ZombieKind kind, final int roundNumber) {
        return maxHealth(kind, roundNumber, -1, -1);
    }

    /**
     * Max health a regular (non-overridden) spawn of {@code kind} has at
     * {@code roundNumber}, with the spawn wave context.
     *
     * <p><b>Iron Golem (user-authoritative table, 2026-12-21 18:30).</b> Iron
     * Golem HP is a discrete 18-row per-round / per-wave carry-forward table in
     * {@link StrengthRules#ironGolemHealth(int, int, int)} — no interpolation:
     * the last row not later than {@code (round, wave)} applies. R20 W2 150,
     * R31 W2 175 (W3 carries 175), R41 W1 150 / W2 200 (W3 carries 200),
     * R46 250, R47 W1–W2 250 / W3 200, R48–R51 250, R52 W1–W2 250 / W3 200,
     * R53 250, R54 300, R68 400, R78 400; rounds 1–19 → 150, rounds 101+ →
     * 400. Wave context: 0-based {@code waveIndex} (or {@code waveAtSeconds}
     * when {@code waveIndex < 0}); neither → Wave 1. Every other kind ignores
     * the wave parameters and equals {@code maxHealth(kind, roundNumber)}.</p>
     *
     * <p><b>Interpolation rule for all other kinds (2026-12-20 xAlign anchors).</b> The anchor
     * values below are exact at their rounds. Between two anchors the value is
     * linearly interpolated. Below the first anchor it is linearly
     * interpolated from {@link ZombieKind#maxHealth()} at round 1 (so early
     * kinds keep a low R1 value and ramp up). After the last anchor the last
     * value holds. Rounds are clamped to {@code >= 1}. Kinds with no xAlign
     * row (Space Grunt) and the four Giants keep their previous constant /
     * per-round tables.</p>
     *
     * <p>Anchor summary: Eye Hunter R51 100 / R79 130; Pig Zombie (2026-12-23
     * CSV step table) R2 18 / R7 20 / R34 30 / R38 20 / R42 30;
     * Worm Zombie R64 100 / R84 110 / R94 130; Earthworm R64 25 / R84 35 /
     * R94 50; Space Blaster R49 50 / R55 100; Rainbow Zombie R49 40; Slime
     * Blob R47 150; Sentinel R45 40 / R65 80 / R75 100 / R85 110 / R95 120;
 * Clown R13 40 / R20 45 / R29 55 / R45 75 / R53 83 / R69 105 / R82 110 /
 * R92 115 (task-21 authoritative); Ghast R40 170 / R45 210;
     * Chagluglu R19 20 / R27 30 / R40 40 / R49 50 (task-21);
     * Iron Golem: see the authoritative per-round / per-wave table above
     * (replaces the old interpolated R31 150 / R41 175 / R46 200 / R54 250 /
     * R68 300 / R78 400 anchors);
     * Magma Blob R47 250 / R81 260 / R91 270; The Old One R40 250 / R64 650 /
     * R102 900 (paper variant); Charged Creeper R48 90 / R83 110 / R93 120;
     * Mini Space Blaster R60 250; Zombie Wolf R61 200 / R71 230 / R81 240 /
     * R91 250; Blaze R64 80; Molten Zombie R65 120 / R75 140 / R85 150 /
     * R95 160; Fire Lord R65 120 / R85 150 / R95 160; Da Bomb R66 50 / R86 75 /
     * R96 100; Guardian Zombie R89 100 / R99 120; Mega Blob 900 / Mega Magma
     * 900; World Ender R101 500.</p>
     *
     * <p><b>Blob caveat (task-37):</b> {@code blob} / {@code magma_blob}
     * normally spawn through the growing-cube path, which uses the size-stage
     * table in {@link CubeSplitRules#growthHealth(ZombieKind, int)}: Size 0
     * → Slime cap Size 8 / 150 HP (xAlign R47 anchor) and Magma cap Size 9 /
     * 250 HP (same anchor; base 50 at R26+). The round anchors above (incl.
     * Magma R81/R91 260/270) therefore only apply to a non-growth debug /
     * round-table probe until growth HP is made round-aware separately.</p>
     *
     * @param waveIndex      0-based wave index within the round, or {@code -1}
     *                       when there is no wave context
     * @param waveAtSeconds  scheduled wave offset from round start, or
     *                       {@code -1}; fallback when {@code waveIndex < 0}
     */
    public static double maxHealth(final ZombieKind kind, final int roundNumber,
                                   final int waveIndex, final int waveAtSeconds) {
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
                // 2026-12-23 user CSV (alien_arcadium_pig_zombie_speeds.csv):
                // exact step table, not interpolated.
                return steppedValue(roundNumber, PIG_ZOMBIE_HEALTH_ROUNDS, PIG_ZOMBIE_HEALTH_VALUES);
            case WORM_ZOMBIE:
                // 2026-12-21 21:3x user CSV: 17/28/35/100/100/110/130 HP at
                // R5/28/38/64/74/84/94 (step, hold previous — no interpolation).
                return steppedValue(roundNumber, WORM_HEALTH_ROUNDS, WORM_HEALTH_VALUES);
            case EARTHWORM:
                // 2026-12-21 21:3x user CSV: 8/15/18/25/30/35/50 HP at the same
                // rounds (step).
                return steppedValue(roundNumber, BABY_WORM_HEALTH_ROUNDS, BABY_WORM_HEALTH_VALUES);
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
                // Task-21 authoritative sequence 40→45→55→75→83→105→110→115
                // at the eight Strength anchor rounds (interpolated/clamped).
                return StrengthRules.clownHealth(roundNumber);
            case GHAST:
                return anchoredHealth(kind, roundNumber, 40, 170.0, 45, 210.0);
            case CHAGLUGLU:
                // Task-21 authoritative 20→30→40→50 at R19/R27/R40/R49.
                return StrengthRules.chaglugluHealth(roundNumber);
            case IRON_GOLEM:
                // User-authoritative 18-row per-round/per-wave carry-forward
                // table (2026-12-21 18:30); no interpolation.
                return StrengthRules.ironGolemHealth(roundNumber, waveIndex, waveAtSeconds);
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
                return anchoredHealth(kind, roundNumber, 101, EndgameRules.WORLD_ENDER_HEALTH);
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
