package io.github.zombiesaa.game;

/**
 * Pure slot-role rules for the session inventory guard.
 *
 * <p>Guns may be picked up and swapped among the three gun slots. Every other
 * loadout item (melee weapon, guide, Skill, perk display icon/slot
 * placeholders, Settings) is immovable and can only live in its designated
 * slot(s). Non-loadout items are only placeable in the normal backpack /
 * armor / offhand slots, never in the reserved hotbar slots.</p>
 *
 * <p>Gun-slot placeholders ("Gun #N" light-gray dye) are HUD markers, not
 * items: {@link ItemKind#GUN_PLACEHOLDER} may be swapped between gun slots
 * (number keys / a gun placed into its slot) but must never be picked up onto
 * the cursor, dropped, or handed to the player.</p>
 */
public final class InventorySlotRules {
    public enum ItemKind {
        EMPTY, GUN, GUN_PLACEHOLDER, MELEE, SKILL, PERK, GUIDE, SETTINGS, BED, OTHER
    }

    /** What the guard does with a plain left/right click in the player's own inventory. */
    public enum ClickAction {
        /** Let vanilla handle the click. */
        ALLOW,
        /** Cancel the click and leave everything as it is. */
        DENY,
        /** Cancel; move the cursor gun into the clicked gun slot and clear the cursor. */
        PLACE_GUN_CLEAR_CURSOR,
        /** Cancel; put the cursor gun back into a gun slot and clear the cursor. */
        RETURN_CURSOR_GUN,
        /** Cancel; discard the placeholder marker sitting on the cursor. */
        CLEAR_CURSOR
    }

    /** A slot outside the nine-slot hotbar (backpack, armor or offhand). */
    public static final int NOT_HOTBAR = -1;

    private InventorySlotRules() {
    }

    public static boolean isGunSlot(final int slot) {
        return slot >= HotbarLayout.FIRST_GUN_SLOT && slot <= HotbarLayout.LAST_GUN_SLOT;
    }

    /** Whether an item of {@code kind} may end up in hotbar index {@code slot} (or -1). */
    public static boolean allowedAt(final ItemKind kind, final int slot, final GamePhase phase) {
        if (kind == null || kind == ItemKind.EMPTY) {
            return true;
        }
        final boolean countdown = phase == GamePhase.COUNTDOWN;
        return switch (kind) {
            case GUN, GUN_PLACEHOLDER -> isGunSlot(slot);
            case MELEE -> !countdown && slot == HotbarLayout.MELEE_SLOT;
            case GUIDE -> countdown && slot == HotbarLayout.MELEE_SLOT;
            case SKILL -> !countdown && slot == HotbarLayout.SKILL_SLOT;
            case SETTINGS -> countdown && slot == HotbarLayout.CENTER_SLOT;
            case BED -> countdown && slot == HotbarLayout.LAST_PERK_SLOT;
            case PERK -> !countdown && slot >= HotbarLayout.FIRST_PERK_SLOT
                    && slot <= HotbarLayout.LAST_PERK_SLOT;
            case OTHER -> slot == NOT_HOTBAR;
            case EMPTY -> true;
        };
    }

    /** Only guns (including gun-slot placeholders) and normal non-loadout items can be moved. */
    public static boolean isMovable(final ItemKind kind) {
        return kind == null || kind == ItemKind.EMPTY || kind == ItemKind.GUN
                || kind == ItemKind.GUN_PLACEHOLDER || kind == ItemKind.OTHER;
    }

    /** Loadout items that must never be dropped, moved to offhand or moved to another player slot. */
    public static boolean isProtected(final ItemKind kind) {
        return kind == ItemKind.GUN || kind == ItemKind.GUN_PLACEHOLDER || kind == ItemKind.MELEE
                || kind == ItemKind.SKILL || kind == ItemKind.PERK || kind == ItemKind.GUIDE
                || kind == ItemKind.SETTINGS || kind == ItemKind.BED;
    }

    /**
     * Decides how the loadout guard handles a left/right click in the player's
     * own inventory view.
     *
     * <p>Rules:</p>
     * <ul>
     *   <li>an empty cursor never picks up a placeholder dye (nor a locked
     *       loadout item), but may pick up a real gun or an ordinary item;</li>
     *   <li>a gun clicked onto a gun slot: empty slot = normal placement, real
     *       gun = normal gun-for-gun swap, placeholder = the gun goes in and
     *       the placeholder is replaced by air on the cursor;</li>
     *   <li>a gun clicked anywhere it may not live (backpack, armor, offhand,
     *       another role slot) is returned to a gun slot and the cursor is
     *       cleared — the gun never stays stuck on the cursor;</li>
     *   <li>a placeholder sitting on the cursor is discarded (defensive);</li>
     *   <li>ordinary items follow the pre-existing role-slot rules.</li>
     * </ul>
     *
     * @param cursorKind kind of the item on the cursor
     * @param slotKind   kind of the item in the clicked slot
     * @param hotbarSlot clicked slot as a 0-8 hotbar index, or {@link #NOT_HOTBAR}
     * @param phase      current session phase
     * @return the action the listener must apply to the (cancellable) click
     */
    public static ClickAction decideClick(final ItemKind cursorKind, final ItemKind slotKind,
                                          final int hotbarSlot, final GamePhase phase) {
        final ItemKind cursor = cursorKind == null ? ItemKind.EMPTY : cursorKind;
        final ItemKind slot = slotKind == null ? ItemKind.EMPTY : slotKind;
        if (cursor == ItemKind.GUN_PLACEHOLDER) {
            return ClickAction.CLEAR_CURSOR;
        }
        if (cursor == ItemKind.EMPTY) {
            if (slot == ItemKind.EMPTY || slot == ItemKind.OTHER) {
                return ClickAction.ALLOW;
            }
            if (slot == ItemKind.GUN_PLACEHOLDER) {
                return ClickAction.DENY;
            }
            return isMovable(slot) ? ClickAction.ALLOW : ClickAction.DENY;
        }
        if (cursor == ItemKind.GUN) {
            if (!allowedAt(cursor, hotbarSlot, phase)) {
                return ClickAction.RETURN_CURSOR_GUN;
            }
            if (slot == ItemKind.GUN_PLACEHOLDER) {
                return ClickAction.PLACE_GUN_CLEAR_CURSOR;
            }
            if (slot == ItemKind.EMPTY || slot == ItemKind.GUN) {
                return ClickAction.ALLOW;
            }
            return ClickAction.RETURN_CURSOR_GUN;
        }
        if (!isMovable(cursor) || !allowedAt(cursor, hotbarSlot, phase)) {
            return ClickAction.DENY;
        }
        if (slot == ItemKind.GUN_PLACEHOLDER) {
            return ClickAction.DENY;
        }
        if (slot != ItemKind.EMPTY && !isMovable(slot)) {
            return ClickAction.DENY;
        }
        return ClickAction.ALLOW;
    }
}
