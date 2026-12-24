package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.LuckyReward;

import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure claim rules for the Lucky Chest's 10-second pickup window. No Bukkit /
 * Paper types, so the whole decision table is exercised by
 * {@code M4ComponentSelfTest} without a server.
 *
 * <h2>Original mechanics (see {@code 03_地图与玩法/玩法机制详解.md} §五)</h2>
 * <ul>
 *   <li>A rolled reward floats above the chest mouth for 10 seconds; the
 *       player claims it by right-clicking the floating reward (or, as a
 *       fallback, the chest itself).</li>
 *   <li>A gun fills an <b>empty gun slot</b> first. When every gun slot is
 *       full the player must be <b>holding the gun to replace</b> (the same
 *       rule as the wall gun shops).</li>
 *   <li>Rolling a gun whose <b>family the player already owns in any form</b>
 *       (exact form or an upgraded form, e.g. base Rainbow Rifle while owning
 *       Rainbow Rifle III) <b>refills the actually owned form's ammo</b> on
 *       claim. It never occupies an empty slot, replaces or downgrades the
 *       owned weapon (2026-12-21 task-24 feedback).</li>
 *   <li>Re-rolling the Puncher when one is already owned <b>cannot be
 *       claimed</b>; the duplicate must be left to vanish.</li>
 *   <li>A skill (Heal / Lightning Rod) always goes to the skill slot and never
 *       occupies a gun slot.</li>
 * </ul>
 *
 * <p>The service layer ({@link LuckyChestClaimService}) builds a
 * {@link ClaimInventory} snapshot from the live Bukkit inventory, calls
 * {@link #decide}, and applies the returned {@link ClaimDecision}.</p>
 */
public final class LuckyChestClaimRules {
    /** How long a revealed reward waits to be claimed (the original 10 s). */
    public static final long CLAIM_WINDOW_MILLIS = 10_000L;

    /**
     * Length of the Lucky Chest roll before the reward is revealed, in server
     * ticks (20 TPS): <b>181 ticks</b> = 9.05 s.
     *
     * <p>This is the A-level capture of 2026-12-19 22:24 (see
     * {@code 10_武器音效与特效/游戏事件音效考证.md} §3D.1 and the raw
     * {@code 原始资料/幸运箱抽奖实抓_sound_sequence_2026-12-19_22-24-18-311.json}):
     * the sequence starts with {@code block.chest.open} at t=0 and its 20th
     * {@code block.note_block.pling} lands at t=9032 ms = 180.64 ticks,
     * rounded up to 181 so the final note is not cut off. It replaces the
     * earlier 4.0 s / 80 tick {@code [remake]} guess.</p>
     */
    public static final long ROLL_DURATION_TICKS = 181L;

    /**
     * Shopping Spree roll length in server ticks: <b>68 ticks</b> = 3.4 s.
     * The NamuWiki footnote (draw time 9 s → 3.4 s, see the same doc §3D)
     * is B-level and Shopping Spree was not part of the capture.
     *
     * <p><b>2026-12-21 19:35 user feedback:</b> under Shopping Spree the chest
     * plays only the first {@link #SPREE_ROLL_NOTE_COUNT} = 10 pling notes at
     * the <b>original captured rate</b> (ticks 6, 10, 16, 23, 27, 35, 41, 48,
     * 57, 67) and then ends — it does <b>not</b> speed up or squeeze all 20
     * notes into the 68 ticks. The 10th note lands on tick 67 and the reward
     * is revealed at tick 68 (3.4 s). The earlier [remake] proportional
     * squeeze is removed.</p>
     */
    public static final long SPREE_ROLL_DURATION_TICKS = 68L;

    /** Captured normal roll length in milliseconds (A-level: 9032 ms). */
    public static final int ROLL_DURATION_MILLIS = 9032;
    /** Shopping Spree roll length in milliseconds (B-level NamuWiki: 3.4 s). */
    public static final int SPREE_ROLL_DURATION_MILLIS = 3400;
    /** Server tick length in milliseconds (normal difficulty, 20 TPS). */
    private static final double MILLIS_PER_TICK = 50.0;

    /** Volume of the captured {@code block.chest.open} at t=0 (A-level: 1.0). */
    public static final float CHEST_OPEN_VOLUME = 1.0f;
    /** Pitch of the captured {@code block.chest.open} at t=0 (A-level: 1.0). */
    public static final float CHEST_OPEN_PITCH = 1.0f;
    /** Volume of every captured roll {@code block.note_block.pling} (A-level: 2.0). */
    public static final float ROLL_NOTE_VOLUME = 2.0f;

    /**
     * The four-note roll motif captured on 2026-12-19 22:24 (A-level):
     * {@code 0.63492066 → 1.0 → 1.4920635 → 1.0} (low → middle → high →
     * middle, Minecraft note-block pitch units). The middle pitch 1.0 occurs
     * twice per round; the low/high pitches sit roughly ±7 semitones around
     * the vanilla middle note.
     */
    private static final float[] ROLL_NOTE_MOTIF = {
            0.63492066f, 1.0f, 1.4920635f, 1.0f
    };
    /** How many times the motif repeats in one roll (captured: 5 rounds). */
    private static final int ROLL_NOTE_ROUNDS = 5;
    /** Total number of {@code block.note_block.pling} notes in one roll: 20. */
    public static final int ROLL_NOTE_COUNT = ROLL_NOTE_MOTIF.length * ROLL_NOTE_ROUNDS;
    /**
     * Number of pling notes under Shopping Spree: <b>10</b> — the first 10 of
     * the captured 20, played at the original captured rate (user
     * 2026-12-21 19:35: "以原速率响10次结束 而不是加速响").
     */
    public static final int SPREE_ROLL_NOTE_COUNT = 10;

    /**
     * Captured start offset of each roll {@code block.note_block.pling} in
     * milliseconds after the chest open at t=0, in play order (A-level
     * timeline, {@code §3D.1}): 278, 520, 779, 1165, 1366, 1753, 2070, 2424,
     * 2860, 3346, 3807, 4217, 4777, 5322, 6004, 6422, 7076, 7739, 8411, 9032.
     * Only the gap between consecutive notes grows overall (a ritardando);
     * the raw capture's small jitter is kept verbatim. There are no HAT
     * ticks, no experience-orb sounds and no button clicks in the capture.
     */
    private static final int[] ROLL_NOTE_OFFSET_MILLIS = {
            278, 520, 779, 1165, 1366, 1753, 2070, 2424, 2860, 3346,
            3807, 4217, 4777, 5322, 6004, 6422, 7076, 7739, 8411, 9032
    };

    /** {@link #ROLL_NOTE_MOTIF} repeated {@link #ROLL_NOTE_ROUNDS} times. */
    private static final float[] ROLL_NOTE_PITCHES = buildRollNotePitches();

    private static float[] buildRollNotePitches() {
        final float[] pitches = new float[ROLL_NOTE_COUNT];
        for (int i = 0; i < pitches.length; i++) {
            pitches[i] = ROLL_NOTE_MOTIF[i % ROLL_NOTE_MOTIF.length];
        }
        return pitches;
    }

    /** What should happen when the player tries to claim a rolled reward. */
    public enum ClaimOutcome {
        /** Empty gun slot found: place the gun there. */
        CLAIM_EMPTY_SLOT,
        /** All gun slots full but the held slot is a gun: replace that gun. */
        CLAIM_REPLACE_HELD,
        /**
         * The player already owns this gun family in some form: refill the
         * actually owned form's ammo; never place/replace/downgrade the gun.
         */
        CLAIM_REFILL,
        /** A new Puncher replaces the melee (Knife) slot. */
        CLAIM_MELEE,
        /** A skill goes to the skill slot (may replace an existing skill). */
        CLAIM_SKILL,
        /** Puncher already owned: refuse, wait for the duplicate to expire. */
        REJECT_DUPLICATE_PUNCHER,
        /** Gun slots full and the player is not holding a gun: refuse. */
        REJECT_FULL_NOT_HOLDING,
        /** The 10 s claim window has passed. */
        EXPIRED,
        /** Unknown reward / weapon id. */
        INVALID
    }

    /**
     * The claim decision: an outcome plus the zero-based hotbar slot to write
     * for the slot-based outcomes ({@code -1} when no slot applies).
     */
    public record ClaimDecision(ClaimOutcome outcome, int targetSlot) {
        public ClaimDecision {
            if (outcome == null) {
                throw new IllegalArgumentException("claim outcome must not be null");
            }
        }
    }

    /**
     * A dependency-free snapshot of the parts of the player's inventory the
     * claim rules care about. {@code gunSlots} is ordered from
     * {@link HotbarLayout#FIRST_GUN_SLOT} to {@link HotbarLayout#LAST_GUN_SLOT};
     * a {@code null} entry means an empty (air) gun slot.
     */
    public record ClaimInventory(List<WeaponType> gunSlots, WeaponType meleeWeapon,
                                 int heldSlot, WeaponType heldWeapon) {
        public ClaimInventory {
            // Gun-slot entries may legitimately be null (an empty slot), so a
            // plain List.copyOf (which rejects nulls) cannot be used here.
            gunSlots = gunSlots == null ? List.of()
                    : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(gunSlots));
        }

        /**
         * Whether the player owns <b>any form of this weapon's family</b>
         * somewhere in the hotbar: owning Rainbow Rifle III counts for a
         * rolled base Rainbow Rifle (task-24), and the exact form counts too.
         * Use {@link #ownedFirearmsInFamily(WeaponFamily)} to find which
         * actual forms must be refilled.
         */
        public boolean ownsWeapon(final WeaponType type) {
            return type != null && ownsFamily(type.getFamily());
        }

        /**
         * Distinct firearm forms actually present in the gun slots whose
         * family is {@code family}, in gun-slot order. Empty slots and other
         * families are ignored; melee forms are not returned.
         */
        public List<WeaponType> ownedFirearmsInFamily(final WeaponFamily family) {
            if (family == null) {
                return List.of();
            }
            final List<WeaponType> forms = new ArrayList<>();
            for (final WeaponType gun : gunSlots) {
                if (gun != null && gun.isFirearm() && gun.getFamily() == family
                        && !forms.contains(gun)) {
                    forms.add(gun);
                }
            }
            return List.copyOf(forms);
        }

        /** Whether the player owns any form of {@code family} (Puncher check). */
        public boolean ownsFamily(final WeaponFamily family) {
            if (family == null) {
                return false;
            }
            if (meleeWeapon != null && meleeWeapon.getFamily() == family) {
                return true;
            }
            for (final WeaponType gun : gunSlots) {
                if (gun != null && gun.getFamily() == family) {
                    return true;
                }
            }
            return false;
        }

        /** Position (0-based within gun slots) of the first empty gun slot, or -1. */
        public int firstEmptyGunSlot() {
            for (int i = 0; i < gunSlots.size(); i++) {
                if (gunSlots.get(i) == null) {
                    return i;
                }
            }
            return -1;
        }

        /**
         * 2026-12-22 slot rule: a held empty gun slot wins over the lowest
         * empty slot; otherwise the normal lowest-first search applies.
         */
        public int firstEmptyGunSlotPreferHeld() {
            if (HotbarLayout.isGunSlot(heldSlot) && heldWeapon == null) {
                final int index = heldSlot - HotbarLayout.FIRST_GUN_SLOT;
                if (index >= 0 && index < gunSlots.size() && gunSlots.get(index) == null) {
                    return index;
                }
            }
            return firstEmptyGunSlot();
        }

        /** Whether the held slot is a gun slot and holds a firearm. */
        public boolean holdingGun() {
            return HotbarLayout.isGunSlot(heldSlot) && heldWeapon != null && heldWeapon.isFirearm();
        }
    }

    private LuckyChestClaimRules() {
    }

    /** Roll length in ticks for a normal / Shopping Spree chest. */
    public static long rollDurationTicks(final boolean shoppingSpree) {
        return shoppingSpree ? SPREE_ROLL_DURATION_TICKS : ROLL_DURATION_TICKS;
    }

    /**
     * Jingle note pitches in play order for a normal chest (defensive copy,
     * {@link #ROLL_NOTE_COUNT} = 20 notes): the captured four-note motif
     * {@code 0.63492066, 1.0, 1.4920635, 1.0} repeated five times.
     */
    public static float[] rollJinglePitches() {
        return ROLL_NOTE_PITCHES.clone();
    }

    /**
     * Jingle note pitches in play order for a normal / Shopping Spree chest
     * (defensive copy): {@link #ROLL_NOTE_COUNT} = 20 notes for a normal roll;
     * under Shopping Spree only the first {@link #SPREE_ROLL_NOTE_COUNT} = 10
     * notes of the same captured motif play (user 2026-12-21 19:35: the chest
     * rings at the original rate 10 times and then ends).
     */
    public static float[] rollJinglePitches(final boolean shoppingSpree) {
        if (shoppingSpree) {
            return java.util.Arrays.copyOf(ROLL_NOTE_PITCHES, SPREE_ROLL_NOTE_COUNT);
        }
        return ROLL_NOTE_PITCHES.clone();
    }

    /**
     * Captured start offset in milliseconds of roll note {@code index}
     * (0-based, 0..19) relative to the chest open at t=0 (A-level capture,
     * {@code §3D.1}).
     *
     * @throws IndexOutOfBoundsException if {@code index} is outside 0..19
     */
    public static int rollNoteOffsetMillis(final int index) {
        if (index < 0 || index >= ROLL_NOTE_OFFSET_MILLIS.length) {
            throw new IndexOutOfBoundsException(
                    "roll note index " + index + " outside 0.." + (ROLL_NOTE_COUNT - 1));
        }
        return ROLL_NOTE_OFFSET_MILLIS[index];
    }

    /**
     * Tick offset (relative to the chest open at t=0) at which roll note
     * {@code index} plays.
     * <ul>
     *   <li><b>Normal</b>: captured milliseconds → ticks, rounded to nearest:
     *       {@code round(ms / 50)} — e.g. 278 ms → 6 ticks, 9032 ms → 181
     *       ticks (the last note lands on the reveal tick, which is scheduled
     *       after the roll task so the note plays first).</li>
     *   <li><b>Shopping Spree</b> (user 2026-12-21 19:35): only the first
     *       {@link #SPREE_ROLL_NOTE_COUNT} = 10 captured notes play, at the
     *       <b>original captured rate</b> — the same {@code round(ms / 50)}
     *       offsets as the normal roll: 6, 10, 16, 23, 27, 35, 41, 48, 57,
     *       67 ticks. The 10th note lands on tick 67; the reward is revealed
     *       at tick 68 (the 3.4 s Spree roll length). No speed-up / squeeze.</li>
     * </ul>
     *
     * @throws IndexOutOfBoundsException if {@code index} is outside 0..19 for
     *                                   a normal roll, or outside 0..9 under
     *                                   Shopping Spree
     */
    public static long rollNoteOffsetTicks(final int index, final boolean shoppingSpree) {
        if (shoppingSpree) {
            if (index < 0 || index >= SPREE_ROLL_NOTE_COUNT) {
                throw new IndexOutOfBoundsException(
                        "Shopping Spree roll note index " + index + " outside 0.."
                                + (SPREE_ROLL_NOTE_COUNT - 1));
            }
            // Original captured rate: the first 10 captured notes, not squeezed.
            return Math.round(ROLL_NOTE_OFFSET_MILLIS[index] / MILLIS_PER_TICK);
        }
        final int millis = rollNoteOffsetMillis(index);
        return Math.round(millis / MILLIS_PER_TICK);
    }

    /**
     * Pure roll-exhibit cycle for the Lucky Chest's top display ("每个音阶更换
     * 一个展示武器"): index into the chest's reward pool of the item exhibited
     * after {@code notesPlayed} pling notes have sounded.
     *
     * <p>Before the first pling ({@code notesPlayed == 0}) the chest already
     * shows pool item 0; each roll pling note advances to the next pool entry
     * in map order and wraps around ({@code notesPlayed % poolSize}). A normal
     * roll plays 20 notes (with the bundled 8-item AA pool the exhibit cycles
     * 2.5 times: 20 % 8 = 4); Shopping Spree plays only the first 10 notes, so
     * its exhibit advances 10 times (10 % 8 = 2). A non-positive pool size or
     * note count yields index 0 (the caller's single-item fallback).</p>
     */
    public static int rollDisplayIndex(final int notesPlayed, final int poolSize) {
        if (poolSize <= 0 || notesPlayed <= 0) {
            return 0;
        }
        return notesPlayed % poolSize;
    }

    /**
     * Parses a map's {@code lucky-chest-pool} tokens into the exhibit cycle
     * order used by the roll hologram / preview item. Malformed or unknown
     * tokens are skipped (the same tolerance as the roll itself); when no
     * token survives — or the map has no pool — the single {@code fallback}
     * reward is exhibited instead so the roll sign always has a current item.
     *
     * @return an unmodifiable list in map/pool order (never {@code null})
     */
    public static List<LuckyReward> rollDisplayPool(final List<String> poolTokens,
                                                    final LuckyReward fallback) {
        final java.util.ArrayList<LuckyReward> pool = new java.util.ArrayList<>();
        if (poolTokens != null) {
            for (final String token : poolTokens) {
                try {
                    pool.add(LuckyReward.parse(token));
                } catch (final IllegalArgumentException ignored) {
                    // A later catalog change may invalidate a configured token.
                }
            }
        }
        if (pool.isEmpty() && fallback != null) {
            pool.add(fallback);
        }
        return List.copyOf(pool);
    }

    /**
     * Whether {@code now} is at or past the claim deadline. A non-positive
     * deadline means "not yet revealed" and is never expired.
     */
    public static boolean isExpired(final long expiresAtMillis, final long now) {
        return expiresAtMillis > 0L && now >= expiresAtMillis;
    }

    /**
     * The full claim decision table for one reward against one inventory
     * snapshot at {@code now}.
     */
    public static ClaimDecision decide(final LuckyReward reward, final ClaimInventory inventory,
                                       final long expiresAtMillis, final long now) {
        if (reward == null || inventory == null) {
            return new ClaimDecision(ClaimOutcome.INVALID, -1);
        }
        if (isExpired(expiresAtMillis, now)) {
            return new ClaimDecision(ClaimOutcome.EXPIRED, -1);
        }
        if (reward.kind() == LuckyReward.Kind.SKILL) {
            return new ClaimDecision(ClaimOutcome.CLAIM_SKILL, HotbarLayout.SKILL_SLOT);
        }
        final WeaponType type = WeaponType.byId(reward.id());
        if (type == null) {
            return new ClaimDecision(ClaimOutcome.INVALID, -1);
        }
        if (type.isMelee()) {
            // Puncher family: replaces the melee (Knife) slot, but a duplicate
            // Puncher cannot be picked up and must be left to vanish.
            if (inventory.ownsFamily(WeaponFamily.PUNCHER)) {
                return new ClaimDecision(ClaimOutcome.REJECT_DUPLICATE_PUNCHER, -1);
            }
            return new ClaimDecision(ClaimOutcome.CLAIM_MELEE, HotbarLayout.MELEE_SLOT);
        }
        // task-24: any owned form of the rolled family (same or upgraded)
        // refills the actual owned gun(s) instead of filling an empty slot or
        // replacing/downgrading the carried form.
        if (inventory.ownsWeapon(type)) {
            return new ClaimDecision(ClaimOutcome.CLAIM_REFILL, -1);
        }
        final int empty = inventory.firstEmptyGunSlotPreferHeld();
        if (empty >= 0) {
            return new ClaimDecision(ClaimOutcome.CLAIM_EMPTY_SLOT, HotbarLayout.FIRST_GUN_SLOT + empty);
        }
        if (inventory.holdingGun()) {
            return new ClaimDecision(ClaimOutcome.CLAIM_REPLACE_HELD, inventory.heldSlot());
        }
        return new ClaimDecision(ClaimOutcome.REJECT_FULL_NOT_HOLDING, -1);
    }

    /**
     * task-24: refills the live {@link WeaponState} of every firearm of
     * {@code family} actually present in {@code inventory}'s gun slots (e.g.
     * Rainbow Rifle III when the rolled reward was base Rainbow Rifle). Never
     * creates, replaces, removes or moves any item; returns the forms whose
     * state was refilled.
     */
    public static List<WeaponType> refillOwnedFamilyFirearms(final ClaimInventory inventory,
                                                             final WeaponFamily family,
                                                             final GamePlayer player) {
        if (inventory == null || family == null || player == null) {
            return List.of();
        }
        final List<WeaponType> refilled = new ArrayList<>();
        for (final WeaponType owned : inventory.ownedFirearmsInFamily(family)) {
            final WeaponState state = player.getWeapon(owned);
            if (state != null) {
                state.refill();
                refilled.add(owned);
            }
        }
        return List.copyOf(refilled);
    }
}
