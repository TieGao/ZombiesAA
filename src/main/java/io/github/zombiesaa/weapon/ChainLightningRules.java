package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for the Zombie Zapper's chain-lightning bounce (2026-12-20
 * task-47 "电击枪弹射补满").
 *
 * <p>The Zapper always lands {@code specialTargets} hits per trigger pull
 * (4 base / 5 Ultimate). The old chain walked the primary plus each nearby
 * zombie once: with a single zombie in range it hit only once, with two
 * zombies only twice. The rule is now:</p>
 * <ul>
 *   <li>enough living targets (>= specialTargets): hit specialTargets
 *       <b>different</b> targets once each (primary first, then nearest);</li>
 *   <li>fewer living targets: keep bouncing round-robin over only the living
 *       candidates (A→B→A→B…, or A→A→A→A for one target) until
 *       specialTargets hits have landed;</li>
 *   <li>a target that dies is removed from the rotation immediately, so it is
 *       never hit again and the remaining hits keep cycling over the
 *       survivors; when no living target remains the chain stops;</li>
 *   <li>2026-12-22 single-target cap: one target may receive at most
 *       {@link #maxHitsPerTarget(WeaponType)} hits per trigger pull
 *       (2 base Zapper / 3 Ultimate Zapper). With enough different targets the
 *       chain still spends its full 4 / 5 hit budget; with too few targets it
 *       stops once every survivor has reached its cap (e.g. a lone base Zapper
 *       target takes only 2 hits);</li>
 *   <li>kills are counted once per distinct target, never once per hit.</li>
 * </ul>
 *
 * <p>Pure Java (no Bukkit types) so the rotation and kill ledger are covered
 * by the dependency-free weapon self-test.</p>
 */
public final class ChainLightningRules {
    /** Legacy optional auto-lock fallback: frontal cone half-angle in degrees. */
    public static final double AUTO_AIM_HALF_ANGLE_DEGREES = 25.0;

    private ChainLightningRules() {
    }

    /** Total hits per trigger pull for a Zapper form: {@code max(1, specialTargets)}. */
    public static int hitCount(final int specialTargets) {
        return Math.max(1, specialTargets);
    }

    /**
     * Maximum hits the same unit may receive from one Zapper trigger pull:
     * base Zapper 2, Ultimate Zapper 3 (2026-12-22 user rule).
     */
    public static int maxHitsPerTarget(final WeaponType type) {
        return maxHitsPerTarget(type, true);
    }

    /**
     * Maximum hits the same unit may receive from one Zapper trigger pull for
     * the active gameplay mode. Official stops at one hit per target; Enhanced
     * allows 2 (base) / 3 (Ultimate) hits, as in the previous local behavior.
     */
    public static int maxHitsPerTarget(final WeaponType type, final boolean enhancedRepeatHits) {
        if (!enhancedRepeatHits) {
            return 1;
        }
        return type != null && type.getUpgradeLevel() > 0 ? 3 : 2;
    }

    /**
     * Round-robin target rotation over a pool of chain candidates. Pool index 0
     * is the primary target, the following indices are the nearby candidates in
     * distance order. {@link #next()} hands out the next living target and
     * {@link #remove(int)} drops a target that died.
     */
    public static final class BounceRotation {
        private final List<Integer> living = new ArrayList<>();
        private final Map<Integer, Integer> hitsByTarget = new HashMap<>();
        private final int maxHitsPerTarget;
        private int cursor;

        /** Unlimited rotation retained for the generic task-47 rule tests. */
        public BounceRotation(final int poolSize) {
            this(poolSize, Integer.MAX_VALUE);
        }

        public BounceRotation(final int poolSize, final int maxHitsPerTarget) {
            for (int i = 0; i < Math.max(0, poolSize); i++) {
                living.add(i);
            }
            this.maxHitsPerTarget = Math.max(1, maxHitsPerTarget);
        }

        /** Number of targets still in the rotation. */
        public int livingCount() {
            return living.size();
        }

        /**
         * Next pool index in round-robin order that is still alive and below
         * its per-target hit cap, or -1 when no such target remains.
         */
        public int next() {
            if (living.isEmpty()) {
                return -1;
            }
            for (int attempts = 0; attempts < living.size(); attempts++) {
                if (cursor >= living.size()) {
                    cursor = 0;
                }
                final int index = living.get(cursor);
                cursor++;
                if (hitsByTarget.getOrDefault(index, 0) < maxHitsPerTarget) {
                    return index;
                }
            }
            return -1;
        }

        /** Records one delivered hit on {@code poolIndex}. */
        public void recordHit(final int poolIndex) {
            hitsByTarget.merge(poolIndex, 1, Integer::sum);
        }

        /** Removes a target that died (or otherwise stopped being hittable); unknown indices are ignored. */
        public void remove(final int poolIndex) {
            final int position = living.indexOf(poolIndex);
            if (position < 0) {
                return;
            }
            living.remove(position);
            if (position < cursor) {
                cursor--;
            }
            if (cursor >= living.size()) {
                cursor = 0;
            }
        }
    }

    /** Counts a kill at most once per distinct target UUID across one trigger pull. */
    public static final class KillLedger {
        private final Set<UUID> killed = new LinkedHashSet<>();

        /** Records a lethal hit on {@code targetId}; true only the first time that target dies. */
        public boolean recordKill(final UUID targetId) {
            return targetId != null && killed.add(targetId);
        }

        /** Number of distinct targets killed. */
        public int killCount() {
            return killed.size();
        }
    }
}
