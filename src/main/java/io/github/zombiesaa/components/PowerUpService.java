package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PowerUpType;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.PowerUpKind;
import io.github.zombiesaa.core.map.PowerUpPattern;
import io.github.zombiesaa.core.map.PowerUpPolicy;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Power-ups: applying the six AA team effects, the per-kill glowing hover
 * display (type-specific item model with a PDC tag), pickup handling, timed
 * expiry and debug hooks. Drops come from two sources:
 * <ul>
 *   <li><b>Fixed-round schedule</b> ({@link PowerUpPolicy} of the active map
 *       rules, 2026-12-20 15:0x user ruling; task-52 drop mechanism; AA's
 *       tables live in {@code AlienArcadiumPowerUpPolicy}, Standard30's in
 *       {@code Standard30PowerUpPolicy}): <b>no longer spawned on
 *       the floor at round start</b>. On the first tick of each new RUNNING
 *       round (or from the round-start hook) the service prepares a
 *       {@link PowerUpDropAssignments} table that assigns the table's Insta
 *       Kill / Max Ammo / Shopping Spree drops (several may coexist in one
 *       round) to designated monsters of that round. A designated monster
 *       drops its power-up at its own death location when it is killed. The
 *       three core power-ups each lock their <b>own</b> pattern independently
 *       at game start for AA (Insta Kill 1–2, Max Ammo 1–2, Shopping Spree
 *       1–3); Standard30 locks one shared 1–2 pattern for Insta Kill + Max
 *       Ammo and has no Shopping Spree. A clear round (AA boss rounds;
 *       Standard30 multiples of 5) clears every drop and every assignment
 *       instead.</li>
 *   <li><b>Per-kill random drop</b> ({@code game.power-up-drop-chance}, default
 *       0.10): the only natural source of the other three power-ups — Double
 *       Gold, Carpenter and Bonus Gold (no fixed-round table). It keeps at most
 *       one unclaimed drop at a time and does not offer Bonus Gold after round
 *       15 or once used. A kill that spawns a scheduled drop also runs this
 *       roll, but the just-spawned drop makes the "at most one unclaimed
 *       drop" gate refuse the random one (same as before, when a scheduled
 *       floor drop was already present).</li>
 * </ul>
 * Drops near a window are moved to that window's repair strip so they stay
 * reachable. Hover placement uses {@link PowerUpHoverRules} plus the block-Y
 * offset fix: {@code Block#getCollisionShape()} returns block-relative boxes
 * (the old scan used {@code box.getMaxY()} = 1.0 as an absolute top, which put
 * every drop at y=3.0 — the RCON-reported {@code m4_power_up} at
 * {@code (0.5, 3.0, 8.9)}), and the new scan adds the block Y, samples the
 * horizontal footprint, bounds the downward search and falls back to the drop
 * origin over a gap instead of the world bottom.
 *
 * <p>Presentation follows {@code 07_图片资料/原版默认UI/Power-up拾取标题横幅样式.md}
 * (§1 ground label, §2.1 pickup chat banner, §2.3 pickup sound, §四 remake
 * notes). 2026-12-20 user ruling ("PowerUP 是悬浮在两格高 + 悬浮字的地方，不是
 * 掉落在地板上"): the visual item hovers exactly
 * {@link PowerUpDisplayRules#ITEM_HOVER_ABOVE_FLOOR} blocks above the collision
 * surface, and the ALL-CAPS bold theme-coloured title is a <b>separate</b>
 * {@link TextDisplay} {@link PowerUpDisplayRules#TITLE_ABOVE_ITEM} blocks above
 * it. The title flashes white during the last 10 seconds, and pickup prints the
 * original-style chat line instead of a custom sentence.</p>
 *
 * <p><b>2026-12-21 task-23 (user 09:22 feedback + screenshots):</b> the main
 * pick-up is a real <b>dropped {@link Item} entity</b> again — not a static
 * {@code ItemDisplay} — for every power-up type (Insta Kill / Carpenter
 * included). A vanilla dropped item rotates / bobs on the client, which gives
 * the original "spinning power-up" look. The spawn keeps the task-52 hover
 * height by disabling gravity/velocity at the {@code hoverLocation} (floor
 * top + 2); unlimited lifetime, invulnerability, persistence and
 * {@code canMobPickup=false} keep it alive and safe from other systems. Its
 * pickup delay is pinned to the vanilla "never auto-pickup" sentinel
 * ({@link PowerUpDisplayRules#VANILLA_NEVER_PICKUP_DELAY} = 32767, which Paper
 * clamps to), so the vanilla pickup loop never claims or scatters it;
 * eligible participants claim it through the existing proximity sweep
 * ({@link #checkProximityPickups()}), and the legacy
 * {@code EntityPickupItemEvent} handler is only a defensive fallback. Old
 * {@code ItemDisplay} drops from an earlier build are still swept by PDC tag.</p>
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
 * {@code verify/2026-12-20_powerup_schedule.md}; drop mechanism revised by
 * task-52): the game locks its pattern(s) once per session
 * ({@link PowerUpPolicy#rollPattern}). For every new round the service
 * prepares a {@link PowerUpDropAssignments} table (from the round-start hook
 * {@link #onRoundStarted(int, int)}, wired into {@code ZombieManager.spawnRound},
 * or lazily on the first HUD tick of the round) that spreads the scheduled
 * drops over designated monsters of that round. The designated monster's death
 * ({@link #onZombieKilled(UUID, Location, double, int)}, wired into
 * {@code ZombieManager.handleEntityDeath}; the legacy location-only hook is a
 * fallback) spawns the power-up at its death location. Nothing is spawned on
 * the floor at round start any more. All drops still use {@link #spawnPowerUpDrop} (a real
 * dropped {@link Item} entity resting on the ground, separate
 * floating title, 10 s white blink, particles, PDC identity tag) and keep the
 * debug/drop hooks working. The dropped Item's pickup delay is the vanilla
 * "never auto-pickup" sentinel, so claiming is done by the proximity sweep in
 * {@link #checkProximityPickups()} for eligible participants only (the
 * PDC-tagged Item/ItemDisplay/TextDisplay entities are also cleaned by UUID
 * and by tag; the legacy {@code EntityPickupItemEvent} path stays as a
 * defensive fallback for a tagged item whose pickup delay was reset).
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
    private final M4Runtime host;
    private final NamespacedKey powerUpKey;
    private final Map<UUID, DropState> powerUpDrops = new HashMap<>();
    /**
     * task-52: the current round's designated-monster assignment table. It
     * replaces the old "spawn the round's scheduled drops around the spawn at
     * round start" behaviour; see {@link PowerUpDropAssignments}.
     */
    private final PowerUpDropAssignments dropAssignments = new PowerUpDropAssignments();
    /** Per-round random-drop cap used when Enhanced repeat drops are off. */
    private final PowerUpDropLimit randomDropLimit = new PowerUpDropLimit();
    /**
     * Wall-clock time of the last throttled per-kill prune
     * ({@link #trySpawnDropOnKill}); 0 means "never". Reset by
     * {@link #clearDrops()} and {@link #onSessionEnd()}.
     */
    private long lastPruneAtMillis;
    /** Locked whole-game schedule (R2-04): rolled once when a new session is first seen, from the active rules' policy. */
    private UUID scheduleSessionId;
    private PowerUpPattern schedulePattern;
    /** Round whose start-of-round schedule was last applied (-1 = none yet this session). */
    private int lastScheduledRound = -1;
    /** AA-only: guaranteed once-per-game Bonus Gold round rolled uniformly in [6, 15]. */
    private int scheduledBonusGoldRound = -1;
    /** Enhanced+ BONUS_GOLD_DOUBLE_GOLD_PAIR: 50% per-session roll to pair Double Gold on the Bonus Gold round. */
    private boolean bonusGoldDoubleGoldTriggered = false;

    /** Runtime data for one unclaimed drop: its type, expiry and current blink phase. */
    private static final class DropState {
        private final PowerUpType type;
        private final long expiresAtMillis;
        /** UUID of the separate floating title ({@link TextDisplay}). */
        private final UUID titleId;
        /** task-49: display language chosen when the shared drop entity spawned. */
        private final String lang;
        /** Final resting position (already relocated onto a window carpet if needed). */
        private final Location anchor;
        private boolean whiteFlash;

        private DropState(final PowerUpType type, final long expiresAtMillis, final boolean whiteFlash,
                          final UUID titleId, final String lang, final Location anchor) {
            this.type = type;
            this.expiresAtMillis = expiresAtMillis;
            this.whiteFlash = whiteFlash;
            this.titleId = titleId;
            this.lang = TextLang.normalize(lang);
            this.anchor = anchor == null ? null : anchor.clone();
        }
    }

    PowerUpService(final M4Runtime host) {
        this.host = host;
        this.powerUpKey = new NamespacedKey(host.plugin, "m4_power_up");
    }

    /**
     * Maps pure core power-up kinds (from the active rules) to the runtime
     * {@link PowerUpType}, preserving the policy's order. R2-04: the schedule
     * and the random-drop pool are authored in {@code core.map} without
     * importing {@code components}; this is the single translation point.
     */
    private static List<PowerUpType> toRuntimeTypes(final List<PowerUpKind> kinds) {
        final List<PowerUpType> types = new ArrayList<>(kinds.size());
        for (final PowerUpKind kind : kinds) {
            final PowerUpType type = PowerUpType.byId(kind.id());
            if (type != null) {
                types.add(type);
            }
        }
        return List.copyOf(types);
    }

    /**
     * Per-kill random-drop candidates from the active rule set, in roll order.
     * AA keeps the historical Double Gold / Carpenter / Bonus Gold order;
     * Standard30 returns its documented placeholder trio today.
     */
    private static List<PowerUpType> randomDropTypes(final PowerUpPolicy policy) {
        return toRuntimeTypes(policy.randomDropPool());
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
                broadcastMessage(session, lang -> pickupAnnouncement(lang, playerName, type));
                // 2026-12-21 21:4x user: the gold added by Bonus Gold (额外金钱)
                // and Carpenter (木匠) must also be shown in the chat bar, like
                // every other gold gain. Both are team-wide credits
                // (GameSession.addGoldToAll), so every online participant gets
                // the +<gold> Gold line in their own language; the amount is the
                // already-doubled goldPerPlayer (Double Gold applies).
                final long goldAward = result.goldPerPlayer();
                if (goldAward > 0L) {
                    for (final GamePlayer gp : session.getPlayers()) {
                        final Player recipient = Bukkit.getPlayer(gp.getUuid());
                        if (recipient != null && recipient.isOnline()) {
                            M4Runtime.message(recipient, lang -> Component.text(
                                    GameFeedbackText.goldLine(lang, goldAward, false),
                                    NamedTextColor.GOLD));
                        }
                    }
                }
                playPickupSound(session, source, type);
                showPickupSubtitle(type);
                host.game.refreshHud();
                return true;
            }
            case ALREADY_USED -> {
                if (source != null) {
                    M4Runtime.message(source, lang -> Component.text(TextLang.pick(lang,
                            "Bonus Gold has already been used this game.",
                            "额外金钱本局已经使用过了。"), NamedTextColor.YELLOW));
                }
                return false;
            }
            case NOT_RUNNING -> {
                if (source != null) {
                    M4Runtime.message(source, lang -> Component.text(TextLang.pick(lang,
                            "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Per-type pickup sound (2026-12-21 20:3x user sound list), played to every
     * online session participant at their own position (so when a teammate or AI
     * companion picks up a Power-Up, the whole team hears it).
     */
    private static void playPickupSound(final GameSession session, final Player source,
                                        final PowerUpType type) {
        final PowerUpPickupFeedback.Feedback feedback = PowerUpPickupFeedback.soundFor(type);
        if (feedback == null) {
            return;
        }
        final Sound sound = switch (feedback.soundKey()) {
            case "ENTITY_ZOMBIE_HORSE_DEATH" -> Sound.ENTITY_ZOMBIE_HORSE_DEATH;
            case "ENTITY_WOLF_SHAKE" -> Sound.ENTITY_WOLF_SHAKE;
            case "ENTITY_HORSE_ARMOR" -> Sound.ENTITY_HORSE_ARMOR;
            case "BLOCK_ANVIL_USE" -> Sound.BLOCK_ANVIL_USE;
            case "ENTITY_PLAYER_LEVELUP" -> Sound.ENTITY_PLAYER_LEVELUP;
            default -> null;
        };
        if (sound == null) {
            return;
        }
        final SoundCategory category = switch (feedback.category()) {
            case "HOSTILE" -> SoundCategory.HOSTILE;
            case "PLAYERS" -> SoundCategory.PLAYERS;
            default -> SoundCategory.NEUTRAL;
        };
        boolean playedToSource = false;
        if (session != null) {
            for (final GamePlayer gp : session.getPlayers()) {
                if (gp == null) {
                    continue;
                }
                final Player online = Bukkit.getPlayer(gp.getUuid());
                if (online != null && online.isOnline()) {
                    online.playSound(online.getLocation(), sound, category,
                            feedback.volume(), feedback.pitch());
                    if (source != null && source.getUniqueId().equals(online.getUniqueId())) {
                        playedToSource = true;
                    }
                }
            }
        }
        if (source != null && source.isOnline() && !playedToSource) {
            source.playSound(source.getLocation(), sound, category, feedback.volume(), feedback.pitch());
        }
    }

    /**
     * Shows the pickup banner to every online session player in the <b>subtitle</b>
     * slot (2026-12-23 user ruling: visible to everyone, text is just the power-up's
     * name in its theme colour; follow-up ruling: "持续4s 用副标题呈现").
     * The main title is empty and the subtitle is the power-up's localised name in
     * its theme colour (bold, matching the ground drop label). Each viewer gets
     * their own client language. Timing is 250 ms fade-in / 4 s stay / 250 ms fade-out
     * ({@link PowerUpPickupFeedback} constants).
     *
     * <p>Trade-off: this is only reached from the {@code ACTIVATED} branch of
     * {@link #applyPowerUp}, and {@code GameSession.activatePowerUp} returns
     * {@code NOT_RUNNING} outside {@code GamePhase.RUNNING}, so it can never
     * stomp a lobby / end-game title. It may briefly replace a round banner
     * while the game is RUNNING; using the subtitle slot avoids covering the
     * centre main-title line and keeps the pickup feedback immediate for everyone.</p>
     */
    private void showPickupSubtitle(final PowerUpType type) {
        if (type == null) {
            return;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Title.Times times = Title.Times.times(
                Duration.ofMillis(PowerUpPickupFeedback.TITLE_FADE_IN_MILLIS),
                Duration.ofMillis(PowerUpPickupFeedback.TITLE_STAY_MILLIS),
                Duration.ofMillis(PowerUpPickupFeedback.TITLE_FADE_OUT_MILLIS));
        for (final GamePlayer gp : session.getPlayers()) {
            final Player viewer = Bukkit.getPlayer(gp.getUuid());
            if (viewer == null || !viewer.isOnline()) {
                continue;
            }
            final String lang = LocalizedText.lang(viewer);
            final Component subtitle = Component.text(PowerUpPickupFeedback.title(type, lang),
                    themeColor(type), TextDecoration.BOLD);
            viewer.showTitle(Title.title(Component.empty(), subtitle, times));
        }
    }

    /** Admin command hook: /zombies debug powerup <player> <id>. */
    public boolean debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            M4Runtime.send(sender, lang -> Component.text(TextLang.pick(lang,
                    "No RUNNING game to apply a power-up to.",
                    "当前没有进行中的对局，无法施加道具。"), NamedTextColor.RED));
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Unknown power-up '{0}'. Known: insta_kill, max_ammo, double_gold, shopping_spree, carpenter, bonus_gold.",
                    "未知道具“{0}”。已知：insta_kill、max_ammo、double_gold、shopping_spree、carpenter、bonus_gold。",
                    powerUpId), NamedTextColor.RED));
            return false;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            M4Runtime.send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Not a player in the active game: {0}",
                    "{0} 不是当前对局中的玩家。", playerName), NamedTextColor.RED));
            return false;
        }
        final boolean applied = applyPowerUp(target, type, "admin test");
        M4Runtime.send(sender, lang -> Component.text(TextLang.isChinese(lang)
                ? (applied ? "已将 " : "无法将 ") + type.getId() + " 施加给 " + target.getName() + "。"
                : (applied ? "Applied " : "Could not apply ") + type.getId()
                        + " to " + target.getName() + ".",
                applied ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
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
        return pickupAnnouncement(TextLang.EN, playerName, type);
    }

    /**
     * task-49: localised pickup banner; colours/segments mirror the EN
     * original ({@code <player> activated <bold theme name>[ for Ns]!} /
     * {@code <player> 激活了<bold 道具名>[，持续 N 秒]！}). The Shopping Spree
     * second line keeps the {@code "  > "} prefix and dark-purple Lucky Chest
     * highlight.
     */
    static Component pickupAnnouncement(final String lang, final String playerName,
                                        final PowerUpType type) {
        if (TextLang.isChinese(lang)) {
            // Append on a concrete TextComponent instead of
            // Component.text().append(...).build(): Adventure 4.26 (Paper
            // 26.1.x) declares ComponentBuilder#build() with a
            // BuildableComponent return type, Adventure 5.2 (26.2+) with
            // Component — the call site's interface-method descriptor differs.
            final Component zhLine = Component.text(playerName, NamedTextColor.AQUA)
                    .append(Component.text(" 激活了", NamedTextColor.YELLOW))
                    .append(Component.text(TextNames.powerUp(type, lang), themeColor(type),
                            TextDecoration.BOLD))
                    .append(pickupSuffix(lang, type));
            if (type != PowerUpType.SHOPPING_SPREE) {
                return zhLine;
            }
            return zhLine.append(Component.newline())
                    .append(Component.text("  ", NamedTextColor.YELLOW))
                    .append(Component.text("> ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                    .append(Component.text("幸运箱", NamedTextColor.DARK_PURPLE))
                    .append(Component.text("现在限时大降价，赶快购买吧！", NamedTextColor.YELLOW));
        }
        final Component line = Component.text(playerName, NamedTextColor.AQUA)
                .append(Component.text(" activated ", NamedTextColor.YELLOW))
                .append(Component.text(type.getDisplayName(), themeColor(type), TextDecoration.BOLD))
                .append(pickupSuffix(lang, type));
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
        return pickupSuffix(TextLang.EN, type);
    }

    /** task-49: localised suffix ({@code !} or {@code for Ns!} / {@code ，持续 N 秒！}) with red seconds. */
    private static Component pickupSuffix(final String lang, final PowerUpType type) {
        if (TextLang.isChinese(lang)) {
            if (!type.isTimed()) {
                return Component.text("！", NamedTextColor.YELLOW);
            }
            return Component.text("，持续 ", NamedTextColor.YELLOW)
                    .append(Component.text((type.getDurationMillis() / 1000L) + " 秒", NamedTextColor.RED))
                    .append(Component.text("！", NamedTextColor.YELLOW));
        }
        if (!type.isTimed()) {
            return Component.text("!", NamedTextColor.YELLOW);
        }
        return Component.text(" for ", NamedTextColor.YELLOW)
                .append(Component.text((type.getDurationMillis() / 1000L) + "s", NamedTextColor.RED))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }

    /**
     * task-49: sends one localised message to every online participant (same
     * audience as M4Runtime.broadcast); the renderer runs per player with that
     * player's own client language.
     */
    private static void broadcastMessage(final GameSession session,
                                         final LocalizedText.LocalizedLine line) {
        if (session == null || line == null) {
            return;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                online.sendMessage(line.at(LocalizedText.lang(online)));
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
        return dropTitle(TextLang.EN, type, whiteFlash);
    }

    /**
     * task-49: localised ground-label title. EN keeps the ALL-CAPS display
     * name; ZH uses the localised power-up name (Chinese has no case). Both
     * stay bold and keep the theme-colour / white-flash colour rule.
     */
    private static Component dropTitle(final String lang, final PowerUpType type,
                                       final boolean whiteFlash) {
        final String text = TextLang.isChinese(lang) ? TextNames.powerUp(type, lang) : type.allCapsTitle();
        return Component.text(text,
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
     * Called when a tracked zombie dies (task-52 identity overload): first
     * resolves the fixed-round <b>scheduled</b> drop assigned to this monster
     * (dropped at its death location exactly once), then runs the preserved
     * per-kill <b>random drop</b> roll ({@code game.power-up-drop-chance},
     * default 0.10; only Double Gold / Carpenter / Bonus Gold; at most one
     * unclaimed drop on the floor; Bonus Gold skipped once used or after round
     * 15). The three core power-ups (Insta Kill / Max Ammo / Shopping Spree)
     * are never rolled randomly — they only come from the locked round
     * schedule's designated monsters.
     *
     * <p>Wiring: {@code ZombieManager.handleEntityDeath} calls this overload
     * (through {@code M4Runtime.onZombieKilled(UUID, ...)}) with the dying
     * entity's UUID so the pre-bound designated monster is recognised. The
     * location-only overload below is kept as a transitional fallback for
     * callers that do not know the entity id.</p>
     */
    public void onZombieKilled(final UUID entityId, final Location deathLocation,
                               final double dropChance, final int lifetimeSeconds) {
        try {
            if (deathLocation != null && deathLocation.getWorld() != null) {
                final PowerUpType scheduled = dropAssignments.onZombieKilled(entityId);
                if (scheduled != null) {
                    spawnPowerUpDrop(deathLocation, scheduled, lifetimeSeconds);
                    host.plugin.getLogger().info("[powerup] designated monster " + entityId
                            + " dropped scheduled " + scheduled.getId() + " at " + describe(deathLocation));
                }
            }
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

    /**
     * Legacy location-only death hook, kept for compatibility. The wired
     * {@code ZombieManager.handleEntityDeath} calls the identity overload
     * above; this one only drives the scheduled drop through the transitional
     * <b>kill-ordinal</b> fallback
     * ({@link PowerUpDropAssignments#onUnidentifiedZombieKilled()}) while no
     * spawn identity event has been seen this round, then runs the unchanged
     * per-kill random drop roll. Once spawn events are wired (the normal case)
     * it never consumes a scheduled assignment.
     */
    public void onZombieKilled(final Location deathLocation, final double dropChance, final int lifetimeSeconds) {
        try {
            if (deathLocation != null && deathLocation.getWorld() != null) {
                final PowerUpType scheduled = dropAssignments.onUnidentifiedZombieKilled();
                if (scheduled != null) {
                    spawnPowerUpDrop(deathLocation, scheduled, lifetimeSeconds);
                    host.plugin.getLogger().info("[powerup] kill-ordinal designated monster dropped scheduled "
                            + scheduled.getId() + " at " + describe(deathLocation));
                }
            }
            trySpawnDropOnKill(deathLocation, dropChance, lifetimeSeconds);
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up drop failed on a zombie kill — skipped (death settlement continues)", ex);
        }
    }

    /** Compact "world (x, y, z)" used by the power-up drop logs. */
    private static String describe(final Location location) {
        if (location == null || location.getWorld() == null) {
            return "no-world";
        }
        return location.getWorld().getName() + " ("
                + String.format(Locale.ROOT, "%.2f, %.2f, %.2f",
                location.getX(), location.getY(), location.getZ()) + ")";
    }

    /** The actual random drop roll; always called inside the try/catch of the kill hooks above. */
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
        final GameplayOptions rules = session.getGameplayOptions();
        randomDropLimit.sync(session.getId(), session.getRound());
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
        // schedule (PowerUpPolicy), never from this per-kill roll. R2-04: the
        // candidate pool comes from the active map's rules (AA order kept:
        // Double Gold, Carpenter, Bonus Gold; Standard30 uses the same
        // documented placeholder pool today).
        if (session.isAlienArcadium() && !rules.repeatRoundPowerUps()) {
            // Default AA behavior: roll Double Gold (10%) & Carpenter (5%) once per round at round start
            // and Bonus Gold once in R6-R15. Only allow per-kill repeat drops when REPEAT_ROUND_POWER_UPS is ON!
            return;
        }
        final List<PowerUpType> randomPool = randomDropTypes(host.game.currentMapRules().powerUps());
        final List<PowerUpType> candidates = new ArrayList<>(randomPool.size());
        for (final PowerUpType type : randomPool) {
            if (type == PowerUpType.BONUS_GOLD
                    && (session.hasUsedBonusGold() || session.getRound() > 15 || session.isAlienArcadium())) {
                continue;
            }
            if (!randomDropLimit.allowsRandomDrop(type, rules)) {
                continue;
            }
            candidates.add(type);
        }
        if (candidates.isEmpty()) {
            return;
        }
        final PowerUpType chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        if (spawnPowerUpDrop(deathLocation, chosen, lifetimeSeconds)) {
            randomDropLimit.recordRandomDrop(chosen, rules);
        }
    }

    /**
     * Spawns one power-up drop; exposed for admin/testing hooks.
     *
     * <p><b>2026-12-21 task-23:</b> the main item is a real dropped
     * {@link Item} entity (type-specific sunflower / arrow / gold block /
     * ender chest / textured player head) spawned at the {@code hoverLocation}
     * height — {@link PowerUpDisplayRules#itemY(double)} above the collision
     * surface below the drop point. A vanilla dropped item rotates / bobs on
     * the client (the original spinning power-up look); gravity and velocity
     * are switched off so it stays at that ground-level rest height instead of
     * falling to the floor. {@code setUnlimitedLifetime(true)},
     * {@code setInvulnerable(true)}, {@code setPersistent(true)} and
     * {@code setCanMobPickup(false)} keep it alive and out of other systems;
     * its pickup delay is the vanilla "never auto-pickup" sentinel
     * ({@link PowerUpDisplayRules#VANILLA_NEVER_PICKUP_DELAY}), so vanilla
     * pickup never consumes or scatters it and the proximity sweep claims it
     * for eligible participants only. A separate {@link TextDisplay} carries
     * the ALL-CAPS bold theme-coloured {@link #dropTitle} at
     * {@link PowerUpDisplayRules#TITLE_ABOVE_ITEM} blocks above the item; it
     * blinks white during the last 10 s of its lifetime. Both entities carry
     * the {@code m4_power_up} PDC tag for identity and sweep-based cleanup.
     */
    boolean spawnPowerUpDrop(final Location location, final PowerUpType type, final int lifetimeSeconds) {
        if (location == null || location.getWorld() == null || type == null) {
            return false;
        }
        final Location dropLoc = relocateDropOutOfWindow(location);
        // task-49: the display entity is shared by every nearby player, so its
        // single language is chosen once at spawn (nearest online session
        // participant); pickup/expiry chat lines remain per-recipient.
        final String lang = dropLanguage(dropLoc);
        final Location hoverLoc = hoverLocation(dropLoc);
        final int lifeSeconds = Math.max(1, lifetimeSeconds);
        final long now = System.currentTimeMillis();
        final long expiresAt = now + lifeSeconds * 1000L;
        final boolean startWhite = isWhiteFlashPhase(now, expiresAt);
        final Component title = dropTitle(lang, type, startWhite);
        final ItemStack stack = createDropStack(type, title, lang);
        if (stack == null) {
            return false;
        }
        final World world = hoverLoc.getWorld();
        if (world == null) {
            return false;
        }
        Item drop = null;
        TextDisplay label = null;
        try {
            // task-23: a real dropped Item entity (rotates / bobs on the
            // client) instead of a static ItemDisplay.
            drop = world.spawn(hoverLoc, Item.class, d -> {
                d.setItemStack(stack);
                // Natural dropped-item bob/spin comes from the client item
                // renderer; gravity+velocity stay off so the entity is held at
                // the hoverLocation (floor top + 2) instead of falling.
                d.setGravity(false);
                d.setVelocity(new Vector(0.0, 0.0, 0.0));
                d.setPersistent(true);
                d.setInvulnerable(true);
                d.setSilent(true);
                // Never naturally despawn (default dropped-item age is 5 min).
                d.setUnlimitedLifetime(true);
                // Vanilla auto-pickup (players) and mob pickup stay off; the
                // service's proximity sweep is the single claim path.
                d.setPickupDelay(PowerUpDisplayRules.VANILLA_NEVER_PICKUP_DELAY);
                d.setCanMobPickup(false);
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
            if (drop != null && drop.isValid()) {
                drop.remove();
            }
            if (label != null && label.isValid()) {
                label.remove();
            }
            host.plugin.getLogger().warning("Could not spawn " + type.getId() + " power-up drop: " + ex);
            return false;
        }
        powerUpDrops.put(drop.getUniqueId(),
                new DropState(type, expiresAt, startWhite, label.getUniqueId(), lang, hoverLoc.clone()));
        spawnDropParticles(hoverLoc);
        world.playSound(dropLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
        return true;
    }

    /**
     * task-49: language of a shared world drop display: the nearest online
     * participant of the current session at spawn time; English when nobody is
     * online/in range or there is no session. Blink updates reuse this stored
     * language so the title never flips mid-drop.
     */
    private String dropLanguage(final Location at) {
        final GameSession session = host.game.currentSession();
        if (session == null || at == null || at.getWorld() == null) {
            return TextLang.EN;
        }
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online == null || !online.isOnline() || online.getWorld() != at.getWorld()) {
                continue;
            }
            try {
                final double distance = online.getLocation().distanceSquared(at);
                if (distance < best) {
                    best = distance;
                    nearest = online;
                }
            } catch (final RuntimeException ignored) {
                // different world / unloaded chunk: not a candidate
            }
        }
        return nearest == null ? TextLang.EN : LocalizedText.lang(nearest);
    }

    /**
     * Builds the type-specific item stack carried by the dropped {@link Item}
     * entity (task-23; 2026-12-20 user request: restore the original power-up
     * models). All meta edits (display name, lore, skull profile and the PDC
     * pickup tag) happen on one {@link ItemMeta} that is committed once with
     * {@code setItemMeta}, so the tag read by {@link #onPickupPowerUp} /
     * {@link #isPowerUpStack} / the proximity sweep survives the skull profile
     * and every material type.
     */
    private ItemStack createDropStack(final PowerUpType type, final Component title, final String lang) {
        final ItemStack stack = new ItemStack(dropMaterial(type));
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        // [remake] §1: original label is the plain ALL-CAPS power-up name, single
        // line, no exclamation mark, painted bold in the power-up's theme colour.
        meta.displayName(title);
        final boolean zh = TextLang.isChinese(lang);
        meta.lore(ItemLore.plain(List.of(
                Component.text(zh
                        ? (type.isTimed()
                                ? "团队效果，持续 " + (type.getDurationMillis() / 1000L) + " 秒"
                                : "即时团队效果")
                        : (type.isTimed()
                                ? "Team effect for " + (type.getDurationMillis() / 1000L) + "s"
                                : "Instant team effect"), NamedTextColor.GRAY),
                Component.text(TextLang.pick(lang, "Pick up to activate", "拾取以激活"),
                        NamedTextColor.YELLOW))));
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
     * Hover-display position for a drop at {@code origin} (task-52 fix).
     *
     * <p><b>Root cause of the RCON-reported y=3.0:</b> {@code Block#getCollisionShape()}
     * returns its bounding boxes <b>relative to the block</b> (vanilla
     * {@code BlockCollisions} moves them by {@code BlockPos}; Paper's
     * {@code VoxelShape} wrapper does not). The old code used
     * {@code box.getMaxY()} directly as the absolute surface top: a full floor
     * block always gave 1.0, so {@code PowerUpDisplayRules.itemY(1.0)} put
     * every drop at y=3.0. This scan adds the block's {@code y} to get the
     * real world-space top (e.g. y=71 + 1.0 = 72.0 → item y=73.0).</p>
     *
     * <p>Two further guards from {@link PowerUpHoverRules}: the old single
     * column scan at the map spawn {@code (0.5, 72.0, 8.9)} (block z=8's
     * boundary, whose column has no floor near y=72) fell through to the world
     * bottom; the new scan samples the entity-sized horizontal footprint (so
     * neighbouring block columns at a block edge are checked too), stops after
     * {@link PowerUpHoverRules#MAX_FLOOR_DISTANCE} blocks below the origin,
     * accepts only a top inside the tolerance window, and falls back to
     * {@code itemY(originY)} (the death spot) when no floor exists (over a gap
     * or mid-air kill) — never to the world bottom.</p>
     */
    private static Location hoverLocation(final Location origin) {
        final World world = origin.getWorld();
        if (world == null) {
            return origin.clone();
        }
        final double originY = origin.getY();
        final int startY = Math.min(world.getMaxHeight() - 1, (int) Math.floor(originY));
        final int lowestY = PowerUpHoverRules.lowestScanY(originY, world.getMinHeight());
        final Set<Long> visitedColumns = new HashSet<>();
        double bestTop = Double.NaN;
        boolean surfaceFound = false;
        for (final PowerUpHoverRules.HorizontalOffset offset : PowerUpHoverRules.footprintOffsets()) {
            final int blockX = (int) Math.floor(origin.getX() + offset.dx());
            final int blockZ = (int) Math.floor(origin.getZ() + offset.dz());
            final long columnKey = (((long) blockX) << 32) ^ (blockZ & 0xffffffffL);
            if (!visitedColumns.add(columnKey)) {
                continue;
            }
            for (int y = startY; y >= lowestY; y--) {
                final Block block = world.getBlockAt(blockX, y, blockZ);
                final Collection<BoundingBox> boxes = block.getCollisionShape().getBoundingBoxes();
                double top = Double.NaN;
                for (final BoundingBox box : boxes) {
                    // Block#getCollisionShape() returns boxes RELATIVE to the
                    // block (vanilla BlockCollisions moves them by BlockPos;
                    // Paper's VoxelShape wrapper does not). The old code read
                    // box.getMaxY() as an absolute top -> 1.0 for every full
                    // block -> itemY(1.0) = 3.0 for every drop (the RCON y=3.0
                    // anomaly). Always add the block Y here.
                    final double worldTop = y + box.getMaxY();
                    if (Double.isNaN(top) || worldTop > top) {
                        top = worldTop;
                    }
                }
                if (Double.isNaN(top)) {
                    continue;
                }
                // The highest collision surface of this column decides it; a
                // top outside the accepted window (world-bottom floor, a wall
                // the origin is embedded in) is ignored for this column.
                if (PowerUpHoverRules.acceptableSurface(originY, top)
                        && (!surfaceFound || top > bestTop)) {
                    bestTop = top;
                    surfaceFound = true;
                }
                break;
            }
        }
        final double itemY = PowerUpHoverRules.hoverItemY(originY, bestTop, surfaceFound);
        return new Location(world, origin.getX(), itemY, origin.getZ());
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
     *
     * <p>2026-12-23: capture by the actual window board/sill footprint as well
     * as the repair-carpet centre. The old trigger-only radius missed drops
     * around the outer corners of the opening and a short distance beyond the
     * wall, leaving power-ups visibly stuck in/at the window.</p>
     *
     * <p>2026-12-25: also capture the window zombie's walk-in corridor from
     * its configured spawn point to the opening. Spawn points sit several
     * blocks outside the window (AA up to 7.5 blocks), so a carrier killed at
     * the spawn point or on the approach was outside both older capture
     * circles and its power-up stayed outside the wall.</p>
     */
    private Location relocateDropOutOfWindow(final Location loc) {
        final MapDefinition map = host.game.currentMap();
        if (map == null || loc.getWorld() == null) {
            return loc;
        }
        final PowerUpWindowRules.Relocation relocation = PowerUpWindowRules
                .findRelocation(loc.getX(), loc.getY(), loc.getZ(),
                        map.windows(), map.spawnPoints())
                .orElse(null);
        if (relocation == null) {
            return loc;
        }
        final Location target = new Location(loc.getWorld(),
                relocation.x(), relocation.y(), relocation.z());
        if (loc.distanceSquared(target) > 1e-6) {
            host.plugin.getLogger().info("[powerup] relocated drop from " + describe(loc)
                    + " to " + relocation.windowId() + " carpet at " + describe(target));
        }
        return target;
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
     * cleanup); forget states whose dropped {@link Item} no longer exists and
     * remove their orphaned titles.
     *
     * <p>2026-12-20 Watchdog fix: iterate only the tracked entries and resolve
     * each UUID directly with {@link Bukkit#getEntity(UUID)} (an O(1) server
     * entity lookup) instead of scanning every loaded entity of the world with
     * {@code world.getEntitiesByClass(...)}. Cost is O(tracked drops) — a
     * handful at most — never O(world entities).
     */
    private void prunePowerUpDrops() {
        final Iterator<Map.Entry<UUID, DropState>> iterator = powerUpDrops.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, DropState> entry = iterator.next();
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(entry.getKey());
            if (entity == null || !entity.isValid() || entity.isDead()
                    || !(entity instanceof Item)) {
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
            M4Runtime.send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Not a player in a RUNNING game: {0}",
                    "{0} 不是进行中对局里的玩家。", playerName), NamedTextColor.RED));
            return false;
        }
        final PowerUpType type = PowerUpType.byId(powerUpId == null ? null
                : powerUpId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            M4Runtime.send(sender, lang -> Component.text(TextLang.fmt(lang,
                    "Unknown power-up '{0}'.", "未知道具“{0}”。", powerUpId), NamedTextColor.RED));
            return false;
        }
        if (type == PowerUpType.BONUS_GOLD && (session.hasUsedBonusGold() || session.getRound() > 15)) {
            M4Runtime.send(sender, lang -> Component.text(TextLang.pick(lang,
                    "Bonus Gold is not available now (used or round > 15).",
                    "额外金钱现在不可用（本局已使用或回合数 > 15）。"), NamedTextColor.YELLOW));
            return false;
        }
        spawnPowerUpDrop(target.getLocation().clone().add(0.0, 0.2, 0.0), type, 30);
        M4Runtime.send(sender, lang -> Component.text(TextLang.fmt(lang,
                "Dropped {0} power-up at {1} (pick it up to activate).",
                "已在 {1} 处投放 {0} 道具（拾取即可激活）。",
                type.getId(), target.getName()), NamedTextColor.GREEN));
        return true;
    }

    /**
     * Defensive/legacy pickup path for a PDC-tagged dropped {@code Item}.
     *
     * <p>task-23: current drops are real dropped {@link Item} entities whose
     * pickup delay is pinned to the vanilla "never auto-pickup" sentinel
     * ({@link PowerUpDisplayRules#VANILLA_NEVER_PICKUP_DELAY}), so the vanilla
     * pickup loop does not even fire this event for them — eligible
     * participants are claimed by {@link #checkProximityPickups()}. This
     * handler stays for a tagged Item whose pickup delay was reset externally
     * or an old-build item: it cancels the vanilla pickup, claims the
     * power-up for an eligible participant and removes the Item together with
     * its floating title (no duplicate claim, no orphan title).</p>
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
        if (type == null) {
            removeDropEntity(item);
            return;
        }
        // Claim first; only a successful apply consumes the Item + its title
        // (an already-used Bonus Gold keeps the drop for someone else).
        if (!applyPowerUp(player, type, "pickup")) {
            return;
        }
        removeDropEntity(item);
    }

    /** Removes one tracked drop Item and its floating title (and map entry). */
    private void removeDropEntity(final Item item) {
        if (item == null) {
            return;
        }
        final DropState state = powerUpDrops.remove(item.getUniqueId());
        if (state != null) {
            removeDropTitle(state);
        }
        if (item.isValid()) {
            item.remove();
        }
    }

    private boolean isPowerUpStack(final ItemStack stack) {
        return stack != null && stack.getItemMeta() != null
                && stack.getItemMeta().getPersistentDataContainer().has(powerUpKey, PersistentDataType.STRING);
    }

    /** Public read-only predicate for companion pickup planning. */
    public boolean isPowerUpItem(final Item item) {
        return item != null && isPowerUpStack(item.getItemStack());
    }

    // ------------------------------------------------------------------
    // Tick / lifecycle
    // ------------------------------------------------------------------

    /**
     * Called once per HUD tick while a session exists: updates/blinks the
     * floating titles, runs the proximity pickup sweep, prepares the AA
     * fixed-round designated-monster drop table when a new RUNNING round is
     * seen (fallback path of the {@link #onRoundStarted(int, int)} hook), and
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
            M4Runtime.broadcast(session, lang -> {
                final StringBuilder names = new StringBuilder();
                for (final PowerUpType type : expired) {
                    if (names.length() > 0) {
                        names.append(", ");
                    }
                    names.append(TextNames.powerUp(type, lang));
                }
                return Component.text(TextLang.fmt(lang,
                        "Power-up ended: {0}.", "道具效果结束：{0}。", names), NamedTextColor.GRAY);
            });
            host.game.refreshHud();
        }
    }

    /**
     * Locks the active map's schedule pattern once per session via
     * {@link PowerUpPolicy#rollPattern} (AA: the three independent fields —
     * Insta Kill 1–2, Max Ammo 1–2, Shopping Spree 1–3 → 12 equally likely
     * combinations; Standard30: one shared 1–2 pattern → 2 combinations,
     * Shopping Spree always 0). Fixed for the whole game and logged once. A
     * new session resets the previous session's round tracker and
     * designated-monster assignment table.
     */
    private PowerUpPattern ensurePatternLocked(final GameSession session) {
        final UUID sessionId = session.getId();
        if (!sessionId.equals(scheduleSessionId)) {
            scheduleSessionId = sessionId;
            schedulePattern = host.game.currentMapRules().powerUps().rollPattern(ThreadLocalRandom.current());
            scheduledBonusGoldRound = session.isAlienArcadium()
                    ? (6 + ThreadLocalRandom.current().nextInt(10))
                    : -1;
            bonusGoldDoubleGoldTriggered = ThreadLocalRandom.current().nextDouble() < 0.50;
            lastScheduledRound = -1;
            dropAssignments.reset();
            randomDropLimit.reset();
            host.plugin.getLogger().info("[powerup] schedule locked for session " + sessionId
                    + ": instaKillPattern=" + schedulePattern.instaKillPattern()
                    + " maxAmmoPattern=" + schedulePattern.maxAmmoPattern()
                    + " shoppingPattern=" + schedulePattern.shoppingPattern()
                    + (scheduledBonusGoldRound > 0
                            ? " bonusGoldRound=" + scheduledBonusGoldRound
                                    + " bonusGoldDoubleGold=" + bonusGoldDoubleGoldTriggered
                            : ""));
        }
        return schedulePattern;
    }

    /** Returns the locked power-up pattern for the active session (rolling it if not yet locked). */
    public PowerUpPattern currentPattern(final GameSession session) {
        if (session == null) {
            return null;
        }
        return ensurePatternLocked(session);
    }

    /** Admin RNG override: updates the locked power-up pattern for the current session. */
    public void setPattern(final GameSession session, final PowerUpPattern pattern) {
        if (session == null || pattern == null) {
            return;
        }
        ensurePatternLocked(session);
        this.schedulePattern = pattern;
    }

    /** Returns the scheduled AA Bonus Gold round (6..15), or -1 if non-AA. */
    public int scheduledBonusGoldRound(final GameSession session) {
        if (session == null) {
            return -1;
        }
        ensurePatternLocked(session);
        return scheduledBonusGoldRound;
    }

    /** Admin RNG override: sets the scheduled AA Bonus Gold round (clamped to 6..15). */
    public void setScheduledBonusGoldRound(final GameSession session, final int round) {
        if (session == null) {
            return;
        }
        ensurePatternLocked(session);
        this.scheduledBonusGoldRound = Math.max(6, Math.min(15, round));
    }

    /** Returns whether the 50% Bonus Gold + Double Gold pairing rolled true for this session. */
    public boolean isBonusGoldDoubleGoldTriggered(final GameSession session) {
        if (session == null) {
            return false;
        }
        ensurePatternLocked(session);
        return bonusGoldDoubleGoldTriggered;
    }

    /** Admin RNG override: toggles the Bonus Gold + Double Gold pairing trigger. */
    public void setBonusGoldDoubleGoldTriggered(final GameSession session, final boolean triggered) {
        if (session == null) {
            return;
        }
        ensurePatternLocked(session);
        this.bonusGoldDoubleGoldTriggered = triggered;
    }

    /** Returns the pending/undropped scheduled power-ups for the current round. */
    public List<PowerUpType> pendingRoundScheduledDrops() {
        final List<PowerUpType> out = new ArrayList<>();
        for (final PowerUpDropAssignments.Assignment a : dropAssignments.assignments()) {
            if (!a.dropped()) {
                out.add(a.type());
            }
        }
        return out;
    }

    /**
     * Prepares the task-52 designated-monster drop table for {@code round}
     * (once per round number):
     * <ul>
     *   <li>a clear round (AA boss round / Standard30 multiple of 5) clears
     *       every floor drop (and the table) and schedules nothing;</li>
     *   <li>a round with no scheduled item leaves the table empty;</li>
     *   <li>otherwise {@link PowerUpPolicy#dropsForRound} are assigned
     *       to designated spawn ordinals of the round's {@code totalZombies}
     *       tracked monsters ({@link PowerUpDropAssignments#prepareRound}).
     *       <b>Nothing is spawned on the floor at round start.</b></li>
     * </ul>
     */
    private void prepareRoundSchedule(final GameSession session, final int round, final int totalZombies,
                                      final String source) {
        final MapRules mapRules = host.game.currentMapRules();
        final PowerUpPolicy powerUps = mapRules.powerUps();
        final PowerUpPattern pattern = ensurePatternLocked(session);
        if (round == lastScheduledRound) {
            return;
        }
        lastScheduledRound = round;
        if (powerUps.clearsPowerUps(round)) {
            // Clear rounds never drop power-ups and despawn whatever is still
            // on the floor. AA's clear rounds are all boss rounds (message
            // unchanged); Standard30's R5/R15/R25 are non-boss clear rounds.
            final int cleared = clearDrops();
            host.plugin.getLogger().info("[powerup] round " + round
                    + " is a " + (mapRules.isBossRound(round) ? "boss" : "clear")
                    + " round: no scheduled drops, cleared " + cleared + " drop(s)");
            return;
        }
        final List<PowerUpType> scheduled = new ArrayList<>(
                toRuntimeTypes(powerUps.dropsForRound(round, pattern)));
        if (session.isAlienArcadium()) {
            if (round == scheduledBonusGoldRound
                    && !session.hasUsedBonusGold()
                    && !scheduled.contains(PowerUpType.BONUS_GOLD)) {
                scheduled.add(PowerUpType.BONUS_GOLD);
                if (session.getGameplayOptions().bonusGoldDoubleGoldPair()
                        && bonusGoldDoubleGoldTriggered
                        && !scheduled.contains(PowerUpType.DOUBLE_GOLD)) {
                    scheduled.add(PowerUpType.DOUBLE_GOLD);
                }
            }
            // Per-round independent probability rolls for AA (10% Double Gold, 5% Carpenter),
            // disabled only if the server explicitly sets power-up-drop-chance <= 0.
            final double randomChance = host.plugin.getConfig().getDouble("game.power-up-drop-chance", 0.10);
            if (randomChance > 0.0) {
                if (ThreadLocalRandom.current().nextDouble() < 0.10
                        && !scheduled.contains(PowerUpType.DOUBLE_GOLD)) {
                    scheduled.add(PowerUpType.DOUBLE_GOLD);
                }
                if (ThreadLocalRandom.current().nextDouble() < 0.05
                        && !scheduled.contains(PowerUpType.CARPENTER)) {
                    scheduled.add(PowerUpType.CARPENTER);
                }
            }
        }
        if (scheduled.isEmpty()) {
            dropAssignments.reset();
            return;
        }
        final int total = Math.max(1, totalZombies);
        dropAssignments.prepareRound(round, scheduled, total);
        host.plugin.getLogger().info("[powerup] round " + round + " schedule (instaKill="
                + pattern.instaKillPattern() + ", maxAmmo=" + pattern.maxAmmoPattern()
                + ", shopping=" + pattern.shoppingPattern() + ") assigned " + scheduled
                + " to designated monster ordinal(s) " + dropAssignments.designatedOrdinals()
                + " of " + total + " [" + source + "]");
    }

    /**
     * HUD-tick fallback: prepares the round's designated-monster table on the
     * first tick of a new RUNNING round when the round-start hook
     * ({@link #onRoundStarted(int, int)}) has not been wired yet. The tracker
     * total is taken from {@code session.getRemainingZombies()} (the round
     * total before the first kill). Nothing is spawned on the floor here any
     * more — scheduled drops only appear when a designated monster dies.
     */
    private void maybeApplyRoundSchedule(final GameSession session) {
        ensurePatternLocked(session);
        final int round = session.getRound();
        if (round == lastScheduledRound) {
            return;
        }
        prepareRoundSchedule(session, round, Math.max(1, session.getRemainingZombies()), "hud-tick");
    }

    // ------------------------------------------------------------------
    // task-52: fixed-round drops -> designated monster -> drop on death
    // ------------------------------------------------------------------

    /**
     * Round-start hook for the fixed-round schedule. Wiring:
     * {@code ZombieManager.spawnRound} right after {@code session.beginRound}
     * succeeds and before any wave/zombie of the round spawns, with
     * {@code round.number()} and {@code round.totalZombies()}. Rolls/locks the
     * session pattern on first use, clears the previous round's assignment
     * table, clears floor drops on a boss round, and otherwise prepares the
     * new round's designated-monster table from the authoritative total.
     * Calling it for a round the HUD-tick fallback already prepared is a
     * no-op. Any failure is logged and swallowed so a cosmetic schedule can
     * never abort round setup.
     */
    public void onRoundStarted(final int round, final int totalZombies) {
        try {
            final GameSession session = host.game.currentSession();
            if (session == null || session.getPhase() != GamePhase.RUNNING
                    || session.getRound() != round) {
                return;
            }
            ensurePatternLocked(session);
            prepareRoundSchedule(session, round, totalZombies, "round-start");
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up round-start schedule failed — skipped for this round", ex);
        }
    }

    /**
     * Spawn hook for the designated-monster table. Wiring:
     * {@code ZombieManager.spawnZombieAt}, once per successfully tracked spawn
     * (just before {@code return living;}), in spawn order, with the entity
     * UUID and the current round. Counts the round's tracked spawns (split
     * children / summoned monsters included, they are tracked zombies too) and
     * binds the monster whose spawn ordinal is designated to carry a scheduled
     * power-up. If the round-start hook was not called yet, the table is
     * prepared lazily from the session's current remaining count. Failures are
     * logged and swallowed.
     */
    public void onZombieSpawned(final UUID entityId, final int round) {
        try {
            if (entityId == null) {
                return;
            }
            final GameSession session = host.game.currentSession();
            if (session == null || session.getPhase() != GamePhase.RUNNING
                    || session.getRound() != round) {
                return;
            }
            ensurePatternLocked(session);
            if (round != lastScheduledRound || dropAssignments.round() != round) {
                prepareRoundSchedule(session, round, Math.max(1, session.getRemainingZombies()),
                        "lazy-spawn");
            }
            if (dropAssignments.round() != round) {
                return; // boss round / no scheduled drops
            }
            final PowerUpType bound = dropAssignments.onZombieSpawned(entityId);
            if (bound != null) {
                host.plugin.getLogger().info("[powerup] round " + round + ": designated monster "
                        + entityId + " now carries " + bound.getId());
            }
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Power-up spawn assignment failed — ignored for this monster", ex);
        }
    }

    /**
     * Round-cleared cleanup. Wiring: {@code ZombieManager.onRoundCleared}
     * (after the round-clear guard accepts, before/after scheduling the next
     * round). Discards every still-undropped assignment of the round so an
     * unkilled designated monster can never drop after the round ended. Floor
     * drops are not touched here (they keep their normal lifetime / boss
     * clear).
     *
     * @return the scheduled power-ups that were discarded (never dropped)
     */
    public List<PowerUpType> onRoundCleared() {
        final List<PowerUpType> leftover = dropAssignments.onRoundCleared();
        if (!leftover.isEmpty()) {
            host.plugin.getLogger().info("[powerup] round cleared: discarded " + leftover.size()
                    + " unclaimed scheduled assignment(s) " + leftover);
        }
        return leftover;
    }

    /**
     * {@code clearZombies()} cleanup. Wiring: {@code ZombieManager.clearZombies}
     * (after the tracked map is cleared). Forgets every pending designation
     * and every bound carrier of the current round, because the removed
     * zombies can no longer drop anything.
     */
    public void onZombiesCleared() {
        final int pending = dropAssignments.pendingCount();
        final int bound = dropAssignments.boundMonsters().size();
        dropAssignments.onZombiesCleared();
        if (pending > 0 || bound > 0) {
            host.plugin.getLogger().info("[powerup] zombies cleared: discarded " + pending
                    + " scheduled assignment(s), " + bound + " bound carrier(s)");
        }
    }

    /**
     * Skip-round cleanup. Wiring: at the start of {@code ZombieManager.jumpToRound}
     * (i.e. <b>before</b> its {@code clearZombies()} + {@code spawnRound(new)}),
     * which is the path used by {@code /skipround} and {@code /zombies skip}.
     * Discards the skipped round's assignment table and resets the round
     * tracker so the destination round prepares a fresh table.
     */
    public void onRoundSkipped() {
        final int pending = dropAssignments.pendingCount();
        dropAssignments.reset();
        lastScheduledRound = -1;
        if (pending > 0) {
            host.plugin.getLogger().info("[powerup] round skipped: discarded " + pending
                    + " scheduled assignment(s)");
        }
    }

    /**
     * Removes every tracked power-up drop (dropped {@link Item} + floating
     * title) and any PDC-tagged power-up entity/item in the active world
     * (boss-round despawn; old-build {@code ItemDisplay} drops included), and
     * clears the round's designated-monster assignment table. Returns how many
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
        // task-52: clearing the floor drops also drops the designated-monster
        // assignment table (boss round, explicit clear).
        dropAssignments.reset();
        final World world = host.game.activeWorld();
        if (world != null) {
            // task-23: the primary drops are real Items; tagged ItemDisplay
            // entities from an older build are still swept for cleanup.
            removed += sweepTagged(world.getEntitiesByClass(Item.class));
            removed += sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            removed += sweepTagged(world.getEntitiesByClass(TextDisplay.class));
        }
        return removed;
    }

    /**
     * Called once per HUD tick (every 10 ticks = 0.5 s): blinks the separate
     * hover title white/theme during its last 10 s, removes drops (dropped
     * Item + title) that reached their lifetime, and runs the proximity pickup
     * sweep.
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
            if (!(entity instanceof Item drop) || !drop.isValid()) {
                removeDropTitle(state);
                iterator.remove();
                continue;
            }
            if (now >= state.expiresAtMillis) {
                drop.remove();
                removeDropTitle(state);
                iterator.remove();
                continue;
            }
            // Keep the drop on its computed resting anchor. Explosions, water
            // or another plugin can move a dropped Item even with gravity off;
            // re-asserting the anchor guarantees a power-up can never be pushed
            // back into the window after spawn.
            if (state.anchor != null && movedOffAnchor(drop, state.anchor)) {
                drop.teleport(state.anchor);
                drop.setVelocity(new Vector(0.0, 0.0, 0.0));
                final org.bukkit.entity.Entity titleEntity = Bukkit.getEntity(state.titleId);
                if (titleEntity instanceof TextDisplay titleDisplay && titleDisplay.isValid()) {
                    titleDisplay.teleport(state.anchor.clone()
                            .add(0.0, PowerUpDisplayRules.TITLE_ABOVE_ITEM, 0.0));
                }
            }
            final boolean whiteFlash = isWhiteFlashPhase(now, state.expiresAtMillis);
            if (whiteFlash != state.whiteFlash) {
                state.whiteFlash = whiteFlash;
                final org.bukkit.entity.Entity titleEntity = Bukkit.getEntity(state.titleId);
                if (titleEntity instanceof TextDisplay titleDisplay && titleDisplay.isValid()) {
                    titleDisplay.text(dropTitle(state.lang, state.type, whiteFlash));
                }
            }
        }
        checkProximityPickups();
    }

    /** True when a tracked drop is no longer at its stored resting anchor. */
    private static boolean movedOffAnchor(final Item drop, final Location anchor) {
        final Location current = drop.getLocation();
        return anchor.getWorld() == null || current.getWorld() != anchor.getWorld()
                || current.distanceSquared(anchor) > 0.01;
    }

    /**
     * Proximity pickup for the dropped power-up {@link Item}s: task-23 keeps
     * the real dropped Item entity but pins its pickup delay to the vanilla
     * "never auto-pickup" sentinel ({@link PowerUpDisplayRules#VANILLA_NEVER_PICKUP_DELAY}),
     * so the vanilla pickup loop never claims or scatters it. Each HUD tick
     * checks every participating player (not downed) against the Item's
     * position using {@link PowerUpDisplayRules#isWithinPickupRange}. On a
     * successful {@link #applyPowerUp} both the Item and its title are removed
     * and the map entry is dropped; an already-used Bonus Gold keeps the drop.
     * Because the vanilla path is disabled and the map entry/entity are
     * removed together, a drop can never be claimed twice.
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
            if (!(Bukkit.getEntity(entry.getKey()) instanceof Item drop) || !drop.isValid()) {
                continue;
            }
            final Location at = drop.getLocation();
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
            if (drop.isValid()) {
                drop.remove();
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

    /**
     * Removes tracked drops (dropped Items + floating titles) and any
     * PDC-tagged power-up entity left in loaded worlds (old-build ItemDisplay
     * drops included).
     */
    void onSessionEnd() {
        scheduleSessionId = null;
        schedulePattern = null;
        lastScheduledRound = -1;
        randomDropLimit.reset();
        // task-52: a session end / skip / clear must never leave a designated
        // monster assignment behind for the next session.
        dropAssignments.reset();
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
        // task-23: real Item drops are the primary entity; ItemDisplay is swept
        // as the old-build legacy entity; TextDisplay is the floating title.
        for (final World world : Bukkit.getWorlds()) {
            sweepTagged(world.getEntitiesByClass(Item.class));
            sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            sweepTagged(world.getEntitiesByClass(TextDisplay.class));
        }
    }

    /** Startup/reload safety sweep for power-up drop entities left in loaded worlds. */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            sweepTagged(world.getEntitiesByClass(Item.class));
            sweepTagged(world.getEntitiesByClass(ItemDisplay.class));
            sweepTagged(world.getEntitiesByClass(TextDisplay.class));
        }
    }
}
