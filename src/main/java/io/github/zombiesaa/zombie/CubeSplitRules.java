package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Pure rules for the AA Slime / Magma Cube behaviours (M5).
 *
 * <ul>
 *   <li><b>Mega Blob / Mega Magma — 7-stage death split.</b> From the user's
 *   2026-12-19 18:2x live data ({@code docs/AA_MegaBlob分裂7阶段.md}), the cube
 *   kings split along the chain
 *   {@code NBT Size 23 → 15 → 11 → 7 → 3 → 1 → 0} (internal 24→16→12→8→4→2→1).
 *   Stages 1–3 have plugin-specified HP 900 / 324 / 144; stages 4–7 fall back
 *   to {@code (Size + 1)²} = 64 / 16 / 4 / 1. Mega Magma defence is
 *   {@code 90 / 48 / 36 / 24 / 12 / 6 / 3}: the stage-1 king carries the
 *   plugin's extra full 90, every smaller stage is {@code (Size + 1) × 3}
 *   (the old 54 is retired); {@link #megaMagmaArmor(int)} is the single
 *   authority and {@code GameManager.applySessionArmorRules} turns it into the
 *   flat 1.8 reduction layer. Each death rolls 2–4 children of the next stage
 *   (vanilla {@code 2 + random.nextInt(3)}); the runtime may skip a child when
 *   no validated spawn column exists (15:14 cascade safety), so it never
 *   spawns more than rolled. A Size-0 child (stage 7) is terminal: killing it
 *   spawns nothing and it is cleaned up like any other tracked zombie.</li>
 *   <li><b>Growth — small blobs (task-37, 2026-12-20).</b> {@code blob} and
 *   {@code magma_blob} spawn at NBT Size 0 and grow one size per stage within
 *   ~25 s ({@link #GROW_TOTAL_MILLIS}): Slime Blob caps at Size
 *   {@link #BLOB_FULL_SIZE} (8), Magma Blob at {@link #MAGMA_BLOB_FULL_SIZE}
 *   (9). Each stage raises HP/max health, hitbox (via the cube size), movement
 *   speed, melee damage and outgoing hit knockback; Magma Blob also gains
 *   defence points 3→30 while Slime Blob stays at 0. Magma Blob base HP is 50
 *   (R26+ anchor); Slime base HP 25 and the intermediate curves are explicit
 *   [remake] values. Full-size HP uses the xAlign R47 anchors 150 (Slime,
 *   Size 8) / 250 (Magma, Size 9), replacing the old 140/206 capture values.
 *   Grown blobs do NOT split on death (only the Mega kings split).</li>
 *   <li><b>Fixed Magma Cube (Molten summon).</b> A separately flagged
 *   {@code magma_blob} at fixed Size 2 [remake]: 60 HP, 6 defence points, fast
 *   (movement speed 0.42 [remake]), does not grow and does not split. Its
 *   runtime flag lives in {@code ZombieManager.fixedMagmaCubes}; the Mega
 *   7-stage chain and its children are unaffected by these ordinary-growth
 *   curves.</li>
 * </ul>
 *
 * <p>The 7-stage chain children keep their normal family kind
 * ({@code BLOB} / {@code MAGMA_BLOB}) and are flagged at runtime so they do not
 * take the growth path (see {@code ZombieManager.splitCubeOnDeath}).</p>
 *
 * <p><b>Paper 26.2 size convention.</b> Every {@code size} argument and table
 * in this class is the Minecraft NBT {@code Size} tag: 0 is the smallest cube
 * and 23 is the stage-1 king. Paper 26.2's
 * {@code AbstractCubeMob#getSize()} instead returns the internal entity size
 * (NBT Size + 1, clamped to 1..127), so NBT Size 0 is API size 1. Runtime code
 * must cross the entity boundary with {@link #nbtSize(int)} (API to NBT,
 * {@code getSize() - 1}) and {@link #apiSize(int)} (NBT to API,
 * {@code Size + 1}). Feeding the raw API value into {@link #nextSplitSize(int)}
 * turns terminal Size 0 (API 1) into stage 6 and makes a boss split into itself
 * forever.</p>
 */
public final class CubeSplitRules {
    // ----------------------------------------------------- 7-stage split chain
    /** Paper 26.2 {@code AbstractCubeMob#getSize()} minimum (NBT Size 0). */
    public static final int MIN_API_SIZE = 1;
    /** Paper 26.2 {@code AbstractCubeMob#getSize()} maximum (NBT Size 126). */
    public static final int MAX_API_SIZE = 127;
    /** NBT Size of the stage-1 Mega king (internal size 24, ~12.24 blocks). */
    public static final int KING_SIZE = 23;
    /** NBT Size of the final stage; a Size-0 cube no longer splits. */
    public static final int TERMINAL_SIZE = 0;
    /** NBT Size at each of the 7 stages: 23 → 15 → 11 → 7 → 3 → 1 → 0. */
    public static final int[] SPLIT_CHAIN_SIZES = {23, 15, 11, 7, 3, 1, 0};
    /** HP at each of the 7 stages: 900 / 324 / 144 / 64 / 16 / 4 / 1. */
    public static final double[] SPLIT_CHAIN_HEALTH = {900.0, 324.0, 144.0, 64.0, 16.0, 4.0, 1.0};
    /** Mega Magma stage 1 extra armour cap (Hypixel adds a full 90 armour). */
    public static final double MEGA_MAGMA_KING_ARMOR = 90.0;
    /**
     * Mega Magma defence at each of the 7 stages: 90 / 48 / 36 / 24 / 12 / 6 / 3.
     * Stage 1 (Size 23) is the plugin's extra 90 armour; every smaller stage is
     * {@code (Size + 1) × 3} (15→48, 11→36, 7→24, 3→12, 1→6, 0→3). The old 54
     * value is retired. This table is what {@link #megaMagmaArmor(int)} returns
     * for chain stages and what {@code GameManager.applySessionArmorRules}
     * feeds into the flat 1.8 custom layer (90/48/36/24 → 80% cap, 12 → 48%,
     * 6 → 24%, 3 → 12%).
     */
    public static final double[] SPLIT_CHAIN_MEGA_MAGMA_ARMOR = {90.0, 48.0, 36.0, 24.0, 12.0, 6.0, 3.0};

    /** Vanilla: {@code 2 + random.nextInt(3)} children. */
    public static final int MIN_CHILDREN = 2;
    public static final int MAX_CHILDREN = 4;
    /** Bound for the random roll passed to {@link #childCount(int)} ({@code random.nextInt(3)}). */
    public static final int CHILD_ROLL_BOUND = 3;

    /**
     * 2026-12-21 21:5x server-safety cap (lowered 22:2x): maximum number of
     * <b>live</b> Mega chain cubes (king + flagged children) allowed at the
     * same time. The documented 2–4 branching chain reaches 1093 cubes on
     * average and 5461 in the worst case from a single king; that both tanks
     * the server and makes every boss fight look like an endless
     * multiplication ("越打越多" / "还在有丝分裂"). Once the cap is reached,
     * further splits are skipped (the dying cube just dies), so the round still
     * clears. [remake]: the user gave no cap value — this is a performance
     * guard, not an authoritative game number.
     */
    public static final int MAX_LIVE_CHAIN_CUBES = 24;

    /**
     * 2026-12-21 22:2x: children spawned per chain death. Feedback "岩浆怪 史莱姆
     * 分裂仍未修复 ... 还在有丝分裂" (7125 tracked magma cubes died from one R35
     * king in 14 minutes) showed the vanilla 2–4 roll is untenable in this
     * remake. Each death of a chain cube now spawns exactly this many children
     * of the next stage (the documented stage table sizes/HP/armour is
     * unchanged). With 2 children the complete 7-stage chain is
     * 1+2+4+8+16+32+64 = 127 cubes (the king + 126 descendants), which is
     * also {@link #MAX_CHAIN_DESCENDANTS}. [remake] gameplay tuning.
     */
    public static final int CHILDREN_PER_SPLIT = 2;

    /**
     * 2026-12-21 22:2x: hard lineage budget — the maximum number of chain
     * cubes ever <b>born</b> from one Mega king (the king itself excluded). When
     * the budget is exhausted, the remaining deaths simply do not split; the
     * round still clears because skipped children are never counted. With
     * {@link #CHILDREN_PER_SPLIT} = 2 this equals the full 7-stage binary
     * chain's descendants (2+4+8+16+32+64 = 126). [remake] server-safety/UX
     * budget.
     */
    public static final int MAX_CHAIN_DESCENDANTS = 126;

    // -------------------------------------------------------- small blob growth (task-37)
    /** Slime Blob growth stages: NBT Size 0..8 (cap 8), one size per stage. */
    public static final int[] BLOB_GROWTH_SIZES = {0, 1, 2, 3, 4, 5, 6, 7, 8};
    /** Magma Blob growth stages: NBT Size 0..9 (cap 9), one size per stage. */
    public static final int[] MAGMA_BLOB_GROWTH_SIZES = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};
    /** Legacy generic stage list (kept as the larger Magma chain; prefer per-kind helpers). */
    public static final int[] GROWTH_SIZES = MAGMA_BLOB_GROWTH_SIZES;
    /** Growing Small Blobs spawn at NBT Size 0 (task-37 authority). */
    public static final int INITIAL_GROWTH_SIZE = 0;
    /** Slime Blob growth cap: NBT Size 8 (task-37; distinct from Magma 9). */
    public static final int BLOB_FULL_SIZE = 8;
    /** Magma Blob growth cap: NBT Size 9 (task-37; distinct from Slime 8). */
    public static final int MAGMA_BLOB_FULL_SIZE = 9;
    /** Legacy largest cap (Magma Blob = 9), kept for older callers/tests. */
    public static final int FULL_SIZE = MAGMA_BLOB_FULL_SIZE;
    /** Nominal time from Size 0 to full grown for both kinds: 25 s (task-37 "约 25 秒"). */
    public static final long GROW_TOTAL_MILLIS = 25_000L;
    /** [remake] Slime Blob base HP at Size 0; full is 150 (xAlign R47 anchor). */
    public static final double BLOB_BASE_HEALTH = 25.0;
    /** Slime Blob full HP at Size 8: xAlign R47 anchor 150 (replaces capture 140). */
    public static final double BLOB_FULL_HEALTH = 150.0;
    /** Magma Blob base HP at Size 0: 50 (R26+ authority). */
    public static final double MAGMA_BLOB_BASE_HEALTH = 50.0;
    /** Magma Blob full HP at Size 9: xAlign R47 anchor 250 (replaces capture 206). */
    public static final double MAGMA_BLOB_FULL_HEALTH = 250.0;
    /** [remake] Slime Blob manual melee at Size 0; full 2.0 at Size 8. */
    public static final double BLOB_BASE_MELEE_DAMAGE = 0.5;
    /** Full-size Slime Blob manual melee damage [remake]. */
    public static final double BLOB_MELEE_DAMAGE = 2.0;
    /** [remake] Magma Blob manual melee at Size 0; full 3.0 at Size 9. */
    public static final double MAGMA_BLOB_BASE_MELEE_DAMAGE = 0.75;
    /** Full-size Magma Blob manual melee damage [remake]. */
    public static final double MAGMA_BLOB_MELEE_DAMAGE = 3.0;
    /** [remake] Slime Blob movement speed at Size 0. */
    public static final double BLOB_BASE_SPEED = 0.15;
    /** [remake] Slime Blob movement speed at Size 8. */
    public static final double BLOB_FULL_SPEED = 0.30;
    /** [remake] Magma Blob movement speed at Size 0. */
    public static final double MAGMA_BLOB_BASE_SPEED = 0.15;
    /** [remake] Magma Blob movement speed at Size 9. */
    public static final double MAGMA_BLOB_FULL_SPEED = 0.30;
    /** Slime Blob defence points at every stage: 0 (task-37). */
    public static final double BLOB_DEFENSE = 0.0;
    /** Magma Blob base defence at Size 0: 3 (task-37). */
    public static final double MAGMA_BLOB_BASE_DEFENSE = 3.0;
    /** Magma Blob defence gain per size: 3 -> 3 + 3×Size -> 30 at Size 9 (task-37). */
    public static final double MAGMA_BLOB_DEFENSE_PER_SIZE = 3.0;
    /** Magma Blob full defence at Size 9: 30 (task-37). */
    public static final double MAGMA_BLOB_FULL_DEFENSE = 30.0;
    /** [remake] Slime Blob outgoing hit knockback at Size 0 (flat impulse). */
    public static final double BLOB_BASE_KNOCKBACK = 0.10;
    /** [remake] Slime Blob outgoing hit knockback at Size 8. */
    public static final double BLOB_FULL_KNOCKBACK = 0.55;
    /** [remake] Magma Blob outgoing hit knockback at Size 0. */
    public static final double MAGMA_BLOB_BASE_KNOCKBACK = 0.15;
    /** [remake] Magma Blob outgoing hit knockback at Size 9. */
    public static final double MAGMA_BLOB_FULL_KNOCKBACK = 0.70;
    // Fixed Magma Cube (Molten Zombie summon; task-37)
    /** Fixed Magma Cube HP: 60 (task-37 authority). */
    public static final double MAGMA_CUBE_HEALTH = 60.0;
    /** Fixed Magma Cube defence points: 6 (task-37 authority). */
    public static final double MAGMA_CUBE_DEFENSE = 6.0;
    /** [remake] Fixed Magma Cube movement speed: fast (0.42). */
    public static final double MAGMA_CUBE_SPEED = 0.42;
    /** [remake] Fixed Magma Cube manual melee: legacy 2/3 at Size 2. */
    public static final double MAGMA_CUBE_MELEE_DAMAGE = 2.0 / 3.0;
    /** [remake] Fixed Magma Cube hit knockback (disruptive, flat). */
    public static final double MAGMA_CUBE_KNOCKBACK = 0.45;

    private CubeSplitRules() {
    }

    // ------------------------------------------------------------ death split

    /**
     * The two cube kings that split on death: <b>Mega Blob</b> and
     * <b>Mega Magma</b>. Their smaller chain children are handled separately at
     * runtime (flagged), so ordinary {@code blob} / {@code magma_blob} still do
     * not split — they just grow.
     */
    public static boolean splitsOnDeath(final ZombieKind kind) {
        return kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA;
    }

    /**
     * The ordinary family kind a king's children belong to: Mega Blob → Blob,
     * Mega Magma → Magma Blob. Returns {@code null} for non-king kinds.
     */
    public static ZombieKind splitChildKind(final ZombieKind kingKind) {
        if (kingKind == ZombieKind.MEGA_BLOB) {
            return ZombieKind.BLOB;
        }
        if (kingKind == ZombieKind.MEGA_MAGMA) {
            return ZombieKind.MAGMA_BLOB;
        }
        return null;
    }

    /**
     * 0-based index (0..6) of {@code size} in the 7-stage chain
     * (23→15→11→7→3→1→0), or {@code -1} when {@code size} is not a chain stage.
     * Non-chain sizes (e.g. 24, 16, 4, 2, negative) never split — the chain is
     * not "round up/down" or hierarchical in between; it is exactly this list.
     * {@code size} is the NBT {@code Size} tag, never raw
     * {@code AbstractCubeMob#getSize()}.
     */
    public static int chainStageIndex(final int size) {
        for (int i = 0; i < SPLIT_CHAIN_SIZES.length; i++) {
            if (SPLIT_CHAIN_SIZES[i] == size) {
                return i;
            }
        }
        return -1;
    }

    /** True when {@code size} is one of the 7 chain stages. */
    public static boolean isChainSize(final int size) {
        return chainStageIndex(size) >= 0;
    }

    /**
     * Next NBT Size after {@code size} in the 7-stage chain
     * (23→15→11→7→3→1→0), or {@code -1} when {@code size} is not a chain stage
     * or is the terminal stage (0). Callers reading an entity's
     * {@code AbstractCubeMob#getSize()} must first use {@link #nbtSize(int)}.
     */
    public static int nextSplitSize(final int size) {
        for (int i = 0; i < SPLIT_CHAIN_SIZES.length - 1; i++) {
            if (SPLIT_CHAIN_SIZES[i] == size) {
                return SPLIT_CHAIN_SIZES[i + 1];
            }
        }
        return -1;
    }

    /** True when a cube of {@code size} still has a next split stage. */
    public static boolean splits(final int size) {
        return nextSplitSize(size) >= 0;
    }

    /**
     * Converts Paper 26.2's internal {@code AbstractCubeMob#getSize()} value to
     * the NBT {@code Size} tag used by every rule in this class. API size 1 is
     * NBT Size 0 (terminal, never splits); API size 24 is NBT Size 23 (king).
     */
    public static int nbtSize(final int apiSize) {
        return Math.max(TERMINAL_SIZE, apiSize - 1);
    }

    /**
     * Converts an NBT {@code Size} tag to the value Paper 26.2's
     * {@code AbstractCubeMob#setSize(int)} expects (internal size 1..127).
     * In particular NBT Size 0 must be set as API size 1; passing 0 to
     * {@code setSize} is clamped to 1 too, but reading it back yields 1, not 0.
     */
    public static int apiSize(final int nbtSize) {
        return Math.min(MAX_API_SIZE, Math.max(MIN_API_SIZE, nbtSize + 1));
    }

    /** HP of a chain stage; falls back to {@code (Size + 1)²} for non-chain sizes. */
    public static double splitHealth(final int size) {
        for (int i = 0; i < SPLIT_CHAIN_SIZES.length; i++) {
            if (SPLIT_CHAIN_SIZES[i] == size) {
                return SPLIT_CHAIN_HEALTH[i];
            }
        }
        final int internal = Math.max(1, size + 1);
        return (double) internal * internal;
    }

    /**
     * Mega Magma defence by stage: the stage-1 king (Size 23, or anything
     * larger) gets the 90 full-armour cap; every smaller chain stage returns
     * its row of {@link #SPLIT_CHAIN_MEGA_MAGMA_ARMOR}
     * (48 / 36 / 24 / 12 / 6 / 3, i.e. {@code (Size + 1) × 3}). Non-chain
     * sizes keep that same {@code (max(0, Size) + 1) × 3} formula — the old 54
     * is retired and appears nowhere. Runtime applies the result as the custom
     * Mega Magma layer in {@code GameManager.applySessionArmorRules}.
     */
    public static double megaMagmaArmor(final int size) {
        if (size >= KING_SIZE) {
            return MEGA_MAGMA_KING_ARMOR;
        }
        final int stage = chainStageIndex(size);
        if (stage >= 0) {
            return SPLIT_CHAIN_MEGA_MAGMA_ARMOR[stage];
        }
        return (Math.max(0, size) + 1) * 3.0;
    }

    /**
     * Legacy vanilla half-size helper (not used by the 7-stage chain; kept for
     * callers/tests that still reason in vanilla half-size terms).
     */
    public static int childSize(final int parentSize) {
        return Math.max(0, parentSize) / 2;
    }

    /**
     * Number of children for a random roll in {@code [0, 3)}:
     * {@code 2 + roll} → 2, 3 or 4 (vanilla {@code 2 + random.nextInt(3)}).
     */
    public static int childCount(final int randomRoll) {
        if (randomRoll < 0 || randomRoll >= CHILD_ROLL_BOUND) {
            throw new IllegalArgumentException("split roll must be in [0, " + (CHILD_ROLL_BOUND - 1) + "]: " + randomRoll);
        }
        return MIN_CHILDREN + randomRoll;
    }

    // ----------------------------------------------------------------- growth

    /** Small blobs that spawn tiny and slowly grow in the arena: blob + magma_blob. */
    public static boolean grows(final ZombieKind kind) {
        return kind == ZombieKind.BLOB || kind == ZombieKind.MAGMA_BLOB;
    }

    /**
     * Highest growth Size for a kind: 8 for Slime Blob, 9 for Magma Blob,
     * {@code -1} for every other kind (incl. Mega kings/children).
     */
    public static int maxGrowthSize(final ZombieKind kind) {
        if (kind == ZombieKind.BLOB) {
            return BLOB_FULL_SIZE;
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return MAGMA_BLOB_FULL_SIZE;
        }
        return -1;
    }

    /** True when {@code size} is a stage of {@code kind}'s growth chain (0..cap). */
    public static boolean isGrowthSize(final ZombieKind kind, final int size) {
        final int cap = maxGrowthSize(kind);
        return cap >= 0 && size >= 0 && size <= cap;
    }

    /**
     * Next growth stage size after {@code currentSize}: Slime
     * {@code 0 -> 1 -> ... -> 8}, Magma {@code 0 -> 1 -> ... -> 9}. Returns
     * {@code -1} at the kind's cap, for unknown kinds or negative sizes.
     */
    public static int nextGrowthSize(final ZombieKind kind, final int currentSize) {
        final int cap = maxGrowthSize(kind);
        if (cap < 0 || currentSize < 0 || currentSize >= cap) {
            return -1;
        }
        return currentSize + 1;
    }

    /**
     * Legacy one-argument overload using Magma Blob's stage chain (cap 9).
     * New runtime code uses {@link #nextGrowthSize(ZombieKind, int)}.
     */
    public static int nextGrowthSize(final int currentSize) {
        return nextGrowthSize(ZombieKind.MAGMA_BLOB, currentSize);
    }

    /**
     * Nominal delay from {@code currentSize} to its next stage so the whole
     * chain spans {@link #GROW_TOTAL_MILLIS} (25,000 ms) from Size 0 to cap:
     * Slime's 8 steps are each 3,125 ms; Magma's 9 steps are 2,777–2,778 ms
     * each. Returns 0 at cap / for unknown kinds. Stage cadence distribution
     * is [remake]; the ~25 s window itself is task-37 authority.
     */
    public static long growthDelayMillis(final ZombieKind kind, final int currentSize) {
        final int cap = maxGrowthSize(kind);
        if (cap < 0 || currentSize < 0 || currentSize >= cap) {
            return 0L;
        }
        final long before = Math.round((double) GROW_TOTAL_MILLIS * currentSize / cap);
        final long after = Math.round((double) GROW_TOTAL_MILLIS * (currentSize + 1) / cap);
        return Math.max(1L, after - before);
    }

    // ----------------------------------------------------------- stats by size

    /** Fraction 0..1 of the way through a kind's growth chain (clamped). */
    private static double growthProgress(final ZombieKind kind, final int size) {
        final int cap = maxGrowthSize(kind);
        if (cap <= 0) {
            return 0.0;
        }
        final int clamped = Math.max(0, Math.min(cap, size));
        return (double) clamped / cap;
    }

    private static double lerp(final double from, final double to, final double t) {
        return from + (to - from) * t;
    }

    /**
     * Max health of a growing small blob at {@code size}. Linear between the
     * anchors [remake intermediate stages, clamped outside 0..cap]:
     * <ul>
     *   <li>Slime Blob: 25 HP at Size 0 [remake base] → 150 HP at Size 8
     *       (xAlign R47 anchor).</li>
     *   <li>Magma Blob: 50 HP at Size 0 (R26+ authority) → 250 HP at Size 9
     *       (xAlign R47 anchor).</li>
     * </ul>
     * Only the ordinary growth path uses this; Mega chain stages use
     * {@link #splitHealth(int)} and fixed Magma Cubes use
     * {@link #MAGMA_CUBE_HEALTH}.
     */
    public static double growthHealth(final ZombieKind kind, final int size) {
        if (kind == ZombieKind.BLOB) {
            return lerp(BLOB_BASE_HEALTH, BLOB_FULL_HEALTH, growthProgress(kind, size));
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return lerp(MAGMA_BLOB_BASE_HEALTH, MAGMA_BLOB_FULL_HEALTH, growthProgress(kind, size));
        }
        // Legacy fallback for non-growth kinds.
        return (double) Math.max(0, size) * Math.max(0, size);
    }

    /**
     * 2026-12-22 user rule: growing must not refill a magma cube's missing
     * health. New current HP = current HP + the max-HP gained by the growth
     * step, capped at the new max. This is deliberately applied to both cube
     * families (the same pure formula is harmless for slimes and pins the
     * behavior in one place).
     *
     * @param currentHealth health before the size change
     * @param oldMax        max health before the size change
     * @param newMax        max health after the size change
     */
    public static double healthAfterGrowth(final double currentHealth, final double oldMax,
                                           final double newMax) {
        if (!Double.isFinite(currentHealth) || !Double.isFinite(oldMax) || !Double.isFinite(newMax)
                || newMax <= 0.0) {
            return 0.0;
        }
        final double gained = Math.max(0.0, newMax - oldMax);
        return Math.max(0.0, Math.min(newMax, currentHealth + gained));
    }

    /**
     * Defence points at a growth stage (task-37): Slime Blob 0 at every size;
     * Magma Blob 3 at Size 0 plus 3 per size → 30 at Size 9
     * ({@code 3 + 3 × Size}). Runtime writes this to the ARMOR attribute so the
     * flat 1.8 session armor rule (min(20, armor)/25) applies it.
     */
    public static double growthDefensePoints(final ZombieKind kind, final int size) {
        if (kind == ZombieKind.BLOB) {
            return BLOB_DEFENSE;
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            final int clamped = Math.max(0, Math.min(MAGMA_BLOB_FULL_SIZE, size));
            return Math.min(MAGMA_BLOB_FULL_DEFENSE,
                    MAGMA_BLOB_BASE_DEFENSE + MAGMA_BLOB_DEFENSE_PER_SIZE * clamped);
        }
        return 0.0;
    }

    /**
     * Child attack damage derived from the parent's damage:
     * {@code parentAttack * childSize / parentSize}, clamped to {@code >= 0} and
     * never above the parent's damage.
     */
    public static double scaledAttackDamage(final double parentAttack, final int parentSize, final int childSize) {
        if (parentAttack <= 0.0 || parentSize <= 0 || childSize <= 0) {
            return 0.0;
        }
        final double scaled = parentAttack * childSize / parentSize;
        return Math.max(0.0, Math.min(parentAttack, scaled));
    }

    /**
     * Manual melee damage of a cube kind, independent of
     * {@link ZombieKind#attackDamage()} (the xAlign table gives blob /
     * magma_blob / Mega Blob / Mega Magma Attack Power 0.0). Growing blobs
     * keep their old playable full-size values 2.0 (Slime Blob) / 3.0 (Magma
     * Blob); the two Mega kings return 0.0 — their threat is the 7-stage
     * split, not a melee hit. This returns the full-size melee value; the
     * growing path uses the per-stage {@link #growthAttackDamage}. [remake]
     */
    public static double meleeAttackDamage(final ZombieKind kind) {
        if (kind == ZombieKind.BLOB) {
            return BLOB_MELEE_DAMAGE;
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return MAGMA_BLOB_MELEE_DAMAGE;
        }
        return 0.0;
    }

    /**
     * Melee damage (also written to ATTACK_DAMAGE) at a growth stage [remake]:
     * Slime Blob 0.5 at Size 0 → 2.0 at Size 8; Magma Blob 0.75 at Size 0 →
     * 3.0 at Size 9. Linear in size between the base and full melee anchors,
     * clamped outside 0..cap. The Mega chain and fixed Magma Cube use their
     * own existing damage rules instead.
     */
    public static double growthAttackDamage(final ZombieKind kind, final int size) {
        if (kind == ZombieKind.BLOB) {
            return lerp(BLOB_BASE_MELEE_DAMAGE, BLOB_MELEE_DAMAGE, growthProgress(kind, size));
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return lerp(MAGMA_BLOB_BASE_MELEE_DAMAGE, MAGMA_BLOB_MELEE_DAMAGE, growthProgress(kind, size));
        }
        return 0.0;
    }

    /**
     * Movement speed at a growth stage [remake]: both families climb linearly
     * from 0.15 at Size 0 to 0.30 at their cap (Slime Size 8 / Magma Size 9),
     * clamped outside 0..cap. Runtime writes this to MOVEMENT_SPEED and uses
     * it to scale the glide / hop driver.
     */
    public static double growthSpeed(final ZombieKind kind, final int size) {
        if (kind == ZombieKind.BLOB) {
            return lerp(BLOB_BASE_SPEED, BLOB_FULL_SPEED, growthProgress(kind, size));
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return lerp(MAGMA_BLOB_BASE_SPEED, MAGMA_BLOB_FULL_SPEED, growthProgress(kind, size));
        }
        return 0.0;
    }

    /**
     * Outgoing flat hit knockback impulse at a growth stage [remake]: Slime
     * Blob 0.10 → 0.55 across Size 0..8; Magma Blob 0.15 → 0.70 across
     * Size 0..9. Applied horizontally to a player struck by the cube's manual
     * melee so larger stages push harder; clamped outside 0..cap.
     */
    public static double growthKnockback(final ZombieKind kind, final int size) {
        if (kind == ZombieKind.BLOB) {
            return lerp(BLOB_BASE_KNOCKBACK, BLOB_FULL_KNOCKBACK, growthProgress(kind, size));
        }
        if (kind == ZombieKind.MAGMA_BLOB) {
            return lerp(MAGMA_BLOB_BASE_KNOCKBACK, MAGMA_BLOB_FULL_KNOCKBACK, growthProgress(kind, size));
        }
        return 0.0;
    }
}
