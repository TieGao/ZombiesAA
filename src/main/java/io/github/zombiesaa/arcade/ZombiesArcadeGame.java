package io.github.zombiesaa.arcade;

import io.github.arcadecore.api.ArcadeGame;
import io.github.arcadecore.api.GameMapOption;
import io.github.arcadecore.api.GameJoinRequest;
import io.github.arcadecore.api.JoinResult;
import io.github.arcadecore.api.LeaveLobbyResult;
import io.github.arcadecore.api.PartySnapshot;
import io.github.arcadecore.api.PlayerLease;
import io.github.arcadecore.api.ReconnectDecision;
import io.github.arcadecore.api.RejoinResult;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.HealthRegenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * ArcadeCore game registration for ZombiesAA.
 *
 * <p>Core owns the shared lobby, party, global join/quit routing, baseline
 * snapshots and session leases. This adapter only translates Core's
 * matchmaking request into ZombiesAA's existing single-session start path and
 * routes leased disconnects back to the game runtime. Matchmaking validation
 * (map, party size, world, single active session, permissions and lease
 * acquisition) stays in ZombiesAA.</p>
 */
public final class ZombiesArcadeGame implements ArcadeGame {
    /**
     * Hypixel Arcade map-menu order captured in
     * {@code map selection menu_slots_2026-12-17_21-50-05-155.json}. With Core's
     * 4-map layout these land on slots 19 / 21 / 23 / 25 respectively.
     */
    private static final List<String> HYPIXEL_MAP_ORDER = List.of("deadend", "badblood", "aa", "prison");

    // Exact base64 textures profile values from the 26.2 client map-menu capture.
    private static final String BB_HEAD_TEXTURE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOThiN2NhM2M3ZDMxNGE2MWFiZWQ4ZmMxOGQ3OTdmYzMwYjZlZmM4NDQ1NDI1YzRlMjUwOTk3ZTUyZTZjYiJ9fX0=";
    private static final String AA_HEAD_TEXTURE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODgzMTYyZWQxNTI2YjJmNjIzNDdlZmI0Mzc0OGRkNGQ4NmRlYzhiYWE2ZWZhOTg2ODc4ZTg3ZDJlMmM2In19fQ==";
    private static final String PR_HEAD_TEXTURE =
            "ewogICJ0aW1lc3RhbXAiIDogMTcwMjg0MDQzNjQ4MCwKICAicHJvZmlsZUlkIiA6ICI4NDIzMzM5MTYwMjY0NjBiOWQ1MGFjZWU3MThiMjkxNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJmaXJlc2xpbmdlciIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9lYzU2MmYyZjRmMDg5YzBiM2FkMWNiMDhiNWYzODU0OTkyMDdmMmQ3YmIxNDM2MGI0NzA4ZjZkYzhjOTQzNzA3IgogICAgfQogIH0KfQ==";

    private final GameManager gameManager;
    private final Logger logger;

    public ZombiesArcadeGame(final GameManager gameManager, final Logger logger) {
        this.gameManager = gameManager;
        this.logger = logger;
    }

    @Override
    public String id() {
        return ArcadeLeaseService.GAME_ID;
    }

    @Override
    public Component displayName() {
        return Component.text("Zombies");
    }

    @Override
    public boolean available() {
        return gameManager.isArcadeAvailable();
    }

    @Override
    public JoinResult requestJoin(final GameJoinRequest request) {
        final Player requester = Bukkit.getPlayer(request.requesterId());
        if (requester == null || !requester.isOnline()) {
            return JoinResult.rejected(Component.text(
                    "The requesting player is no longer online.",
                    NamedTextColor.RED));
        }
        final PartySnapshot party = request.party();
        if (party.inParty() && !party.leaderId().equals(request.requesterId())) {
            return reject(requester,
                    "Only the party leader can start Zombies.",
                    "只有队长可以开始 Zombies 对局。");
        }
        for (final UUID member : party.members()) {
            final Player online = Bukkit.getPlayer(member);
            if (online == null || !online.isOnline()) {
                return reject(requester,
                        "Party member is offline: {0}",
                        "队伍成员不在线：{0}", member);
            }
            if (!online.hasPermission("zombies.play")) {
                return reject(requester,
                        "{0} does not have permission to play Zombies.",
                        "{0} 没有权限游玩 Zombies。", online.getName());
            }
        }
        String mapKey = "aa";
        if (!request.args().isEmpty()) {
            final String first = request.args().get(0);
            if (first != null && !first.isBlank()) {
                mapKey = first.trim().toLowerCase(Locale.ROOT);
            }
        }
        // The shared start path validates map/world/capacity/single-session
        // state, spawns optional companions, acquires the atomic Core lease and
        // sends the localized result message back through Core.
        return gameManager.startGame(requester, mapKey, new ArrayList<>(party.members()));
    }

    /**
     * Map catalog for ArcadeCore's 54-slot map-selection chest (opened when a
     * player right/left-clicks the Zombies lobby NPC without fixed NPC args).
     * The menu only chooses the map; matchmaking/start validation stays in
     * {@link #requestJoin(GameJoinRequest)} / {@code GameManager.startGame}.
     */
    @Override
    public List<GameMapOption> mapOptions(final Player viewer) {
        final Map<String, MapDefinition> loaded = gameManager.maps();
        final Map<String, MapDefinition> ordered = new LinkedHashMap<>();
        for (final String id : HYPIXEL_MAP_ORDER) {
            final MapDefinition definition = loaded.get(id);
            if (definition != null) {
                ordered.put(id, definition);
            }
        }
        for (final Map.Entry<String, MapDefinition> entry : loaded.entrySet()) {
            ordered.putIfAbsent(entry.getKey(), entry.getValue());
        }

        final String lang = LocalizedText.lang(viewer);
        final boolean zh = TextLang.isChinese(lang);
        final GameSession active = gameManager.session();
        final boolean sessionActive = active != null;
        final String activeMapLabel = sessionActive && gameManager.activeMap() != null
                ? gameManager.activeMap().displayName() : (sessionActive ? active.getMapId() : "");

        final List<GameMapOption> result = new ArrayList<>(ordered.size());
        for (final MapDefinition definition : ordered.values()) {
            final String id = definition.id().toLowerCase(Locale.ROOT);
            final Material icon = iconFor(id);
            final String texture = textureFor(id);
            final List<Component> lore = new ArrayList<>();
            for (final String line : descriptionLines(id, zh)) {
                lore.add(Component.text(line, NamedTextColor.GRAY));
            }
            lore.add(Component.text("最大人数 ", NamedTextColor.GRAY)
                    .append(Component.text(definition.maxPlayers(), NamedTextColor.WHITE)));
            if (sessionActive) {
                lore.add(Component.text(TextLang.pick(lang, "Running: ", "进行中："), NamedTextColor.GRAY)
                        .append(Component.text(activeMapLabel, NamedTextColor.WHITE))
                        .append(Component.text(" R" + active.getDisplayRound(), NamedTextColor.GRAY)));
            }

            final boolean worldLoaded = Bukkit.getWorld(definition.world()) != null;
            final boolean hasSpawns = !definition.spawnPoints().isEmpty();
            final boolean permitted = viewer != null && viewer.hasPermission("zombies.play");
            final boolean available = permitted && !sessionActive && worldLoaded && hasSpawns;
            final Component reason;
            if (!permitted) {
                reason = Component.text(TextLang.pick(lang,
                        "You do not have permission to play Zombies", "你没有游玩 Zombies 的权限"),
                        NamedTextColor.RED);
            } else if (sessionActive) {
                reason = Component.text(TextLang.pick(lang,
                        "A game is already in progress", "当前已有对局进行中，请稍后再试"),
                        NamedTextColor.RED);
            } else if (!worldLoaded) {
                reason = Component.text(TextLang.pick(lang,
                        "Map world is not loaded", "地图世界未加载"),
                        NamedTextColor.RED);
            } else if (!hasSpawns) {
                reason = Component.text(TextLang.pick(lang,
                        "No zombie spawn points configured", "该地图尚未配置僵尸出生点"),
                        NamedTextColor.RED);
            } else {
                reason = null;
            }
            result.add(new GameMapOption(definition.id(),
                    Component.text(definition.displayName(), NamedTextColor.GREEN),
                    icon, texture, lore, available, reason, List.of(definition.id())));
        }
        return List.copyOf(result);
    }

    private static Material iconFor(final String id) {
        return switch (id) {
            case "deadend" -> Material.ZOMBIE_HEAD;
            case "badblood", "aa", "prison" -> Material.PLAYER_HEAD;
            default -> Material.PAPER;
        };
    }

    private static String textureFor(final String id) {
        return switch (id) {
            case "badblood" -> BB_HEAD_TEXTURE;
            case "aa" -> AA_HEAD_TEXTURE;
            case "prison" -> PR_HEAD_TEXTURE;
            default -> null;
        };
    }

    /** Captured Hypixel English descriptions (line breaks from capture) and Chinese renderings. */
    private static List<String> descriptionLines(final String id, final boolean zh) {
        return switch (id) {
            case "deadend" -> zh
                    ? List.of("最初始的僵尸地图：被困在城市中央，", "穿越高楼街区，迎战成群亡灵！")
                    : List.of("The original Zombies map. Stranded in", "the middle of a city, make your way",
                            "through the high rises to battle the", "undead!");
            case "badblood" -> zh
                    ? List.of("飞机坠毁在华丽庄园的庭院里，", "一边抵御丧尸，一边揭开庄园深藏的秘密！")
                    : List.of("After crashing into the courtyard of", "a beautiful mansion, fend off zombies",
                            "as you uncover the secrets hidden", "within!");
            case "aa" -> zh
                    ? List.of("外星僵尸入侵了外星主题公园！", "与外星生物战斗，拯救这座乐园免于毁灭。")
                    : List.of("Extraterrestrial Zombies have", "attacked! Battle alien creatures and",
                            "save the theme park from", "destruction.");
            case "prison" -> zh
                    ? List.of("亡灵的牢房已经打开！", "自救求生，从这座监狱中逃出去！")
                    : List.of("The cells of the undead have been", "opened! Save yourselves and",
                            "escape from the Prison!");
            default -> List.of("Zombies map");
        };
    }

    @Override
    public void onPlayerQuit(final UUID playerId, final PlayerLease lease) {
        gameManager.handleArcadePlayerQuit(playerId, lease);
    }

    /**
     * Core has already restored any pending lobby snapshot and applied lobby
     * presentation before calling this. Strip ZombiesAA's own infinite
     * effects when they were captured by an older, polluted baseline snapshot
     * so they cannot stay on a lobby player or enter the next match baseline.
     */
    @Override
    public void onLobbyJoin(final Player player) {
        HealthRegenManager.clearStaleGameEffects(player);
    }

    @Override
    public ReconnectDecision onPlayerReconnect(final Player player, final PlayerLease lease) {
        // ZombiesAA's existing /rejoin flow is manual: a mid-game quitter is
        // released from the lease, Core restores their lobby baseline on the
        // next join, and /rejoin acquires a fresh lease under the same ticket.
        // If a lease somehow survives a reconnect, let Core abandon it safely.
        logger.info("[zombies] Reconnect with an existing lease for " + player.getName()
                + " (" + lease.state() + "); abandoning the lease so the player can use /rejoin.");
        return ReconnectDecision.ABANDON;
    }

    /**
     * Unified return-to-lobby hook used by ArcadeCore's /lobby, /zoo and /hub.
     * Delegates to ZombiesAA's existing /zleave pipeline so every cleanup
     * step runs: preparation/return-bed handling, loadout + rejoin snapshot
     * save, quit marking, HUD/boss-bar/tab-name cleanup, zero-human session
     * cleanup, stale-effect stripping and the Core lease release (which
     * restores the lobby baseline and returns the player to the lobby).
     */
    @Override
    public LeaveLobbyResult leaveToLobby(final Player player, final PlayerLease lease) {
        if (player == null || !player.isOnline()) {
            return LeaveLobbyResult.REFUSED;
        }
        final boolean left = gameManager.leaveGame(player, null);
        // leaveGame covers every ZombiesAA state and releases the Core lease;
        // if it declined because the player is not in an active game and the
        // lease is still present, let Core's expected-value safety net run.
        if (!left && gameManager.arcadeApi().leases().leaseOf(player.getUniqueId()).isPresent()) {
            return LeaveLobbyResult.UNSUPPORTED;
        }
        return LeaveLobbyResult.HANDLED;
    }

    /**
     * Unified /rejoin hook: delegates to ZombiesAA's in-game rejoin flow, which
     * re-acquires a fresh lease, restores the saved loadout/perks and returns
     * false (after sending its own localized reason) when the player cannot
     * rejoin the current session.
     */
    @Override
    public RejoinResult requestRejoin(final Player player) {
        if (player == null || !player.isOnline()) {
            return RejoinResult.notEligible();
        }
        final GameSession session = gameManager.session();
        if (session == null || session.getPlayer(player.getUniqueId()) == null) {
            return RejoinResult.notEligible();
        }
        return gameManager.rejoin(player) ? RejoinResult.rejoined() : RejoinResult.rejected();
    }

    private static JoinResult reject(final Player requester, final String en, final String zh,
                                     final Object... args) {
        final String lang = LocalizedText.lang(requester);
        final String text = args.length == 0
                ? TextLang.pick(lang, en, zh)
                : TextLang.fmt(lang, en, zh, args);
        return JoinResult.rejected(Component.text(text, NamedTextColor.RED));
    }
}
