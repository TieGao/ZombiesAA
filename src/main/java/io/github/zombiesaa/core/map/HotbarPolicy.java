package io.github.zombiesaa.core.map;

/**
 * Pure hotbar slot policy for a map's gun slots (zero-based Bukkit hotbar
 * indices). The absolute slot layout is shared:
 *
 * <pre>
 *   index 0      melee weapon (Knife / The Puncher)
 *   index 1..N   gun slots, N = gunSlotCount(hasExtraWeapon) (1..3)
 *   index 4      active skill / Settings item — ALWAYS slot 5 in original
 *                (1-based) terms, independent of the gun count
 *   index 5      intentionally unused
 *   index 6..8   Perk display slots
 * </pre>
 *
 * <p><b>AA</b> ({@link #alienArcadium()}): three gun slots, always — the
 * Extra Weapon perk does not change the count ({@code 3} with or without it).
 * This is the historical {@code game.HotbarLayout} behaviour.</p>
 *
 * <p><b>Standard30</b> ({@link #standard30()}, the shared DE/BB/PR policy):
 * two gun slots by default, three once {@code Extra Weapon} is owned
 * ({@code gunSlotCount(false) == 2}, {@code gunSlotCount(true) == 3}). The
 * active skill stays at absolute index {@link #SKILL_SLOT} ({@code 4}) in
 * both cases; with two guns, index 3 simply belongs to no gun slot and stays
 * empty. The Extra Weapon unlock itself is not implemented in P2 — runtime
 * callers pass {@code hasExtraWeapon = false} until it exists, so Standard30
 * effectively runs with two gun slots for now.</p>
 *
 * <p>Pure JDK, immutable and stateless; no Bukkit types.</p>
 */
public final class HotbarPolicy {

    /** Zero-based melee slot (original slot 1). */
    public static final int MELEE_SLOT = 0;
    /** First zero-based gun slot (original slot 2). */
    public static final int FIRST_GUN_SLOT = 1;
    /** Highest possible zero-based gun slot in the shared layout (original slot 4). */
    public static final int MAX_GUN_SLOT = 3;
    /** Zero-based active-skill slot (original slot 5) — fixed for every map. */
    public static final int SKILL_SLOT = 4;
    /** Zero-based intentionally unused slot (original slot 6). */
    public static final int UNUSED_SLOT = 5;
    /** First zero-based Perk display slot (original slot 7). */
    public static final int FIRST_PERK_SLOT = 6;
    /** Last zero-based Perk display slot (original slot 9). */
    public static final int LAST_PERK_SLOT = 8;
    /** Number of Perk display slots. */
    public static final int PERK_DISPLAY_SLOT_COUNT = 3;

    private final int baseGunSlotCount;
    private final int maxGunSlotCount;

    private HotbarPolicy(final int baseGunSlotCount, final int maxGunSlotCount) {
        if (baseGunSlotCount < 1 || maxGunSlotCount > MAX_GUN_SLOT || baseGunSlotCount > maxGunSlotCount) {
            throw new IllegalArgumentException("invalid gun slot counts: base=" + baseGunSlotCount
                    + ", max=" + maxGunSlotCount);
        }
        this.baseGunSlotCount = baseGunSlotCount;
        this.maxGunSlotCount = maxGunSlotCount;
    }

    /** AA: three gun slots, with or without Extra Weapon. Fresh immutable instance (no static singleton). */
    public static HotbarPolicy alienArcadium() {
        return new HotbarPolicy(3, 3);
    }

    /** DE/BB/PR (Standard30): two gun slots, three with Extra Weapon. Fresh immutable instance. */
    public static HotbarPolicy standard30() {
        return new HotbarPolicy(2, 3);
    }

    /** Gun slots without Extra Weapon: AA 3, Standard30 2. */
    public int baseGunSlotCount() {
        return baseGunSlotCount;
    }

    /** Gun slots with Extra Weapon: AA 3, Standard30 3. */
    public int maxGunSlotCount() {
        return maxGunSlotCount;
    }

    /**
     * Number of gun slots for the current player: AA always 3; Standard30 2,
     * or 3 when {@code hasExtraWeapon} is true.
     */
    public int gunSlotCount(final boolean hasExtraWeapon) {
        return hasExtraWeapon ? maxGunSlotCount : baseGunSlotCount;
    }

    /** Last gun slot index (inclusive): {@code FIRST_GUN_SLOT + gunSlotCount - 1}. */
    public int lastGunSlot(final boolean hasExtraWeapon) {
        return FIRST_GUN_SLOT + gunSlotCount(hasExtraWeapon) - 1;
    }

    /** Whether zero-based {@code slot} is a gun slot for the current player. */
    public boolean isGunSlot(final int slot, final boolean hasExtraWeapon) {
        return slot >= FIRST_GUN_SLOT && slot <= lastGunSlot(hasExtraWeapon);
    }

    /** Whether zero-based {@code slot} is melee or a gun slot for the current player. */
    public boolean isWeaponSlot(final int slot, final boolean hasExtraWeapon) {
        return slot == MELEE_SLOT || isGunSlot(slot, hasExtraWeapon);
    }

    /** The active skill / Settings item always sits at absolute slot {@link #SKILL_SLOT}. */
    public boolean isSkillSlot(final int slot) {
        return slot == SKILL_SLOT;
    }

    /** Perk display slots are fixed indices 6..8 for every map. */
    public boolean isPerkSlot(final int slot) {
        return slot >= FIRST_PERK_SLOT && slot <= LAST_PERK_SLOT;
    }

    /** Number of Perk display slots (fixed 3). */
    public int perkDisplaySlotCount() {
        return PERK_DISPLAY_SLOT_COUNT;
    }
}
