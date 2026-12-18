package io.github.zombiesaa.game;

import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;

import java.util.Objects;
import java.util.UUID;

/**
 * Pure per-player state for one game session: gold, kills, downed flag and
 * the player's weapon states (Knife + the three base guns). No Bukkit/Paper
 * types; instances are owned by one {@link GameSession} and are not
 * thread-safe.
 *
 * <p>Gold and kills can never become negative. Gold additions saturate at
 * {@link Long#MAX_VALUE} instead of overflowing; a spend that the player
 * cannot afford changes nothing and returns {@code false}.</p>
 */
public final class GamePlayer {
    private final UUID uuid;
    private final String name;
    private final WeaponState knife;
    private final WeaponState pistol;
    private final WeaponState rifle;
    private final WeaponState shotgun;

    private long gold;
    private int kills;
    private boolean downed;

    /**
     * Creates a player with 0 gold, 0 kills, not downed, and full weapon
     * states for the Knife and all three base guns (Pistol 10/300, Rifle
     * 32/288, Shotgun 5/65). The runtime decides which of them are in the
     * hotbar; the states exist from the first moment so later acquisitions do
     * not restart ammo.
     *
     * @param uuid player UUID, non-null
     * @param name player name, non-null and not blank
     * @throws NullPointerException     if {@code uuid} is null
     * @throws IllegalArgumentException if {@code name} is null or blank
     */
    public GamePlayer(final UUID uuid, final String name) {
        this.uuid = Objects.requireNonNull(uuid, "uuid");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must be non-null and not blank");
        }
        this.name = name;
        this.knife = new WeaponState(WeaponType.KNIFE);
        this.pistol = new WeaponState(WeaponType.PISTOL);
        this.rifle = new WeaponState(WeaponType.RIFLE);
        this.shotgun = new WeaponState(WeaponType.SHOTGUN);
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public long getGold() {
        return gold;
    }

    /**
     * Adds gold. {@code amount} must be {@code >= 0} (0 is a no-op).
     * If the sum would exceed {@link Long#MAX_VALUE}, gold saturates there.
     *
     * @throws IllegalArgumentException if {@code amount} is negative
     */
    public void addGold(final long amount) {
        if (amount < 0L) {
            throw new IllegalArgumentException("amount must be >= 0: " + amount);
        }
        if (amount > Long.MAX_VALUE - gold) {
            gold = Long.MAX_VALUE;
        } else {
            gold += amount;
        }
    }

    /**
     * Spends gold only if the balance is sufficient. A negative amount is
     * rejected (it must never be used to mint gold); amount 0 always succeeds
     * without changing the balance.
     *
     * @return {@code true} if the amount was deducted, {@code false} if the
     *         balance is too low (no change in that case)
     * @throws IllegalArgumentException if {@code amount} is negative
     */
    public boolean spendGold(final long amount) {
        if (amount < 0L) {
            throw new IllegalArgumentException("amount must be >= 0: " + amount);
        }
        if (gold < amount) {
            return false;
        }
        gold -= amount;
        return true;
    }

    /**
     * Records one kill for this player.
     *
     * @return the player's kill count after incrementing (saturates at
     *         {@link Integer#MAX_VALUE})
     */
    public int recordKill() {
        if (kills < Integer.MAX_VALUE) {
            kills++;
        }
        return kills;
    }

    public int getKills() {
        return kills;
    }

    /**
     * Marks the player as downed.
     *
     * @return {@code true} only on the transition alive/downed -> downed;
     *         {@code false} if the player was already downed
     */
    public boolean markDowned() {
        if (downed) {
            return false;
        }
        downed = true;
        return true;
    }

    public boolean isDowned() {
        return downed;
    }

    /**
     * Returns the live weapon state for a weapon. Every base weapon is created
     * at construction time and shared for the player's lifetime (ammo, reload
     * and per-weapon cooldown changes persist across calls and across gun
     * switches).
     *
     * @param type weapon type, may be null
     * @return the weapon state, or {@code null} if {@code type} is null
     */
    public WeaponState getWeapon(final WeaponType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case KNIFE -> knife;
            case PISTOL -> pistol;
            case RIFLE -> rifle;
            case SHOTGUN -> shotgun;
        };
    }

    public WeaponState getKnife() {
        return knife;
    }

    public WeaponState getPistol() {
        return pistol;
    }

    public WeaponState getRifle() {
        return rifle;
    }

    public WeaponState getShotgun() {
        return shotgun;
    }
}
