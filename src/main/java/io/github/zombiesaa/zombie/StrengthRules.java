package io.github.zombiesaa.zombie;

/**
 * Authoritative Strength / skill-damage tables for Chagluglu, Clown, Blaze and
 * Iron Golem (user 2026-12-21 11:05, complete chat log in
 * {@code out/_feedback_2026-12-21/zzz.txt}). Pure JDK.
 *
 * <h2>Interpolation contract</h2>
 * <p>Round anchors are <b>exact</b> at their rounds. Between two anchors the
 * value is <b>piecewise linear</b>; below the first anchor it is clamped to the
 * first value; above the last anchor it is clamped to the last value. Rounds
 * are clamped to {@code >= 1}. Wave-sensitive rows (Iron Golem R41 W2) resolve
 * the wave before interpolation.</p>
 *
 * <h2>Sources</h2>
 * <ul>
 *   <li><b>Chagluglu</b>: Attack Power 3.0 (all rounds), Strength anchors
 *       R19 50 / R27 80 / R40 110 / R49 150, defence 2.0, HP 20→30→40→50,
 *       speed 0.37→0.38→0.39. Ink damage = {@code 3.0 × (1 + Strength/35)}
 *       (7.3 / 9.9 / 12.4 / 15.9 HP), CD 6.0 s, range 8.0 blocks with LOS,
 *       blindness 0.4–0.7 s (real range, see
 *       {@link SpecialMobRules#chaglugluInkBlindnessTicks(java.util.Random)}).</li>
 *   <li><b>Clown</b>: Attack Power 3.0, no melee; Strength anchors R13 10 /
 *       R20 20 / R29 35 / R45 45 / R53 47 / R69 53 / R82 56 / R92 60;
 *       defence 8.0; HP 40→45→55→75→83→105→110→115; speed 0.35→0.36.
 *       Juggling-ball centre damage = {@code 3.0 × (1 + Strength/20)}
 *       (4.5 / 8.25 / 10.05 / 12.0 HP), radius 3.5, falloff
 *       {@code max × max(0.3, 1 − d/3.5)}, throw CD 3.5 s (0.5 s wind-up),
 *       range 14.0 / minimum 2.0.</li>
 *   <li><b>Blaze</b>: Attack Power 6.0, fixed Strength 250 (8-bit signed
 *       overflow in the NBT, parsed as a high multiplier). Fireball direct hit
 *       {@code 6.0 × (1 + 250/125) = 18.0 HP}; volley 3 shots, 0.3 s apart,
 *       5.0 s round CD, ±12° spread, 24.0 block range; ground fire 4.0 s
 *       (real Fire blocks, extinguished at the end) with 2.0 HP/s
 *       (1.0 HP per 0.5 s) burn.</li>
 *   <li><b>Iron Golem</b>: Attack Power 0.0, Follow Range 16.0, Strength
 *       anchors R31 80 / R41 W2 120 / R46 150 / R54 200 / R68 44 / R78 144;
 *       HP 150→175→200→250→300→400; speed 0.35→0.36→0.37; defence 0.0.
 *       Melee damage {@code max(1.0, Strength/100)} = 1.0–2.0 HP; knockback
 *       Vy 0.8 / Vxz 0.4 blocks per tick (vanilla hit base 0.4 + Iron Golem
 *       motionY 0.4; horizontal is the ordinary melee value, not amplified);
 *       aggro range 16.0, melee range 2.2, attack CD 1.5 s.</li>
 * </ul>
 *
 * <p><b>Documented assumptions (rounds not provided by the user):</b> the
 * multi-step speed rows only give the value sequence, not the step rounds. The
 * steps are aligned to recorded HP/Strength anchor rounds: Chagluglu speed
 * R19 0.37 → R40 0.38 → R49 0.39; Clown R13 0.35 → R45 0.36; Iron Golem
 * R31 0.35 → R46 0.36 → R68 0.37. Iron Golem R41 W2 strength 120 is applied to
 * every R41 wave because the wave-2 record is the only R41 anchor available.
 * Iron Golem HP uses the new six-value sequence at the appearing rounds
 * R31/R41/R46/R54/R68/R78, which supersedes the older partial xAlign anchors
 * R46 250 / R54 300 / R68 400 (conflict flagged in the task report).</p>
 */
public final class StrengthRules {
    /** Chagluglu ink damage damping constant K (user formula): 35. */
    public static final double CHAGLUGLU_STRENGTH_DIVISOR = 35.0;
    /** Clown juggling-ball damage damping constant K (user formula): 20. */
    public static final double CLOWN_STRENGTH_DIVISOR = 20.0;
    /** Blaze fixed Strength from the NBT (signed-overflow 250). */
    public static final double BLAZE_STRENGTH = 250.0;
    /** Blaze fireball damage damping constant K (user formula): 125. */
    public static final double BLAZE_STRENGTH_DIVISOR = 125.0;
    /** Attack Power values (all fixed across rounds). */
    public static final double CHAGLUGLU_ATTACK_POWER = 3.0;
    public static final double CLOWN_ATTACK_POWER = 3.0;
    public static final double BLAZE_ATTACK_POWER = 6.0;
    /** Iron Golem melee floor (Attack Power 0.0 + Strength scaling). */
    public static final double IRON_GOLEM_MIN_MELEE_DAMAGE = 1.0;
    /** Clown ball radius (blocks). */
    public static final double CLOWN_BALL_RADIUS = 3.5;
    /** Clown ball minimum retained damage fraction at the edge (30%). */
    public static final double CLOWN_BALL_MIN_FRACTION = 0.3;

    // ------------------------------------------------------------- anchors
    private static final int[] CHAGLUGLU_STRENGTH_ROUNDS = {19, 27, 40, 49};
    private static final double[] CHAGLUGLU_STRENGTH_VALUES = {50.0, 80.0, 110.0, 150.0};
    private static final int[] CHAGLUGLU_HEALTH_ROUNDS = {19, 27, 40, 49};
    private static final double[] CHAGLUGLU_HEALTH_VALUES = {20.0, 30.0, 40.0, 50.0};
    private static final int[] CHAGLUGLU_SPEED_ROUNDS = {19, 40, 49};
    private static final double[] CHAGLUGLU_SPEED_VALUES = {0.37, 0.38, 0.39};

    private static final int[] CLOWN_STRENGTH_ROUNDS = {13, 20, 29, 45, 53, 69, 82, 92};
    private static final double[] CLOWN_STRENGTH_VALUES = {10.0, 20.0, 35.0, 45.0, 47.0, 53.0, 56.0, 60.0};
    private static final int[] CLOWN_HEALTH_ROUNDS = {13, 20, 29, 45, 53, 69, 82, 92};
    private static final double[] CLOWN_HEALTH_VALUES = {40.0, 45.0, 55.0, 75.0, 83.0, 105.0, 110.0, 115.0};
    private static final int[] CLOWN_SPEED_ROUNDS = {13, 45};
    private static final double[] CLOWN_SPEED_VALUES = {0.35, 0.36};

    private static final int[] IRON_GOLEM_STRENGTH_ROUNDS = {31, 41, 46, 54, 68, 78};
    private static final double[] IRON_GOLEM_STRENGTH_VALUES = {80.0, 120.0, 150.0, 200.0, 44.0, 144.0};
    private static final int[] IRON_GOLEM_HEALTH_ROUNDS = {31, 41, 46, 54, 68, 78};
    private static final double[] IRON_GOLEM_HEALTH_VALUES = {150.0, 175.0, 200.0, 250.0, 300.0, 400.0};
    private static final int[] IRON_GOLEM_SPEED_ROUNDS = {31, 46, 68};
    private static final double[] IRON_GOLEM_SPEED_VALUES = {0.35, 0.36, 0.37};

    private StrengthRules() {
    }

    /**
     * Piecewise-linear anchored value: exact at anchors, linear in between,
     * clamped to the first value below it and to the last value above it.
     * {@code rounds} must be strictly increasing and the same length as
     * {@code values}.
     */
    public static double anchored(final int roundNumber, final int[] rounds, final double[] values) {
        if (rounds == null || values == null || rounds.length == 0 || rounds.length != values.length) {
            throw new IllegalArgumentException("anchors must be non-empty with equal lengths");
        }
        final int round = Math.max(1, roundNumber);
        if (round <= rounds[0]) {
            return values[0];
        }
        for (int i = 1; i < rounds.length; i++) {
            if (round < rounds[i]) {
                final int previousRound = rounds[i - 1];
                final int nextRound = rounds[i];
                final double t = (double) (round - previousRound) / (nextRound - previousRound);
                return values[i - 1] + (values[i] - values[i - 1]) * t;
            }
        }
        return values[values.length - 1];
    }

    // -------------------------------------------------------- Chagluglu
    /** Chagluglu Strength at {@code roundNumber}. */
    public static double chaglugluStrength(final int roundNumber) {
        return anchored(roundNumber, CHAGLUGLU_STRENGTH_ROUNDS, CHAGLUGLU_STRENGTH_VALUES);
    }

    /** Chagluglu HP at {@code roundNumber} (20→30→40→50). */
    public static double chaglugluHealth(final int roundNumber) {
        return anchored(roundNumber, CHAGLUGLU_HEALTH_ROUNDS, CHAGLUGLU_HEALTH_VALUES);
    }

    /** Chagluglu movement speed at {@code roundNumber} (0.37→0.38→0.39, see class javadoc assumptions). */
    public static double chaglugluSpeed(final int roundNumber) {
        return anchored(roundNumber, CHAGLUGLU_SPEED_ROUNDS, CHAGLUGLU_SPEED_VALUES);
    }

    /**
     * Chagluglu ink damage at {@code roundNumber}:
     * {@code 3.0 × (1 + Strength/35)} — R19 7.3, R27 9.9, R40 12.4, R49 15.9.
     */
    public static double chaglugluInkDamage(final int roundNumber) {
        return CHAGLUGLU_ATTACK_POWER * (1.0 + chaglugluStrength(roundNumber) / CHAGLUGLU_STRENGTH_DIVISOR);
    }

    // ------------------------------------------------------------- Clown
    /** Clown Strength at {@code roundNumber}. */
    public static double clownStrength(final int roundNumber) {
        return anchored(roundNumber, CLOWN_STRENGTH_ROUNDS, CLOWN_STRENGTH_VALUES);
    }

    /** Clown HP at {@code roundNumber} (40→45→55→75→83→105→110→115). */
    public static double clownHealth(final int roundNumber) {
        return anchored(roundNumber, CLOWN_HEALTH_ROUNDS, CLOWN_HEALTH_VALUES);
    }

    /** Clown movement speed at {@code roundNumber} (0.35→0.36, see class javadoc assumptions). */
    public static double clownSpeed(final int roundNumber) {
        return anchored(roundNumber, CLOWN_SPEED_ROUNDS, CLOWN_SPEED_VALUES);
    }

    /**
     * Clown juggling-ball centre damage at {@code roundNumber}:
     * {@code 3.0 × (1 + Strength/20)} — R13 4.5, R20 6.0, R29 8.25, R53 10.05,
     * R92 12.0.
     */
    public static double clownBallMaxDamage(final int roundNumber) {
        return CLOWN_ATTACK_POWER * (1.0 + clownStrength(roundNumber) / CLOWN_STRENGTH_DIVISOR);
    }

    /**
     * Clown juggling-ball damage at {@code distance} blocks for
     * {@code roundNumber}: {@code max × max(0.3, 1 − distance/3.5)}; 0 outside
     * the 3.5-block radius and for invalid input.
     */
    public static double clownBallDamage(final double distance, final int roundNumber) {
        if (Double.isNaN(distance) || distance < 0.0 || distance > CLOWN_BALL_RADIUS) {
            return 0.0;
        }
        final double maxDamage = clownBallMaxDamage(roundNumber);
        return maxDamage * Math.max(CLOWN_BALL_MIN_FRACTION, 1.0 - distance / CLOWN_BALL_RADIUS);
    }

    // ------------------------------------------------------------- Blaze
    /** Blaze fireball fixed Strength (250). */
    public static double blazeStrength() {
        return BLAZE_STRENGTH;
    }

    /** Blaze fireball direct-hit damage: {@code 6.0 × (1 + 250/125) = 18.0}. */
    public static double blazeFireballDamage() {
        return BLAZE_ATTACK_POWER * (1.0 + BLAZE_STRENGTH / BLAZE_STRENGTH_DIVISOR);
    }

    // -------------------------------------------------------- Iron Golem
    /**
     * Iron Golem Strength at {@code roundNumber} / {@code waveIndex}
     * (0-based; the R41 W2 record maps to wave index 2 in the wave list or any
     * R41 wave — see class javadoc).
     */
    public static double ironGolemStrength(final int roundNumber, final int waveIndex,
                                           final int waveAtSeconds) {
        if (roundNumber == 41 && (waveIndex == 1 || waveIndex == 2 || waveAtSeconds == 21
                || waveAtSeconds == 32)) {
            // The only authoritative R41 record is R41 W2 = 120.
            return 120.0;
        }
        return anchored(roundNumber, IRON_GOLEM_STRENGTH_ROUNDS, IRON_GOLEM_STRENGTH_VALUES);
    }

    /** Iron Golem HP at {@code roundNumber} (150→175→200→250→300→400). */
    public static double ironGolemHealth(final int roundNumber) {
        return anchored(roundNumber, IRON_GOLEM_HEALTH_ROUNDS, IRON_GOLEM_HEALTH_VALUES);
    }

    /** Iron Golem movement speed at {@code roundNumber} (0.35→0.36→0.37, see class javadoc assumptions). */
    public static double ironGolemSpeed(final int roundNumber) {
        return anchored(roundNumber, IRON_GOLEM_SPEED_ROUNDS, IRON_GOLEM_SPEED_VALUES);
    }

    /**
     * Iron Golem melee damage: {@code max(1.0, Strength/100)} → 1.0–2.0 HP
     * (R31 0.8→1.0 floor, R54 2.0, R46 1.5, R78 1.44, R68 0.44→1.0 floor).
     */
    public static double ironGolemMeleeDamage(final int roundNumber, final int waveIndex,
                                              final int waveAtSeconds) {
        return Math.max(IRON_GOLEM_MIN_MELEE_DAMAGE,
                ironGolemStrength(roundNumber, waveIndex, waveAtSeconds) / 100.0);
    }

    /** Iron Golem vertical knockback: 0.8 blocks/tick (vanilla base 0.4 + golem motionY 0.4). */
    public static final double IRON_GOLEM_KNOCKBACK_Y = 0.8;
    /** Iron Golem horizontal knockback: 0.4 blocks/tick (ordinary vanilla melee value). */
    public static final double IRON_GOLEM_KNOCKBACK_XZ = 0.4;
}
