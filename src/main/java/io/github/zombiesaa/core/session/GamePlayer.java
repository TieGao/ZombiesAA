package io.github.zombiesaa.core.session;
import io.github.zombiesaa.core.content.WeaponFamily;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.SkillRules;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    /** Most distinct perks a player may own at once (the 3 hotbar perk slots). */
    public static final int MAX_PERKS = 3;

    private final UUID uuid;
    private final String name;
    private final WeaponState knife;
    private final WeaponState pistol;
    private final WeaponState rifle;
    private final WeaponState shotgun;
    /**
     * States for every other form in the 27-form catalog. Created lazily on
     * first use so a player does not pay for 27 state objects up front, while
     * the original four states above stay eager for M3-0 compatibility.
     */
    private final Map<WeaponType, WeaponState> extraWeaponStates = new EnumMap<>(WeaponType.class);
    /**
     * Highest form of each weapon family this player has ever owned in the
     * current game. Hypixel Zombies keeps a purchased gun's Ultimate tier when
     * that gun is replaced; re-acquiring the same family must return the
     * remembered highest form. Session-scoped: a new game constructs a fresh
     * player (empty map), while downed/DEAD/quit-rejoin and /zb pause keep it.
     */
    private final Map<WeaponFamily, WeaponType> weaponFormMemory = new EnumMap<>(WeaponFamily.class);
    /** Puncher-family special (multi-target knockback) cooldown deadlines. */
    private final Map<io.github.zombiesaa.core.content.WeaponFamily, Long> specialReadyAtMillis =
            new EnumMap<>(io.github.zombiesaa.core.content.WeaponFamily.class);

    private long gold;
    private int kills;
    // Per-game "Zombies - mm:ss (Round N)" chat summary counters. They live for
    // the whole GameSession (round transitions never reset them).
    private int knockedDownCount;
    private int deathCount;
    private int revivedPlayersCount;
    private int doorsOpenedCount;
    private int shotsFiredCount;
    private int shotsHitCount;
    private int headshotCount;
    private boolean downed;
    /**
     * True while a downed player's revive window has run out (DEAD): they can
     * no longer be revived by teammates / the Team Machine and only come back
     * at the start of the next round. Always implies {@link #downed}.
     */
    private boolean dead;
    /**
     * True while a participant has disconnected from an active session. A
     * quitter is shown as "已退出" in the sidebar and is skipped by the
     * next-round auto-revive; if they rejoin mid-round they become DEAD and
     * only return at the next round start.
     */
    private boolean quit;

    /** Highest armor ladder tier owned, or null before buying Leather. */
    private ArmorTier armorTier;
    /** Permanent-for-this-session perks bought at AA vending machines. */
    private final EnumSet<PerkType> perks = EnumSet.noneOf(PerkType.class);
    /** Extra Health tiers bought (0..10). */
    private int extraHealthTier;
    /**
     * ULTIMATE PERK owned tier (0..5) for the CURRENT game only. It lives on the
     * per-session GamePlayer instance: a new game constructs fresh players
     * (tier 0), while downed/DEAD/full-revive/quit-rejoin within this game keep
     * the tier just like retained weapons and skills.
     */
    private int ultimatePerkTier;
    /** Skill in hotbar slot 5 (inventory index 4), or null. */
    private SkillType skill;
    /** Monotonic millisecond deadline for the next skill use. */
    private long skillReadyAtMillis;
    /** /zgui debug toggle: firearms do not consume magazine rounds. */
    private boolean infiniteAmmoMode;
    /** /zgui debug toggle: firearm firing intervals are skipped (melee/special unchanged). */
    private boolean firearmNoCooldownMode;
    /** /zgui debug toggle: skill cooldowns are reduced to the 1s cast guard. */
    private boolean skillNoCooldownMode;
    /** Per-player Lucky Chest Luck bonus/penalty in [-100, 100] (also adjusted by Enhanced RNG Correction). */
    private int luckyChestLuck;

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

    /** Sets gold directly (clamped to >= 0). Used by admin /zb debug gold set. */
    public void setGold(final long amount) {
        this.gold = Math.max(0L, amount);
    }

    /** Subtracts gold, clamping at 0 so balance never goes negative. Used by admin /zb debug gold remove. */
    public void removeGold(final long amount) {
        if (amount <= 0L) {
            return;
        }
        this.gold = amount >= this.gold ? 0L : (this.gold - amount);
    }

    /** Per-player Lucky Chest Luck bonus/penalty in [-100, 100]. */
    public int getLuckyChestLuck() {
        return luckyChestLuck;
    }

    /** Sets this player's Lucky Chest Luck bonus/penalty, clamped to [-100, 100]. */
    public void setLuckyChestLuck(final int luck) {
        this.luckyChestLuck = Math.max(-100, Math.min(100, luck));
    }

    /** Adjusts this player's Lucky Chest Luck by {@code delta}, clamped to [-100, 100]. */
    public void addLuckyChestLuck(final int delta) {
        setLuckyChestLuck(this.luckyChestLuck + delta);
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

    // ------------------------------------------------------------------
    // End-of-game / death summary counters
    // ------------------------------------------------------------------

    /** One more knockdown (alive -> downed) for the game summary. */
    public void recordKnockedDown() {
        knockedDownCount++;
    }

    public int getKnockedDownCount() {
        return knockedDownCount;
    }

    /** One more bleed-out death (downed -> DEAD) for the game summary. */
    public void recordDeath() {
        deathCount++;
    }

    public int getDeathCount() {
        return deathCount;
    }

    /** One more teammate revived by this player. */
    public void recordRevivedPlayer() {
        revivedPlayersCount++;
    }

    /** {@code count} teammates revived at once (Team Machine Full Revive). */
    public void recordRevivedPlayers(final int count) {
        if (count > 0) {
            revivedPlayersCount += count;
        }
    }

    public int getRevivedPlayersCount() {
        return revivedPlayersCount;
    }

    /** One more door paid for and opened by this player. */
    public void recordDoorOpened() {
        doorsOpenedCount++;
    }

    public int getDoorsOpenedCount() {
        return doorsOpenedCount;
    }

    /**
     * Records one fired shot for the summary accuracy / headshot rows.
     * {@code hit} is true when that shot connected with at least one zombie;
     * {@code headshot} is the critical/headshot flag of that landed shot.
     */
    public void recordShot(final boolean hit, final boolean headshot) {
        shotsFiredCount++;
        if (hit) {
            shotsHitCount++;
            if (headshot) {
                headshotCount++;
            }
        }
    }

    public int getShotsFiredCount() {
        return shotsFiredCount;
    }

    public int getShotsHitCount() {
        return shotsHitCount;
    }

    public int getHeadshotCount() {
        return headshotCount;
    }

    /** {@code Shot Accuracy - N%}: hits / shots, 0 when nothing was fired. */
    public int getShotAccuracyPercent() {
        if (shotsFiredCount <= 0) {
            return 0;
        }
        return Math.min(100, (int) Math.round(shotsHitCount * 100.0 / shotsFiredCount));
    }

    /** {@code Headshot Rate - N%}: headshots / hits, 0 when nothing hit. */
    public int getHeadshotRatePercent() {
        if (shotsHitCount <= 0) {
            return 0;
        }
        return Math.min(100, (int) Math.round(headshotCount * 100.0 / shotsHitCount));
    }

    /**
     * Marks the player as downed.
     *
     * <p><b>task-41 Perk retention:</b> going down keeps every Perk and every
     * Extra Health tier (no {@code clearPerks()}). A downed player is only
     * waiting for a revive; the perk wipe happens when the 25 s revive window
     * expires ({@link #markDead()}), on Team Machine Full Revive, or by an
     * explicit {@link #clearPerks()}. Weapons, skill, upgrades and armor are
     * kept throughout (they are never touched by the downed/dead transitions).</p>
     *
     * @return {@code true} only on the transition alive/downed -> downed;
     *         {@code false} if the player was already downed
     */
    public boolean markDowned() {
        if (downed) {
            return false;
        }
        downed = true;
        dead = false;
        return true;
    }

    /**
     * Marks a downed player as DEAD (the 25 s revive window ran out). A dead
     * player stays downed (spectator + corpse) but can no longer be revived
     * by a teammate or the Team Machine; only the next round brings them back.
     *
     * <p><b>task-41:</b> the downed -> DEAD transition wipes ordinary perks
     * and Extra Health tiers (the bleed-out cost), while the ULTIMATE PERK
     * and its owned tier survive (2026-12-22 user rule). Weapons, skill,
     * upgrades and armor are still kept, even though the player is dead for
     * this round.</p>
     *
     * @return {@code true} only on the transition downed -> dead
     */
    public boolean markDead() {
        if (!downed || dead) {
            return false;
        }
        dead = true;
        clearPerksOnDeath();
        return true;
    }

    public boolean isDead() {
        return dead;
    }

    /**
     * Marks a participant as having quit the session. The quit flag is
     * intentionally independent of DOWNED/DEAD: it survives until the player
     * rejoins (or the session ends), and {@link #reviveAtRoundStart()} skips
     * quit players so an offline quitter is never auto-revived.
     */
    public void markQuit() {
        quit = true;
        downed = true;
        dead = true;
    }

    /** Whether this participant has quit the active session. */
    public boolean isQuit() {
        return quit;
    }

    /**
     * State used by /rejoin: the player is back in the session, but starts in
     * the DEAD state for the current round. The next round start clears
     * DOWNED/DEAD and brings them back normally.
     */
    public void markRejoinedDead() {
        quit = false;
        downed = true;
        dead = true;
    }

    /**
     * Debug/admin force revive: clears QUIT/DOWNED/DEAD regardless of the
     * normal round-start gate. Used by {@code /zombies debug revive} so a
     * tester can self-revive after a death without waiting for the next round.
     */
    public boolean forceRevive() {
        if (!quit && !downed && !dead) {
            return false;
        }
        quit = false;
        downed = false;
        dead = false;
        return true;
    }

    /**
     * Revives a downed player (Team Machine Full Revive or a teammate revive).
     * A DEAD player (revive window expired) is refused here; only
     * {@link #reviveAtRoundStart()} clears DEAD.
     *
     * @return {@code true} only on the transition downed -> alive
     */
    public boolean revive() {
        if (!downed || dead) {
            return false;
        }
        downed = false;
        return true;
    }

    /**
     * Next-round resurrection: brings back any downed or DEAD player and
     * clears both states.
     *
     * @return {@code true} only when the player was downed/dead before the call
     */
    public boolean reviveAtRoundStart() {
        if (quit) {
            return false;
        }
        if (!downed && !dead) {
            return false;
        }
        downed = false;
        dead = false;
        return true;
    }

    public boolean isDowned() {
        return downed;
    }

    // ------------------------------------------------------------------
    // M4 components: armor, perks and the skill slot
    // ------------------------------------------------------------------

    /** Highest purchased armor tier, or {@code null} when no armor was bought. */
    public ArmorTier getArmorTier() {
        return armorTier;
    }

    /** Package-private: purchases go through {@link GameSession}. */
    public void setArmorTier(final ArmorTier tier) {
        this.armorTier = tier;
    }

    public boolean hasPerk(final PerkType perk) {
        return perk != null && (perks.contains(perk) || perk == hiddenPerk);
    }

    /** R106+ 4th hidden perk (not shown on hotbar, immutable once chosen, lost on death). */
    private PerkType hiddenPerk;

    public PerkType getHiddenPerk() {
        return hiddenPerk;
    }

    public boolean hasHiddenPerk() {
        return hiddenPerk != null;
    }

    public boolean grantHiddenPerk(final PerkType perk) {
        if (perk == null || hiddenPerk != null || perks.contains(perk) || perk.isTiered()) {
            return false;
        }
        this.hiddenPerk = perk;
        return true;
    }

    /** Restores saved hidden perk (used by /zb continue). */
    public void setHiddenPerk(final PerkType perk) {
        this.hiddenPerk = (perk != null && !perk.isTiered() && !perks.contains(perk)) ? perk : null;
    }

    /**
     * Whether {@code perk} could be granted right now without removing another
     * perk. Owning the perk already (including an Extra Health tier upgrade)
     * needs no new slot.
     */
    public boolean hasPerkSlotFor(final PerkType perk) {
        return perk != null && (perks.contains(perk) || perks.size() < MAX_PERKS);
    }

    /**
     * Owned tier of {@code perk}: 0 when not owned, the bought tier for the
     * two tiered perks, or 1 for a normal owned perk.
     */
    public int getPerkTier(final PerkType perk) {
        if (perk == null || !hasPerk(perk)) {
            return 0;
        }
        if (perk == PerkType.EXTRA_HEALTH) {
            return extraHealthTier;
        }
        if (perk == PerkType.ULTIMATE) {
            return ultimatePerkTier;
        }
        return 1;
    }

    /** ULTIMATE PERK owned tier: 0 = not owned, 1..5 = I..V. */
    public int getUltimatePerkTier() {
        return ultimatePerkTier;
    }

    /** True when the sequential armour ladder has reached the complete 4/4 diamond set. */
    public boolean hasFullDiamondArmor() {
        return armorTier == ArmorTier.DIAMOND_CHESTPLATE;
    }

    /**
     * Current global outgoing-damage multiplier from the neutral baseline
     * ({@link CombatRules#BASE_PLAYER_DAMAGE_MULTIPLIER}) and this player's
     * ULTIMATE PERK tier. The participant count is supplied live so a team
     * shrinking from 4 to 1 immediately gives the solo-scaled bonus. Session
     * callers must still gate this through the per-session ULTIMATE option.
     */
    public double getOutgoingDamageMultiplier(final int playerCount) {
        return CombatRules.playerDamageMultiplier(playerCount, ultimatePerkTier);
    }

    /**
     * Unmodifiable live view of owned perks. Useful for HUD/status; callers
     * must not cast it back to the mutable set.
     */
    public Set<PerkType> getPerks() {
        return Collections.unmodifiableSet(perks);
    }

    /**
     * Grants a perk. Extra Health increments its tier up to
     * {@link PerkType#MAX_EXTRA_HEALTH_TIER}. Package-private: purchases go
     * through {@link GameSession}.
     *
     * @return {@code true} if the player's perk state changed
     */
    public boolean grantPerk(final PerkType perk) {
        if (perk == null) {
            return false;
        }
        if (perk == PerkType.EXTRA_HEALTH) {
            if (extraHealthTier >= PerkType.MAX_EXTRA_HEALTH_TIER) {
                return false;
            }
            if (!perks.contains(perk) && perks.size() >= MAX_PERKS) {
                return false;
            }
            extraHealthTier++;
            perks.add(perk);
            return true;
        }
        if (perk == PerkType.ULTIMATE) {
            if (ultimatePerkTier >= UltimatePerkRules.MAX_TIER) {
                return false;
            }
            if (!perks.contains(perk) && perks.size() >= MAX_PERKS) {
                return false;
            }
            ultimatePerkTier++;
            perks.add(perk);
            return true;
        }
        if (perks.size() >= MAX_PERKS) {
            return false;
        }
        return perks.add(perk);
    }

    /**
     * Replaces one owned perk with another in the same slot. Used by the
     * 3-perk-cap replacement flow: the removed perk is lost completely (an
     * Extra Health removal clears all its tiers) and Extra Health starts at
     * tier 1 when it is the new perk.
     *
     * @return {@code true} if the replacement happened; validation failures
     *         change nothing
     */
    public boolean replacePerk(final PerkType removedPerk, final PerkType newPerk) {
        if (removedPerk == null || newPerk == null || removedPerk == newPerk) {
            return false;
        }
        if (!hasPerk(removedPerk) || hasPerk(newPerk)) {
            return false;
        }
        if (newPerk == PerkType.EXTRA_HEALTH
                && extraHealthTier >= PerkType.MAX_EXTRA_HEALTH_TIER) {
            return false;
        }
        if (newPerk == PerkType.ULTIMATE && ultimatePerkTier >= UltimatePerkRules.MAX_TIER) {
            return false;
        }
        if (!removePerk(removedPerk)) {
            return false;
        }
        // After removing one owned perk there is a free slot and the max-tier
        // guard above already passed, so this grant cannot fail.
        return grantPerk(newPerk);
    }

    /**
     * Removes a perk completely. Extra Health is tiered, so removing it clears
     * every tier and returns the player to base max health. Package-private:
     * gameplay removals go through {@link GameSession}/{@link GameManager}.
     *
     * @return {@code true} if the player's perk state changed
     */
    public boolean removePerk(final PerkType perk) {
        if (perk == null) {
            return false;
        }
        if (perk == PerkType.EXTRA_HEALTH) {
            final boolean changed = perks.remove(perk) || extraHealthTier > 0;
            extraHealthTier = 0;
            return changed;
        }
        if (perk == PerkType.ULTIMATE) {
            final boolean changed = perks.remove(perk) || ultimatePerkTier > 0;
            ultimatePerkTier = 0;
            return changed;
        }
        return perks.remove(perk);
    }

    /**
     * Removes every perk and resets both Extra Health and the ULTIMATE PERK
     * to tier zero. Explicit admin/full-clears use this; death uses
     * {@link #clearPerksOnDeath()} so the ULTIMATE PERK survives.
     *
     * @return {@code true} if any perk state was removed
     */
    public boolean clearPerks() {
        if (perks.isEmpty() && extraHealthTier == 0 && ultimatePerkTier == 0 && hiddenPerk == null) {
            return false;
        }
        perks.clear();
        extraHealthTier = 0;
        ultimatePerkTier = 0;
        hiddenPerk = null;
        return true;
    }

    /**
     * Bleed-out / clean-revive wipe: ordinary perks, Extra Health, and the
     * R106+ 4th hidden perk are removed, while the ULTIMATE PERK survives.
     *
     * @return {@code true} if any perk state was removed
     */
    public boolean clearPerksOnDeath() {
        boolean changed = extraHealthTier > 0 || hiddenPerk != null;
        for (final PerkType perk : perks) {
            if (perk != PerkType.ULTIMATE) {
                changed = true;
                break;
            }
        }
        if (!changed) {
            return false;
        }
        perks.removeIf(perk -> perk != PerkType.ULTIMATE);
        extraHealthTier = 0;
        hiddenPerk = null;
        if (ultimatePerkTier > 0) {
            perks.add(PerkType.ULTIMATE);
        }
        return true;
    }

    public int getExtraHealthTier() {
        return extraHealthTier;
    }

    /**
     * Max health in half-hearts/HP granted by Extra Health. Each AA tier adds
     * 2 hearts = 4 HP on top of the 20 HP base; tier 1 = 24 HP, tier 10 = 60 HP
     * (2026-12-20 authoritative Extra Health table).
     */
    public double getMaxHealth() {
        return 20.0 + extraHealthTier * 4.0;
    }

    /** Quick Revive changes revive time 1.5s -> 0.3s. */
    public long getReviveDurationMillis() {
        return hasPerk(PerkType.QUICK_REVIVE) ? 300L : 1_500L;
    }

    /** Quick Fire raises fire rate by 25%: base interval / 1.25 = 80%. */
    public long getFireIntervalMillis(final WeaponType type) {
        return getFireIntervalMillis(type, getWeapon(type));
    }

    /** Per-slot aware fire interval (uses that specific slot's Overclock level). */
    public long getFireIntervalMillis(final WeaponType type, final WeaponState state) {
        if (type == null) {
            return 0L;
        }
        long base = type.getFireIntervalMillis();
        final int oc = state == null ? 0 : state.getOverclockLevel();
        if (oc > 0) {
            if (type == WeaponType.ZAPPER_ULTIMATE) {
                base = switch (oc) {
                    case 1 -> 440L;
                    case 2 -> 380L;
                    default -> 340L;
                };
            } else if (type == WeaponType.GOLD_DIGGER_V) {
                base = switch (oc) {
                    case 1 -> 215L;
                    case 2 -> 185L;
                    default -> 160L;
                };
            } else if (type == WeaponType.RAINBOW_RIFLE_III && oc >= 3) {
                // Overclock III Rainbow Rifle: Gatling 1-tick (50ms) continuous fire!
                return 50L;
            }
        }
        if (!type.isFirearm() || !hasPerk(PerkType.QUICK_FIRE)) {
            return base;
        }
        return Math.max(1L, (long) Math.floor(base * 100.0 / 125.0));
    }

    /** /zgui debug toggle: all owned firearms fire without consuming ammo. */
    public boolean isInfiniteAmmoMode() {
        return infiniteAmmoMode;
    }

    public void setInfiniteAmmoMode(final boolean enabled) {
        infiniteAmmoMode = enabled;
    }

    /** /zgui debug toggle: firearm firing intervals are skipped. */
    public boolean isFirearmNoCooldownMode() {
        return firearmNoCooldownMode;
    }

    public void setFirearmNoCooldownMode(final boolean enabled) {
        firearmNoCooldownMode = enabled;
        if (enabled) {
            for (final WeaponState state : getOwnedWeaponStates()) {
                if (state.getType().isFirearm()) {
                    state.clearFireCooldown();
                }
            }
        }
    }

    /**
     * /zgui debug toggle: normal skill cooldowns are skipped, but every cast
     * still consumes the 1s protection interval in {@link #startSkillCooldown}.
     * Effect durations, weapon cooldowns and reload times are unchanged.
     */
    public boolean isSkillNoCooldownMode() {
        return skillNoCooldownMode;
    }

    public void setSkillNoCooldownMode(final boolean enabled) {
        skillNoCooldownMode = enabled;
        if (enabled) {
            // Take effect immediately; the next cast still gets the 1s guard.
            skillReadyAtMillis = 0L;
        }
    }

    public SkillType getSkill() {
        return skill;
    }

    /**
     * Sets (or replaces) the slot-5 skill and clears its cooldown. Used when a
     * Lucky Chest rolls a skill reward.
     */
    public void setSkill(final SkillType newSkill) {
        this.skill = newSkill;
        this.skillReadyAtMillis = 0L;
    }

    public boolean isSkillReady(final long now) {
        return skill != null && now >= skillReadyAtMillis;
    }

    public long getSkillCooldownRemainingMillis(final long now) {
        if (skill == null || now >= skillReadyAtMillis) {
            return 0L;
        }
        return skillReadyAtMillis - now;
    }

    public void startSkillCooldown(final long now) {
        if (skill != null) {
            startSkillCooldown(now, skill.getCooldownMillis());
        }
    }

    /**
     * Starts the equipped skill's cooldown with a cast-time calculated duration
     * (Magic Armor uses the armor-tier ladder). Negative values behave like 0.
     */
    public void startSkillCooldown(final long now, final long cooldownMillis) {
        if (skill != null) {
            final long guard = SkillRules.SKILL_CAST_INTERVAL_GUARD_MILLIS;
            final long effective = skillNoCooldownMode
                    ? guard : Math.max(guard, Math.max(0L, cooldownMillis));
            skillReadyAtMillis = now + effective;
        }
    }

    /** Clears the current skill cooldown immediately (used by /zgui). */
    public void clearSkillCooldown() {
        skillReadyAtMillis = 0L;
    }

    /**
     * Z6 Convergent Arms: halves the remaining skill cooldown right after a
     * cast. The shared 1 s cast guard is never cut below its protected floor.
     */
    public void halveSkillCooldown(final long now) {
        if (skill == null || now >= skillReadyAtMillis) {
            return;
        }
        final long remaining = skillReadyAtMillis - now;
        final long halved = Math.max(SkillRules.SKILL_CAST_INTERVAL_GUARD_MILLIS,
                (remaining + 1L) / 2L);
        skillReadyAtMillis = now + halved;
    }

    /** Restores saved counters and progression state (used by /zb continue). */
    public void restoreSavedStats(final long savedGold, final int savedKills,
                                  final int savedKnockedDown, final int savedDeaths,
                                  final int savedRevived, final int savedDoorsOpened,
                                  final int savedShotsFired, final int savedShotsHit,
                                  final int savedHeadshots) {
        this.gold = Math.max(0L, savedGold);
        this.kills = Math.max(0, savedKills);
        this.knockedDownCount = Math.max(0, savedKnockedDown);
        this.deathCount = Math.max(0, savedDeaths);
        this.revivedPlayersCount = Math.max(0, savedRevived);
        this.doorsOpenedCount = Math.max(0, savedDoorsOpened);
        this.shotsFiredCount = Math.max(0, savedShotsFired);
        this.shotsHitCount = Math.max(0, savedShotsHit);
        this.headshotCount = Math.max(0, savedHeadshots);
    }

    /** Restores saved perks & tiered perk levels directly (used by /zb continue). */
    public void restorePerks(final Collection<PerkType> savedPerks,
                             final int savedExtraHealthTier,
                             final int savedUltimatePerkTier) {
        this.perks.clear();
        if (savedPerks != null) {
            for (final PerkType p : savedPerks) {
                if (p != null) {
                    this.perks.add(p);
                }
            }
        }
        this.extraHealthTier = Math.max(0, Math.min(PerkType.EXTRA_HEALTH.maxTier(), savedExtraHealthTier));
        this.ultimatePerkTier = Math.max(0, Math.min(PerkType.ULTIMATE.maxTier(), savedUltimatePerkTier));
        if (this.extraHealthTier > 0) {
            this.perks.add(PerkType.EXTRA_HEALTH);
        }
        if (this.ultimatePerkTier > 0) {
            this.perks.add(PerkType.ULTIMATE);
        }
    }

    /**
     * Whether a weapon family's special action (The Puncher's multi-target
     * knockback) is ready at {@code now}. Families without a special action
     * are always ready.
     */
    public boolean isSpecialReady(final io.github.zombiesaa.core.content.WeaponFamily family, final long now) {
        if (family == null) {
            return false;
        }
        return now >= specialReadyAtMillis.getOrDefault(family, 0L);
    }

    /**
     * Attempts to consume a special action cooldown. Returns {@code true} and
     * starts a new cooldown when the action is ready; returns {@code false}
     * while it is still cooling down.
     */
    public boolean tryUseSpecial(final io.github.zombiesaa.core.content.WeaponFamily family,
                                 final long now, final long cooldownMillis) {
        if (family == null || cooldownMillis < 0L) {
            return false;
        }
        if (!isSpecialReady(family, now)) {
            return false;
        }
        specialReadyAtMillis.put(family, now + cooldownMillis);
        return true;
    }

    /** Remaining special cooldown in milliseconds, or 0 when ready/unknown. */
    public long getSpecialCooldownRemainingMillis(final io.github.zombiesaa.core.content.WeaponFamily family,
                                                  final long now) {
        if (family == null) {
            return 0L;
        }
        return Math.max(0L, specialReadyAtMillis.getOrDefault(family, 0L) - now);
    }

    /** Restores a saved special-action cooldown deadline (used by /zb continue). */
    public void restoreSpecialCooldown(final WeaponFamily family, final long remainingMillis, final long now) {
        if (family == null || remainingMillis <= 0L) {
            return;
        }
        specialReadyAtMillis.put(family, now + remainingMillis);
    }

    /**
     * Returns the live weapon state for a weapon form. The original four base
     * forms are created at construction time; every other form in the
     * 27-form catalog is created lazily and then shared for the player's
     * lifetime (ammo, reload and per-weapon cooldown changes persist across
     * calls and across gun switches).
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
            default -> extraWeaponStates.computeIfAbsent(type, WeaponState::new);
        };
    }

    /**
     * All weapon states currently owned/created for this player (the original
     * four plus lazily-created forms), in catalog order for the original four
     * and creation order for the rest.
     */
    /** Per-hotbar-slot independent weapon states so duplicate weapons never share CD/ammo/reload/OC. */
    private final Map<Integer, WeaponState> slotWeaponStates = new java.util.LinkedHashMap<>();

    /**
     * Returns the independent {@link WeaponState} bound to hotbar {@code slot} (0..8)
     * for {@code type}. When two hotbar slots hold the exact same {@link WeaponType},
     * each slot gets its own magazine, reserve, fire cooldown, reload timer, and Overclock tier.
     */
    public WeaponState getWeaponForSlot(final int slot, final WeaponType type) {
        if (type == null) {
            return null;
        }
        if (slot < 0 || slot > 8) {
            return getWeapon(type);
        }
        final WeaponState existing = slotWeaponStates.get(slot);
        if (existing != null && existing.getType() == type) {
            return existing;
        }
        final WeaponState created = new WeaponState(type);
        slotWeaponStates.put(slot, created);
        return created;
    }

    public Collection<WeaponState> getOwnedWeaponStates() {
        final List<WeaponState> states = new ArrayList<>(4 + extraWeaponStates.size() + slotWeaponStates.size());
        states.add(knife);
        states.add(pistol);
        states.add(rifle);
        states.add(shotgun);
        states.addAll(extraWeaponStates.values());
        states.addAll(slotWeaponStates.values());
        return Collections.unmodifiableList(states);
    }

    /**
     * The form this player actually receives when acquiring {@code requested}
     * (a shop sale, Lucky Chest reward, etc.): the highest form of that family
     * the player has ever owned, when it is above {@code requested}. This is
     * the Hypixel Zombies Ultimate-tier retention rule — replacing a gun and
     * later buying/receiving that family again must not downgrade it.
     */
    public WeaponType formForAcquisition(final WeaponType requested) {
        if (requested == null) {
            return null;
        }
        final WeaponType remembered = weaponFormMemory.get(requested.getFamily());
        if (remembered == null || remembered.getUpgradeLevel() <= requested.getUpgradeLevel()) {
            return requested;
        }
        return remembered;
    }

    /**
     * Records {@code type} as the highest owned form of its family. Never
     * downgrades: an Ultimate form remains remembered even after the physical
     * item was replaced by another gun.
     */
    public void rememberWeaponForm(final WeaponType type) {
        if (type == null) {
            return;
        }
        final WeaponType current = weaponFormMemory.get(type.getFamily());
        if (current == null || type.getUpgradeLevel() > current.getUpgradeLevel()) {
            weaponFormMemory.put(type.getFamily(), type);
        }
    }

    /** Unmodifiable live view of the remembered highest forms, for save/status. */
    public Map<WeaponFamily, WeaponType> getWeaponFormMemory() {
        return Collections.unmodifiableMap(weaponFormMemory);
    }

    /** Restores remembered forms from a /zb pause save (used by /zb continue). */
    public void restoreWeaponFormMemory(final Map<WeaponFamily, WeaponType> saved) {
        if (saved == null) {
            return;
        }
        for (final Map.Entry<WeaponFamily, WeaponType> entry : saved.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null
                    || entry.getKey() != entry.getValue().getFamily()) {
                continue;
            }
            rememberWeaponForm(entry.getValue());
        }
    }

    /**
     * Advances a held weapon to its next upgrade form. The old form's state is
     * kept untouched; the new form receives its own state (full ammo the first
     * time it is created). Returns {@code null} when the form is not
     * upgradable.
     */
    public WeaponType upgradeWeapon(final WeaponType current) {
        if (current == null) {
            return null;
        }
        final WeaponType next = current.nextUpgrade();
        if (next == null) {
            return null;
        }
        getWeapon(next);
        rememberWeaponForm(next);
        return next;
    }

    public WeaponState getKnife() {
        return knife;
    }

    public WeaponState getPistol() {
        return pistol;
    }

    /** Applies the separate preparation-phase Pistol magazine/reserve (10 / 999). */
    public void prepareForCountdown() {
        pistol.setAmmoForLoadout(PreGameRules.PISTOL_MAGAZINE, PreGameRules.PISTOL_RESERVE);
    }

    /**
     * Drops any temporary COUNTDOWN Pistol ammo/cooldown state at round-1
     * start and restores the published in-game Pistol defaults (10 / 300).
     */
    public void resetPistolForGameStart() {
        pistol.resetToTypeDefaults();
    }

    public WeaponState getRifle() {
        return rifle;
    }

    public WeaponState getShotgun() {
        return shotgun;
    }
}
