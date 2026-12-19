package io.github.zombiesaa.components;

import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;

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
 *   <li>Re-rolling a gun the player already owns <b>refills its ammo</b> on
 *       claim.</li>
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
     * Length of the Lucky Chest roll animation before the reward is revealed:
     * 4.0 s normally, halved while Shopping Spree is active — the 2018-09
     * official patch says the power-up "decreases the time it takes to roll".
     * No official frame data exists, so the 4.0 s / 2.0 s pair is a
     * <strong>[remake]</strong> value (previously the roll was only 0.7 s).
     */
    public static final long ROLL_DURATION_TICKS = 80L;
    /** Shopping Spree roll length (half of {@link #ROLL_DURATION_TICKS}). */
    public static final long SPREE_ROLL_DURATION_TICKS = 40L;

    /**
     * Ascending note-block jingle played over the roll, one note per
     * {@link #rollJingleIntervalTicks(boolean)} ticks (major arpeggio, Minecraft
     * note-block pitch units). The original sound ids were never published
     * (见 {@code 10_武器音效与特效/游戏事件音效考证.md} §三·再补 2), so this is
     * a documented <strong>[remake]</strong> melody, not a claimed original.
     */
    private static final float[] ROLL_JINGLE_PITCHES = {
            0.5f, 0.62996f, 0.74915f, 1.0f, 1.25992f,
            1.49831f, 2.0f, 1.49831f, 1.25992f, 2.0f
    };

    /** What should happen when the player tries to claim a rolled reward. */
    public enum ClaimOutcome {
        /** Empty gun slot found: place the gun there. */
        CLAIM_EMPTY_SLOT,
        /** All gun slots full but the held slot is a gun: replace that gun. */
        CLAIM_REPLACE_HELD,
        /** The player already owns this exact gun: refill its ammo. */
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

        /** Whether the player owns this exact weapon form somewhere. */
        public boolean ownsWeapon(final WeaponType type) {
            if (type == null) {
                return false;
            }
            if (type == meleeWeapon) {
                return true;
            }
            return gunSlots.contains(type);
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

    /** Ticks between two jingle notes inside one roll (8 normal / 4 spree). */
    public static long rollJingleIntervalTicks(final boolean shoppingSpree) {
        return Math.max(1L, rollDurationTicks(shoppingSpree) / ROLL_JINGLE_PITCHES.length);
    }

    /** Jingle note pitches in play order (defensive copy; 10 notes). */
    public static float[] rollJinglePitches() {
        return ROLL_JINGLE_PITCHES.clone();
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
        if (inventory.ownsWeapon(type)) {
            return new ClaimDecision(ClaimOutcome.CLAIM_REFILL, -1);
        }
        final int empty = inventory.firstEmptyGunSlot();
        if (empty >= 0) {
            return new ClaimDecision(ClaimOutcome.CLAIM_EMPTY_SLOT, HotbarLayout.FIRST_GUN_SLOT + empty);
        }
        if (inventory.holdingGun()) {
            return new ClaimDecision(ClaimOutcome.CLAIM_REPLACE_HELD, inventory.heldSlot());
        }
        return new ClaimDecision(ClaimOutcome.REJECT_FULL_NOT_HOLDING, -1);
    }
}
