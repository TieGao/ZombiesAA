package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.map.MapRules;

/**
 * Zero-based hotbar slot layout for Alien Arcadium, shared by the runtime and
 * the M3 pure tests.
 *
 * <p>Original slots are 1-based; Bukkit's inventory / hotbar API is 0-based.
 * The local evidence (2017 Massive Guide screenshots + NamuWiki/Wiki notes,
 * see {@code 02_数值表/武器资料与机制全解.md} §1.2) gives:</p>
 * <pre>
 *   original slot 1      -> index 0 : melee weapon (Knife / The Puncher)
 *   original slots 2-4   -> index 1-3: three gun slots (AA default)
 *   original slot 5      -> index 4 : active skill (original or Enhanced+ skills)
 *   original slot 6      -> index 5 : unused
 *   original slots 7-9   -> index 6-8: three Perk display slots
 * </pre>
 *
 * <p>No user input or Bukkit types are needed here, so this pure constants
 * holder is also safe to reference from the dependency-free tests.</p>
 *
 * <p><b>R2-04 rules-aware API.</b> The constants and no-rules methods above
 * describe <b>Alien Arcadium</b> (3 gun slots, Perk slots 6..8) and are kept
 * unchanged for existing callers/tests. Runtime code that must honour the
 * active map uses the overloads taking a {@link MapRules} (or null = AA
 * default): {@link #gunSlotCount(MapRules, boolean)},
 * {@link #lastGunSlot(MapRules, boolean)},
 * {@link #isGunSlot(int, MapRules, boolean)} and
 * {@link #isWeaponSlot(int, MapRules, boolean)}. Standard30 returns 2 gun
 * slots until the Extra Weapon perk sets {@code hasExtraWeapon=true} (then 3);
 * its skill slot is still fixed at absolute index 4.</p>
 */
public final class HotbarLayout {
    /** Original slot 1: melee weapon. */
    public static final int MELEE_SLOT = 0;
    /** Original slots 2-4: the three AA gun slots (zero-based 1, 2, 3). */
    public static final int FIRST_GUN_SLOT = 1;
    public static final int LAST_GUN_SLOT = 3;
    /** Original slot 5: active skill. */
    public static final int SKILL_SLOT = 4;
    /**
     * Centre of the nine-slot hotbar. The preparation phase uses it for the
     * Settings item; once RUNNING begins it is the active-skill slot.
     */
    public static final int CENTER_SLOT = SKILL_SLOT;
    /** Original slot 6: intentionally unused. */
    public static final int UNUSED_SLOT = 5;
    /** Original slots 7-9: Perk display icons. */
    public static final int FIRST_PERK_SLOT = 6;
    public static final int LAST_PERK_SLOT = 8;
    /** Number of gun slots available in AA by default. */
    public static final int GUN_SLOT_COUNT = 3;
    /** Number of visible Perk display slots. */
    public static final int PERK_DISPLAY_SLOT_COUNT = 3;

    private HotbarLayout() {
    }

    /** Whether a zero-based hotbar index is one of the three AA gun slots. */
    public static boolean isGunSlot(final int slot) {
        return isGunSlot(slot, null, false);
    }

    /** Rules-aware gun-slot test: AA 3 slots; Standard30 2 (3 with Extra Weapon). */
    public static boolean isGunSlot(final int slot, final MapRules rules, final boolean hasExtraWeapon) {
        return policy(rules).isGunSlot(slot, hasExtraWeapon);
    }

    /** Whether a zero-based hotbar index is one of the three Perk slots. */
    public static boolean isPerkSlot(final int slot) {
        return slot >= FIRST_PERK_SLOT && slot <= LAST_PERK_SLOT;
    }

    /** Whether a zero-based hotbar index is any weapon slot (melee or gun). */
    public static boolean isWeaponSlot(final int slot) {
        return isWeaponSlot(slot, null, false);
    }

    /** Rules-aware melee-or-gun test (see {@link #isGunSlot(int, MapRules, boolean)}). */
    public static boolean isWeaponSlot(final int slot, final MapRules rules, final boolean hasExtraWeapon) {
        return policy(rules).isWeaponSlot(slot, hasExtraWeapon);
    }

    /**
     * Gun slot count for the active rules: AA always 3; Standard30 2 by
     * default, 3 with Extra Weapon. {@code rules == null} uses AA.
     */
    public static int gunSlotCount(final MapRules rules, final boolean hasExtraWeapon) {
        return policy(rules).gunSlotCount(hasExtraWeapon);
    }

    /** Last gun slot index (inclusive) for the active rules; AA 3, Standard30 2/3. */
    public static int lastGunSlot(final MapRules rules, final boolean hasExtraWeapon) {
        return policy(rules).lastGunSlot(hasExtraWeapon);
    }

    private static HotbarPolicy policy(final MapRules rules) {
        return rules == null ? HotbarPolicy.alienArcadium() : rules.hotbar();
    }
}
