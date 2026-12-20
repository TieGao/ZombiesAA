package io.github.zombiesaa.zombie;

/**
 * Pure rules for the AA Slime / Magma Cube behaviours (M5).
 *
 * <ul>
 *   <li><b>Mega Blob / Mega Magma — 7-stage death split.</b> From the user's
 *   2026-12-19 18:2x live data ({@code docs/AA_MegaBlob分裂7阶段.md}), the cube
 *   kings split along the chain
 *   {@code NBT Size 23 → 15 → 11 → 7 → 3 → 1 → 0} (internal 24→16→12→8→4→2→1).
 *   Stages 1–3 have plugin-specified HP 900 / 324 / 144; stages 4–7 fall back
 *   to {@code (Size + 1)²} = 64 / 16 / 4 / 1. Each death spawns 2–4 children
 *   of the next stage; a Size-0 child (stage 7) no longer splits.</li>
 *   <li><b>Growth — small blobs.</b> {@code blob} / {@code magma_blob} spawn
 *   tiny (size 1) and slowly grow 1 → 2 → 4 → 9 (one stage every
 *   {@link #GROW_INTERVAL_MILLIS}). The final Size 9 and the two full-size
 *   max-health values 140 (Slime Blob) / 206 (Magma Blob) come from the user's
 *   2026-12-20 00:54:42 WorldTools capture
 *   ({@code out/_user_zips/aa_slimes_cubes_entities.json}: two Size-9
 *   {@code minecraft:magma_cube}, max_health 206.0 / 140.0, movement_speed
 *   0.30). The 140/206 tier-to-species split and the intermediate-stage
 *   stats are documented [remake] values — both captured entities were magma
 *   cubes. They do NOT split on death (the user's correction: growing blobs
 *   are the main money path).</li>
 * </ul>
 *
 * <p>The 7-stage chain children keep their normal family kind
 * ({@code BLOB} / {@code MAGMA_BLOB}) and are flagged at runtime so they do not
 * take the growth path (see {@code ZombieManager.splitCubeOnDeath}).</p>
 */
public final class CubeSplitRules {
    // ----------------------------------------------------- 7-stage split chain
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

    /** Vanilla: {@code 2 + random.nextInt(3)} children. */
    public static final int MIN_CHILDREN = 2;
    public static final int MAX_CHILDREN = 4;
    /** Bound for the random roll passed to {@link #childCount(int)} ({@code random.nextInt(3)}). */
    public static final int CHILD_ROLL_BOUND = 3;

    /** Growth stages of a small blob: spawn tiny (1), medium (2), large (4), full Size 9 (captured). */
    public static final int[] GROWTH_SIZES = {1, 2, 4, 9};
    /** Size a growing blob is spawned at. */
    public static final int INITIAL_GROWTH_SIZE = 1;
    /** Fully grown blob size: NBT Size 9, from the 2026-12-20 capture. */
    public static final int FULL_SIZE = 9;
    /**
     * Full-size Slime Blob max health. [remake] tier assignment: the capture
     * only found magma cubes (140 and 206); the lower value is assigned to the
     * weaker slime blob and the higher value to Magma Blob (see verify doc).
     */
    public static final double BLOB_FULL_HEALTH = 140.0;
    /** Full-size Magma Blob max health: captured Size-9 magma cube max_health base 206.0. */
    public static final double MAGMA_BLOB_FULL_HEALTH = 206.0;
    /**
     * Full-size manual melee damage of a growing Slime Blob. The 2026-12-20
     * xAlign table gives {@code blob} Attack Power 0.0 (it is not a base
     * melee attacker); this independent constant keeps the plugin's manual
     * cube melee at the old playable 2.0 so Slime Blobs do not become
     * harmless. [remake]
     */
    public static final double BLOB_MELEE_DAMAGE = 2.0;
    /** Full-size manual melee damage of a growing Magma Blob (same rationale as {@link #BLOB_MELEE_DAMAGE}, old 3.0). */
    public static final double MAGMA_BLOB_MELEE_DAMAGE = 3.0;
    /** [remake] time between two growth stages (1→2, 2→4, 4→9): 5 s each (≈15 s to full size). */
    public static final long GROW_INTERVAL_MILLIS = 5000L;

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

    /** True when {@code size} is one of the 7 chain stages. */
    public static boolean isChainSize(final int size) {
        for (final int stage : SPLIT_CHAIN_SIZES) {
            if (stage == size) {
                return true;
            }
        }
        return false;
    }

    /**
     * Next NBT Size after {@code size} in the 7-stage chain
     * (23→15→11→7→3→1→0), or {@code -1} when {@code size} is not a chain stage
     * or is the terminal stage (0).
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
     * Mega Magma armour by stage: the stage-1 king gets the 90 full-armour cap,
     * every smaller stage gets the documented default {@code (Size + 1) × 3}.
     */
    public static double megaMagmaArmor(final int size) {
        if (size >= KING_SIZE) {
            return MEGA_MAGMA_KING_ARMOR;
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
     * Next growth stage size after {@code currentSize} ({@code 1 -> 2},
     * {@code 2 -> 4}, {@code 4 -> 9}), or {@code -1} when already at the
     * captured full size 9 / unknown.
     */
    public static int nextGrowthSize(final int currentSize) {
        for (int i = 0; i < GROWTH_SIZES.length - 1; i++) {
            if (GROWTH_SIZES[i] == currentSize) {
                return GROWTH_SIZES[i + 1];
            }
        }
        return -1;
    }

    // ----------------------------------------------------------- stats by size

    /**
     * Max health of a growing small blob at {@code size}: full Size 9 returns
     * the capture-anchored 140.0 (Slime Blob) / 206.0 (Magma Blob); earlier
     * stages 1/2/4 keep the old vanilla size&sup2; placeholders (1/4/16)
     * [remake]. Only the growth path uses this; the Mega split chain uses
     * {@link #splitHealth(int)} and must not be changed by these values.
     */
    public static double growthHealth(final ZombieKind kind, final int size) {
        if (size == FULL_SIZE) {
            if (kind == ZombieKind.BLOB) {
                return BLOB_FULL_HEALTH;
            }
            if (kind == ZombieKind.MAGMA_BLOB) {
                return MAGMA_BLOB_FULL_HEALTH;
            }
        }
        return (double) size * size;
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
     * split, not a melee hit. Used by {@code ZombieManager.tickSlimeWalking}
     * and by {@link #growthAttackDamage}. [remake]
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
     * Attack damage attribute of a growing small blob at {@code size}: the
     * independent full-size melee value scaled linearly by
     * {@code size / FULL_SIZE} (size / 9) [remake] — blob 2.0/9, 4.0/9, 8.0/9,
     * 2.0 and magma_blob 1/3, 2/3, 4/3, 3.0 for size 1 / 2 / 4 / 9. (The
     * capture's magma cube NBT has no attack_damage attribute, so this stays
     * a [remake] value and the manual melee uses {@link #meleeAttackDamage}.)
     */
    public static double growthAttackDamage(final ZombieKind kind, final int size) {
        return scaledAttackDamage(meleeAttackDamage(kind), FULL_SIZE, size);
    }
}
