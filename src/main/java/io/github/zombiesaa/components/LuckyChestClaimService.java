package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runtime side of the Lucky Chest's 10-second pickup window.
 *
 * <p>When {@link LuckyChestMachine} opens a chest it calls {@link #begin} with
 * the rolled reward; the service plays the CPS-style roll sounds, then after a
 * short roll spawns a small invisible ArmorStand wearing the reward icon above
 * the chest mouth and starts a 10 s claim window ({@code CLAIM_WINDOW_MILLIS}).
 * The player claims by right-clicking that floating entity (EntityInteract) or,
 * as a fallback, by right-clicking the chest again within the window. The
 * actual rules live in the dependency-free {@link LuckyChestClaimRules}; this
 * class only snapshots the inventory and applies the decision.</p>
 *
 * <h2>Sounds (documented remake, see 游戏事件音效考证.md §三·再补 2)</h2>
 * <ul>
 *   <li>Rolling (4.0 s, 2.0 s under Shopping Spree): a light
 *       {@code BLOCK_NOTE_BLOCK_HAT} suspense tick plus an ascending 10-note
 *       {@code BLOCK_NOTE_BLOCK_PLING} jingle. No original sound ids were ever
 *       published, so both the melody and the 4.0 s length are documented
 *       {@code [remake]} values; the 2018-09 patch only confirms that Shopping
 *       Spree shortens the roll.</li>
 *   <li>Open: {@code BLOCK_CHEST_OPEN}, close/claim: {@code BLOCK_CHEST_CLOSE}.</li>
 *   <li>Reveal fanfare: {@code ENTITY_PLAYER_LEVELUP} +
 *       {@code BLOCK_NOTE_BLOCK_BELL} + the reward icon appearing above the chest.</li>
 * </ul>
 *
 * <h2>Cleanup</h2>
 * A pending claim is discarded on: successful claim, 10 s timeout, player
 * death/quit, round change (tick detects the round counter advancing), session
 * end, and {@code /zombies stop} (which routes through {@link #onSessionEnd}).
 */
final class LuckyChestClaimService {
    /** 10 s claim window, in server ticks. */
    private static final long CLAIM_WINDOW_TICKS = LuckyChestClaimRules.CLAIM_WINDOW_MILLIS / 50L;

    private final M4Runtime host;
    private final NamespacedKey displayKey;
    private final Map<UUID, Pending> pendingByPlayer = new HashMap<>();
    private final Map<UUID, UUID> displayToPlayer = new HashMap<>();
    private UUID lastSessionId;
    private int lastRound = -1;

    /** One rolled, not-yet-claimed reward. */
    private static final class Pending {
        private final UUID playerId;
        private final String chestId;
        private final LuckyReward reward;
        private final long cost;
        private final int usesRemaining;
        private final Location location;
        private boolean revealed;
        private long expiresAtMillis;
        private UUID displayId;
        private BukkitTask rollTask;
        private BukkitTask revealTask;
        private BukkitTask expiryTask;

        private Pending(final UUID playerId, final String chestId, final LuckyReward reward,
                        final long cost, final int usesRemaining, final Location location) {
            this.playerId = playerId;
            this.chestId = chestId;
            this.reward = reward;
            this.cost = cost;
            this.usesRemaining = usesRemaining;
            this.location = location;
        }
    }

    LuckyChestClaimService(final M4Runtime host) {
        this.host = host;
        this.displayKey = new NamespacedKey(host.plugin, "m4_lucky_reward");
    }

    // ------------------------------------------------------------------
    // Roll / reveal
    // ------------------------------------------------------------------

    /** Whether this player already has a pending Lucky Chest reward. */
    boolean hasPending(final UUID playerId) {
        return playerId != null && pendingByPlayer.containsKey(playerId);
    }

    /**
     * Starts the roll for a freshly opened chest. The cost and the use are
     * already charged by {@link GameSession#tryOpenLuckyChest}; this only
     * reveals the reward after the roll and arms the claim window.
     */
    void begin(final Player player, final GamePlayer gp, final GameSession session,
               final ComponentDefinition definition, final LuckyReward reward,
               final GameSession.LuckyChestResult result) {
        if (player == null || reward == null || definition == null) {
            return;
        }
        final Pending existing = pendingByPlayer.get(player.getUniqueId());
        if (existing != null) {
            discard(existing);
        }
        final Location location = rewardLocation(definition, player.getWorld());
        final Pending pending = new Pending(player.getUniqueId(), definition.id(), reward,
                result.cost(), result.usesRemaining(), location);
        pendingByPlayer.put(pending.playerId, pending);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.9f, 1.1f);
        M4Runtime.message(player, "Lucky Chest (" + result.cost() + " G): rolling..." + usesText(result),
                NamedTextColor.GOLD);
        final boolean spree = session != null
                && session.isPowerUpActive(PowerUpType.SHOPPING_SPREE, System.currentTimeMillis());
        final long duration = LuckyChestClaimRules.rollDurationTicks(spree);
        final long jingleInterval = LuckyChestClaimRules.rollJingleIntervalTicks(spree);
        final float[] jinglePitches = LuckyChestClaimRules.rollJinglePitches();
        // One repeating task drives both the suspense ticks and the jingle so
        // the whole roll is cancelled together with the pending claim.
        pending.rollTask = Bukkit.getScheduler().runTaskTimer(host.plugin, new Runnable() {
            private long elapsed;
            private int nextNote;

            @Override
            public void run() {
                elapsed += 2L;
                final Player online = Bukkit.getPlayer(pending.playerId);
                if (online != null && online.isOnline()) {
                    if (elapsed % 4L == 0L) {
                        online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT,
                                0.30f, 1.6f);
                    }
                    if (nextNote < jinglePitches.length
                            && elapsed >= (nextNote + 1L) * jingleInterval) {
                        online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING,
                                0.7f, jinglePitches[nextNote]);
                        nextNote++;
                    }
                }
                if (elapsed >= duration && pending.rollTask != null) {
                    pending.rollTask.cancel();
                    pending.rollTask = null;
                }
            }
        }, 2L, 2L);
        pending.revealTask = Bukkit.getScheduler().runTaskLater(host.plugin,
                () -> reveal(pending.playerId), duration);
    }

    private void reveal(final UUID playerId) {
        final Pending pending = pendingByPlayer.get(playerId);
        if (pending == null) {
            return;
        }
        final GameSession session = host.game.currentSession();
        final Player player = Bukkit.getPlayer(playerId);
        if (session == null || session.getPhase() != GamePhase.RUNNING
                || player == null || !player.isOnline()) {
            discard(pending);
            return;
        }
        pending.revealed = true;
        if (pending.rollTask != null) {
            pending.rollTask.cancel();
            pending.rollTask = null;
        }
        pending.expiresAtMillis = System.currentTimeMillis() + LuckyChestClaimRules.CLAIM_WINDOW_MILLIS;
        spawnDisplay(pending);
        pending.expiryTask = Bukkit.getScheduler().runTaskLater(host.plugin,
                () -> expire(playerId), CLAIM_WINDOW_TICKS);
        // Reveal fanfare [remake]: level-up jingle + bell over the chest.
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.8f);
        M4Runtime.message(player, "Lucky Chest: " + rewardName(pending.reward)
                + " — right-click to claim (10s)" + usesText(pending), NamedTextColor.GOLD);
    }

    // ------------------------------------------------------------------
    // Claiming
    // ------------------------------------------------------------------

    /**
     * Fallback claim via the chest block (right-clicking the chest while a
     * reward waits). Returns {@code true} when a pending claim existed and the
     * click was consumed (even if the roll is still going).
     */
    boolean claimFromChest(final Player player, final GamePlayer gp) {
        final Pending pending = player == null ? null : pendingByPlayer.get(player.getUniqueId());
        if (pending == null) {
            return false;
        }
        if (!pending.revealed) {
            M4Runtime.message(player, "The Lucky Chest is still rolling...", NamedTextColor.YELLOW);
            return true;
        }
        claim(player, gp, pending);
        return true;
    }

    void onInteractEntity(final PlayerInteractEntityEvent event) {
        // Armor-stand right-clicks also arrive as PlayerArmorStandManipulateEvent;
        // handle each click once (same guard as ReviveService).
        if (event instanceof PlayerArmorStandManipulateEvent) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleDisplayClick(event.getPlayer(), event.getRightClicked().getUniqueId(), event);
    }

    void onArmorStandManipulate(final PlayerArmorStandManipulateEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleDisplayClick(event.getPlayer(), event.getRightClicked().getUniqueId(), event);
    }

    private void handleDisplayClick(final Player player, final UUID entityId, final Cancellable event) {
        final UUID ownerId = displayToPlayer.get(entityId);
        if (ownerId == null) {
            return;
        }
        event.setCancelled(true);
        if (player == null || !ownerId.equals(player.getUniqueId())) {
            if (player != null) {
                M4Runtime.message(player, "That Lucky Chest reward belongs to another player.",
                        NamedTextColor.YELLOW);
            }
            return;
        }
        final GameSession session = host.game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(player.getUniqueId());
        final Pending pending = pendingByPlayer.get(ownerId);
        if (pending == null) {
            displayToPlayer.remove(entityId);
            return;
        }
        if (!pending.revealed) {
            M4Runtime.message(player, "The Lucky Chest is still rolling...", NamedTextColor.YELLOW);
            return;
        }
        claim(player, gp, pending);
    }

    private void claim(final Player player, final GamePlayer gp, final Pending pending) {
        if (pending == null) {
            return;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING
                || player == null || !player.isOnline() || gp == null || gp.isDowned()) {
            discard(pending);
            return;
        }
        final long now = System.currentTimeMillis();
        final LuckyChestClaimRules.ClaimDecision decision = LuckyChestClaimRules.decide(
                pending.reward, inventoryOf(player), pending.expiresAtMillis, now);
        switch (decision.outcome()) {
            case EXPIRED -> {
                discard(pending);
                M4Runtime.message(player, "The Lucky Chest reward faded away.", NamedTextColor.YELLOW);
            }
            case INVALID -> discard(pending);
            case REJECT_DUPLICATE_PUNCHER -> M4Runtime.message(player,
                    "You already own The Puncher — the duplicate cannot be claimed; let it vanish.",
                    NamedTextColor.YELLOW);
            case REJECT_FULL_NOT_HOLDING -> M4Runtime.message(player,
                    "All gun slots are full — hold the gun you want to replace and right-click the reward.",
                    NamedTextColor.YELLOW);
            default -> {
                final String granted = grant(player, gp, pending.reward, decision);
                finishClaim(pending);
                M4Runtime.message(player, "Lucky Chest: " + granted + usesText(pending), NamedTextColor.GOLD);
                host.game.refreshHud();
            }
        }
    }

    // ------------------------------------------------------------------
    // Applying the decision
    // ------------------------------------------------------------------

    private String grant(final Player player, final GamePlayer gp, final LuckyReward reward,
                         final LuckyChestClaimRules.ClaimDecision decision) {
        switch (decision.outcome()) {
            case CLAIM_SKILL -> {
                final SkillType skill = SkillType.byId(reward.id());
                if (skill == null) {
                    return "an unavailable skill";
                }
                // Only one active skill: clear any old tagged skill item first.
                final ItemStack[] contents = player.getInventory().getContents();
                for (int i = 0; i < contents.length; i++) {
                    if (host.skillItems.skillOf(contents[i]) != null) {
                        player.getInventory().setItem(i, null);
                    }
                }
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT, host.skillItems.create(skill));
                gp.setSkill(skill);
                return "rolled " + skill.getDisplayName() + " skill";
            }
            case CLAIM_MELEE -> {
                final WeaponType type = WeaponType.byId(reward.id());
                if (type == null) {
                    return "an unavailable weapon";
                }
                final ItemStack oldMelee = player.getInventory().getItem(HotbarLayout.MELEE_SLOT);
                player.getInventory().setItem(HotbarLayout.MELEE_SLOT, host.weaponItems.create(type));
                gp.getWeapon(type);
                final WeaponType oldType = host.weaponItems.weaponOf(oldMelee);
                return "rolled " + type.getDisplayName()
                        + (oldType == null ? "" : " (replaced " + oldType.getDisplayName() + ")");
            }
            case CLAIM_EMPTY_SLOT, CLAIM_REPLACE_HELD -> {
                final WeaponType type = WeaponType.byId(reward.id());
                if (type == null) {
                    return "an unavailable weapon";
                }
                final int slot = decision.targetSlot();
                final WeaponType replaced = slot >= 0
                        ? host.weaponItems.weaponOf(player.getInventory().getItem(slot)) : null;
                if (slot >= 0) {
                    player.getInventory().setItem(slot, host.weaponItems.create(type));
                }
                gp.getWeapon(type);
                return "rolled " + type.getDisplayName()
                        + (replaced != null ? " (replaced " + replaced.getDisplayName()
                        + " in slot " + (slot + 1) + ")" : "");
            }
            case CLAIM_REFILL -> {
                final WeaponType type = WeaponType.byId(reward.id());
                final WeaponState state = type == null ? null : gp.getWeapon(type);
                if (state != null) {
                    state.refill();
                }
                return "rolled " + (type == null ? "a weapon" : type.getDisplayName())
                        + " — already owned, ammo refilled";
            }
            default -> {
                return "nothing";
            }
        }
    }

    private LuckyChestClaimRules.ClaimInventory inventoryOf(final Player player) {
        final List<WeaponType> guns = new ArrayList<>(HotbarLayout.GUN_SLOT_COUNT);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= HotbarLayout.LAST_GUN_SLOT; slot++) {
            final ItemStack item = player.getInventory().getItem(slot);
            guns.add(item == null || item.getType().isAir() ? null : host.weaponItems.weaponOf(item));
        }
        final WeaponType melee = host.weaponItems.weaponOf(
                player.getInventory().getItem(HotbarLayout.MELEE_SLOT));
        final int heldSlot = player.getInventory().getHeldItemSlot();
        final WeaponType held = host.weaponItems.weaponOf(player.getInventory().getItem(heldSlot));
        return new LuckyChestClaimRules.ClaimInventory(guns, melee, heldSlot, held);
    }

    // ------------------------------------------------------------------
    // Display entity
    // ------------------------------------------------------------------

    private Location rewardLocation(final ComponentDefinition definition, final World fallbackWorld) {
        final World world = host.game.activeWorld() != null ? host.game.activeWorld() : fallbackWorld;
        if (world == null) {
            return null;
        }
        final List<BlockPos> triggers = definition.allTriggers();
        if (triggers.isEmpty()) {
            final BlockPos t = definition.trigger();
            return new Location(world, t.centerX(), t.y() + 2.9, t.centerZ());
        }
        double sx = 0.0;
        double sy = 0.0;
        double sz = 0.0;
        for (final BlockPos p : triggers) {
            sx += p.centerX();
            sy += p.y();
            sz += p.centerZ();
        }
        final double count = triggers.size();
        return new Location(world, sx / count, sy / count + 2.9, sz / count);
    }

    private void spawnDisplay(final Pending pending) {
        if (pending.location == null || pending.location.getWorld() == null) {
            return;
        }
        try {
            final ArmorStand stand = pending.location.getWorld().spawn(pending.location, ArmorStand.class, s -> {
                s.setInvisible(true);
                s.setSmall(true);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setBasePlate(false);
                s.setMarker(false);
                s.setCustomNameVisible(true);
                s.customName(Component.text(rewardName(pending.reward) + " — right-click to claim",
                        NamedTextColor.GOLD));
                s.getEquipment().setHelmet(new ItemStack(displayMaterial(pending.reward)));
                s.setRemoveWhenFarAway(false);
            });
            stand.getPersistentDataContainer().set(displayKey, PersistentDataType.BYTE, (byte) 1);
            pending.displayId = stand.getUniqueId();
            displayToPlayer.put(stand.getUniqueId(), pending.playerId);
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest reward display: " + ex);
        }
    }

    private static Material displayMaterial(final LuckyReward reward) {
        if (reward.kind() == LuckyReward.Kind.SKILL) {
            final SkillType skill = SkillType.byId(reward.id());
            return skill == SkillType.HEAL ? Material.GOLDEN_APPLE : Material.BLAZE_ROD;
        }
        final WeaponType type = WeaponType.byId(reward.id());
        return type == null ? Material.CHEST : WeaponItemFactory.materialFor(type);
    }

    private static String rewardName(final LuckyReward reward) {
        if (reward.kind() == LuckyReward.Kind.SKILL) {
            final SkillType skill = SkillType.byId(reward.id());
            return (skill == null ? "Skill" : skill.getDisplayName() + " Skill");
        }
        final WeaponType type = WeaponType.byId(reward.id());
        return type == null ? "Reward" : type.getDisplayName();
    }

    private static String usesText(final GameSession.LuckyChestResult result) {
        return result.usesRemaining() == GameSession.LUCKY_CHEST_UNLIMITED_USES
                ? "  [unlimited draws]"
                : "  [" + result.usesRemaining() + " use(s) left]";
    }

    private static String usesText(final Pending pending) {
        return pending.usesRemaining == GameSession.LUCKY_CHEST_UNLIMITED_USES
                ? "  [unlimited draws]"
                : "  [" + pending.usesRemaining + " use(s) left]";
    }

    // ------------------------------------------------------------------
    // Teardown
    // ------------------------------------------------------------------

    private void finishClaim(final Pending pending) {
        removeDisplay(pending);
        cancelTasks(pending);
        pendingByPlayer.remove(pending.playerId);
        final Player player = Bukkit.getPlayer(pending.playerId);
        if (player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_CLOSE, 0.9f, 1.1f);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        }
    }

    private void expire(final UUID playerId) {
        final Pending pending = pendingByPlayer.get(playerId);
        if (pending == null) {
            return;
        }
        discard(pending);
        final Player player = Bukkit.getPlayer(playerId);
        if (player != null && player.isOnline()) {
            M4Runtime.message(player, "The Lucky Chest reward vanished (10s).", NamedTextColor.YELLOW);
        }
    }

    /** Removes a pending claim and its resources without granting or messaging. */
    private void discard(final Pending pending) {
        removeDisplay(pending);
        cancelTasks(pending);
        pendingByPlayer.remove(pending.playerId);
    }

    private void removeDisplay(final Pending pending) {
        if (pending.displayId != null) {
            displayToPlayer.remove(pending.displayId);
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(pending.displayId);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
            pending.displayId = null;
        }
    }

    private static void cancelTasks(final Pending pending) {
        cancel(pending.rollTask);
        cancel(pending.revealTask);
        cancel(pending.expiryTask);
        pending.rollTask = null;
        pending.revealTask = null;
        pending.expiryTask = null;
    }

    private static void cancel(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }

    void onPlayerQuit(final UUID playerId) {
        final Pending pending = pendingByPlayer.get(playerId);
        if (pending != null) {
            discard(pending);
        }
    }

    void onPlayerDown(final UUID playerId) {
        final Pending pending = pendingByPlayer.get(playerId);
        if (pending != null) {
            discard(pending);
        }
    }

    /** Called once per HUD tick: expires safely and clears on round/session change. */
    void tick(final long now) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            clearAll();
            lastSessionId = null;
            lastRound = -1;
            return;
        }
        if (!session.getId().equals(lastSessionId)) {
            clearAll();
            lastSessionId = session.getId();
            lastRound = session.getRound();
        } else if (session.getRound() != lastRound) {
            // Round ended/changed: rewards belong to the previous round.
            lastRound = session.getRound();
            clearAll();
        }
        if (session.getPhase() != GamePhase.RUNNING) {
            clearAll();
            return;
        }
        final Iterator<Map.Entry<UUID, Pending>> iterator = pendingByPlayer.entrySet().iterator();
        while (iterator.hasNext()) {
            final Pending pending = iterator.next().getValue();
            if (pending.revealed
                    && LuckyChestClaimRules.isExpired(pending.expiresAtMillis, now)) {
                removeDisplay(pending);
                cancelTasks(pending);
                iterator.remove();
                final Player player = Bukkit.getPlayer(pending.playerId);
                if (player != null && player.isOnline()) {
                    M4Runtime.message(player, "The Lucky Chest reward vanished (10s).", NamedTextColor.YELLOW);
                }
            }
        }
    }

    void onSessionEnd() {
        clearAll();
        lastSessionId = null;
        lastRound = -1;
    }

    private void clearAll() {
        for (final Pending pending : new ArrayList<>(pendingByPlayer.values())) {
            discard(pending);
        }
        pendingByPlayer.clear();
        displayToPlayer.clear();
    }

    /** Startup/reload safety sweep for reward displays left in loaded worlds. */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            for (final ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (stand.getPersistentDataContainer().has(displayKey, PersistentDataType.BYTE)) {
                    stand.remove();
                }
            }
        }
    }
}
