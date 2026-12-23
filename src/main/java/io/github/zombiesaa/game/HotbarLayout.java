package io.github.zombiesaa.game;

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
 *   original slot 5      -> index 4 : active skill (Heal / Lightning Rod)
 *   original slot 6      -> index 5 : unused
 *   original slots 7-9   -> index 6-8: three Perk display slots
 * </pre>
 *
 * <p>No user input or Bukkit types are needed here, so this pure constants
 * holder is also safe to reference from the dependency-free tests.</p>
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
        return slot >= FIRST_GUN_SLOT && slot <= LAST_GUN_SLOT;
    }

    /** Whether a zero-based hotbar index is one of the three Perk slots. */
    public static boolean isPerkSlot(final int slot) {
        return slot >= FIRST_PERK_SLOT && slot <= LAST_PERK_SLOT;
    }

    /** Whether a zero-based hotbar index is any weapon slot (melee or gun). */
    public static boolean isWeaponSlot(final int slot) {
        return slot == MELEE_SLOT || isGunSlot(slot);
    }
}
