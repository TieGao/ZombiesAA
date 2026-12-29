package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.PowerUpType;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.SkillAccessRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Cancellable;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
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
 * spawns the reward as a floating, non-pickable {@code Item} above the chest
 * and starts a 10 s claim window ({@code CLAIM_WINDOW_MILLIS}).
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
 *   <li>Shopping Spree (user 2026-12-21 19:35): the roll is 3.4 s (68 ticks,
 *       B-level NamuWiki) and plays only the first 10 captured pling notes at
 *       the <b>original captured rate</b> — ticks 6, 10, 16, 23, 27, 35, 41,
 *       48, 57, 67. The 10th note lands on tick 67 and the reward is revealed
 *       at tick 68. There is no speed-up and no 20-note squeeze any more.</li>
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
 * <h2>Roll exhibit (2026-12-20 feedback, "两个悬浮字合二为一 + 下移一格")</h2>
 * The static MapRuntime hologram ({@code Lucky Chest} name above
 * {@code 1,000 Gold}) is reused in place instead of spawning a second set of
 * roll-only title/status lines:
 * <ul>
 *   <li>the static name line stays {@code Lucky Chest} (dark purple);</li>
 *   <li>the static price line is rewritten in place to
 *       {@code <opener> is rolling...} (yellow bold);</li>
 *   <li>one extra {@code <item>} line (gold) is added below the static price
 *       line and updated at every roll pling tick (20 notes normally, 10 under
 *       Shopping Spree);</li>
 *   <li>the currently exhibited reward is a no-gravity, non-pickable drop
 *       {@code Item} at {@link LuckyChestDisplayRules#rollingItemY(double)}
 *       (one block lower than the old pre-merge layout); every pling removes
 *       and re-drops it with the next item of the map's
 *       {@code lucky-chest-pool} (wrapping via
 *       {@link LuckyChestClaimRules#rollDisplayIndex}).</li>
 * </ul>
 * The floating chest body ({@code BlockDisplay}) and its per-tick spin were
 * removed on 2026-12-20 (user feedback: the original Lucky Chest has no
 * floating chest model and no rotating draw animation); MapRuntime also no
 * longer spawns the extra {@code Material.CHEST} drop icon. The item / roll
 * text lines are not registered in {@code displayToPlayer}: clicks on them are
 * cancelled and ignored so they never interfere with claiming.
 * {@link #reveal} removes the roll item line and restores the static price
 * text in place before the revealed display (floating reward item + a
 * "… right-click to claim" line + an {@code Interaction} hitbox,
 * displayToPlayer, 10 s window) appears; every teardown path removes the roll
 * and revealed entities too.
 *
 * <h2>Cleanup (once opened, a chest is never interrupted)</h2>
 * The roll rate is frozen at {@link #begin} even if Shopping Spree is picked up
 * mid-roll, and a round transition, down, or quit never releases the chest.
 * Only a successful claim after the reveal or the 10 s expiry unlocks the
 * chest again (session end / {@code /zombies stop} tears everything down).
 * Each chest also has at most one active opener at a time (see
 * {@link #pendingByChest} / {@link #isChestBusy(String)}).
 */
final class LuckyChestClaimService {
    /** 10 s claim window, in server ticks. */
    private static final long CLAIM_WINDOW_TICKS = LuckyChestClaimRules.CLAIM_WINDOW_MILLIS / 50L;

    private final M4Runtime host;
    private final NamespacedKey displayKey;
    private final Map<UUID, Pending> pendingByPlayer = new HashMap<>();
    /** Exclusive lock per chest id while that chest is rolling or awaiting claim. */
    private final Map<String, Pending> pendingByChest = new HashMap<>();
    private final Map<UUID, UUID> displayToPlayer = new HashMap<>();
    /** MapRuntime static price lines currently repurposed as roll status (ref-counted). */
    private final Map<UUID, RepurposedPriceLine> repurposedPriceLines = new HashMap<>();
    private UUID lastSessionId;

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
        /** task-49: the opener's client language drives the shared roll/claim text lines. */
        private final String lang;
        /** Roll exhibit cycle in map pool order; never empty once begin() ran. */
        private List<LuckyReward> rollPool = List.of();
        /** Number of pling notes that have sounded (drives the exhibit index). */
        private int rollNotesPlayed;
        /** Horizontal centre (average trigger centre) of the double chest. */
        private double centerX;
        private double centerZ;
        /** Y of the trigger (chest) block row the display heights are relative to. */
        private double chestBlockY;
        /** Fallback top roll line ("Lucky Chest"), only when MapRuntime's static label is absent. */
        private UUID lineTitleId;
        /** Fallback status line ("<opener> is rolling..."), only when MapRuntime's static price line is absent. */
        private UUID lineRollingId;
        /** Roll-only reward-name line below the static price line ("<item>", gold); null when absent. */
        private UUID lineItemId;
        /** MapRuntime static price lines temporarily showing "<opener> is rolling..." (one per viewer). */
        private final List<UUID> priceLineIds = new ArrayList<>();
        /** Floating reward item (drop Item) above the chest; null when absent. */
        private UUID previewId;
        /** Every roll-only decoration entity (item + item line + fallback lines). */
        private final List<UUID> rollEntityIds = new ArrayList<>();
        /** Every revealed-stage decoration entity (item + claim text + hitbox). */
        private final List<UUID> displayEntityIds = new ArrayList<>();
        /** "… right-click to claim" text line above the reward item; null when absent. */
        private UUID claimTextId;
        private boolean revealed;
        private long expiresAtMillis;
        private UUID displayId;
        private BukkitTask rollTask;
        private BukkitTask revealTask;
        private BukkitTask expiryTask;

        private Pending(final UUID playerId, final String chestId, final LuckyReward reward,
                        final long cost, final int usesRemaining, final Location location,
                        final Location soundOrigin, final String openerName, final String lang) {
            this.playerId = playerId;
            this.chestId = chestId;
            this.reward = reward;
            this.cost = cost;
            this.usesRemaining = usesRemaining;
            this.location = location;
            this.soundOrigin = soundOrigin;
            this.openerName = openerName == null ? "" : openerName;
            this.lang = TextLang.normalize(lang);
        }
    }

    /** One MapRuntime static price line temporarily repurposed as the roll status line. */
    private static final class RepurposedPriceLine {
        private final Component originalText;
        private final boolean textDisplay;
        private int users;

        private RepurposedPriceLine(final Component originalText, final boolean textDisplay) {
            this.originalText = originalText;
            this.textDisplay = textDisplay;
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

    /** Whether {@code chestId} is currently being opened by another player. */
    boolean isChestBusy(final String chestId) {
        return chestId != null && pendingByChest.containsKey(chestId);
    }

    /**
     * Whether {@code chestId} is currently in its roll animation (from the
     * chest open until the reward is revealed). MapRuntime can use this to
     * suppress any distance-based label toggling while the service reuses the
     * static price line (see {@link #reuseStaticComponentLabel(Pending)}).
     */
    boolean isRolling(final String chestId) {
        if (chestId == null) {
            return false;
        }
        for (final Pending pending : pendingByPlayer.values()) {
            if (!pending.revealed && chestId.equals(pending.chestId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The three roll text lines (top to bottom) for {@code chestId}, or an
     * empty list when that chest is not rolling. Useful for tests and for a
     * future MapRuntime-side label implementation.
     */
    List<String> rollingLines(final String chestId) {
        return rollingLines(chestId, TextLang.EN);
    }

    /** task-49: localised rolling lines (used for tests/diagnostics; shared display follows the opener). */
    List<String> rollingLines(final String chestId, final String lang) {
        if (chestId == null) {
            return List.of();
        }
        for (final Pending pending : pendingByPlayer.values()) {
            if (pending.revealed || !chestId.equals(pending.chestId)) {
                continue;
            }
            final String item = pending.rollPool.isEmpty()
                    ? rewardName(pending.reward, lang)
                    : rewardName(pending.rollPool.get(LuckyChestClaimRules.rollDisplayIndex(
                            pending.rollNotesPlayed, pending.rollPool.size())));
            final boolean zh = TextLang.isChinese(lang);
            return List.of(zh ? "幸运箱" : "Lucky Chest",
                    zh ? pending.openerName + " 正在抽奖……" : pending.openerName + " is rolling...",
                    item);
        }
        return List.of();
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
        // One chest, one active opener: both halves of a double chest share the
        // definition id, so a second player cannot start a roll while the first
        // player's roll or 10 s claim window is still in progress.
        if (pendingByChest.containsKey(definition.id())) {
            return;
        }
        final Pending existing = pendingByPlayer.get(player.getUniqueId());
        if (existing != null) {
            discard(existing);
        }
        final Location location = rewardLocation(definition, player.getWorld());
        final Location chestCenter = chestCenter(definition, player.getWorld());
        final String openerLang = LocalizedText.lang(player);
        final Pending pending = new Pending(player.getUniqueId(), definition.id(), reward,
                result.cost(), result.usesRemaining(), location, chestCenter, player.getName(),
                openerLang);
        final List<BlockPos> triggers = definition.allTriggers();
        pending.centerX = LuckyChestDisplayRules.averageCenterX(triggers);
        pending.centerZ = LuckyChestDisplayRules.averageCenterZ(triggers);
        pending.chestBlockY = LuckyChestDisplayRules.averageBlockY(triggers);
        pendingByPlayer.put(pending.playerId, pending);
        pendingByChest.put(pending.chestId, pending);
        // A-level capture: block.chest.open at t=0, vol 1.0 / pitch 1.0, played
        // at the chest block centre (source block, non-relative).
        playAt(player, pending.soundOrigin, Sound.BLOCK_CHEST_OPEN,
                LuckyChestClaimRules.CHEST_OPEN_VOLUME, LuckyChestClaimRules.CHEST_OPEN_PITCH);
        // Roll exhibit: the map's Lucky Chest pool in map order (falling back
        // to the rolled reward if the map/pool is unavailable). Item 0 is on
        // show from the moment the chest opens; every pling advances it.
        final MapDefinition map = host.game.currentMap();
        final GameplayOptions rollOptions = session == null
                ? GameplayOptions.OFFICIAL : session.getGameplayOptions();
        final String rollMapId = session == null ? null : session.getMapId();
        pending.rollPool = LuckyChestClaimRules.rollDisplayPool(
                SkillAccessRules.augmentLuckyPool(rollOptions, rollMapId,
                        map == null ? List.of() : map.luckyChestPool()), reward);
        spawnRollStage(pending);
        final boolean spree = session != null
                && session.isPowerUpActive(PowerUpType.SHOPPING_SPREE, System.currentTimeMillis());
        // Frozen at open time: picking up Shopping Spree mid-roll must NOT
        // speed up or restart this roll; it finishes at the original rate.
        final long duration = LuckyChestClaimRules.rollDurationTicks(spree);
        final float[] jinglePitches = LuckyChestClaimRules.rollJinglePitches(spree);
        final long[] noteOffsets = new long[jinglePitches.length];
        for (int i = 0; i < jinglePitches.length; i++) {
            noteOffsets[i] = LuckyChestClaimRules.rollNoteOffsetTicks(i, spree);
        }
        // One 1-tick repeating task drives the whole pling timeline (20 notes
        // normally; 10 notes at the original rate under Shopping Spree) so
        // every note lands on its tick offset and the roll is cancelled
        // together with the pending claim. Notes are played at the chest
        // centre (world sound, source block, non-relative), vol 2.0.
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
                    // Each pling tick swaps the floating item (and the bottom
                    // item text line) to the next pool entry.
                    advanceRollDisplay(pending);
                }
                if (elapsed >= duration) {
                    pending.rollTask.cancel();
                    pending.rollTask = null;
                }
            }
        }, 1L, 1L);
        // Reveal is scheduled after the roll task: normally the 20th pling
        // (offset == duration == 181) plays first on the reveal tick; under
        // Shopping Spree the 10th and last pling lands on tick 67 and the
        // reward is revealed one tick later at tick 68.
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
        // The roll always finishes and its 10 s claim window still runs even
        // if the opener went offline or was downed mid-roll; only a real
        // session end can cancel an already-opened chest.
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            discard(pending);
            return;
        }
        pending.revealed = true;
        if (pending.rollTask != null) {
            pending.rollTask.cancel();
            pending.rollTask = null;
        }
        // The roll floating stage gives way to the revealed claim display.
        removeRollStage(pending);
        pending.expiresAtMillis = System.currentTimeMillis() + LuckyChestClaimRules.CLAIM_WINDOW_MILLIS;
        spawnDisplay(pending);
        pending.expiryTask = Bukkit.getScheduler().runTaskLater(host.plugin,
                () -> expire(playerId), CLAIM_WINDOW_TICKS);
        if (player != null && player.isOnline()) {
            // Reveal fanfare [remake]: level-up jingle + bell over the chest.
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.8f);
            // Original-style reveal text (2026-12-20 user feedback): the opener
            // gets the "You found ... you have 10s" line, every other online
            // participant in the session gets "<opener> found ...!".
            player.sendMessage(revealMessageForOpener(pending.reward, LocalizedText.lang(player)));
        }
        for (final GamePlayer other : session.getPlayers()) {
            if (other == null || pending.playerId.equals(other.getUuid())) {
                continue;
            }
            final Player online = Bukkit.getPlayer(other.getUuid());
            if (online != null && online.isOnline()) {
                LocalizedText.send(online, lang -> revealMessageForOthers(
                        pending.openerName, pending.reward, lang));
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
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Lucky Chest is still rolling...", "幸运箱还在抽奖中……"),
                    NamedTextColor.YELLOW));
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
        final UUID clickedId = event.getRightClicked().getUniqueId();
        if (!displayToPlayer.containsKey(clickedId) && isRollEntity(clickedId)) {
            // Floating chest / item / text lines are decoration only: never claim targets.
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleDisplayClick(event.getPlayer(), clickedId, event);
    }

    void onArmorStandManipulate(final PlayerArmorStandManipulateEvent event) {
        final UUID clickedId = event.getRightClicked().getUniqueId();
        if (!displayToPlayer.containsKey(clickedId) && isRollEntity(clickedId)) {
            // The floating decoration / claim text is not removable.
            event.setCancelled(true);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        handleDisplayClick(event.getPlayer(), clickedId, event);
    }

    /**
     * 2026-12-20 ("物品是正悬浮… / 捡不起来"): a player must never pick up one of
     * our floating reward items. {@link org.bukkit.event.player.PlayerAttemptPickupItemEvent}
     * fires before the vanilla pickup, so cancelling it here keeps the display
     * intact for its whole roll / claim lifetime.
     */
    void onItemPickup(final PlayerAttemptPickupItemEvent event) {
        if (event.getItem() != null && isRollEntity(event.getItem().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** Prevent two of our floating reward items (or one and a loose drop) from merging. */
    void onItemMerge(final ItemMergeEvent event) {
        if (isRollEntity(event.getEntity().getUniqueId())
                || isRollEntity(event.getTarget().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private void handleDisplayClick(final Player player, final UUID entityId, final Cancellable event) {
        final UUID ownerId = displayToPlayer.get(entityId);
        if (ownerId == null) {
            return;
        }
        event.setCancelled(true);
        if (player == null || !ownerId.equals(player.getUniqueId())) {
            if (player != null) {
                M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                        "That Lucky Chest reward belongs to another player.",
                        "这个幸运箱奖励属于其他玩家。"), NamedTextColor.YELLOW));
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
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "The Lucky Chest is still rolling...", "幸运箱还在抽奖中……"),
                    NamedTextColor.YELLOW));
            return;
        }
        claim(player, gp, pending);
    }

    private void claim(final Player player, final GamePlayer gp, final Pending pending) {
        if (pending == null) {
            return;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            discard(pending);
            return;
        }
        // A downed/offline player simply cannot claim yet; do NOT discard the
        // reward or unlock the chest before the 10 s expiry runs out.
        if (player == null || !player.isOnline() || gp == null || gp.isDowned()) {
            return;
        }
        // Enhanced QoL (toggleable in Official): Shift + Right-Click immediately
        // discards the revealed reward so unwanted rolls don't waste the 10 s wait.
        if (player.isSneaking()
                && session.getGameplayOptions().isEnabled(GameplayOption.LUCKY_CHEST_SNEAK_DISCARD)) {
            playAt(player, pending.soundOrigin, Sound.BLOCK_CHEST_CLOSE,
                    LuckyChestDisplayRules.EXPIRY_CLOSE_VOLUME, LuckyChestDisplayRules.EXPIRY_CLOSE_PITCH);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.15f);
            discard(pending);
            M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "Discarded {0} from the Lucky Chest.",
                    "已销毁幸运箱开出的 {0}。",
                    rewardName(pending.reward, lang)), NamedTextColor.GRAY));
            return;
        }
        final long now = System.currentTimeMillis();
        final LuckyChestClaimRules.ClaimDecision decision = LuckyChestClaimRules.decide(
                pending.reward, inventoryOf(player), pending.expiresAtMillis, now);
        switch (decision.outcome()) {
            case EXPIRED -> {
                discard(pending);
                M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                        "The Lucky Chest reward faded away.",
                        "幸运箱奖励已经消失了。"), NamedTextColor.YELLOW));
            }
            case INVALID -> discard(pending);
            case REJECT_DUPLICATE_PUNCHER -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You already own The Puncher — the duplicate cannot be claimed; let it vanish.",
                    "你已经拥有了重拳——重复的奖励无法领取，让它消失吧。"), NamedTextColor.YELLOW));
            case REJECT_FULL_NOT_HOLDING -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "All gun slots are full — hold the gun you want to replace and right-click the reward.",
                    "所有枪械栏位都已满——请手持你想替换的枪械，再右键点击奖励。"), NamedTextColor.YELLOW));
            default -> {
                final String lang = LocalizedText.lang(player);
                final String granted = grant(player, gp, pending.reward, decision, lang);
                finishClaim(pending);
                final GameplayOptions options = session == null
                        ? GameplayOptions.OFFICIAL : session.getGameplayOptions();
                M4Runtime.message(player, l -> Component.text((TextLang.isChinese(l)
                        ? "你领取了 " + granted
                        : "You claimed " + granted) + usesText(pending, l, options),
                        NamedTextColor.GOLD));
                host.game.refreshHud();
            }
        }
    }

    // ------------------------------------------------------------------
    // Applying the decision
    // ------------------------------------------------------------------

    private String grant(final Player player, final GamePlayer gp, final LuckyReward reward,
                         final LuckyChestClaimRules.ClaimDecision decision, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        switch (decision.outcome()) {
            case CLAIM_SKILL -> {
                final SkillType skill = SkillType.byId(reward.id());
                if (skill == null) {
                    return zh ? "一个不可用的技能" : "an unavailable skill";
                }
                // Only one active skill: clear any old tagged skill item first.
                final ItemStack[] contents = player.getInventory().getContents();
                for (int i = 0; i < contents.length; i++) {
                    if (host.skillItems.skillOf(contents[i]) != null) {
                        player.getInventory().setItem(i, null);
                    }
                }
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT,
                        host.skillItems.create(skill, lang));
                gp.setSkill(skill);
                return zh ? TextNames.skill(skill, lang) + "技能"
                        : skill.getDisplayName() + " Skill";
            }
            case CLAIM_MELEE -> {
                final WeaponType type = WeaponType.byId(reward.id());
                if (type == null) {
                    return zh ? "一把不可用的武器" : "an unavailable weapon";
                }
                final WeaponType granted = gp.formForAcquisition(type);
                final ItemStack oldMelee = player.getInventory().getItem(HotbarLayout.MELEE_SLOT);
                player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                        host.weaponItems.create(granted, lang));
                gp.getWeapon(granted);
                gp.rememberWeaponForm(granted);
                final WeaponType oldType = host.weaponItems.weaponOf(oldMelee);
                return zh
                        ? TextNames.weapon(granted, lang)
                                + (oldType == null ? "" : "（替换了" + TextNames.weapon(oldType, lang) + "）")
                        : granted.getDisplayName()
                                + (oldType == null ? "" : " (replaced " + oldType.getDisplayName() + ")");
            }
            case CLAIM_EMPTY_SLOT, CLAIM_REPLACE_HELD -> {
                final WeaponType type = WeaponType.byId(reward.id());
                if (type == null) {
                    return zh ? "一把不可用的武器" : "an unavailable weapon";
                }
                final WeaponType granted = gp.formForAcquisition(type);
                final int slot = decision.targetSlot();
                final WeaponType replaced = slot >= 0
                        ? host.weaponItems.weaponOf(player.getInventory().getItem(slot)) : null;
                if (slot >= 0) {
                    player.getInventory().setItem(slot, host.weaponItems.create(granted, lang));
                }
                gp.getWeapon(granted);
                gp.rememberWeaponForm(granted);
                if (zh) {
                    return TextNames.weapon(granted, lang)
                            + (replaced != null ? "（在栏位 " + (slot + 1) + " 替换了"
                                    + TextNames.weapon(replaced, lang) + "）" : "");
                }
                return granted.getDisplayName()
                        + (replaced != null ? " (replaced " + replaced.getDisplayName()
                                + " in slot " + (slot + 1) + ")" : "");
            }
            case CLAIM_REFILL -> {
                final WeaponType rolled = WeaponType.byId(reward.id());
                final WeaponFamily family = rolled == null ? null : rolled.getFamily();
                // task-24: the decision is family-based; refill the actual
                // owned form(s) in the gun slots (e.g. Rainbow Rifle III when
                // the roll was base Rainbow Rifle). Items/slots/upgrades stay
                // untouched — no new lower form is created or swapped in.
                final List<WeaponType> refilled = LuckyChestClaimRules.refillOwnedFamilyFirearms(
                        inventoryOf(player), family, gp);
                for (final WeaponType owned : refilled) {
                    gp.rememberWeaponForm(owned);
                }
                if (refilled.isEmpty() && rolled != null) {
                    // Defensive legacy fallback; decision and grant run in the
                    // same tick against the same gun slots.
                    final WeaponState state = gp.getWeapon(rolled);
                    if (state != null) {
                        state.refill();
                    }
                }
                return zh
                        ? (rolled == null ? "一把武器" : TextNames.weapon(rolled, lang))
                                + " — 已拥有，弹药已补满"
                        : (rolled == null ? "a weapon" : rolled.getDisplayName())
                                + " — already owned, ammo refilled";
            }
            default -> {
                return zh ? "没有获得任何东西" : "nothing";
            }
        }
    }

    private LuckyChestClaimRules.ClaimInventory inventoryOf(final Player player) {
        // R2-04: the snapshot's gun list is bounded by the active map's
        // HotbarPolicy (AA 3 unchanged; Standard30 2, or 3 once the Extra
        // Weapon perk is owned — P7 R7-02). The pure claim rules then search
        // only those slots, so Standard30 never claims into index 3 without
        // the perk while AA is byte-identical.
        final io.github.zombiesaa.core.session.GamePlayer participant = host.game.currentSession() == null
                ? null : host.game.currentSession().getPlayer(player.getUniqueId());
        final boolean hasExtraWeapon = participant != null && participant.hasPerk(
                io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        final int gunSlotCount = HotbarLayout.gunSlotCount(host.game.currentMapRules(), hasExtraWeapon);
        final List<WeaponType> guns = new ArrayList<>(gunSlotCount);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT;
             slot < HotbarLayout.FIRST_GUN_SLOT + gunSlotCount; slot++) {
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

    /** Colour-only single-line roll title: {@code Lucky Chest} / {@code 幸运箱}, dark purple, not bold. */
    private static Component rollLineTitle(final String lang) {
        return Component.text(TextLang.isChinese(lang) ? "幸运箱" : "Lucky Chest", NamedTextColor.DARK_PURPLE);
    }

    /** Single-line roll status: {@code <opener> is rolling...} / {@code <opener> 正在抽奖……}, yellow bold. */
    private static Component rollLineRolling(final String openerName, final String lang) {
        return Component.text(TextLang.isChinese(lang)
                        ? openerName + " 正在抽奖……" : openerName + " is rolling...",
                NamedTextColor.YELLOW, TextDecoration.BOLD);
    }

    /** Single-line current exhibit item name, gold. */
    private static Component rollLineItem(final String currentItem) {
        return Component.text(currentItem, NamedTextColor.GOLD);
    }

    /**
     * Spawns the roll stage above the chest: the floating reward item, the
     * roll-only reward-name line and the status line. The status line reuses
     * MapRuntime's static price entity in place (or falls back to a local line
     * at the same Y when the static label cannot be found). Every spawned
     * entity is tagged with {@link #displayKey} (so
     * {@link #sweepStaleMarkers()} cleans it after a restart) and registered on
     * the pending claim for teardown.
     */
    private void spawnRollStage(final Pending pending) {
        final World world = pending.location == null ? null : pending.location.getWorld();
        if (world == null || pending.rollPool.isEmpty()) {
            return;
        }
        final LuckyReward first = pending.rollPool.get(
                LuckyChestClaimRules.rollDisplayIndex(0, pending.rollPool.size()));
        spawnItemEntity(pending, world, LuckyChestDisplayRules.rollingItemY(pending.chestBlockY),
                first, pending.rollEntityIds);
        pending.lineTitleId = spawnTextLine(pending, world,
                LuckyChestDisplayRules.staticNameY(pending.chestBlockY),
                rollLineTitle(pending.lang), pending.rollEntityIds);
        pending.lineRollingId = spawnTextLine(pending, world,
                LuckyChestDisplayRules.staticPriceY(pending.chestBlockY),
                rollLineRolling(pending.openerName, pending.lang), pending.rollEntityIds);
        pending.lineItemId = spawnTextLine(pending, world,
                LuckyChestDisplayRules.rollItemLineY(pending.chestBlockY),
                rollLineItem(rewardName(first, pending.lang)), pending.rollEntityIds);
        // Hide any currently visible per-viewer static label stands at this chest immediately;
        // ComponentDisplayService also suppresses spawning new ones while m4_lucky_reward roll
        // stands are active, so every player (near or far) reliably sees "<opener> is rolling...".
        suppressStaticLabelsDuringRoll(pending, world);
    }

    private void suppressStaticLabelsDuringRoll(final Pending pending, final World world) {
        final double priceY = LuckyChestDisplayRules.staticPriceY(pending.chestBlockY);
        final Location anchor = new Location(world, pending.centerX, priceY, pending.centerZ);
        final NamespacedKey staticLabelKey = new NamespacedKey(host.plugin, "component_label");
        for (final Entity entity : world.getNearbyEntities(anchor, 2.0, 2.0, 2.0)) {
            if (entity instanceof ArmorStand stand && stand.isMarker()
                    && !isRollEntity(stand.getUniqueId())
                    && stand.getPersistentDataContainer().has(staticLabelKey, PersistentDataType.BYTE)) {
                stand.setCustomNameVisible(false);
            }
        }
    }

    /**
     * One roll pling sounded: advance the exhibit to the next item of the map
     * pool (wrapping around) and update the floating item and hologram line 3
     * together. The pling count, not wall-clock time, drives the cycle so it
     * stays exactly in step with the pling notes actually played (20 captured
     * notes normally; the first 10 at the original rate under Shopping Spree).
     */
    private void advanceRollDisplay(final Pending pending) {
        if (pending.rollPool.isEmpty()) {
            return;
        }
        pending.rollNotesPlayed++;
        final LuckyReward shown = pending.rollPool.get(
                LuckyChestClaimRules.rollDisplayIndex(pending.rollNotesPlayed, pending.rollPool.size()));
        // Swap the floating item: remove the old drop, then drop the next one.
        if (pending.previewId != null) {
            removeEntity(pending.previewId);
            pending.rollEntityIds.remove(pending.previewId);
            pending.previewId = null;
        }
        final World world = pending.location == null ? null : pending.location.getWorld();
        if (world != null) {
            spawnItemEntity(pending, world, LuckyChestDisplayRules.rollingItemY(pending.chestBlockY),
                    shown, pending.rollEntityIds);
        }
        // Update only the bottom (item) text line.
        if (pending.lineItemId != null) {
            final Entity entity = Bukkit.getEntity(pending.lineItemId);
            if (entity instanceof ArmorStand line && line.isValid()) {
                line.customName(rollLineItem(rewardName(shown, pending.lang)));
            }
        }
    }

    /** Removes the roll-stage entities and restores the static price line text. */
    private void removeRollStage(final Pending pending) {
        for (final UUID id : new ArrayList<>(pending.rollEntityIds)) {
            removeEntity(id);
        }
        pending.rollEntityIds.clear();
        restoreStaticPriceLine(pending);
        pending.lineTitleId = null;
        pending.lineRollingId = null;
        pending.lineItemId = null;
        pending.previewId = null;
    }

    /**
     * Whether {@code entityId} is one of our own lucky-chest display entities
     * (roll stage or revealed stage). Used to cancel clicks and item pickups /
     * merges so the decoration can neither be taken nor altered.
     */
    private boolean isRollEntity(final UUID entityId) {
        if (entityId == null) {
            return false;
        }
        for (final Pending pending : pendingByPlayer.values()) {
            if (pending.rollEntityIds.contains(entityId)
                    || pending.displayEntityIds.contains(entityId)) {
                return true;
            }
        }
        return false;
    }

    /** Tags a display entity for {@link #sweepStaleMarkers()} cleanup. */
    private void tagDisplay(final Entity entity) {
        entity.getPersistentDataContainer().set(displayKey, PersistentDataType.BYTE, (byte) 1);
    }

    /**
     * Reveals the rolled reward: the reward item floats above the chest, a
     * single "… right-click to claim" line hovers above the item and an
     * {@code Interaction} hitbox at the item position is registered in
     * {@link #displayToPlayer} so the existing {@link #onInteractEntity} path
     * claims it.
     */
    private void spawnDisplay(final Pending pending) {
        final World world = pending.location == null ? null : pending.location.getWorld();
        if (world == null) {
            return;
        }
        spawnItemEntity(pending, world, LuckyChestDisplayRules.rollingItemY(pending.chestBlockY),
                pending.reward, pending.displayEntityIds);
        final String claimText = rewardName(pending.reward, pending.lang)
                + (TextLang.isChinese(pending.lang) ? " — 右键点击领取" : " — right-click to claim");
        pending.claimTextId = spawnTextLine(pending, world,
                LuckyChestDisplayRules.claimTextY(pending.chestBlockY),
                Component.text(claimText, NamedTextColor.GOLD),
                pending.displayEntityIds);
        try {
            final Location hitboxLocation = new Location(world, pending.centerX,
                    LuckyChestDisplayRules.rollingItemY(pending.chestBlockY), pending.centerZ);
            final Interaction interaction = world.spawn(hitboxLocation, Interaction.class, i -> {
                i.setInteractionWidth(0.9f);
                i.setInteractionHeight(1.1f);
                i.setResponsive(true);
            });
            tagDisplay(interaction);
            pending.displayId = interaction.getUniqueId();
            pending.displayEntityIds.add(interaction.getUniqueId());
            displayToPlayer.put(interaction.getUniqueId(), pending.playerId);
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest claim hitbox: " + ex);
        }
    }

    /**
     * Drops the reward as a floating, no-gravity, non-pickable {@code Item}
     * (the same property set as {@code MapRuntime.spawnComponentDisplays}) and
     * registers it as {@code pending.previewId}.
     */
    private void spawnItemEntity(final Pending pending, final World world, final double y,
                                 final LuckyReward reward, final List<UUID> target) {
        try {
            final Location location = new Location(world, pending.centerX, y, pending.centerZ);
            final Item drop = world.dropItem(location, new ItemStack(displayMaterial(reward)));
            drop.setGravity(false);
            drop.setVelocity(new org.bukkit.util.Vector(0.0, 0.0, 0.0));
            drop.setPickupDelay(Integer.MAX_VALUE);
            drop.setCanPlayerPickup(false);
            drop.setCanMobPickup(false);
            drop.setUnlimitedLifetime(true);
            drop.setWillAge(false);
            drop.setInvulnerable(true);
            drop.setPersistent(true);
            drop.setSilent(true);
            tagDisplay(drop);
            pending.previewId = drop.getUniqueId();
            target.add(drop.getUniqueId());
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest floating item: " + ex);
        }
    }

    /** Spawns one invisible marker ArmorStand showing a single line of text. */
    private UUID spawnTextLine(final Pending pending, final World world, final double y,
                               final Component name, final List<UUID> target) {
        try {
            final Location location = new Location(world, pending.centerX, y, pending.centerZ);
            final ArmorStand stand = world.spawn(location, ArmorStand.class, s -> {
                s.setInvisible(true);
                s.setMarker(true);
                s.setSmall(true);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setCustomNameVisible(true);
                s.setRemoveWhenFarAway(false);
                s.customName(name);
            });
            tagDisplay(stand);
            target.add(stand.getUniqueId());
            return stand.getUniqueId();
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().warning("Could not spawn Lucky Chest text line: " + ex);
            return null;
        }
    }

    /**
     * Reuses MapRuntime's static Lucky Chest label in place: the name line
     * ({@code Lucky Chest}) is left untouched and the price line
     * ({@code 1,000 Gold}) is rewritten to {@code <opener> is rolling...}.
     * No second title/status line is spawned, so the static and roll text are
     * one seamless set with no duplicate title and no hide/show flicker.
     *
     * <p>The label entity is found locally around the chest because MapRuntime
     * has no Lucky Chest service hook (the static label is spawned by
     * {@code MapRuntime.spawnComponentDisplays}). The anchor is the static
     * price Y (lifted with the text stack: 73.0 for the y=71 double chest), so
     * both static stands — price at 73.0 and name at 73.25 — stay within the
     * 2.0-block search radius. If it cannot be found, two marker lines fall
     * back to the same static Y coordinates so the layout remains correct.</p>
     */
    private void reuseStaticComponentLabel(final Pending pending) {
        final World world = pending.location == null ? null : pending.location.getWorld();
        if (world == null) {
            return;
        }
        final double priceY = LuckyChestDisplayRules.staticPriceY(pending.chestBlockY);
        final double nameY = LuckyChestDisplayRules.staticNameY(pending.chestBlockY);
        final Location anchor = new Location(world, pending.centerX, priceY, pending.centerZ);
        ArmorStand nameStand = null;
        final List<ArmorStand> priceStands = new ArrayList<>();
        TextDisplay twoLineDisplay = null;
        // task-49: language-agnostic fallbacks. MapRuntime's static Lucky Chest
        // label is two marker ArmorStands at the exact chest centre and the
        // staticPriceY / staticNameY heights. Identifying them by geometry lets
        // the service keep reusing (and restoring) the label after MapRuntime
        // starts rendering localised / nearest-player-language text, without
        // depending on the English words "Lucky Chest" or "Gold".
        ArmorStand slotNameStand = null;
        ArmorStand slotPriceStand = null;
        TextDisplay anyTwoLineDisplay = null;
        for (final Entity entity : world.getNearbyEntities(anchor, 2.0, 2.0, 2.0)) {
            if (entity == null || isRollEntity(entity.getUniqueId())) {
                continue;
            }
            if (entity instanceof ArmorStand stand && stand.isMarker()) {
                if (repurposedPriceLines.containsKey(stand.getUniqueId())) {
                    if (!priceStands.contains(stand)) {
                        priceStands.add(stand);
                    }
                    continue;
                }
                final String plain = plainText(stand.customName()).trim();
                if (plain.equals("Lucky Chest") || plain.equals("幸运箱")) {
                    if (nameStand == null) {
                        nameStand = stand;
                    }
                } else if (isGoldPriceText(plain)) {
                    if (!priceStands.contains(stand)) {
                        priceStands.add(stand);
                    }
                }
                if (slotNameStand == null && isAtStaticSlot(stand.getLocation(),
                        pending.centerX, nameY, pending.centerZ)) {
                    slotNameStand = stand;
                }
                if (slotPriceStand == null && isAtStaticSlot(stand.getLocation(),
                        pending.centerX, priceY, pending.centerZ)) {
                    slotPriceStand = stand;
                }
            } else if (entity instanceof TextDisplay display) {
                if (repurposedPriceLines.containsKey(display.getUniqueId())) {
                    if (twoLineDisplay == null) {
                        twoLineDisplay = display;
                    }
                    continue;
                }
                final String plain = plainText(display.text());
                if (plain.contains("\n")) {
                    if (anyTwoLineDisplay == null) {
                        anyTwoLineDisplay = display;
                    }
                    if (twoLineDisplay == null && (plain.startsWith("Lucky Chest")
                            || plain.startsWith("幸运箱"))) {
                        twoLineDisplay = display;
                    }
                }
            }
        }
        if (slotPriceStand != null && !priceStands.contains(slotPriceStand)) {
            priceStands.add(slotPriceStand);
        }
        if (nameStand == null) {
            nameStand = slotNameStand;
        }
        if (twoLineDisplay == null && priceStands.isEmpty()) {
            // Legacy two-line TextDisplay label: only used when no marker price
            // stand was found by text or by its static slot.
            twoLineDisplay = anyTwoLineDisplay;
        }
        if (!priceStands.isEmpty()) {
            for (final ArmorStand stand : priceStands) {
                repurposePriceStand(pending, stand);
            }
        } else if (twoLineDisplay != null) {
            repurposeTextDisplay(pending, twoLineDisplay);
        } else {
            if (nameStand == null && pending.lineTitleId == null) {
                pending.lineTitleId = spawnTextLine(pending, world,
                        LuckyChestDisplayRules.staticNameY(pending.chestBlockY),
                        rollLineTitle(pending.lang), pending.rollEntityIds);
            }
            if (pending.lineRollingId == null) {
                pending.lineRollingId = spawnTextLine(pending, world,
                        LuckyChestDisplayRules.staticPriceY(pending.chestBlockY),
                        rollLineRolling(pending.openerName, pending.lang), pending.rollEntityIds);
            }
        }
    }

    /** Whether {@code loc} is the given static hologram slot (chest centre x/z, expected y). */
    private static boolean isAtStaticSlot(final Location loc, final double x,
                                          final double expectedY, final double z) {
        if (loc == null) {
            return false;
        }
        final double dx = loc.getX() - x;
        final double dz = loc.getZ() - z;
        return Math.abs(loc.getY() - expectedY) <= 0.1 && dx * dx + dz * dz <= 0.6 * 0.6;
    }

    /** Rewrites one static price ArmorStand into the roll status line (ref-counted). */
    private void repurposePriceStand(final Pending pending, final ArmorStand stand) {
        final UUID id = stand.getUniqueId();
        RepurposedPriceLine state = repurposedPriceLines.get(id);
        if (state == null) {
            state = new RepurposedPriceLine(stand.customName(), false);
            repurposedPriceLines.put(id, state);
        }
        state.users++;
        // Per-player label copies have their own language. Derive it from the
        // price text that was on this copy (Gold / 金币), not from the opener's
        // client, so each viewer sees the roll status in their own language.
        final String lang = plainText(stand.customName()).contains("金币")
                ? TextLang.ZH : TextLang.EN;
        stand.customName(rollLineRolling(pending.openerName, lang));
        pending.priceLineIds.add(id);
    }

    /** Rewrites a legacy two-line TextDisplay label into "Lucky Chest / rolling" (ref-counted). */
    private void repurposeTextDisplay(final Pending pending, final TextDisplay display) {
        final UUID id = display.getUniqueId();
        RepurposedPriceLine state = repurposedPriceLines.get(id);
        if (state == null) {
            state = new RepurposedPriceLine(display.text(), true);
            repurposedPriceLines.put(id, state);
        }
        state.users++;
        display.text(rollLineTitle(pending.lang)
                .append(Component.newline())
                .append(rollLineRolling(pending.openerName, pending.lang)));
        pending.priceLineIds.add(id);
    }

    /** Restores the static price line this pending repurposed (ref-counted). */
    private void restoreStaticPriceLine(final Pending pending) {
        if (pending.priceLineIds.isEmpty()) {
            return;
        }
        final List<UUID> ids = List.copyOf(pending.priceLineIds);
        pending.priceLineIds.clear();
        for (final UUID id : ids) {
            final RepurposedPriceLine state = repurposedPriceLines.get(id);
            if (state == null) {
                continue;
            }
            state.users--;
            if (state.users > 0) {
                continue;
            }
            repurposedPriceLines.remove(id);
            final Entity entity = Bukkit.getEntity(id);
            if (state.textDisplay) {
                if (entity instanceof TextDisplay display && display.isValid()) {
                    display.text(state.originalText);
                }
            } else if (entity instanceof ArmorStand stand && stand.isValid()) {
                stand.customName(state.originalText);
            }
        }
    }

    /** Whether a plain text line is a {@code <number> Gold} / {@code <number> 金币} price. */
    private static boolean isGoldPriceText(final String plain) {
        if (plain == null) {
            return false;
        }
        final String text = plain.trim();
        for (final String suffix : new String[]{" Gold", " 金币"}) {
            if (text.endsWith(suffix)) {
                return text.substring(0, text.length() - suffix.length()).trim().matches("[0-9][0-9,]*");
            }
        }
        return false;
    }

    /** Plain text of an Adventure component, empty for null. */
    private static String plainText(final Component component) {
        return component == null ? "" : PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** Removes one entity by id when it still exists. */
    private static void removeEntity(final UUID id) {
        if (id == null) {
            return;
        }
        final Entity entity = Bukkit.getEntity(id);
        if (entity != null && entity.isValid()) {
            entity.remove();
        }
    }

    private static Material displayMaterial(final LuckyReward reward) {
        if (reward.kind() == LuckyReward.Kind.SKILL) {
            final SkillType skill = SkillType.byId(reward.id());
            return SkillItemFactory.materialFor(skill);
        }
        final WeaponType type = WeaponType.byId(reward.id());
        return type == null ? Material.CHEST : WeaponItemFactory.materialFor(type);
    }

    private static String rewardName(final LuckyReward reward) {
        return rewardName(reward, TextLang.EN);
    }

    /** task-49: localised reward display name (weapon form name or {@code <skill> Skill}). */
    private static String rewardName(final LuckyReward reward, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        if (reward.kind() == LuckyReward.Kind.SKILL) {
            final SkillType skill = SkillType.byId(reward.id());
            if (zh) {
                return skill == null ? "技能" : TextNames.skill(skill, lang) + "技能";
            }
            return (skill == null ? "Skill" : skill.getDisplayName() + " Skill");
        }
        final WeaponType type = WeaponType.byId(reward.id());
        if (type == null) {
            return zh ? "奖励" : "Reward";
        }
        return TextNames.weapon(type, lang);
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
        return revealMessageForOpener(reward, TextLang.EN);
    }

    /** task-49: localised opener reveal line with the same colour roles as the EN original. */
    static Component revealMessageForOpener(final LuckyReward reward, final String lang) {
        if (TextLang.isChinese(lang)) {
            return Component.text("你在", NamedTextColor.YELLOW)
                    .append(Component.text("幸运箱", NamedTextColor.DARK_PURPLE))
                    .append(Component.text("中找到了", NamedTextColor.YELLOW))
                    .append(Component.text(rewardName(reward, lang), NamedTextColor.GOLD))
                    .append(Component.text("！", NamedTextColor.GRAY))
                    .append(Component.text("你有", NamedTextColor.YELLOW))
                    .append(Component.text("10s", NamedTextColor.RED))
                    .append(Component.text("的时间领取，否则它将会消失！", NamedTextColor.YELLOW));
        }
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
        return revealMessageForOthers(openerName, reward, TextLang.EN);
    }

    /** task-49: localised broadcast reveal line for other online participants. */
    static Component revealMessageForOthers(final String openerName, final LuckyReward reward,
                                            final String lang) {
        if (TextLang.isChinese(lang)) {
            return Component.text(openerName == null ? "" : openerName, NamedTextColor.AQUA)
                    .append(Component.text(" 在", NamedTextColor.YELLOW))
                    .append(Component.text("幸运箱", NamedTextColor.DARK_PURPLE))
                    .append(Component.text("中找到了", NamedTextColor.YELLOW))
                    .append(Component.text(rewardName(reward, lang), NamedTextColor.GOLD))
                    .append(Component.text("！", NamedTextColor.GRAY));
        }
        return Component.text(openerName == null ? "" : openerName, NamedTextColor.AQUA)
                .append(Component.text(" found ", NamedTextColor.YELLOW))
                .append(Component.text(rewardName(reward), NamedTextColor.GOLD))
                .append(Component.text(" in the ", NamedTextColor.GRAY))
                .append(Component.text("Lucky Chest", NamedTextColor.DARK_PURPLE))
                .append(Component.text("!", NamedTextColor.GRAY));
    }

    /**
     * Helper-mod-only remaining-draws suffix. Hidden in Official mode (including
     * AA's unlimited chest on any map) and never shows an "[无限抽取]" tag;
     * only finite chests in Enhanced mode / with the option manually on get it.
     */
    private static String usesText(final Pending pending, final String lang,
                                   final GameplayOptions options) {
        if (options == null || !options.isEnabled(GameplayOption.LUCKY_CHEST_USES_HINT)
                || pending.usesRemaining == GameSession.LUCKY_CHEST_UNLIMITED_USES) {
            return "";
        }
        return TextLang.isChinese(lang)
                ? "  [剩余 " + pending.usesRemaining + " 次]"
                : "  [" + pending.usesRemaining + " use(s) left]";
    }

    /** Bilingual 10 s expiry line: {@code 你的<reward>消失了!} / {@code Your <reward> vanished!}. */
    private static String expireMessage(final LuckyReward reward, final String lang) {
        return TextLang.isChinese(lang)
                ? "你的" + rewardName(reward, lang) + "消失了!"
                : "Your " + rewardName(reward, lang) + " vanished!";
    }

    // ------------------------------------------------------------------
    // Teardown
    // ------------------------------------------------------------------

    /** Removes one pending from both lookup maps (without touching entities/tasks). */
    private void forget(final Pending pending) {
        pendingByPlayer.remove(pending.playerId, pending);
        if (pending.chestId != null) {
            pendingByChest.remove(pending.chestId, pending);
        }
    }

    private void finishClaim(final Pending pending) {
        removeDisplay(pending);
        cancelTasks(pending);
        forget(pending);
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
        final Player player = Bukkit.getPlayer(playerId);
        // 2026-12-20 ("过10s没有关箱子音效"): play the chest-close chime at the
        // chest when the 10 s claim window expires (finishClaim already does).
        playAt(player, pending.soundOrigin, Sound.BLOCK_CHEST_CLOSE,
                LuckyChestDisplayRules.EXPIRY_CLOSE_VOLUME, LuckyChestDisplayRules.EXPIRY_CLOSE_PITCH);
        discard(pending);
        if (player != null && player.isOnline()) {
            M4Runtime.message(player, lang -> Component.text(
                    expireMessage(pending.reward, lang), NamedTextColor.YELLOW));
        }
    }

    /** Removes a pending claim and its resources without granting or messaging. */
    private void discard(final Pending pending) {
        removeDisplay(pending);
        cancelTasks(pending);
        forget(pending);
    }

    /**
     * Removes every display entity owned by {@code pending}: any roll stage
     * still present (item + three lines) and the revealed stage (item + claim
     * text + Interaction hitbox).
     */
    private void removeDisplay(final Pending pending) {
        removeRollStage(pending);
        for (final UUID id : new ArrayList<>(pending.displayEntityIds)) {
            displayToPlayer.remove(id);
            removeEntity(id);
        }
        pending.displayEntityIds.clear();
        if (pending.displayId != null) {
            displayToPlayer.remove(pending.displayId);
            removeEntity(pending.displayId);
            pending.displayId = null;
        }
        pending.claimTextId = null;
        pending.previewId = null;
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

    /**
     * Opened chests are never interrupted by a quit: the roll finishes and the
     * 10 s claim window still expires normally before the chest can be reused.
     */
    void onPlayerQuit(final UUID playerId) {
    }

    /** Downing the opener does not interrupt the roll or release the chest. */
    void onPlayerDown(final UUID playerId) {
    }

    /** Called once per HUD tick: expires safely and clears on session change/end. */
    void tick(final long now) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            clearAll();
            lastSessionId = null;
            return;
        }
        if (!session.getId().equals(lastSessionId)) {
            clearAll();
            lastSessionId = session.getId();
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
                pendingByChest.remove(pending.chestId, pending);
                final Player player = Bukkit.getPlayer(pending.playerId);
                if (player != null && player.isOnline()) {
                    M4Runtime.message(player, lang -> Component.text(
                            expireMessage(pending.reward, lang), NamedTextColor.YELLOW));
                }
            }
        }
    }

    void onSessionEnd() {
        clearAll();
        lastSessionId = null;
    }

    private void clearAll() {
        for (final Pending pending : new ArrayList<>(pendingByPlayer.values())) {
            discard(pending);
        }
        pendingByPlayer.clear();
        pendingByChest.clear();
        displayToPlayer.clear();
        repurposedPriceLines.clear();
    }

    /**
     * Startup/reload safety sweep for display entities left in loaded worlds:
     * text lines ({@code ArmorStand}), floating items ({@code Item}) and claim
     * hitboxes ({@code Interaction}) carry {@link #displayKey}. Legacy
     * {@code BlockDisplay} chest bodies from pre-2026-12-20 builds are swept
     * too, even though the service no longer spawns one.
     */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            sweepTagged(world.getEntitiesByClass(ArmorStand.class));
            sweepTagged(world.getEntitiesByClass(Item.class));
            sweepTagged(world.getEntitiesByClass(Interaction.class));
            sweepTagged(world.getEntitiesByClass(BlockDisplay.class));
        }
    }

    /** Removes every entity in {@code entities} carrying {@link #displayKey}. */
    private void sweepTagged(final Iterable<? extends Entity> entities) {
        for (final Entity entity : entities) {
            if (entity.getPersistentDataContainer().has(displayKey, PersistentDataType.BYTE)) {
                entity.remove();
            }
        }
    }
}
