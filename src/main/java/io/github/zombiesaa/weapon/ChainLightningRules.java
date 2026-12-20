package io.github.zombiesaa.weapon;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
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
 *   <li>kills are counted once per distinct target, never once per hit.</li>
 * </ul>
 *
 * <p>Pure Java (no Bukkit types) so the rotation and kill ledger are covered
 * by the dependency-free weapon self-test.</p>
 */
public final class ChainLightningRules {
    private ChainLightningRules() {
    }

    /** Total hits per trigger pull for a Zapper form: {@code max(1, specialTargets)}. */
    public static int hitCount(final int specialTargets) {
        return Math.max(1, specialTargets);
    }

    /**
     * Round-robin target rotation over a pool of chain candidates. Pool index 0
     * is the primary target, the following indices are the nearby candidates in
     * distance order. {@link #next()} hands out the next living target and
     * {@link #remove(int)} drops a target that died.
     */
    public static final class BounceRotation {
        private final List<Integer> living = new ArrayList<>();
        private int cursor;

        public BounceRotation(final int poolSize) {
            for (int i = 0; i < Math.max(0, poolSize); i++) {
                living.add(i);
            }
        }

        /** Number of targets still in the rotation. */
        public int livingCount() {
            return living.size();
        }

        /** Next living pool index in round-robin order, or -1 when every target is gone. */
        public int next() {
            if (living.isEmpty()) {
                return -1;
            }
            if (cursor >= living.size()) {
                cursor = 0;
            }
            final int index = living.get(cursor);
            cursor++;
            return index;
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
