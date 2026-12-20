package io.github.zombiesaa.components;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.ItemLore;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Power-ups: applying the six AA team effects, the per-kill glowing hover
 * display (type-specific item model with a PDC tag), pickup handling, timed
 * expiry and debug hooks. Drops come from two sources:
 * <ul>
 *   <li><b>Fixed-round schedule</b> ({@link PowerUpScheduleRules}, 2026-12-20
 *       15:0x user ruling): on the first tick of each new RUNNING round this
 *       service spawns the table's Insta Kill / Max Ammo / Shopping Spree drops
 *       (several may coexist in one round). The three core power-ups each lock
 *       their <b>own</b> pattern independently at game start (Insta Kill 1–2,
 *       Max Ammo 1–2, Shopping Spree 1–3); a boss round clears every drop
 *       instead.</li>
 *   <li><b>Per-kill random drop</b> ({@code game.power-up-drop-chance}, default
 *       0.10): the only natural source of the other three power-ups — Double
 *       Gold, Carpenter and Bonus Gold (no fixed-round table). It keeps at most
 *       one unclaimed drop at a time and does not offer Bonus Gold after round
 *       15 or once used.</li>
 * </ul>
 * Drops near a window are moved to that window's repair strip so they stay
 * reachable.
 *
 * <p>Presentation follows {@code 07_图片资料/原版默认UI/Power-up拾取标题横幅样式.md}
 * (§1 ground label, §2.1 pickup chat banner, §2.3 pickup sound, §四 remake
 * notes). 2026-12-20 user ruling ("PowerUP 是悬浮在两格高 + 悬浮字的地方，不是
 * 掉落在地板上"): the visual item is a no-gravity {@link ItemDisplay} that stays
 * exactly {@link PowerUpDisplayRules#ITEM_HOVER_ABOVE_FLOOR} blocks above the
 * collision surface (no {@code dropItemNaturally}, so no gravity/scatter/bob),
 * and the ALL-CAPS bold theme-coloured title is a <b>separate</b>
 * {@link TextDisplay} {@link PowerUpDisplayRules#TITLE_ABOVE_ITEM} blocks above
 * it. The title flashes white during the last 10 seconds, and pickup prints the
 * original-style chat line instead of a custom sentence.
 *
 * <p>Drop models (2026-12-20 "power-up 掉落物造型还原"): Double Gold =
 * {@code SUNFLOWER}, Max Ammo = {@code ARROW}, Bonus Gold = {@code GOLD_BLOCK},
 * Shopping Spree = {@code ENDER_CHEST}, Carpenter / Insta Kill =
 * {@code PLAYER_HEAD} with a locally built skull texture (no network lookup).
 * The material mapping is {@link #dropMaterial(PowerUpType)}; the source head
 * name/hash/base64 live on {@link PowerUpType} and are recorded in
 * {@code verify/2026-12-19_powerup_drop_styles.md}.</p>
 *
 * <p>Fixed-round schedule (2026-12-20, gap G-20/G-21, see
 * {@code verify/2026-12-20_powerup_schedule.md}): the game locks its three
 * independent patterns once per session
 * ({@link PowerUpScheduleRules#rollPattern}); {@link #tick(long)} detects a
 * round change and applies {@link PowerUpScheduleRules#dropsForRound}.
 * The hook deliberately lives here (driven by the existing M4 HUD tick) so
 * ZombieManager's round/death code paths need no edits. All drops still use
 * {@link #spawnPowerUpDrop} (2-block-high hover item display, separate floating
 * title, 10 s white blink, particles, PDC identity tag) and keep the
 * debug/drop hooks working. Because {@code ItemDisplay} is not a pickable
 * {@code Item}, claiming is done by the proximity sweep in
 * {@link #checkProximityPickups()} (same PDC-tagged display entities are still
 * cleaned by UUID and by tag; the legacy {@code EntityPickupItemEvent} path is
 * kept for any tagged item left over from an older build).
 */
public final class PowerUpService {
    /** [remake] §1: the drop title blinks white during the last 10 seconds before it disappears. */
    private static final long DROP_FLASH_WINDOW_MILLIS = 10_000L;
    /** Half-period of the white/theme blink; the HUD tick runs every 10 ticks (0.5 s). */
    private static final long DROP_FLASH_PERIOD_MILLIS = 500L;
    /** Longest text line the floating title may use before wrapping. */
    private static final int DROP_TITLE_LINE_WIDTH = 200;
    /**
     * Minimum wall-clock gap between the per-kill prune sweeps in
     * {@link #trySpawnDropOnKill}. Kills can arrive in huge bursts (round
     * clears, slime splits); throttling bounds the prune work to at most one
     * sweep per 500 ms no matter how many zombies die. The HUD tick still
     * prunes stale entries every 0.5 s through
     * {@link #updatePowerUpDropDisplays(long)}.
     */
    private static final long PRUNE_INTERVAL_MILLIS = 500L;
    /**
     * Placeholder profile name for the textured power-up heads. Paper 26.2's
     * {@code CraftPlayerProfile.createAuthLibProfile} (called by
     * {@code Bukkit.createProfile}) rejects names longer than 16 characters
     * with {@code IllegalArgumentException: Name cannot be longer than 16
     * characters}; the previous value {@code "zombiesaa_powerup"} (18 chars)
     * made every CARPENTER / INSTA_KILL head drop throw during zombie death.
     * This is 12 chars; the owner UUID below is still the synthetic id, the
     * name is only the profile placeholder. (ZombieHead uses
     * {@code "zombiesaa_head"}, 14 chars, which is fine.)
     */
    static final String HEAD_PROFILE_NAME = "zombiesaa_pu";
    /**
     * [remake] Fixed floor spots around the active spawn for the round-start
     * scheduled drops (the original AA floor coordinates are not documented).
     * Tried in order, rotated by drop index, so a multi-drop round (e.g. R5 =
     * Insta Kill + Max Ammo + Shopping Spree) gets distinct reachable spots.
     */
    private static final double[][] DROP_SPOT_OFFSETS = {
            {0.0, 0.0}, {2.0, 0.0}, {-2.0, 0.0}, {0.0, 2.0}, {0.0, -2.0},
            {2.0, 2.0}, {-2.0, 2.0}, {2.0, -2.0}, {-2.0, -2.0}
    };
    /**
     * Per-kill random drop candidates (2026-12-20 15:0x user ruling): only the
     * three power-ups that have no fixed-round table — Double Gold, Carpenter
     * and Bonus Gold. Insta Kill / Max Ammo / Shopping Spree come exclusively
     * from the locked round schedule ({@link PowerUpScheduleRules}).
     */
    private static final List<PowerUpType> RANDOM_DROP_TYPES = List.of(
            PowerUpType.DOUBLE_GOLD, PowerUpType.CARPENTER, PowerUpType.BONUS_GOLD);

    private final M4Runtime host;
    private final NamespacedKey powerUpKey;
    private final Map<UUID, DropState> powerUpDrops = new HashMap<>();
    /**
     * Wall-clock time of the last throttled per-kill prune
     * ({@link #trySpawnDropOnKill}); 0 means "never". Reset by
     * {@link #clearDrops()} and {@link #onSessionEnd()}.
     */
    private long lastPruneAtMillis;
    /** Locked whole-game schedule: rolled once when a new session is first seen. */
    private UUID scheduleSessionId;
    private PowerUpScheduleRules.Pattern schedulePattern;
    /** Round whose start-of-round schedule was last applied (-1 = none yet this session). */
    private int lastScheduledRound = -1;

    /** Runtime data for one unclaimed drop: its type, expiry and current blink phase. */
    private static final class DropState {
        private final PowerUpType type;
        private final long expiresAtMillis;
        /** UUID of the separate floating title ({@link TextDisplay}). */
        private final UUID titleId;
        private boolean whiteFlash;

        private DropState(final PowerUpType type, final long expiresAtMillis, final boolean whiteFlash,
                          final UUID titleId) {
            this.type = type;
            this.expiresAtMillis = expiresAtMillis;
            this.whiteFlash = whiteFlash;
            this.titleId = titleId;
        }
    }

    PowerUpService(final M4Runtime host) {
        this.host = host;
        this.powerUpKey = new NamespacedKey(host.plugin, "m4_power_up");
    }

    // ------------------------------------------------------------------
    // Applying a power-up
    // ------------------------------------------------------------------

    /**
     * Applies a power-up to the active session and performs its runtime side effects.
     *
     * <p>{@code reason} is retained for callers (the debug command already reports
     * its own feedback) but is no longer appended to the public chat banner: the
     * original power-up message is only {@code <player> activated <name>...}
     * (§2.1).
     */
    public boolean applyPowerUp(final Player source, final PowerUpType type, final String reason) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            return false;
        }
        final long now = System.currentTimeMillis();
        final GameSession.PowerUpResult result = session.activatePowerUp(type, now);
        switch (result.outcome()) {
            case ACTIVATED -> {
                if (type == PowerUpType.CARPENTER) {
                    host.game.restoreAllBrokenWindows();
                }
                // [remake] §2.1: the original pickup banner is a chat line in the
                // form "<player> activated <bold themed name>[ for Ns]!". The
                // player name is aqua &b per the 2026-12-20 in-game screenshot.
                final String playerName = source != null ? source.getName() : "Someone";
                broadcastMessage(session, pickupAnnouncement(playerName, type));
                if (source != null) {
                    playActivationSound(source, type);
                }
                host.game.refreshHud();
                return true;
            }
            case ALREADY_USED -> {
                if (source != null) {
                    M4Runtime.message(source, "Bonus Gold has already been used this game.", NamedTextColor.YELLOW);
                }
                return false;
            }
            case NOT_RUNNING -> {
                if (source != null) {
                    M4Runtime.message(source, "The game is not running.", NamedTextColor.RED);
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Per-power-up activation sounds (2026-12-20 user in-game sound cues).
     * Played only to the picker at their own position; the SoundCategory
     * mirrors the user's {@code /playsound ... <source> @s ~ ~ ~} cue:
     *
     * <ul>
     *   <li><b>INSTA_KILL</b>: exact cue
     *       {@code /playsound minecraft:entity.zombie_horse.death hostile @s ~ ~ ~ 1 0}
     *       → {@link Sound#ENTITY_ZOMBIE_HORSE_DEATH}, HOSTILE, 1.0 / 0.0;</li>
     *   <li><b>DOUBLE_GOLD</b>: user "应该是给马/驴装配装备?" → horse-armour
     *       equip {@link Sound#ENTITY_HORSE_ARMOR}, NEUTRAL, 1.0 / 1.0
     *       [待实机核对];</li>
     *   <li><b>MAX_AMMO</b>: user "可能也是给马/驴装配的某种音效" → the other
     *       equine equip sound {@link Sound#ENTITY_DONKEY_CHEST}, NEUTRAL,
     *       1.0 / 1.0 [待实机核对];</li>
     *   <li><b>BONUS_GOLD</b>: user "玩家升级大等级音效" →
     *       {@link Sound#ENTITY_PLAYER_LEVELUP}, PLAYERS, 1.0 / 1.0
     *       [实机线索] (this replaces the old shared 0.8-pitch level-up only
     *       for Bonus Gold);</li>
     *   <li><b>CARPENTER</b> / <b>SHOPPING_SPREE</b>: no cue from the user; keep
     *       the previous shared pickup sound ENTITY_PLAYER_LEVELUP 1.0 / 0.8
     *       (PLAYERS).</li>
     * </ul>
     */
    private static void playActivationSound(final Player player, final PowerUpType type) {
        final Location at = player.getLocation();
        switch (type) {
            case INSTA_KILL -> player.playSound(at, Sound.ENTITY_ZOMBIE_HORSE_DEATH,
                    SoundCategory.HOSTILE, 1.0f, 0.0f);
            case DOUBLE_GOLD -> player.playSound(at, Sound.ENTITY_HORSE_ARMOR,
                    SoundCategory.NEUTRAL, 1.0f, 1.0f);
            case MAX_AMMO -> player.playSound(at, Sound.ENTITY_DONKEY_CHEST,
                    SoundCategory.NEUTRAL, 1.0f, 1.0f);
            case BONUS_GOLD -> player.playSound(at, Sound.ENTITY_PLAYER_LEVELUP,
                    SoundCategory.PLAYERS, 1.0f, 1.0f);
            // Carpenter / Shopping Spree: user did not specify a cue — keep the
            // previous shared low-pitched level-up chime.
            case CARPENTER, SHOPPING_SPREE -> player.playSound(at, Sound.ENTITY_PLAYER_LEVELUP,
                    SoundCategory.PLAYERS, 1.0f, 0.8f);
        }
    }

    /** Admin command hook: /zombies debug powerup <player> <id>. */
    public boolean debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            M4Runtime.send(sender, "No RUNNING game to apply a power-up to.", NamedTextColor.RED);
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, "Unknown power-up '" + powerUpId + "'. Known: insta_kill, max_ammo, "
                    + "double_gold, shopping_spree, carpenter, bonus_gold.", NamedTextColor.RED);
            return false;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            M4Runtime.send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return false;
        }
        final boolean applied = applyPowerUp(target, type, "admin test");
        M4Runtime.send(sender, (applied ? "Applied " : "Could not apply ") + type.getId()
                + " to " + target.getName() + ".", applied ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
        return applied;
    }

    /**
     * Builds the original-style pickup chat banner (§2.1):
     *
     * <ul>
     *   <li>Max Ammo / Carpenter / Bonus Gold: {@code <name> activated <bold name>!}</li>
     *   <li>Insta Kill / Shopping Spree: {@code <name> activated <bold name> for Ns!}</li>
     *   <li>Double Gold: {@code <name> activated <bold name> for <red 30s>!}</li>
     *   <li>Shopping Spree adds a second line:
     *       {@code "  > The Lucky Chest is temporarily dirt cheap. Buy now!"}</li>
     * </ul>
     *
     * The whole sentence is yellow {@code &e}; the player name is aqua
     * {@code &b} (2026-12-20 in-game screenshot), the power-up name is bold and
     * in its theme colour, and the seconds of every timed line are red
     * {@code &c} (screenshot-confirmed for Double Gold's {@code 30s}; Insta
     * Kill's {@code 10s} and Shopping Spree's {@code 20s} use the same red).
     * The plain text (what client mods regex-match) is exactly
     * {@code <player> activated <Power-up name>[ for Ns]!}.
     */
    static Component pickupAnnouncement(final String playerName, final PowerUpType type) {
        final Component line = Component.text()
                .append(Component.text(playerName, NamedTextColor.AQUA))
                .append(Component.text(" activated ", NamedTextColor.YELLOW))
                .append(Component.text(type.getDisplayName(), themeColor(type), TextDecoration.BOLD))
                .append(pickupSuffix(type))
                .build();
        if (type != PowerUpType.SHOPPING_SPREE) {
            return line;
        }
        // Raw §2.1 string:
        // "&r  &r&e&l> &r&eThe &r&5Lucky Chest &r&eis temporarily dirt cheap. Buy now!&r"
        return line.append(Component.newline())
                .append(Component.text("  ", NamedTextColor.YELLOW))
                .append(Component.text("> ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(Component.text("The ", NamedTextColor.YELLOW))
                .append(Component.text("Lucky Chest", NamedTextColor.DARK_PURPLE))
                .append(Component.text(" is temporarily dirt cheap. Buy now!", NamedTextColor.YELLOW));
    }

    /** {@code "!"} or {@code " for Ns!"}; every timed line marks its seconds in red ({@code &c}). */
    private static Component pickupSuffix(final PowerUpType type) {
        if (!type.isTimed()) {
            return Component.text("!", NamedTextColor.YELLOW);
        }
        return Component.text(" for ", NamedTextColor.YELLOW)
                .append(Component.text((type.getDurationMillis() / 1000L) + "s", NamedTextColor.RED))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }

    /** Sends one component message to every online participant (same audience as M4Runtime.broadcast). */
    private static void broadcastMessage(final GameSession session, final Component message) {
        if (session == null) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                online.sendMessage(message);
            }
        }
    }

    /** Maps the pure-JDK legacy colour code of a power-up to its Adventure colour. */
    private static NamedTextColor themeColor(final PowerUpType type) {
        return switch (type.themedColorCode()) {
            case 'c' -> NamedTextColor.RED;          // #FF5555
            case '9' -> NamedTextColor.BLUE;         // #5555FF
            case '6' -> NamedTextColor.GOLD;         // #FFAA00
            case '5' -> NamedTextColor.DARK_PURPLE;  // #AA00AA
            default -> NamedTextColor.WHITE;
        };
    }

    /**
     * Ground-label title: ALL-CAPS, BOLD, theme-coloured name; the blink-off
     * phase is the same bold title in white. Bold is part of the title on both
     * halves of the blink (2026-12-20 model restoration request).
     */
    private static Component dropTitle(final PowerUpType type, final boolean whiteFlash) {
        return Component.text(type.allCapsTitle(),
                whiteFlash ? NamedTextColor.WHITE : themeColor(type), TextDecoration.BOLD);
    }

    /** True while a drop is within its last 10 s and on the white half of the 0.5 s blink. */
    private static boolean isWhiteFlashPhase(final long now, final long expiresAtMillis) {
        final long remaining = expiresAtMillis - now;
        return remaining > 0L && remaining <= DROP_FLASH_WINDOW_MILLIS
                && ((now / DROP_FLASH_PERIOD_MILLIS) & 1L) == 0L;
    }

    // ------------------------------------------------------------------
    // Drops (zombie kills -> glowing drop -> pickup by a player)
    // ------------------------------------------------------------------

    /**
     * Called when a tracked zombie dies: the per-kill <b>random drop</b>
     * ({@code game.power-up-drop-chance}, default 0.10). With a positive
     * {@code dropChance} (0..1) one random item out of Double Gold / Carpenter
     * / Bonus Gold is dropped at the death spot when no drop is currently on
     * the floor. The three core power-ups (Insta Kill / Max Ammo / Shopping
     * Spree) are never rolled here — they only come from the fixed-round
     * schedule ({@link #maybeApplyRoundSchedule}). Bonus Gold is skipped once
     * used this game or after round 15.
     */
    public void onZombieKilled(final Location deathLocation, final double dropChance, final int lifetimeSeconds) {
        try {
            trySpawnDropOnKill(deathLocation, dropChance, lifetimeSeconds);
        } catch (final RuntimeException ex) {
            // 2026-12-20 live log: an IllegalArgumentException from
            // Bukkit.createProfile (profile name > 16 chars) escaped this hook
            // through ZombieManager.handleEntityDeath and skipped
            // splitCubeOnDeath / onRoundCleared / updateHud. A power-up drop is
            // non-critical cosmetics: log and swallow so the death settlement
            // always finishes.
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up drop failed on a zombie kill — skipped (death settlement continues)", ex);
        }
    }

    /** The actual drop roll; always called inside the try/catch of {@link #onZombieKilled}. */
    private void trySpawnDropOnKill(final Location deathLocation, final double dropChance,
                                    final int lifetimeSeconds) {
        final GameSession session = host.game.currentSession();
        // Cheap guards first: without a RUNNING session, a world or a positive
        // chance there is nothing to prune and nothing to roll. This also keeps
        // the hot death path free of any entity lookup in the common case.
        if (session == null || session.getPhase() != GamePhase.RUNNING || deathLocation == null
                || deathLocation.getWorld() == null || dropChance <= 0.0) {
            return;
        }
        // Only a non-empty tracking map can hold stale entries, so an empty map
        // skips the prune entirely and falls through to the roll below (this is
        // what spawns a new drop when the floor is empty). A non-empty map is
        // pruned at most once per PRUNE_INTERVAL_MILLIS; if a tracked drop is
        // still alive after the (possibly skipped) prune, keep the existing
        // "at most one unclaimed random drop" gate and return.
        if (!powerUpDrops.isEmpty()) {
            final long now = System.currentTimeMillis();
            if (now - lastPruneAtMillis >= PRUNE_INTERVAL_MILLIS) {
                lastPruneAtMillis = now;
                prunePowerUpDrops();
            }
            if (!powerUpDrops.isEmpty()) {
                return;
            }
        }
        if (ThreadLocalRandom.current().nextDouble() >= Math.min(1.0, dropChance)) {
            return;
        }
        // Only the three power-ups without a fixed-round table can drop
        // randomly: Double Gold, Carpenter and Bonus Gold. Insta Kill / Max
        // Ammo / Shopping Spree come exclusively from the locked round
        // schedule (PowerUpScheduleRules), never from this per-kill roll.
        final List<PowerUpType> candidates = new ArrayList<>(RANDOM_DROP_TYPES.size());
        for (final PowerUpType type : RANDOM_DROP_TYPES) {
            if (type == PowerUpType.BONUS_GOLD
                    && (session.hasUsedBonusGold() || session.getRound() > 15)) {
                continue;
            }
            candidates.add(type);
        }
        if (candidates.isEmpty()) {
            return;
        }
        final PowerUpType chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        spawnPowerUpDrop(deathLocation, chosen, lifetimeSeconds);
    }

    /**
     * Spawns one power-up hover display; exposed for admin/testing hooks.
     *
     * <p>2026-12-20 user ruling: no more {@code dropItemNaturally}. The visual
     * is a no-gravity, zero-velocity {@link ItemDisplay} (type-specific
     * sunflower / arrow / gold block / ender chest / textured player head) at
     * {@link PowerUpDisplayRules#itemY(double)} above the collision surface
     * below the drop point. A separate {@link TextDisplay} carries the
     * ALL-CAPS bold theme-coloured {@link #dropTitle} at
     * {@link PowerUpDisplayRules#TITLE_ABOVE_ITEM} blocks above the item; it
     * blinks white during the last 10 s of its lifetime. Both entities carry
     * the {@code m4_power_up} PDC tag for identity and sweep-based cleanup.
     */
    void spawnPowerUpDrop(final Location location, final PowerUpType type, final int lifetimeSeconds) {
        if (location == null || location.getWorld() == null || type == null) {
            return;
        }
        final Location dropLoc = relocateDropOutOfWindow(location);
        final Location hoverLoc = hoverLocation(dropLoc);
        final int lifeSeconds = Math.max(1, lifetimeSeconds);
        final long now = System.currentTimeMillis();
        final long expiresAt = now + lifeSeconds * 1000L;
        final boolean startWhite = isWhiteFlashPhase(now, expiresAt);
        final Component title = dropTitle(type, startWhite);
        final ItemStack stack = createDropStack(type, title);
        if (stack == null) {
            return;
        }
        final World world = hoverLoc.getWorld();
        if (world == null) {
            return;
        }
        ItemDisplay display = null;
        TextDisplay label = null;
        try {
            display = world.spawn(hoverLoc, ItemDisplay.class, d -> {
                d.setItemStack(stack);
                // Dropped-item look, but with display-entity stability (no
                // gravity, no random initial velocity, no client bob/spin).
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                d.setGravity(false);
                d.setVelocity(new Vector(0.0, 0.0, 0.0));
                d.setPersistent(true);
                d.setInvulnerable(true);
                d.setSilent(true);
                d.setCustomNameVisible(false);
                d.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());
            });
            final Location titleLoc = hoverLoc.clone()
                    .add(0.0, PowerUpDisplayRules.TITLE_ABOVE_ITEM, 0.0);
            label = world.spawn(titleLoc, TextDisplay.class, t -> {
                t.text(title);
                t.setBillboard(Display.Billboard.CENTER);
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setSeeThrough(false);
                t.setShadowed(true);
                t.setDefaultBackground(false);
                // Fully transparent ARGB: no visible box behind the title.
                t.setBackgroundColor(Color.fromARGB(0));
                t.setLineWidth(DROP_TITLE_LINE_WIDTH);
                final float titleScale = (float) PowerUpDisplayRules.TITLE_TEXT_SCALE;
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(titleScale, titleScale, titleScale), new AxisAngle4f()));
                t.setGravity(false);
                t.setPersistent(true);
                t.setInvulnerable(true);
                t.setSilent(true);
                t.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());
            });
        } catch (final RuntimeException ex) {
            if (display != null && display.isValid()) {
                display.remove();
            }
            if (label != null && label.isValid()) {
                label.remove();
            }
            host.plugin.getLogger().warning("Could not spawn " + type.getId() + " power-up display: " + ex);
            return;
        }
        powerUpDrops.put(display.getUniqueId(),
                new DropState(type, expiresAt, startWhite, label.getUniqueId()));
        spawnDropParticles(hoverLoc);
        world.playSound(dropLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
    }

    /**
     * Builds the type-specific item stack rendered by the hovering
     * {@link ItemDisplay} (2026-12-20 user request: restore the original
     * power-up models). All meta edits (display name, lore, skull profile and
     * the PDC pickup tag) happen on one {@link ItemMeta} that is committed once
     * with {@code setItemMeta}, so the tag read by {@link #onPickupPowerUp} /
     * {@link #isPowerUpStack} survives the skull profile and every material
     * type.
     */
    private ItemStack createDropStack(final PowerUpType type, final Component title) {
        final ItemStack stack = new ItemStack(dropMaterial(type));
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        // [remake] §1: original label is the plain ALL-CAPS power-up name, single
        // line, no exclamation mark, painted bold in the power-up's theme colour.
        meta.displayName(title);
        meta.lore(ItemLore.plain(List.of(
                Component.text(type.isTimed()
                        ? "Team effect for " + (type.getDurationMillis() / 1000L) + "s"
                        : "Instant team effect", NamedTextColor.GRAY),
                Component.text("Pick up to activate", NamedTextColor.YELLOW))));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (meta instanceof SkullMeta skull && type.usesHeadTexture()) {
            applyHeadTexture(skull, type);
        }
        meta.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());
        stack.setItemMeta(meta);
        return stack;
    }

    /** Maps the pure-JDK drop model of a power-up to its Bukkit item material. */
    private static Material dropMaterial(final PowerUpType type) {
        return switch (type.dropModel()) {
            case SUNFLOWER -> Material.SUNFLOWER;       // DOUBLE_GOLD
            case ARROW -> Material.ARROW;               // MAX_AMMO
            case GOLD_BLOCK -> Material.GOLD_BLOCK;     // BONUS_GOLD
            case ENDER_CHEST -> Material.ENDER_CHEST;   // SHOPPING_SPREE
            case PLAYER_HEAD -> Material.PLAYER_HEAD;   // CARPENTER, INSTA_KILL
        };
    }

    /**
     * Applies the locally-built head texture (no network lookup), following
     * {@code zombie/ZombieHead.createItem()}: synthetic owner UUID + Paper
     * {@link PlayerProfile} property {@code textures=<base64>} whose decoded URL
     * points at {@code http://textures.minecraft.net/texture/<hash>}. The
     * source head name/hash/base64 are on {@link PowerUpType} and recorded in
     * {@code verify/2026-12-19_powerup_drop_styles.md}.
     */
    private void applyHeadTexture(final SkullMeta skull, final PowerUpType type) {
        final String base64 = type.headTextureBase64();
        if (base64 == null) {
            return;
        }
        try {
            // Paper 26.2 rejects profile names > 16 chars (HEAD_PROFILE_NAME is 12).
            final UUID ownerId = UUID.nameUUIDFromBytes(
                    ("zombiesaa:powerup:" + type.getId()).getBytes(StandardCharsets.UTF_8));
            final PlayerProfile profile = Bukkit.createProfile(ownerId, HEAD_PROFILE_NAME);
            profile.setProperty(new ProfileProperty("textures", base64));
            skull.setPlayerProfile(profile);
        } catch (final RuntimeException ex) {
            // Cosmetic only: fall back to a plain PLAYER_HEAD item (the drop,
            // its PDC tag, title and pickup logic are unaffected) and never let
            // a skull/profile failure escape into the death event.
            try {
                skull.setPlayerProfile(null);
            } catch (final RuntimeException ignored) {
                // keep the untextured head even if clearing the profile fails
            }
            host.plugin.getLogger().warning("Could not apply " + type.getId()
                    + " head texture — falling back to a plain PLAYER_HEAD: " + ex);
        }
    }

    /**
     * [remake] Returns the hover-display position raised
     * {@link PowerUpDisplayRules#ITEM_HOVER_ABOVE_FLOOR} blocks above the
     * collision surface below {@code origin}. Using the block collision shape
     * (not just the block Y) keeps carpets/slabs accurate, and keeps the item
     * inside the proximity pickup reach of a player standing on that surface
     * ({@link PowerUpDisplayRules#isWithinPickupRange}).
     */
    private static Location hoverLocation(final Location origin) {
        final World world = origin.getWorld();
        if (world == null) {
            return origin.clone();
        }
        final int blockX = (int) Math.floor(origin.getX());
        final int blockZ = (int) Math.floor(origin.getZ());
        final int startY = Math.min(world.getMaxHeight() - 1, (int) Math.floor(origin.getY()));
        for (int y = startY; y >= world.getMinHeight(); y--) {
            final Block block = world.getBlockAt(blockX, y, blockZ);
            final Collection<BoundingBox> boxes = block.getCollisionShape().getBoundingBoxes();
            double top = Double.NaN;
            for (final BoundingBox box : boxes) {
                if (Double.isNaN(top) || box.getMaxY() > top) {
                    top = box.getMaxY();
                }
            }
            if (!Double.isNaN(top)) {
                return new Location(world, origin.getX(), PowerUpDisplayRules.itemY(top), origin.getZ());
            }
        }
        return new Location(world, origin.getX(), PowerUpDisplayRules.itemY(origin.getY()), origin.getZ());
    }

    /** [remake] §1: white burst/smoke puff at the drop point (original drops emit white particles). */
    private static void spawnDropParticles(final Location at) {
        final World world = at.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(Particle.EXPLOSION, at, 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.CLOUD, at, 12, 0.35, 0.2, 0.35, 0.02);
        world.spawnParticle(Particle.WHITE_SMOKE, at, 10, 0.4, 0.25, 0.4, 0.03);
        world.spawnParticle(Particle.POOF, at, 6, 0.3, 0.2, 0.3, 0.02);
    }

    /**
     * If a power-up would drop inside/next to a window (unreachable), move it to
     * the window's 3-wide wool-carpet repair strip so players can pick it up
     * (matches the original game, where drops fly out between the carpet).
     */
    private Location relocateDropOutOfWindow(final Location loc) {
        final MapDefinition map = host.game.currentMap();
        if (map == null || loc.getWorld() == null) {
            return loc;
        }
        WindowDefinition best = null;
        double bestD = 3.5 * 3.5;
        for (final WindowDefinition window : map.windows()) {
            final BlockPos t = window.trigger();
            final double dx = loc.getX() - t.centerX();
            final double dz = loc.getZ() - t.centerZ();
            final double d = dx * dx + dz * dz;
            if (d <= bestD) {
                bestD = d;
                best = window;
            }
        }
        if (best == null) {
            return loc;
        }
        final BlockPos t = best.trigger();
        return new Location(loc.getWorld(), t.centerX(), t.y() + 0.5, t.centerZ());
    }

    /** Places a pending power-up drop at the player, for deterministic admin testing. */
    boolean spawnDebugPowerUpDrop(final Player player, final PowerUpType type, final int lifetimeSeconds) {
        if (player == null || type == null || host.game.currentSession() == null) {
            return false;
        }
        spawnPowerUpDrop(player.getLocation().clone().add(0.0, 0.2, 0.0), type, lifetimeSeconds);
        return true;
    }

    public int pendingPowerUpDrops() {
        prunePowerUpDrops();
        return powerUpDrops.size();
    }

    /**
     * Drops can be removed externally (chunk unload, world edit, another
     * cleanup); forget states whose {@link ItemDisplay} no longer exists and
     * remove their orphaned titles.
     *
     * <p>2026-12-20 Watchdog fix: iterate only the tracked entries and resolve
     * each UUID directly with {@link Bukkit#getEntity(UUID)} (an O(1) server
     * entity lookup) instead of scanning every loaded entity of the world with
     * {@code world.getEntitiesByClass(ItemDisplay.class)}. Cost is O(tracked
     * drops) — a handful at most — never O(world entities).
     */
    private void prunePowerUpDrops() {
        final Iterator<Map.Entry<UUID, DropState>> iterator = powerUpDrops.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, DropState> entry = iterator.next();
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(entry.getKey());
            if (entity == null || !entity.isValid() || entity.isDead()
                    || !(entity instanceof ItemDisplay)) {
                removeDropTitle(entry.getValue());
                iterator.remove();
            }
        }
    }

    /** Admin hook: /zombies debug drop <player> <powerUpId> places a pickup drop at the player. */
    public boolean debugDrop(final CommandSender sender, final String playerName, final String powerUpId) {
        final GameSession session = host.game.currentSession();
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = session == null || target == null ? null
                : session.getPlayer(target.getUniqueId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || target == null || gp == null) {
            M4Runtime.send(sender, "Not a player in a RUNNING game: " + playerName, NamedTextColor.RED);
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, "Unknown power-up '" + powerUpId + "'.", NamedTextColor.RED);
            return false;
        }
        if (type == PowerUpType.BONUS_GOLD && (session.hasUsedBonusGold() || session.getRound() > 15)) {
            M4Runtime.send(sender, "Bonus Gold is not available now (used or round > 15).", NamedTextColor.YELLOW);
            return false;
        }
        spawnPowerUpDrop(target.getLocation().clone().add(0.0, 0.2, 0.0), type, 30);
        M4Runtime.send(sender, "Dropped " + type.getId() + " power-up at " + target.getName()
                + " (pick it up to activate).", NamedTextColor.GREEN);
        return true;
    }

    /**
     * Legacy/defensive pickup path for a PDC-tagged {@code Item} left over from
     * an older build. Current drops are {@link ItemDisplay} entities claimed by
     * {@link #checkProximityPickups()}.
     */
    void onPickupPowerUp(final EntityPickupItemEvent event) {
        final Item item = event.getItem();
        if (item == null || !isPowerUpStack(item.getItemStack())) {
            return;
        }
        final String id = item.getItemStack().getItemMeta().getPersistentDataContainer()
                .get(powerUpKey, PersistentDataType.STRING);
        if (id == null) {
            return;
        }
        // Only session participants may claim it; other players/lobby visitors
        // and mobs must not consume or steal the drop.
        event.setCancelled(true);
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final GameSession session = host.game.currentSession();
        final GamePlayer gp = session == null ? null : session.getPlayer(player.getUniqueId());
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp == null || gp.isDowned()) {
            return;
        }
        final PowerUpType type = PowerUpType.byId(id);
        powerUpDrops.remove(item.getUniqueId());
        item.remove();
        if (type == null) {
            return;
        }
        applyPowerUp(player, type, "pickup");
    }

    private boolean isPowerUpStack(final ItemStack stack) {
        return stack != null && stack.getItemMeta() != null
                && stack.getItemMeta().getPersistentDataContainer().has(powerUpKey, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------
    // Tick / lifecycle
    // ------------------------------------------------------------------

    /**
     * Called once per HUD tick while a session exists: updates/blinks the
     * floating titles, runs the proximity pickup sweep, applies the AA
     * fixed-round power-up schedule when a new RUNNING round is seen, and
     * expires timed power-ups.
     */
    public void tick(final long now) {
        updatePowerUpDropDisplays(now);
        final GameSession session = host.game.currentSession();
        if (session == null) {
            return;
        }
        if (session.getPhase() == GamePhase.RUNNING) {
            try {
                maybeApplyRoundSchedule(session);
            } catch (final RuntimeException ex) {
                // The schedule is cosmetic: never let it abort the HUD tick.
                host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                        "Round power-up schedule failed — skipped for this round", ex);
            }
        }
        final List<PowerUpType> expired = session.expirePowerUps(now);
        if (!expired.isEmpty()) {
            final StringBuilder names = new StringBuilder();
            for (final PowerUpType type : expired) {
                if (names.length() > 0) {
                    names.append(", ");
                }
                names.append(type.getDisplayName());
            }
            M4Runtime.broadcast(session, "Power-up ended: " + names + ".", NamedTextColor.GRAY);
            host.game.refreshHud();
        }
    }

    /**
     * Applies the AA fixed-round power-up schedule (task-27) on the first HUD
     * tick of each new round while RUNNING.
     *
     * <ul>
     *   <li>A brand-new session rolls and locks its three independent patterns
     *       once ({@link PowerUpScheduleRules#rollPattern}: Insta Kill 1–2, Max
     *       Ammo 1–2, Shopping Spree 1–3 — 12 equally likely combinations).
     *       They stay fixed for the rest of that game and are logged once.</li>
     *   <li>Each round number is handled exactly once. A boss round despawns
     *       every power-up drop on the floor and spawns nothing.</li>
     *   <li>Otherwise every item of
     *       {@link PowerUpScheduleRules#dropsForRound(int, PowerUpScheduleRules.Pattern)}
     *       is spawned at a distinct [remake] spot around the active spawn
     *       (see {@link #safeDropSpot}) with the configured drop lifetime.</li>
     * </ul>
     *
     * <p>The hook lives in the existing M4 HUD tick instead of
     * {@code ZombieManager.spawnRound} so the round/death code paths stay
     * untouched; the first tick arrives within one HUD period (≤0.5 s) of the
     * round starting.</p>
     */
    private void maybeApplyRoundSchedule(final GameSession session) {
        final UUID sessionId = session.getId();
        if (!sessionId.equals(scheduleSessionId)) {
            scheduleSessionId = sessionId;
            schedulePattern = PowerUpScheduleRules.rollPattern(ThreadLocalRandom.current());
            lastScheduledRound = -1;
            host.plugin.getLogger().info("[powerup] schedule locked for session " + sessionId
                    + ": instaKillPattern=" + schedulePattern.instaKillPattern()
                    + " maxAmmoPattern=" + schedulePattern.maxAmmoPattern()
                    + " shoppingPattern=" + schedulePattern.shoppingPattern());
        }
        final int round = session.getRound();
        if (round == lastScheduledRound) {
            return;
        }
        lastScheduledRound = round;
        if (PowerUpScheduleRules.isBossRound(round)) {
            // Boss rounds never drop power-ups and despawn whatever is still on the floor.
            final int cleared = clearDrops();
            host.plugin.getLogger().info("[powerup] round " + round
                    + " is a boss round: no scheduled drops, cleared " + cleared + " drop(s)");
            return;
        }
        final List<PowerUpType> scheduled = PowerUpScheduleRules.dropsForRound(round, schedulePattern);
        if (scheduled.isEmpty()) {
            return;
        }
        final Location base = host.game.activeSpawn();
        if (base == null || base.getWorld() == null) {
            host.plugin.getLogger().warning("[powerup] round " + round
                    + ": no active spawn, scheduled drops skipped: " + scheduled);
            return;
        }
        final int lifetimeSeconds = host.game.powerUpDropLifetimeSeconds();
        for (int i = 0; i < scheduled.size(); i++) {
            spawnPowerUpDrop(safeDropSpot(base, i), scheduled.get(i), lifetimeSeconds);
        }
        host.plugin.getLogger().info("[powerup] round " + round + " schedule (instaKill="
                + schedulePattern.instaKillPattern() + ", maxAmmo="
                + schedulePattern.maxAmmoPattern() + ", shopping="
                + schedulePattern.shoppingPattern()
                + ") spawned " + scheduled);
    }

    /**
     * [remake] Picks a reachable floor spot around the active spawn for the
     * index-th scheduled drop of a round: rotates through
     * {@link #DROP_SPOT_OFFSETS} and skips candidates that are not an open
     * 2-block-high air pocket above a collision floor. Falls back to the spawn
     * point itself.
     */
    private static Location safeDropSpot(final Location base, final int index) {
        final World world = base.getWorld();
        if (world == null) {
            return base.clone();
        }
        for (int i = 0; i < DROP_SPOT_OFFSETS.length; i++) {
            final double[] offset = DROP_SPOT_OFFSETS[(index + i) % DROP_SPOT_OFFSETS.length];
            final Location candidate = base.clone().add(offset[0], 0.0, offset[1]);
            if (isSafeDropSpot(world, candidate)) {
                return candidate;
            }
        }
        return base.clone();
    }

    /** True when the candidate cell is air with air above and a collision floor below. */
    private static boolean isSafeDropSpot(final World world, final Location location) {
        final int x = (int) Math.floor(location.getX());
        final int y = (int) Math.floor(location.getY());
        final int z = (int) Math.floor(location.getZ());
        final Block below = world.getBlockAt(x, y - 1, z);
        if (below.getCollisionShape().getBoundingBoxes().isEmpty()) {
            return false;
        }
        return world.getBlockAt(x, y, z).isPassable() && world.getBlockAt(x, y + 1, z).isPassable();
    }

    /**
     * Removes every tracked power-up display and any PDC-tagged power-up
     * entity/item in the active world (boss-round despawn). Returns how many
     * entities were removed (for the log line only).
     */
    int clearDrops() {
        int removed = 0;
        for (final Map.Entry<UUID, DropState> entry : new ArrayList<>(powerUpDrops.entrySet())) {
            final org.bukkit.entity.Entity display = Bukkit.getEntity(entry.getKey());
            if (display != null && display.isValid()) {
                display.remove();
                removed++;
            }
            final org.bukkit.entity.Entity title = Bukkit.getEntity(entry.getValue().titleId);
            if (title != null && title.isValid()) {
                title.remove();
            }
        }
        powerUpDrops.clear();
        lastPruneAtMillis = 0L;
        final World world = host.game.activeWorld();
        if (world != null) {
            removed += sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            removed += sweepTagged(world.getEntitiesByClass(TextDisplay.class));
            // Backwards compatibility: an old build's PDC-tagged Item (or a
            // leftover pickup proxy) is still a power-up entity.
            removed += sweepTagged(world.getEntitiesByClass(Item.class));
        }
        return removed;
    }

    /**
     * Called once per HUD tick (every 10 ticks = 0.5 s): blinks the separate
     * hover title white/theme during its last 10 s, removes drops that reached
     * their lifetime, and runs the proximity pickup sweep.
     */
    private void updatePowerUpDropDisplays(final long now) {
        if (powerUpDrops.isEmpty()) {
            return;
        }
        final Iterator<Map.Entry<UUID, DropState>> iterator = powerUpDrops.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, DropState> entry = iterator.next();
            final DropState state = entry.getValue();
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(entry.getKey());
            if (!(entity instanceof ItemDisplay display) || !display.isValid()) {
                removeDropTitle(state);
                iterator.remove();
                continue;
            }
            if (now >= state.expiresAtMillis) {
                display.remove();
                removeDropTitle(state);
                iterator.remove();
                continue;
            }
            final boolean whiteFlash = isWhiteFlashPhase(now, state.expiresAtMillis);
            if (whiteFlash != state.whiteFlash) {
                state.whiteFlash = whiteFlash;
                final org.bukkit.entity.Entity titleEntity = Bukkit.getEntity(state.titleId);
                if (titleEntity instanceof TextDisplay titleDisplay && titleDisplay.isValid()) {
                    titleDisplay.text(dropTitle(state.type, whiteFlash));
                }
            }
        }
        checkProximityPickups();
    }

    /**
     * Proximity pickup for the floating displays: {@link ItemDisplay} is not a
     * pickable {@code Item}, so each HUD tick checks every participating
     * player (not downed) against the display position using
     * {@link PowerUpDisplayRules#isWithinPickupRange}. On a successful
     * {@link #applyPowerUp} both the item display and its title are removed,
     * matching the old walked-over-item experience and keeping the PDC
     * identity/cleanup contract.
     */
    private void checkProximityPickups() {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING || powerUpDrops.isEmpty()) {
            return;
        }
        final Iterator<Map.Entry<UUID, DropState>> iterator = powerUpDrops.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, DropState> entry = iterator.next();
            final DropState state = entry.getValue();
            if (!(Bukkit.getEntity(entry.getKey()) instanceof ItemDisplay display) || !display.isValid()) {
                continue;
            }
            final Location at = display.getLocation();
            Player picker = null;
            for (final GamePlayer gp : session.getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null || !player.isOnline() || player.isDead()) {
                    continue;
                }
                final Location playerLocation = player.getLocation();
                if (PowerUpDisplayRules.isWithinPickupRange(at.getX(), at.getY(), at.getZ(),
                        playerLocation.getX(), playerLocation.getY(), playerLocation.getZ())) {
                    picker = player;
                    break;
                }
            }
            if (picker == null) {
                continue;
            }
            if (!applyPowerUp(picker, state.type, "pickup")) {
                continue;
            }
            if (display.isValid()) {
                display.remove();
            }
            removeDropTitle(state);
            iterator.remove();
        }
    }

    /** Removes the separate floating title of one drop when it still exists. */
    private void removeDropTitle(final DropState state) {
        if (state == null || state.titleId == null) {
            return;
        }
        final org.bukkit.entity.Entity title = Bukkit.getEntity(state.titleId);
        if (title != null && title.isValid()) {
            title.remove();
        }
    }

    /** Removes every entity in {@code entities} carrying the power-up PDC tag. */
    private int sweepTagged(final Iterable<? extends org.bukkit.entity.Entity> entities) {
        int removed = 0;
        for (final org.bukkit.entity.Entity entity : entities) {
            if (entity.getPersistentDataContainer().has(powerUpKey, PersistentDataType.STRING)) {
                entity.remove();
                removed++;
            }
        }
        return removed;
    }

    /** Removes tracked displays and any PDC-tagged power-up entity left in loaded worlds. */
    void onSessionEnd() {
        scheduleSessionId = null;
        schedulePattern = null;
        lastScheduledRound = -1;
        for (final Map.Entry<UUID, DropState> entry : new ArrayList<>(powerUpDrops.entrySet())) {
            final org.bukkit.entity.Entity display = Bukkit.getEntity(entry.getKey());
            if (display != null && display.isValid()) {
                display.remove();
            }
            removeDropTitle(entry.getValue());
        }
        powerUpDrops.clear();
        lastPruneAtMillis = 0L;
        // Also sweep by PDC, so an entity that unloaded and lost its UUID
        // tracking entry cannot survive the session in a loaded chunk.
        for (final World world : Bukkit.getWorlds()) {
            sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            sweepTagged(world.getEntitiesByClass(TextDisplay.class));
            sweepTagged(world.getEntitiesByClass(Item.class));
        }
    }

    /** Startup/reload safety sweep for power-up display entities left in loaded worlds. */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            sweepTagged(world.getEntitiesByClass(TextDisplay.class));
            sweepTagged(world.getEntitiesByClass(Item.class));
        }
    }
}
