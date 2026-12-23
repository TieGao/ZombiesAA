package io.github.zombiesaa.zombie;

/**
 * Authoritative Strength / skill-damage tables for Chagluglu, Clown, Blaze and
 * Iron Golem (user 2026-12-21 11:05, complete chat log in
 * {@code out/_feedback_2026-12-21/zzz.txt}; Iron Golem re-specified by the
 * user on 2026-12-21 18:30 as an authoritative per-round / per-wave table).
 * Pure JDK.
 *
 * <h2>Chagluglu / Clown interpolation contract</h2>
 * <p>For Chagluglu and Clown, round anchors are <b>exact</b> at their rounds.
 * Between two anchors the value is <b>piecewise linear</b>; below the first
 * anchor it is clamped to the first value; above the last anchor it is clamped
 * to the last value. Rounds are clamped to {@code >= 1}. ({@link #anchored} is
 * kept for those two kinds only.)</p>
 *
 * <h2>Iron Golem authoritative per-round / per-wave table (2026-12-21 18:30)</h2>
 * <p>Iron Golem does <b>not</b> interpolate. The user supplied the 18-row
 * table below; for any {@code (round, wave)} (wave is 1-based) the applicable
 * row is the <b>last row not later than</b> that pair in {@code (Round, Wave)}
 * order, i.e. the last row satisfying
 * {@code row.round < round || (row.round == round && row.wave <= wave)}.
 * Rows written {@code 1+} are stored as Wave 1 and cover every wave of that
 * round. Before the first row (rounds 1–19) the first row applies
 * (150 / 0.35 / 0); after the last row (rounds 101+) the last row applies
 * (400 / 0.37 / 144). Unlisted rounds and waves simply carry the previous row
 * forward: R32–R40 = R31 W2 (175 / 0.36 / 80), R42–R45 = R41 W2
 * (200 / 0.36 / 120), R47 W1/W2 = R46 (250 / 0.36 / 150), R48–R51 =
 * R48 (250 / 0.36 / 150), R52 W1/W2 = R48 (250 / 0.36 / 150), R55–R67 =
 * R54 (300 / 0.37 / 200), R68–R77 = R68 (400 / 0.37 / 44).</p>
 *
 * <table>
 * <caption>Iron Golem authoritative rows (Round, Wave, HP, Speed, Strength)</caption>
 * <tr><th>#</th><th>Round</th><th>Wave</th><th>HP</th><th>Speed</th><th>Strength</th></tr>
 * <tr><td>1</td><td>20</td><td>2</td><td>150</td><td>0.35</td><td>0</td></tr>
 * <tr><td>2</td><td>31</td><td>2</td><td>175</td><td>0.36</td><td>80</td></tr>
 * <tr><td>3</td><td>41</td><td>1</td><td>150</td><td>0.35</td><td>0</td></tr>
 * <tr><td>4</td><td>41</td><td>2</td><td>200</td><td>0.36</td><td>120</td></tr>
 * <tr><td>5</td><td>46</td><td>1+</td><td>250</td><td>0.36</td><td>150</td></tr>
 * <tr><td>6</td><td>47</td><td>3</td><td>200</td><td>0.36</td><td>120</td></tr>
 * <tr><td>7</td><td>48</td><td>1+</td><td>250</td><td>0.36</td><td>150</td></tr>
 * <tr><td>8</td><td>52</td><td>3</td><td>200</td><td>0.36</td><td>120</td></tr>
 * <tr><td>9</td><td>53</td><td>1+</td><td>250</td><td>0.36</td><td>150</td></tr>
 * <tr><td>10</td><td>54</td><td>1+</td><td>300</td><td>0.37</td><td>200</td></tr>
 * <tr><td>11</td><td>68</td><td>1+</td><td>400</td><td>0.37</td><td>44</td></tr>
 * <tr><td>12</td><td>70</td><td>1+</td><td>400</td><td>0.37</td><td>44</td></tr>
 * <tr><td>13</td><td>78</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * <tr><td>14</td><td>80</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * <tr><td>15</td><td>88</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * <tr><td>16</td><td>90</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * <tr><td>17</td><td>98</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * <tr><td>18</td><td>100</td><td>1+</td><td>400</td><td>0.37</td><td>144</td></tr>
 * </table>
 *
 * <p><b>Wave resolution.</b> The runtime {@code waveIndex} is 0-based, so
 * {@code wave = waveIndex + 1}. When {@code waveIndex < 0},
 * {@code waveAtSeconds} is used as a fallback against the round's wave
 * offsets in aa.yml: R20 10/15/21/26/31/36 s; R31 22/34 s; R41 10/21/32 s;
 * R47 10/20/30 s; R52 10/22/34 s (the wave whose start offset is the latest
 * one {@code <= waveAtSeconds}); every other round resolves to Wave 1. With
 * neither a wave index nor seconds, Wave 1 is assumed. In particular R31 W3
 * carries R31 W2 (175 / 0.36 / 80), R41 W3 carries R41 W2 (200 / 0.36 / 120),
 * R47 W1/W2 carry R46 (250 / 0.36 / 150) and R52 W1/W2 carry R48
 * (250 / 0.36 / 150) while R47 W3 / R52 W3 use their own rows
 * (200 / 0.36 / 120).</p>
 *
 * <p><b>Iron Golem melee and unchanged constants.</b> Attack Power 0.0,
 * Follow Range 16.0, defence 0.0. Melee damage
 * {@code max(1.0, Strength/100)} → 1.0 / 1.2 / 1.5 / 1.44 / 2.0 HP
 * (pre-armor); reach 2.2, attack CD 1.5 s. Knockback Vy 0.8 / Vxz 0.4 blocks
 * per tick (vanilla hit base 0.4 + Iron Golem motionY 0.4; horizontal is the
 * ordinary melee value, not amplified).</p>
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
 *       Juggling-ball centre damage = {@code 2.0 × (1 + Strength/20)}
 *       (3.0 / 5.5 / 6.7 / 8.0 HP; 2026-12-22 nerf from 3.0), radius 3.5, falloff
 *       {@code max × max(0.3, 1 − d/3.5)}, throw CD 3.5 s (0.5 s wind-up),
 *       range 14.0 / minimum 2.0.</li>
 *   <li><b>Blaze</b>: Attack Power 6.0, fixed Strength 250 (8-bit signed
 *       overflow in the NBT, parsed as a high multiplier). Fireball direct hit
 *       {@code 6.0 × (1 + 250/125) = 18.0 HP}; volley 3 shots, 0.3 s apart,
 *       5.0 s round CD, ±12° spread, 24.0 block range; ground fire 4.0 s
 *       (real Fire blocks, extinguished at the end) with 2.0 HP/s
 *       (1.0 HP per 0.5 s) burn.</li>
 *   <li><b>Iron Golem</b>: the 18-row authoritative per-round / per-wave table
 *       above (carry-forward, no interpolation); Attack Power 0.0, Follow
 *       Range 16.0, defence 0.0, aggro range 16.0, melee range 2.2, attack
 *       CD 1.5 s.</li>
 * </ul>
 *
 * <p><b>Documented assumptions (rounds not provided by the user):</b> the
 * multi-step speed rows only give the value sequence, not the step rounds. The
 * steps are aligned to recorded HP/Strength anchor rounds: Chagluglu speed
 * R19 0.37 → R40 0.38 → R49 0.39; Clown R13 0.35 → R45 0.36. (Iron Golem is
 * no longer an assumption: its HP, speed and Strength all come from the
 * authoritative table above.)</p>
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
    /** Clown ball attack power (2026-12-22 reduced from 3.0 to 2.0: about -33% per blast). */
    public static final double CLOWN_ATTACK_POWER = 2.0;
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

    // Iron Golem: 18-row authoritative table (user 2026-12-21 18:30), kept in
    // (Round, Wave) order. A "1+" row is stored with Wave 1. No interpolation:
    // the last row not later than (round, wave) wins (see ironGolemRowIndex).
    private static final int[] IRON_GOLEM_ROUNDS = {
            20, 31, 41, 41, 46, 47, 48, 52, 53, 54, 68, 70, 78, 80, 88, 90, 98, 100
    };
    private static final int[] IRON_GOLEM_WAVES = {
            2, 2, 1, 2, 1, 3, 1, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1
    };
    private static final double[] IRON_GOLEM_HEALTH = {
            150.0, 175.0, 150.0, 200.0, 250.0, 200.0, 250.0, 200.0, 250.0, 300.0,
            400.0, 400.0, 400.0, 400.0, 400.0, 400.0, 400.0, 400.0
    };
    private static final double[] IRON_GOLEM_SPEED = {
            0.35, 0.36, 0.35, 0.36, 0.36, 0.36, 0.36, 0.36, 0.36, 0.37,
            0.37, 0.37, 0.37, 0.37, 0.37, 0.37, 0.37, 0.37
    };
    private static final double[] IRON_GOLEM_STRENGTH = {
            0.0, 80.0, 0.0, 120.0, 150.0, 120.0, 150.0, 120.0, 150.0, 200.0,
            44.0, 44.0, 144.0, 144.0, 144.0, 144.0, 144.0, 144.0
    };

    /** aa.yml wave start offsets (seconds) used for the waveAtSeconds fallback. */
    private static final int[] IRON_GOLEM_R20_WAVE_AT = {10, 15, 21, 26, 31, 36};
    private static final int[] IRON_GOLEM_R31_WAVE_AT = {22, 34};
    private static final int[] IRON_GOLEM_R41_WAVE_AT = {10, 21, 32};
    private static final int[] IRON_GOLEM_R47_WAVE_AT = {10, 20, 30};
    private static final int[] IRON_GOLEM_R52_WAVE_AT = {10, 22, 34};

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
     * {@code 2.0 × (1 + Strength/20)} — R13 3.0, R20 4.0, R29 5.5, R53 6.7,
     * R92 8.0 (2026-12-22 nerf from the old attack power 3.0).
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
     * Iron Golem Strength for {@code roundNumber} and wave context: the last
     * row of the 18-row authoritative table not later than
     * {@code (round, wave)} (carry-forward, no interpolation).
     *
     * @param waveIndex      0-based wave index within the round, or {@code -1}
     * @param waveAtSeconds  scheduled wave offset from round start, or
     *                       {@code -1}; used as a fallback only when
     *                       {@code waveIndex < 0}
     */
    public static double ironGolemStrength(final int roundNumber, final int waveIndex,
                                           final int waveAtSeconds) {
        return IRON_GOLEM_STRENGTH[ironGolemRowIndex(roundNumber, waveIndex, waveAtSeconds)];
    }

    /**
     * Iron Golem HP at {@code roundNumber} with no wave context; equivalent to
     * {@code ironGolemHealth(roundNumber, -1, -1)} (Wave 1).
     */
    public static double ironGolemHealth(final int roundNumber) {
        return ironGolemHealth(roundNumber, -1, -1);
    }

    /**
     * Iron Golem HP for {@code roundNumber} and wave context: the last row of
     * the 18-row authoritative table not later than {@code (round, wave)}
     * (carry-forward, no interpolation). R20 W2 150, R31 W2 175, R41 W1 150 /
     * W2 200, R46 250, R47 W3 200, R48 250, R52 W3 200, R53 250, R54 300,
     * R68 400, R78 400; rounds 1–19 → 150, rounds 101+ → 400.
     */
    public static double ironGolemHealth(final int roundNumber, final int waveIndex,
                                         final int waveAtSeconds) {
        return IRON_GOLEM_HEALTH[ironGolemRowIndex(roundNumber, waveIndex, waveAtSeconds)];
    }

    /**
     * Iron Golem movement speed at {@code roundNumber} with no wave context;
     * equivalent to {@code ironGolemSpeed(roundNumber, -1, -1)} (Wave 1).
     */
    public static double ironGolemSpeed(final int roundNumber) {
        return ironGolemSpeed(roundNumber, -1, -1);
    }

    /**
     * Iron Golem movement speed for {@code roundNumber} and wave context: the
     * last row of the 18-row authoritative table not later than
     * {@code (round, wave)} (carry-forward, no interpolation). R20 W2 0.35,
     * R31 W2 0.36, R41 W1 0.35 / W2 0.36, R46 0.36, R54 0.37, R68 0.37;
     * rounds 1–19 → 0.35, rounds 101+ → 0.37.
     */
    public static double ironGolemSpeed(final int roundNumber, final int waveIndex,
                                        final int waveAtSeconds) {
        return IRON_GOLEM_SPEED[ironGolemRowIndex(roundNumber, waveIndex, waveAtSeconds)];
    }

    /**
     * Iron Golem melee damage: {@code max(1.0, Strength/100)} → 1.0–2.0 HP
     * (1.0 / 1.2 / 1.5 / 1.44 / 2.0; pre-armor). Strength 80 → 1.0 floor,
     * 120 → 1.2, 150 → 1.5, 200 → 2.0, 44 → 1.0 floor, 144 → 1.44.
     */
    public static double ironGolemMeleeDamage(final int roundNumber, final int waveIndex,
                                              final int waveAtSeconds) {
        return Math.max(IRON_GOLEM_MIN_MELEE_DAMAGE,
                ironGolemStrength(roundNumber, waveIndex, waveAtSeconds) / 100.0);
    }

    /**
     * 1-based number (1..18) of the authoritative row that applies to
     * {@code (roundNumber, waveIndex, waveAtSeconds)} — for table-driven tests
     * and debugging. Row 1 is R20 W2, row 18 is R100.
     */
    public static int ironGolemRow(final int roundNumber, final int waveIndex,
                                   final int waveAtSeconds) {
        return ironGolemRowIndex(roundNumber, waveIndex, waveAtSeconds) + 1;
    }

    /**
     * 0-based index into the 18-row Iron Golem table: the last row (in
     * {@code (Round, Wave)} order) with
     * {@code rowRound < round || (rowRound == round && rowWave <= wave)}.
     * Rounds before the first row yield index 0 (first row); rounds after the
     * last row yield the last index.
     */
    private static int ironGolemRowIndex(final int roundNumber, final int waveIndex,
                                         final int waveAtSeconds) {
        final int wave = ironGolemWave(roundNumber, waveIndex, waveAtSeconds);
        int row = 0;
        for (int i = 1; i < IRON_GOLEM_ROUNDS.length; i++) {
            if (IRON_GOLEM_ROUNDS[i] < roundNumber
                    || (IRON_GOLEM_ROUNDS[i] == roundNumber && IRON_GOLEM_WAVES[i] <= wave)) {
                row = i;
            }
        }
        return row;
    }

    /**
     * Resolves the 1-based wave used for the Iron Golem table:
     * {@code waveIndex >= 0 → waveIndex + 1}; else {@code waveAtSeconds >= 0 →
     * ironGolemWaveAt(round, waveAtSeconds)}; else Wave 1.
     */
    private static int ironGolemWave(final int roundNumber, final int waveIndex,
                                     final int waveAtSeconds) {
        if (waveIndex >= 0) {
            return waveIndex + 1;
        }
        if (waveAtSeconds >= 0) {
            return ironGolemWaveAt(roundNumber, waveAtSeconds);
        }
        return 1;
    }

    /**
     * 1-based wave of Iron Golem round {@code roundNumber} at
     * {@code waveAtSeconds}, from the round's aa.yml wave offsets. Only the
     * rounds with wave-specific rows (R20, R31, R41, R47, R52) have their own
     * offsets; every other round returns Wave 1. Seconds before the first wave
     * offset also return Wave 1.
     */
    private static int ironGolemWaveAt(final int roundNumber, final int waveAtSeconds) {
        final int[] starts;
        switch (roundNumber) {
            case 20:
                starts = IRON_GOLEM_R20_WAVE_AT;
                break;
            case 31:
                starts = IRON_GOLEM_R31_WAVE_AT;
                break;
            case 41:
                starts = IRON_GOLEM_R41_WAVE_AT;
                break;
            case 47:
                starts = IRON_GOLEM_R47_WAVE_AT;
                break;
            case 52:
                starts = IRON_GOLEM_R52_WAVE_AT;
                break;
            default:
                return 1;
        }
        int wave = 1;
        for (int i = 0; i < starts.length; i++) {
            if (waveAtSeconds >= starts[i]) {
                wave = i + 1;
            }
        }
        return wave;
    }

    /** Iron Golem vertical knockback: 0.8 blocks/tick (vanilla base 0.4 + golem motionY 0.4). */
    public static final double IRON_GOLEM_KNOCKBACK_Y = 0.8;
    /** Iron Golem horizontal knockback: 0.4 blocks/tick (ordinary vanilla melee value). */
    public static final double IRON_GOLEM_KNOCKBACK_XZ = 0.4;
}
