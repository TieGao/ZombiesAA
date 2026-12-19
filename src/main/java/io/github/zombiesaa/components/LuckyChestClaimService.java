package io.github.zombiesaa.components;

import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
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
 * the rolled reward; the service plays the roll sounds, then after the roll
 * spawns a small invisible ArmorStand wearing the reward icon above
 * the chest mouth and starts a 10 s claim window ({@code CLAIM_WINDOW_MILLIS}).
 * The player claims by right-clicking that floating entity (EntityInteract) or,
 * as a fallback, by right-clicking the chest again within the window. The
 * actual rules live in the dependency-free {@link LuckyChestClaimRules}; this
 * class only snapshots the inventory and applies the decision.</p>
 *
 * <h2>Sounds (A-level capture 2026-12-19 22:24, 游戏事件音效考证.md §3D.1)</h2>
 * <ul>
 *   <li>t=0 open: {@code BLOCK_CHEST_OPEN} at volume 1.0 / pitch 1.0, played
 *       once in the world at the chest block centre (source block,
 *       non-relative) so every nearby participant hears it from the chest,
 *       not from the opener's feet.</li>
 *   <li>Rolling: 20 {@code BLOCK_NOTE_BLOCK_PLING} notes at volume 2.0 on the
 *       captured timeline ({@link LuckyChestClaimRules#rollNoteOffsetTicks}):
 *       the four-note motif {@code 0.63492066 → 1.0 → 1.4920635 → 1.0}
 *       repeated five times, slowing down over 9032 ms (last note at tick
 *       181, the reveal tick). There is <b>no</b> HAT tick, no experience-orb
 *       sound and no button click — all three were absent from the capture
 *       and the old 10-note ascending arpeggio / HAT remake is gone.</li>
 *   <li>Shopping Spree: the 3.4 s (68 tick) roll is B-level (NamuWiki); the
 *       capture did not cover it, so the same 20-note motif is squeezed
 *       proportionally onto 3400 ms and marked {@code [remake]}.</li>
 *   <li>Claim: {@code BLOCK_CHEST_CLOSE} + {@code ENTITY_EXPERIENCE_ORB_PICKUP}
 *       at the claiming player (unchanged, {@code [remake]}).</li>
 *   <li>Reveal fanfare ({@code [remake]} — the capture window ended at the last
 *       pling and did not cover the reveal): {@code ENTITY_PLAYER_LEVELUP} +
 *       {@code BLOCK_NOTE_BLOCK_BELL} + the reward icon appearing above the
 *       chest. No new unsupported reveal sound is added.</li>
 *   <li>Reveal text (2026-12-20 user feedback, original-style):
 *       the opener sees {@code You found <reward> in the Lucky Chest! You have 10s to claim it before it disappears!};
 *       every other online session participant sees
 *       {@code <opener> found <reward> in the Lucky Chest!} (Adventure colours,
 *       see {@link #revealMessageForOpener} / {@link #revealMessageForOthers}).</li>
 * </ul>
 *
 * <h2>Roll exhibit (2026-12-20 feedback, "三行字 + 每个音阶更换展示武器")</h2>
 * While a roll is running the chest carries two extra decoration entities,
 * both tagged with {@link #displayKey} and tracked in
 * {@code pending.rollEntityIds}:
 * <ul>
 *   <li>a marker {@code ArmorStand} at the reward-display position above the
 *       chest whose multi-line custom name is the three-line sign: {@code &5Lucky Chest}
 *       (dark purple, not bold) / {@code &e&l<opener> is rolling...} (yellow,
 *       bold) / {@code &6<CURRENTITEM>} (gold, the currently exhibited item);</li>
 *   <li>a small invisible {@code ArmorStand} one block below it wearing the
 *       current exhibit item as its helmet (same rendering as the reward
 *       display). At every one of the 20 roll pling ticks the exhibit advances
 *       to the next reward in the map's {@code lucky-chest-pool} (in map order,
 *       wrapping around via {@link LuckyChestClaimRules#rollDisplayIndex}) and
 *       both the helmet icon and line 3 update together.</li>
 * </ul>
 * Neither entity is registered in {@code displayToPlayer}: right-clicks on
 * them are cancelled and ignored, so they never interfere with claiming.
 * {@link #reveal} removes the whole roll stage before the existing reward
 * display (icon + "&lt;reward&gt; — right-click to claim", displayToPlayer,
 * 10 s window) appears; every teardown path removes the roll entities too.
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
        /** Chest block centre used as the non-relative source of the roll sounds. */
        private final Location soundOrigin;
        /** Name shown on the roll hologram's second line (the opener). */
        private final String openerName;
        /** Roll exhibit cycle in map pool order; never empty once begin() ran. */
        private List<LuckyReward> rollPool = List.of();
        /** Number of pling notes that have sounded (drives the exhibit index). */
        private int rollNotesPlayed;
        /** Marker ArmorStand showing the three-line roll sign; null when absent. */
        private UUID holoId;
        /** Helmet ArmorStand showing the currently exhibited pool item. */
        private UUID previewId;
        /** Every roll-only decoration entity (hologram + exhibit stand). */
        private final List<UUID> rollEntityIds = new ArrayList<>();
        private boolean revealed;
        private long expiresAtMillis;
        private UUID displayId;
        private BukkitTask rollTask;
        private BukkitTask revealTask;
        private BukkitTask expiryTask;

        private Pending(final UUID playerId, final String chestId, final LuckyReward reward,
                        final long cost, final int usesRemaining, final Location location,
                        final Location soundOrigin, final String openerName) {
            this.playerId = playerId;
            this.chestId = chestId;
            this.reward = reward;
            this.cost = cost;
            this.usesRemaining = usesRemaining;
            this.location = location;
            this.soundOrigin = soundOrigin;
            this.openerName = openerName == null ? "" : openerName;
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
        final Location chestCenter = chestCenter(definition, player.getWorld());
        final Pending pending = new Pending(player.getUniqueId(), definition.id(), reward,
                result.cost(), result.usesRemaining(), location, chestCenter, player.getName());
        pendingByPlayer.put(pending.playerId, pending);
        // A-level capture: block.chest.open at t=0, vol 1.0 / pitch 1.0, played
        // at the chest block centre (source block, non-relative).
        playAt(player, pending.soundOrigin, Sound.BLOCK_CHEST_OPEN,
                LuckyChestClaimRules.CHEST_OPEN_VOLUME, LuckyChestClaimRules.CHEST_OPEN_PITCH);
        // Roll exhibit: the map's Lucky Chest pool in map order (falling back
        // to the rolled reward if the map/pool is unavailable). Item 0 is on
        // show from the moment the chest opens; every pling advances it.
        final MapDefinition map = host.game.currentMap();
        pending.rollPool = LuckyChestClaimRules.rollDisplayPool(
                map == null ? List.of() : map.luckyChestPool(), reward);
        spawnRollStage(pending);
        M4Runtime.message(player, "Lucky Chest (" + result.cost() + " G): rolling..." + usesText(result),
                NamedTextColor.GOLD);
        final boolean spree = session != null
                && session.isPowerUpActive(PowerUpType.SHOPPING_SPREE, System.currentTimeMillis());
        final long duration = LuckyChestClaimRules.rollDurationTicks(spree);
        final float[] jinglePitches = LuckyChestClaimRules.rollJinglePitches(spree);
        final long[] noteOffsets = new long[jinglePitches.length];
        for (int i = 0; i < jinglePitches.length; i++) {
            noteOffsets[i] = LuckyChestClaimRules.rollNoteOffsetTicks(i, spree);
        }
        // One 1-tick repeating task drives the whole 20-note pling timeline so
        // every note lands on its captured tick offset and the roll is
        // cancelled together with the pending claim. Notes are played at the
        // chest centre (world sound, source block, non-relative), vol 2.0.
        pending.rollTask = Bukkit.getScheduler().runTaskTimer(host.plugin, new Runnable() {
            private long elapsed;
            private int nextNote;

            @Override
            public void run() {
                if (pending.rollTask == null) {
                    return;
                }
                // First run is one tick after begin(), so `elapsed` is the
                // tick offset from the chest open at t=0.
                elapsed++;
                final Player online = Bukkit.getPlayer(pending.playerId);
                while (nextNote < jinglePitches.length && elapsed >= noteOffsets[nextNote]) {
                    if (online != null && online.isOnline()) {
                        playAt(online, pending.soundOrigin, Sound.BLOCK_NOTE_BLOCK_PLING,
                                LuckyChestClaimRules.ROLL_NOTE_VOLUME, jinglePitches[nextNote]);
                    }
                    nextNote++;
                    // Each captured pling tick swaps the exhibited pool item
                    // (helmet icon + hologram line 3) to the next one.
                    advanceRollDisplay(pending);
                }
                if (elapsed >= duration) {
                    pending.rollTask.cancel();
                    pending.rollTask = null;
                }
            }
        }, 1L, 1L);
        // Reveal is scheduled after the roll task; on the final tick the last
        // pling (offset == duration for both 181 and 68) plays first, then
        // reveal() runs.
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
        // The roll sign + exhibit stand give way to the real reward display.
        removeRollStage(pending);
        pending.expiresAtMillis = System.currentTimeMillis() + LuckyChestClaimRules.CLAIM_WINDOW_MILLIS;
        spawnDisplay(pending);
        pending.expiryTask = Bukkit.getScheduler().runTaskLater(host.plugin,
                () -> expire(playerId), CLAIM_WINDOW_TICKS);
        // Reveal fanfare [remake]: level-up jingle + bell over the chest.
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.8f);
        // Original-style reveal text (2026-12-20 user feedback): the opener
        // gets the "You found ... you have 10s" line, every other online
        // participant in the session gets "<opener> found ...!".
        player.sendMessage(revealMessageForOpener(pending.reward));
        for (final GamePlayer other : session.getPlayers()) {
            if (other == null || pending.playerId.equals(other.getUuid())) {
                continue;
            }
            final Player online = Bukkit.getPlayer(other.getUuid());
            if (online != null && online.isOnline()) {
                online.sendMessage(revealMessageForOthers(pending.openerName, pending.reward));
            }
        }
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
        if (isRollEntity(event.getRightClicked().getUniqueId())) {
            // Roll hologram / exhibit are decoration only: never claim targets.
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleDisplayClick(event.getPlayer(), event.getRightClicked().getUniqueId(), event);
    }

    void onArmorStandManipulate(final PlayerArmorStandManipulateEvent event) {
        if (isRollEntity(event.getRightClicked().getUniqueId())) {
            // The exhibit stand's helmet is not removable while rolling.
            event.setCancelled(true);
            return;
        }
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

    /**
     * World position of the Lucky Chest's block centre (x+0.5, y+0.5, z+0.5;
     * averaged over a double chest's trigger halves). Matches the capture's
     * non-relative block source position over the chest block, and is what the
     * chest-open / pling roll sounds are played at.
     */
    private Location chestCenter(final ComponentDefinition definition, final World fallbackWorld) {
        final World world = host.game.activeWorld() != null ? host.game.activeWorld() : fallbackWorld;
        if (world == null) {
            return null;
        }
        final List<BlockPos> triggers = definition.allTriggers();
        if (triggers.isEmpty()) {
            final BlockPos t = definition.trigger();
            return new Location(world, t.centerX(), t.y() + 0.5, t.centerZ());
        }
        double sx = 0.0;
        double sy = 0.0;
        double sz = 0.0;
        for (final BlockPos p : triggers) {
            sx += p.centerX();
            sy += p.y() + 0.5;
            sz += p.centerZ();
        }
        final double count = triggers.size();
        return new Location(world, sx / count, sy / count, sz / count);
    }

    /**
     * Plays a sound at the fixed world origin (source block, non-relative) so
     * every nearby player hears it coming from the chest. Falls back to the
     * player's own position only when the chest world/position is unavailable.
     */
    private static void playAt(final Player fallback, final Location origin,
                               final Sound sound, final float volume, final float pitch) {
        final World world = origin == null ? null : origin.getWorld();
        if (world != null) {
            world.playSound(origin, sound, volume, pitch);
        } else if (fallback != null && fallback.isOnline()) {
            fallback.playSound(fallback.getLocation(), sound, volume, pitch);
        }
    }

    /**
     * Builds the three-line roll sign with Adventure components (never legacy
     * formatting codes): {@code &5Lucky Chest} dark purple and not bold,
     * {@code &e&l<opener> is rolling...} yellow bold, {@code &6<item>} gold
     * (the currently exhibited item).
     */
    private static Component rollHologram(final String openerName, final String currentItem) {
        return Component.text("Lucky Chest", NamedTextColor.DARK_PURPLE)
                .append(Component.newline())
                .append(Component.text(openerName + " is rolling...", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(Component.newline())
                .append(Component.text(currentItem, NamedTextColor.GOLD));
    }

    /**
     * Spawns the roll stage above the chest: the three-line marker hologram at
     * the reward-display position and, one block below it, the small invisible
     * exhibit ArmorStand wearing the first pool item as its helmet. Both are
     * tagged with {@link #displayKey} (so {@link #sweepStaleMarkers()} cleans
     * them after a restart) and registered on the pending claim for teardown.
     */
    private void spawnRollStage(final Pending pending) {
        final Location holoLocation = pending.location;
        if (holoLocation == null || holoLocation.getWorld() == null || pending.rollPool.isEmpty()) {
            return;
        }
        final World world = holoLocation.getWorld();
        final LuckyReward first = pending.rollPool.get(
                LuckyChestClaimRules.rollDisplayIndex(0, pending.rollPool.size()));
        try {
            final ArmorStand holo = world.spawn(holoLocation, ArmorStand.class, s -> {
                s.setInvisible(true);
                s.setMarker(true);
                s.setSmall(true);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setCustomNameVisible(true);
                s.customName(rollHologram(pending.openerName, rewardName(first)));
            });
            tagDisplay(holo);
            pending.holoId = holo.getUniqueId();
            pending.rollEntityIds.add(holo.getUniqueId());
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest roll hologram: " + ex);
        }
        try {
            final Location exhibitLocation = holoLocation.clone().add(0.0, -1.0, 0.0);
            final ArmorStand exhibit = world.spawn(exhibitLocation, ArmorStand.class, s -> {
                s.setInvisible(true);
                s.setSmall(true);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setMarker(false);
                s.setCustomNameVisible(false);
                s.setRemoveWhenFarAway(false);
                s.getEquipment().setHelmet(new ItemStack(displayMaterial(first)));
            });
            tagDisplay(exhibit);
            pending.previewId = exhibit.getUniqueId();
            pending.rollEntityIds.add(exhibit.getUniqueId());
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest roll exhibit: " + ex);
        }
    }

    /**
     * One roll pling sounded: advance the exhibit to the next item of the map
     * pool (wrapping around) and update the helmet icon and hologram line 3
     * together. The pling count, not wall-clock time, drives the cycle so it
     * stays exactly in step with the 20 captured notes (also under Spree).
     */
    private void advanceRollDisplay(final Pending pending) {
        if (pending.rollPool.isEmpty()) {
            return;
        }
        pending.rollNotesPlayed++;
        final LuckyReward shown = pending.rollPool.get(
                LuckyChestClaimRules.rollDisplayIndex(pending.rollNotesPlayed, pending.rollPool.size()));
        if (pending.previewId != null) {
            final Entity entity = Bukkit.getEntity(pending.previewId);
            if (entity instanceof ArmorStand exhibit && exhibit.isValid()
                    && exhibit.getEquipment() != null) {
                exhibit.getEquipment().setHelmet(new ItemStack(displayMaterial(shown)));
            }
        }
        if (pending.holoId != null) {
            final Entity entity = Bukkit.getEntity(pending.holoId);
            if (entity instanceof ArmorStand holo && holo.isValid()) {
                holo.customName(rollHologram(pending.openerName, rewardName(shown)));
            }
        }
    }

    /** Removes only the roll-stage (hologram + exhibit) entities, if still present. */
    private void removeRollStage(final Pending pending) {
        for (final UUID id : pending.rollEntityIds) {
            final Entity entity = Bukkit.getEntity(id);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
        pending.rollEntityIds.clear();
        pending.holoId = null;
        pending.previewId = null;
    }

    /** Whether {@code entityId} is a roll-stage decoration of any pending claim. */
    private boolean isRollEntity(final UUID entityId) {
        if (entityId == null) {
            return false;
        }
        for (final Pending pending : pendingByPlayer.values()) {
            if (pending.rollEntityIds.contains(entityId)) {
                return true;
            }
        }
        return false;
    }

    /** Tags a display entity for {@link #sweepStaleMarkers()} cleanup. */
    private void tagDisplay(final Entity entity) {
        entity.getPersistentDataContainer().set(displayKey, PersistentDataType.BYTE, (byte) 1);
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
            tagDisplay(stand);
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

    /**
     * Reveal line for the opener (2026-12-20 user-provided original-style
     * text), coloured with Adventure:
     * {@code You found <reward> in the Lucky Chest! You have 10s to claim it before it disappears!}
     * — "You found " yellow, reward gold (weapon display name or
     * {@code <skill> Skill}), " in the " and "!" gray, "Lucky Chest" dark
     * purple, the 10 s reminder yellow with "10s" red.
     */
    static Component revealMessageForOpener(final LuckyReward reward) {
        return Component.text("You found ", NamedTextColor.YELLOW)
                .append(Component.text(rewardName(reward), NamedTextColor.GOLD))
                .append(Component.text(" in the ", NamedTextColor.GRAY))
                .append(Component.text("Lucky Chest", NamedTextColor.DARK_PURPLE))
                .append(Component.text("! ", NamedTextColor.GRAY))
                .append(Component.text("You have ", NamedTextColor.YELLOW))
                .append(Component.text("10s", NamedTextColor.RED))
                .append(Component.text(" to claim it before it disappears!", NamedTextColor.YELLOW));
    }

    /**
     * Reveal line for the other online session participants (2026-12-20
     * user-provided original-style text):
     * {@code <opener> found <reward> in the Lucky Chest!} — opener name aqua,
     * " found " yellow, reward gold, " in the " and "!" gray, "Lucky Chest"
     * dark purple.
     */
    static Component revealMessageForOthers(final String openerName, final LuckyReward reward) {
        return Component.text(openerName == null ? "" : openerName, NamedTextColor.AQUA)
                .append(Component.text(" found ", NamedTextColor.YELLOW))
                .append(Component.text(rewardName(reward), NamedTextColor.GOLD))
                .append(Component.text(" in the ", NamedTextColor.GRAY))
                .append(Component.text("Lucky Chest", NamedTextColor.DARK_PURPLE))
                .append(Component.text("!", NamedTextColor.GRAY));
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

    /**
     * Removes every display entity owned by {@code pending}: any roll stage
     * still present (hologram + exhibit stand) and the revealed reward display.
     */
    private void removeDisplay(final Pending pending) {
        removeRollStage(pending);
        if (pending.displayId != null) {
            displayToPlayer.remove(pending.displayId);
            final Entity entity = Bukkit.getEntity(pending.displayId);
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

    /**
     * Startup/reload safety sweep for display ArmorStands left in loaded
     * worlds: revealed reward displays, roll holograms and roll exhibit stands
     * all carry {@link #displayKey}.
     */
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
