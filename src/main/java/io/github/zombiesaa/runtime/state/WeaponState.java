package io.github.zombiesaa.runtime.state;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Future data shape for runtime-owned weapon bookkeeping: burst flags and
 * feedback throttle timestamps (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3. In particular this class is <b>not</b>
 * {@code io.github.zombiesaa.core.session.WeaponState}: per-weapon magazine, reserve
 * ammo, reload and next-fire authority stays in
 * {@code GamePlayer}'s weapon states. The {@code fireCooldownUntilMillis}
 * view below is only a planned per-player/per-weapon aggregate for a future
 * weapon service; it must never be mutated independently of the real weapon
 * state.</p>
 *
 * <p>Source mapping:</p>
 * <ul>
 *   <li>{@code activeBursts}, {@code burstTasks} (count only) &lt;-
 *       {@code RuntimeSupport.activeBursts}, {@code RuntimeSupport.burstTasks}
 *       (the actual {@code BukkitTask} handles stay in the Bukkit layer)</li>
 *   <li>{@code outOfAmmoMessageAt}, {@code armorShopHintAt} &lt;-
 *       {@code WeaponCombat.outOfAmmoMessageAt}, {@code WeaponCombat.armorShopHintAt}</li>
 *   <li>{@code fireCooldownUntilMillis} &lt;- projected from
 *       {@code weapon.WeaponState.nextFireAtMillis} of each owned weapon</li>
 * </ul>
 *
 * <p>Collection getters return unmodifiable views/snapshots; no field is ever
 * null; all timestamp values are {@code >= 0}.</p>
 */
public final class WeaponState {

    private final Set<UUID> activeBursts = new LinkedHashSet<>();
    private int pendingBurstTasks;
    private final Map<UUID, Map<String, Long>> fireCooldownUntilMillis = new LinkedHashMap<>();
    private final Map<UUID, Long> outOfAmmoMessageAt = new LinkedHashMap<>();
    private final Map<UUID, Long> armorShopHintAt = new LinkedHashMap<>();

    /** Unmodifiable view: players whose multi-shot burst is still firing. */
    public Set<UUID> getActiveBursts() {
        return Collections.unmodifiableSet(activeBursts);
    }

    /**
     * Marks a player as bursting.
     *
     * @return {@code true} if the player was not already bursting
     */
    public boolean beginBurst(final UUID playerId) {
        return activeBursts.add(Objects.requireNonNull(playerId, "playerId must not be null"));
    }

    /**
     * Ends a player's burst.
     *
     * @return {@code true} if the player was bursting
     */
    public boolean endBurst(final UUID playerId) {
        return activeBursts.remove(Objects.requireNonNull(playerId, "playerId must not be null"));
    }

    public boolean isBurstActive(final UUID playerId) {
        return activeBursts.contains(Objects.requireNonNull(playerId, "playerId must not be null"));
    }

    /** Number of pending delayed burst tasks (the task handles themselves stay in the Bukkit layer). */
    public int getPendingBurstTasks() {
        return pendingBurstTasks;
    }

    /** @throws IllegalArgumentException if {@code pendingBurstTasks} is negative */
    public void setPendingBurstTasks(final int pendingBurstTasks) {
        if (pendingBurstTasks < 0) {
            throw new IllegalArgumentException("pendingBurstTasks must be >= 0, got " + pendingBurstTasks);
        }
        this.pendingBurstTasks = pendingBurstTasks;
    }

    /**
     * Deep unmodifiable snapshot: player UUID -> (weapon type id -> next
     * allowed fire wall-clock ms). Later mutations are not reflected in a
     * previously returned snapshot.
     */
    public Map<UUID, Map<String, Long>> getFireCooldownUntilMillis() {
        final Map<UUID, Map<String, Long>> snapshot = new LinkedHashMap<>();
        for (final Map.Entry<UUID, Map<String, Long>> entry : fireCooldownUntilMillis.entrySet()) {
            snapshot.put(entry.getKey(), Collections.unmodifiableMap(new LinkedHashMap<>(entry.getValue())));
        }
        return Collections.unmodifiableMap(snapshot);
    }

    /** Next allowed fire time for one player/weapon, or {@code 0} when none was recorded. */
    public long getFireCooldownUntil(final UUID playerId, final String weaponId) {
        Objects.requireNonNull(playerId, "playerId must not be null");
        final String key = requireWeaponId(weaponId);
        final Map<String, Long> byWeapon = fireCooldownUntilMillis.get(playerId);
        return byWeapon == null ? 0L : byWeapon.getOrDefault(key, 0L);
    }

    /**
     * Records a per-player/per-weapon next-fire deadline.
     *
     * @throws NullPointerException     if {@code playerId} or {@code weaponId} is null
     * @throws IllegalArgumentException if {@code weaponId} is blank or {@code untilMillis < 0}
     */
    public void setFireCooldownUntil(final UUID playerId, final String weaponId, final long untilMillis) {
        Objects.requireNonNull(playerId, "playerId must not be null");
        final String key = requireWeaponId(weaponId);
        if (untilMillis < 0L) {
            throw new IllegalArgumentException("untilMillis must be >= 0, got " + untilMillis);
        }
        fireCooldownUntilMillis.computeIfAbsent(playerId, ignored -> new LinkedHashMap<>()).put(key, untilMillis);
    }

    public void clearFireCooldowns(final UUID playerId) {
        fireCooldownUntilMillis.remove(Objects.requireNonNull(playerId, "playerId must not be null"));
    }

    public void clearFireCooldowns() {
        fireCooldownUntilMillis.clear();
    }

    /** Unmodifiable view: player UUID -> last "out of ammo" feedback wall-clock ms. */
    public Map<UUID, Long> getOutOfAmmoMessageAt() {
        return Collections.unmodifiableMap(outOfAmmoMessageAt);
    }

    /** Last "out of ammo" feedback time for one player, or {@code 0} when none was recorded. */
    public long getOutOfAmmoMessageAt(final UUID playerId) {
        return outOfAmmoMessageAt.getOrDefault(Objects.requireNonNull(playerId, "playerId must not be null"), 0L);
    }

    /** @throws IllegalArgumentException if {@code atMillis} is negative */
    public void setOutOfAmmoMessageAt(final UUID playerId, final long atMillis) {
        outOfAmmoMessageAt.put(Objects.requireNonNull(playerId, "playerId must not be null"),
                requireTimestamp(atMillis, "atMillis"));
    }

    /** Unmodifiable view: player UUID -> last armor-shop hint feedback wall-clock ms. */
    public Map<UUID, Long> getArmorShopHintAt() {
        return Collections.unmodifiableMap(armorShopHintAt);
    }

    /** Last armor-shop hint time for one player, or {@code 0} when none was recorded. */
    public long getArmorShopHintAt(final UUID playerId) {
        return armorShopHintAt.getOrDefault(Objects.requireNonNull(playerId, "playerId must not be null"), 0L);
    }

    /** @throws IllegalArgumentException if {@code atMillis} is negative */
    public void setArmorShopHintAt(final UUID playerId, final long atMillis) {
        armorShopHintAt.put(Objects.requireNonNull(playerId, "playerId must not be null"),
                requireTimestamp(atMillis, "atMillis"));
    }

    /** Clears burst flags, pending task count, cooldown projections and feedback throttles. */
    public void resetForNewSession() {
        activeBursts.clear();
        pendingBurstTasks = 0;
        fireCooldownUntilMillis.clear();
        outOfAmmoMessageAt.clear();
        armorShopHintAt.clear();
    }

    private static String requireWeaponId(final String weaponId) {
        final String trimmed = Objects.requireNonNull(weaponId, "weaponId must not be null").trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("weaponId must not be blank");
        }
        return trimmed;
    }

    private static long requireTimestamp(final long value, final String name) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be >= 0, got " + value);
        }
        return value;
    }
}
