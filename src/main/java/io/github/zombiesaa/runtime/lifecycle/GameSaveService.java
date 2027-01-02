package io.github.zombiesaa.runtime.lifecycle;
import io.github.arcadecore.api.LeaseAcquireResult;
import io.github.arcadecore.api.LeaseState;

import io.github.zombiesaa.api.CompanionStartRequest;
import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameRuleSet;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.GameViewImpl;
import io.github.zombiesaa.runtime.HealthRegenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import static io.github.zombiesaa.runtime.GameManager.reply;
import static io.github.zombiesaa.runtime.GameManager.replyf;

/**
 * Persistent pause/continue save manager ({@code /zb pause} &amp; {@code /zb continue}).
 *
 * <p>Serializes the entire active {@link GameSession} (map, round, elapsed time,
 * difficulty, gameplay options, opened doors, power switch, lucky-chest uses,
 * active timed power-ups, and every participant's gold, kills, stats, armor,
 * perks, skills, weapon ammo, hotbar loadout, HP, and position) to
 * {@code plugins/ZombiesAA/paused-session.yml} so the game can be resumed cleanly
 * even after a full server restart.</p>
 */
final class GameSaveService {
    private static final String LEGACY_SAVE_FILE_NAME = "paused-session.yml";
    private static final String SAVES_DIR_NAME = "saves";
    private static final DateTimeFormatter AUTO_NAME_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

    private final GameManager host;
    private final GameLifecycleState state;
    private final GameJoinService joins;
    private final GameRoundService rounds;
    private final GameSessionService sessionService;

    GameSaveService(final GameManager host, final GameLifecycleState state,
                    final GameJoinService joins, final GameRoundService rounds,
                    final GameSessionService sessionService) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.joins = java.util.Objects.requireNonNull(joins, "joins");
        this.rounds = java.util.Objects.requireNonNull(rounds, "rounds");
        this.sessionService = java.util.Objects.requireNonNull(sessionService, "sessionService");
    }

    private File savesDir() {
        return new File(state.plugin().getDataFolder(), SAVES_DIR_NAME);
    }

    private File legacySaveFile() {
        return new File(state.plugin().getDataFolder(), LEGACY_SAVE_FILE_NAME);
    }

    private static String sanitizeSaveName(final String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(".yml")) {
            trimmed = trimmed.substring(0, trimmed.length() - 4);
        }
        final StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            final char c = trimmed.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Lists all saved session names (newest first), including legacy paused-session if present. */
    List<String> listSaveNames() {
        final List<File> files = collectSaveFilesSorted();
        final List<String> names = new ArrayList<>(files.size());
        for (final File f : files) {
            names.add(stripYml(f.getName()));
        }
        return names;
    }

    private List<File> collectSaveFilesSorted() {
        final List<File> out = new ArrayList<>();
        final File dir = savesDir();
        if (dir.isDirectory()) {
            final File[] listed = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
            if (listed != null) {
                out.addAll(Arrays.asList(listed));
            }
        }
        final File legacy = legacySaveFile();
        if (legacy.isFile()) {
            out.add(legacy);
        }
        out.sort(Comparator.comparingLong(File::lastModified).reversed());
        return out;
    }

    private static String stripYml(final String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(".yml")
                ? fileName.substring(0, fileName.length() - 4)
                : fileName;
    }

    private File resolveSaveFile(final String requestedName) {
        final List<File> all = collectSaveFilesSorted();
        if (requestedName == null || requestedName.isBlank()) {
            return all.isEmpty() ? null : all.get(0);
        }
        final String clean = sanitizeSaveName(requestedName);
        if (clean.isEmpty()) {
            return null;
        }
        for (final File f : all) {
            if (stripYml(f.getName()).equalsIgnoreCase(clean)) {
                return f;
            }
        }
        return null;
    }

    boolean purgeSaves(final CommandSender sender, final String targetArg) {
        final List<File> all = collectSaveFilesSorted();
        if (targetArg == null || targetArg.isBlank()) {
            if (all.isEmpty()) {
                reply(sender, NamedTextColor.YELLOW,
                        "No saved sessions found.", "当前没有任何已保存的对局存档。");
                return true;
            }
            replyf(sender, NamedTextColor.GOLD,
                    "Saved sessions ({0}) — use /zb purge <name|all> to delete:",
                    "已保存的对局存档（{0} 个）—— 使用 /zb purge <存档名|all> 删除：", all.size());
            for (final File f : all) {
                final YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                final String name = stripYml(f.getName());
                final String mapId = cfg.getString("mapId", "?");
                final int round = cfg.getInt("round", 0);
                replyf(sender, NamedTextColor.GRAY,
                        " - {0} (map={1}, round={2})",
                        " - {0}（地图={1}，第 {2} 回合）", name, mapId, round);
            }
            return true;
        }
        final String trimmed = targetArg.trim();
        if (trimmed.equalsIgnoreCase("all") || trimmed.equals("*")) {
            if (all.isEmpty()) {
                reply(sender, NamedTextColor.YELLOW,
                        "No saved sessions to purge.", "当前没有可删除的对局存档。");
                return true;
            }
            int deleted = 0;
            for (final File f : all) {
                if (f.delete()) {
                    deleted++;
                }
            }
            replyf(sender, NamedTextColor.GREEN,
                    "Purged {0} saved session(s).", "已清除 {0} 个已保存的对局存档。", deleted);
            return true;
        }
        final File target = resolveSaveFile(trimmed);
        if (target == null || !target.isFile()) {
            replyf(sender, NamedTextColor.RED,
                    "Saved session not found: {0}", "未找到名为“{0}”的对局存档。", trimmed);
            return false;
        }
        final String name = stripYml(target.getName());
        if (!target.delete()) {
            replyf(sender, NamedTextColor.RED,
                    "Failed to delete saved session: {0}", "删除对局存档失败：{0}", name);
            return false;
        }
        replyf(sender, NamedTextColor.GREEN,
                "Deleted saved session '{0}'.", "已删除对局存档“{0}”。", name);
        return true;
    }

    boolean pauseGame(final CommandSender sender, final String requestedName) {
        final GameSession session = state.session();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            reply(sender, NamedTextColor.RED,
                    "No running game to pause.", "当前没有进行中的对局可暂停。");
            return false;
        }
        final long now = System.currentTimeMillis();
        final String saveName;
        if (requestedName != null && !requestedName.isBlank()) {
            saveName = sanitizeSaveName(requestedName);
            if (saveName.isEmpty()) {
                reply(sender, NamedTextColor.RED,
                        "Invalid save name. Use letters, digits, '-' or '_'.",
                        "存档名无效，请仅使用字母、数字、'-' 或 '_'。");
                return false;
            }
        } else {
            saveName = session.getMapId() + "-r" + session.getDisplayRound()
                    + "-" + AUTO_NAME_FORMAT.format(Instant.ofEpochMilli(now));
        }
        final YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("version", 2);
        cfg.set("saveName", saveName);
        cfg.set("savedAtMillis", now);
        cfg.set("mapId", session.getMapId());
        cfg.set("round", session.getRound());
        cfg.set("globalLuckyChestLuck", session.getGlobalLuckyChestLuck());
        final long elapsed = session.getStartedAtMillis() > 0L
                ? Math.max(0L, now - session.getStartedAtMillis()) : 0L;
        cfg.set("elapsedMillis", elapsed);
        final long roundsStartedAt = state.roundsClockStartedAtMillis();
        if (roundsStartedAt > 0L) {
            cfg.set("roundsElapsedMillis", Math.max(0L, now - roundsStartedAt));
        }
        cfg.set("difficulty", session.getDifficulty().getId());
        cfg.set("goldMultiplierPercent", session.getGoldMultiplierPercent());
        cfg.set("powerOn", session.isPowerOn());
        cfg.set("bonusGoldUsed", session.hasUsedBonusGold());
        cfg.set("dragonsWrathUses", session.getDragonsWrathUses());
        cfg.set("openedDoors", new ArrayList<>(session.getOpenedDoors()));

        for (final Map.Entry<String, Integer> entry : session.getWindowBrokenBoardsSnapshot().entrySet()) {
            if (entry.getValue() != null && entry.getValue() > 0) {
                cfg.set("windowBrokenBoards." + entry.getKey(), entry.getValue());
            }
        }
        for (final GameplayOption opt : GameplayOption.values()) {
            cfg.set("gameplayOptions." + opt.getId(), session.getGameplayOptions().isEnabled(opt));
        }
        for (final Map.Entry<String, Integer> entry : session.getLuckyChestUsesSnapshot().entrySet()) {
            cfg.set("luckyChestUses." + entry.getKey(), entry.getValue());
        }
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long rem = session.getPowerUpRemainingMillis(type, now);
            if (rem > 0L) {
                cfg.set("activePowerUps." + type.getId(), rem);
            }
        }

        int idx = 0;
        for (final GamePlayer gp : session.getPlayers()) {
            final String pKey = "players.p" + (idx++);
            cfg.set(pKey + ".uuid", gp.getUuid().toString());
            cfg.set(pKey + ".name", gp.getName());
            cfg.set(pKey + ".companion", host.companionBridge().isCompanion(gp.getUuid()));
            cfg.set(pKey + ".downed", gp.isDowned());
            cfg.set(pKey + ".dead", gp.isDead());
            cfg.set(pKey + ".quit", gp.isQuit());
            cfg.set(pKey + ".gold", gp.getGold());
            cfg.set(pKey + ".kills", gp.getKills());
            cfg.set(pKey + ".knockedDown", gp.getKnockedDownCount());
            cfg.set(pKey + ".deaths", gp.getDeathCount());
            cfg.set(pKey + ".revived", gp.getRevivedPlayersCount());
            cfg.set(pKey + ".doorsOpened", gp.getDoorsOpenedCount());
            cfg.set(pKey + ".shotsFired", gp.getShotsFiredCount());
            cfg.set(pKey + ".shotsHit", gp.getShotsHitCount());
            cfg.set(pKey + ".headshots", gp.getHeadshotCount());
            cfg.set(pKey + ".armorTier", gp.getArmorTier() == null ? "" : gp.getArmorTier().getId());
            final List<String> perkIds = new ArrayList<>();
            for (final PerkType perk : gp.getPerks()) {
                perkIds.add(perk.getId());
            }
            cfg.set(pKey + ".perks", perkIds);
            cfg.set(pKey + ".extraHealthTier", gp.getExtraHealthTier());
            cfg.set(pKey + ".ultimatePerkTier", gp.getUltimatePerkTier());
            if (gp.getHiddenPerk() != null) {
                cfg.set(pKey + ".hiddenPerk", gp.getHiddenPerk().getId());
            }
            cfg.set(pKey + ".skill", gp.getSkill() == null ? "" : gp.getSkill().getId());
            cfg.set(pKey + ".skillCooldownMillis", gp.getSkillCooldownRemainingMillis(now));
            for (final WeaponFamily family : WeaponFamily.values()) {
                final long remaining = gp.getSpecialCooldownRemainingMillis(family, now);
                if (remaining > 0L) {
                    cfg.set(pKey + ".specialCooldowns." + family.getId(), remaining);
                }
            }
            cfg.set(pKey + ".infiniteAmmo", gp.isInfiniteAmmoMode());
            cfg.set(pKey + ".firearmNoCooldown", gp.isFirearmNoCooldownMode());
            cfg.set(pKey + ".skillNoCooldown", gp.isSkillNoCooldownMode());

            for (final WeaponState ws : gp.getOwnedWeaponStates()) {
                if (ws.getType().isMelee() && ws.getOverclockLevel() <= 0) {
                    continue;
                }
                final String wKey = pKey + ".weapons." + ws.getType().getId();
                cfg.set(wKey + ".mag", ws.getAmmoInMagazine());
                cfg.set(wKey + ".reserve", ws.getReserveAmmo());
                if (ws.getOverclockLevel() > 0) {
                    cfg.set(wKey + ".overclock", ws.getOverclockLevel());
                }
            }

            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                cfg.set(pKey + ".health", online.getHealth());
                cfg.set(pKey + ".heldSlot", online.getInventory().getHeldItemSlot());
                final Location loc = online.getLocation();
                if (loc.getWorld() != null && loc.getWorld().equals(state.activeWorld())) {
                    cfg.set(pKey + ".location.x", loc.getX());
                    cfg.set(pKey + ".location.y", loc.getY());
                    cfg.set(pKey + ".location.z", loc.getZ());
                    cfg.set(pKey + ".location.yaw", loc.getYaw());
                    cfg.set(pKey + ".location.pitch", loc.getPitch());
                }
                for (int slot = 0; slot < 9; slot++) {
                    final ItemStack item = online.getInventory().getItem(slot);
                    if (item == null || item.getType().isAir()) {
                        continue;
                    }
                    final WeaponType weapon = state.weaponItems().weaponOf(item);
                    if (weapon != null) {
                        gp.rememberWeaponForm(weapon);
                        cfg.set(pKey + ".hotbar.s" + slot, "weapon:" + weapon.getId());
                        continue;
                    }
                    final SkillType skill = state.skillItems().skillOf(item);
                    if (skill != null) {
                        cfg.set(pKey + ".hotbar.s" + slot, "skill:" + skill.getId());
                    }
                }
            }
            // Save after the live hotbar scan has remembered every carried form.
            for (final Map.Entry<WeaponFamily, WeaponType> entry : gp.getWeaponFormMemory().entrySet()) {
                cfg.set(pKey + ".weaponForms." + entry.getKey().getId(), entry.getValue().getId());
            }
        }

        final File dir = savesDir();
        if (!dir.exists()) {
            dir.mkdirs();
        }
        final File file = new File(dir, saveName + ".yml");
        try {
            cfg.save(file);
        } catch (final IOException ex) {
            state.plugin().getLogger().log(Level.SEVERE, "Failed to save paused ZombiesAA session", ex);
            reply(sender, NamedTextColor.RED,
                    "Failed to save paused game (see server log).",
                    "保存暂停对局失败（请查看服务器日志）。");
            return false;
        }

        final int savedDisplayRound = session.getDisplayRound();
        final String savedMap = session.getMapId();
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "Game paused and saved as '{0}' (map {1}, round {2}). Use /zb continue {0} to resume!",
                "对局已暂停并保存为“{0}”（地图 {1}，第 {2} 回合）。随时可使用 /zb continue {0} 恢复！",
                saveName, savedMap, savedDisplayRound), NamedTextColor.GOLD));
        replyf(sender, NamedTextColor.GREEN,
                "Saved paused session '{0}' (round {1}). /zb start or /zb stop will NOT delete it; use /zb purge to remove saves.",
                "已保存暂停存档“{0}”（第 {1} 回合）。/zb start 或 /zb stop 不会清空存档；如需删除请用 /zb purge。",
                saveName, savedDisplayRound);
        sessionService.cleanupSession("paused");
        return true;
    }

    boolean continueGame(final CommandSender sender, final String requestedName) {
        if (state.session() != null) {
            replyf(sender, NamedTextColor.RED,
                    "A game is already running ({0}, round {1}). Use /zb stop or /zb pause first.",
                    "已有对局正在进行（{0}，第 {1} 回合）。请先使用 /zb stop 或 /zb pause。",
                    state.session().getMapId(), state.session().getDisplayRound());
            return false;
        }
        final File file = resolveSaveFile(requestedName);
        if (file == null || !file.isFile()) {
            if (requestedName != null && !requestedName.isBlank()) {
                replyf(sender, NamedTextColor.RED,
                        "Saved session not found: {0}. Use /zb purge to list available saves.",
                        "未找到名为“{0}”的存档。可使用 /zb purge 查看所有可用存档。", requestedName);
            } else {
                reply(sender, NamedTextColor.RED,
                        "No paused game save found. Use /zb pause [name] during a game first.",
                        "未找到暂停的对局存档。请先在对局中使用 /zb pause [存档名]。");
            }
            return false;
        }
        final String loadedSaveName = stripYml(file.getName());
        final YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        final String mapId = cfg.getString("mapId", "").trim().toLowerCase(Locale.ROOT);
        final MapDefinition definition = state.maps().get(mapId);
        if (definition == null) {
            replyf(sender, NamedTextColor.RED,
                    "Saved map '{0}' is not loaded.", "存档地图“{0}”未加载。", mapId);
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            replyf(sender, NamedTextColor.RED,
                    "Saved map world '{0}' is not loaded.", "存档地图世界“{0}”未加载。", definition.world());
            return false;
        }

        // Parse saved player entries
        final List<SavedPlayer> savedPlayers = new ArrayList<>();
        final ConfigurationSection playersSec = cfg.getConfigurationSection("players");
        if (playersSec != null) {
            for (final String key : playersSec.getKeys(false)) {
                final ConfigurationSection ps = playersSec.getConfigurationSection(key);
                if (ps != null) {
                    savedPlayers.add(SavedPlayer.fromSection(ps));
                }
            }
        }

        // Gather online saved human participants and ONLY explicitly saved companions!
        // Offline humans are NEVER misclassified as companions; unrelated spectator admins are
        // NOT forcibly pulled in unless no saved human participant is online.
        final List<Player> players = new ArrayList<>();
        final Set<UUID> seen = new LinkedHashSet<>();
        final List<String> savedCompanionNames = new ArrayList<>();
        final List<String> skippedOfflineHumans = new ArrayList<>();
        for (final SavedPlayer sp : savedPlayers) {
            if (sp.companion) {
                if (sp.name != null && !sp.name.isBlank()) {
                    savedCompanionNames.add(sp.name);
                }
                continue;
            }
            Player online = sp.uuid != null ? Bukkit.getPlayer(sp.uuid) : null;
            if (online == null && sp.name != null && !sp.name.isBlank()) {
                online = Bukkit.getPlayerExact(sp.name);
            }
            if (online != null && online.isOnline() && seen.add(online.getUniqueId())) {
                players.add(online);
            } else if (sp.name != null && !sp.name.isBlank()) {
                skippedOfflineHumans.add(sp.name);
            }
        }
        if (players.isEmpty() && sender instanceof final Player senderPlayer && senderPlayer.isOnline()
                && seen.add(senderPlayer.getUniqueId())) {
            players.add(senderPlayer);
        }
        if (players.isEmpty()) {
            for (final Player online : Bukkit.getOnlinePlayers()) {
                if (players.size() >= definition.maxPlayers()) {
                    break;
                }
                if (seen.add(online.getUniqueId())) {
                    players.add(online);
                }
            }
        }
        if (players.isEmpty()) {
            reply(sender, NamedTextColor.RED,
                    "No online players available to resume the game.",
                    "当前没有在线玩家可用于恢复对局。");
            return false;
        }

        final Difficulty previousWorldDifficulty = world.getDifficulty();
        final SpawnPos spawnPos = definition.spawn();
        final Location spawn = new Location(world, spawnPos.x(), spawnPos.y(), spawnPos.z(),
                spawnPos.yaw(), spawnPos.pitch());

        // Spawn ONLY the explicitly saved AI companions (explicitCompanionRestore=true guarantees
        // 0-companion saves never inject extra companions from config.yml!).
        final List<Player> companions = host.companionBridge().provideCompanions(
                new CompanionStartRequest(sender, mapId, definition.maxPlayers(), spawn.clone(),
                        List.copyOf(players), savedCompanionNames, true));
        for (final Player companion : companions) {
            if (seen.add(companion.getUniqueId())) {
                players.add(companion);
            }
        }
        if (players.size() > definition.maxPlayers()) {
            replyf(sender, NamedTextColor.RED,
                    "Too many players (including companions): {0} > max {1}.",
                    "玩家过多（含陪玩）：{0} > 上限 {1}。", players.size(), definition.maxPlayers());
            host.companionBridge().notifySessionEnded(null);
            return false;
        }

        // Parse difficulty & gameplay options
        final GameDifficulty difficulty = parseDifficulty(cfg.getString("difficulty", "normal"));
        GameplayOptions options = GameRuleSet.defaults().options();
        final ConfigurationSection optSec = cfg.getConfigurationSection("gameplayOptions");
        if (optSec != null) {
            for (final GameplayOption opt : GameplayOption.values()) {
                if (optSec.contains(opt.getId())) {
                    options = options.with(opt, optSec.getBoolean(opt.getId()));
                }
            }
        }
        final GameRuleSet ruleSet = new GameRuleSet(difficulty, options);

        final int savedRound = Math.max(1, cfg.getInt("round", 1));
        final long elapsedMillis = Math.max(0L, cfg.getLong("elapsedMillis", 0L));
        final long roundsElapsedMillis = Math.max(0L, cfg.getLong("roundsElapsedMillis", 0L));
        final long goldMultiplier = cfg.getLong("goldMultiplierPercent", 100L);
        final boolean powerOn = cfg.getBoolean("powerOn", false);
        final boolean bonusGoldUsed = cfg.getBoolean("bonusGoldUsed", false);
        final int dragonsWrathUses = cfg.getInt("dragonsWrathUses", 0);
        final List<String> openedDoors = cfg.getStringList("openedDoors");

        final Map<String, Integer> windowBroken = new LinkedHashMap<>();
        final ConfigurationSection winSec = cfg.getConfigurationSection("windowBrokenBoards");
        if (winSec != null) {
            for (final String wId : winSec.getKeys(false)) {
                final int count = winSec.getInt(wId, 0);
                if (count > 0) {
                    windowBroken.put(wId, count);
                }
            }
        }

        final Map<String, Integer> luckyUses = new LinkedHashMap<>();
        final ConfigurationSection luckySec = cfg.getConfigurationSection("luckyChestUses");
        if (luckySec != null) {
            for (final String k : luckySec.getKeys(false)) {
                luckyUses.put(k, luckySec.getInt(k, 0));
            }
        }
        final Map<PowerUpType, Long> powerUpRem = new LinkedHashMap<>();
        final ConfigurationSection puSec = cfg.getConfigurationSection("activePowerUps");
        if (puSec != null) {
            for (final String k : puSec.getKeys(false)) {
                final PowerUpType type = parsePowerUp(k);
                final long rem = puSec.getLong(k, 0L);
                if (type != null && type.isTimed() && rem > 0L) {
                    powerUpRem.put(type, rem);
                }
            }
        }

        joins.setParty(sender instanceof Player hostPlayer
                && players.stream().anyMatch(c -> c.getUniqueId().equals(hostPlayer.getUniqueId()))
                ? hostPlayer.getUniqueId() : null, players.size());
        sessionService.readTimingConfig();
        joins.clearRejoinInventories();

        try {
            world.getChunkAt(spawn);
            for (final SpawnPointDefinition point : definition.spawnPoints()) {
                world.getChunkAt(new Location(world, point.x(), point.y(), point.z()));
            }
            // Never capture a polluted baseline into the snapshot: strip any
            // stale AA infinite effects before Core captures the lobby state.
            for (final Player player : players) {
                HealthRegenManager.clearStaleGameEffects(player);
            }
            host.arcadeLeases().beginNewTicket();
            final LeaseAcquireResult acquired = host.arcadeLeases().acquireParticipants(
                    players.stream().map(Player::getUniqueId).toList(), LeaseState.PREPARING);
            if (!acquired.success()) {
                final String message = host.arcadeLeases()
                        .describeFailure(acquired, LocalizedText.lang(sender));
                host.arcadeLeases().releaseAll();
                host.companionBridge().notifySessionEnded(null);
                sender.sendMessage(Component.text(message, NamedTextColor.RED));
                return false;
            }
            final List<GamePlayer> corePlayers = new ArrayList<>();
            for (final Player player : players) {
                host.preparePlayer(player, spawn);
                corePlayers.add(new GamePlayer(player.getUniqueId(), player.getName()));
            }

            state.setActiveMap(definition);
            state.setActiveWorld(world);
            host.restoreDoorBlocks();
            state.setActiveSpawn(spawn.clone());

            final GameSession session = new GameSession(mapId, corePlayers, ruleSet);
            final long now = System.currentTimeMillis();
            session.markRunning();
            session.restoreSavedState(now - elapsedMillis, goldMultiplier, powerOn, bonusGoldUsed,
                    dragonsWrathUses, openedDoors, windowBroken, luckyUses, powerUpRem, now);
            session.setGlobalLuckyChestLuck(cfg.getInt("globalLuckyChestLuck", 0));
            state.setSession(session);
            sessionService.setWorldDifficultyBeforeSession(previousWorldDifficulty);
            sessionService.applySessionWorldDifficulty();

            // Physically open all saved doors so world blocks & holograms match saved state
            for (final DoorDefinition door : definition.doors()) {
                if (session.isDoorOpen(door.id()) && door.blocks() != null) {
                    for (final BlockPos pos : door.blocks()) {
                        host.setSessionBlock(world.getBlockAt(pos.x(), pos.y(), pos.z()),
                                Material.AIR.createBlockData());
                    }
                }
            }

            state.liveWindowRuntimes().clear();
            state.nextWindowBreak().clear();
            state.burnUntil().clear();
            state.internalDamageVictims().clear();
            state.pendingArmorBypass().clear();
            state.actionBarUntil().clear();
            state.setRoundTransitionPending(false);
            host.initWindowRuntimes();
            // Restore physical broken window boards to match saved GameSession window damage
            for (final Map.Entry<String, Integer> entry : windowBroken.entrySet()) {
                final io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime rt =
                        state.liveWindowRuntimes().get(entry.getKey());
                if (rt == null) {
                    continue;
                }
                final int toBreak = Math.min(entry.getValue(), rt.positions.size());
                for (int i = 0; i < toBreak; i++) {
                    rt.broken[i] = true;
                    final BlockPos bp = rt.positions.get(i);
                    host.setSessionBlock(world.getBlockAt(bp.x(), bp.y(), bp.z()),
                            Material.AIR.createBlockData());
                }
            }
            host.cleanupArenaDecor();

            // Notify companion plugin BEFORE restoring player positions so onSessionStarted's
            // default spawn teleport does not overwrite the saved companion coordinates!
            rounds.startHudTask();
            host.companionBridge().notifySessionStarted(new GameViewImpl(host));

            // Restore every player's loadout, stats, armor, perks, skills, ammo, HP & position
            final Set<SavedPlayer> consumed = new LinkedHashSet<>();
            for (final Player player : players) {
                final GamePlayer gp = session.getPlayer(player.getUniqueId());
                if (gp == null) {
                    continue;
                }
                final SavedPlayer matched = matchSavedPlayer(player, savedPlayers, consumed);
                if (matched != null) {
                    consumed.add(matched);
                    applySavedPlayer(player, gp, matched, world, spawn, now);
                } else {
                    host.applyInGameLoadout(player);
                }
            }

            // Keep the cumulative rounds clock across pause/continue, excluding the pause downtime.
            if (roundsElapsedMillis > 0L) {
                state.setRoundsClockStartedAtMillis(Math.max(1L, now - roundsElapsedMillis));
            }
            if (!host.jumpToRound(savedRound)) {
                sessionService.abortSetup();
                replyf(sender, NamedTextColor.RED,
                        "Saved round {0} is not valid for map '{1}' ({2}); resume aborted (save preserved).",
                        "存档回合 {0} 在地图“{1}”（{2}）中无效，已取消恢复（存档已保留）。",
                        savedRound, mapId, difficulty.getId());
                return false;
            }
            if (!host.arcadeLeases().markPlaying()) {
                sessionService.abortSetup();
                reply(sender, NamedTextColor.RED,
                        "Could not restore the ArcadeCore session lease; resume aborted (save preserved).",
                        "无法恢复 ArcadeCore 会话租约，已取消继续（存档已保留）。");
                return false;
            }
            host.updateHud();

            // Saves are preserved as reusable named checkpoints; never deleted by /zb start or /zb stop.
            // Use /zb purge <name|all> to explicitly delete saved sessions.
            host.broadcast(players, lang -> Component.text(TextLang.fmt(lang,
                    "Resumed saved game '{0}' (map {1}, round {2})!",
                    "已恢复存档“{0}”（地图 {1}，第 {2} 回合）！",
                    loadedSaveName, mapId, session.getDisplayRound()), NamedTextColor.GREEN));
            if (!skippedOfflineHumans.isEmpty()) {
                replyf(sender, NamedTextColor.YELLOW,
                        "Offline players skipped: {0}. The save was kept; use /zb stop then /zb continue once they are online to include them.",
                        "以下离线玩家已跳过：{0}。存档已保留，待其上线后 /zb stop 再 /zb continue 可一并恢复。",
                        String.join(", ", skippedOfflineHumans));
            }
            return true;
        } catch (final RuntimeException ex) {
            state.plugin().getLogger().log(Level.SEVERE, "Failed to continue paused ZombiesAA session; rolling back", ex);
            sessionService.abortSetup();
            reply(sender, NamedTextColor.RED,
                    "Failed to resume paused game (see server log).",
                    "恢复暂停对局失败（请查看服务器日志）。");
            return false;
        }
    }

    private SavedPlayer matchSavedPlayer(final Player player, final List<SavedPlayer> savedPlayers,
                                         final Set<SavedPlayer> consumed) {
        for (final SavedPlayer sp : savedPlayers) {
            if (!consumed.contains(sp) && sp.uuid != null && sp.uuid.equals(player.getUniqueId())) {
                return sp;
            }
        }
        for (final SavedPlayer sp : savedPlayers) {
            if (!consumed.contains(sp) && sp.name != null && sp.name.equalsIgnoreCase(player.getName())) {
                return sp;
            }
        }
        return null;
    }

    private void applySavedPlayer(final Player player, final GamePlayer gp, final SavedPlayer sp,
                                  final World world, final Location fallbackSpawn, final long now) {
        gp.restoreSavedStats(sp.gold, sp.kills, sp.knockedDown, sp.deaths, sp.revived,
                sp.doorsOpened, sp.shotsFired, sp.shotsHit, sp.headshots);
        gp.setArmorTier(sp.armorTier);
        gp.restorePerks(sp.perks, sp.extraHealthTier, sp.ultimatePerkTier);
        if (sp.hiddenPerk != null) {
            gp.setHiddenPerk(sp.hiddenPerk);
        }
        gp.restoreWeaponFormMemory(sp.weaponForms);
        gp.setSkill(sp.skill);
        if (sp.skill != null && sp.skillCooldownMillis > 0L) {
            gp.startSkillCooldown(now, sp.skillCooldownMillis);
        }
        for (final Map.Entry<WeaponFamily, Long> entry : sp.specialCooldowns.entrySet()) {
            gp.restoreSpecialCooldown(entry.getKey(), entry.getValue(), now);
        }
        gp.setInfiniteAmmoMode(sp.infiniteAmmo);
        gp.setFirearmNoCooldownMode(sp.firearmNoCooldown);
        gp.setSkillNoCooldownMode(sp.skillNoCooldown);

        // Restore exact ammo & Overclock level for every saved weapon
        for (final Map.Entry<WeaponType, int[]> entry : sp.weaponAmmo.entrySet()) {
            final WeaponState ws = gp.getWeapon(entry.getKey());
            if (ws != null) {
                final int[] vals = entry.getValue();
                if (vals.length >= 3 && vals[2] > 0) {
                    ws.setOverclockLevel(vals[2]);
                }
                ws.restoreAmmo(vals[0], vals[1]);
            }
        }

        // Rebuild hotbar loadout cleanly using the active map's gun slot count
        final String lang = LocalizedText.lang(player);
        final int gunSlots = HotbarLayout.gunSlotCount(host.currentMapRules(), gp.hasPerk(PerkType.EXTRA_WEAPON));
        player.getInventory().clear();
        if (sp.hotbar.isEmpty()) {
            host.applyInGameLoadout(player);
        } else {
            for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot < HotbarLayout.FIRST_GUN_SLOT + gunSlots; slot++) {
                player.getInventory().setItem(slot, HotbarPlaceholders.gunSlot(slot, lang));
            }
            player.getInventory().setItem(HotbarLayout.SKILL_SLOT, HotbarPlaceholders.skillSlot(lang));
            for (final Map.Entry<Integer, String> entry : sp.hotbar.entrySet()) {
                final int slot = entry.getKey();
                final String spec = entry.getValue();
                if (slot < 0 || slot > 8 || spec == null) {
                    continue;
                }
                if (spec.startsWith("weapon:")) {
                    final WeaponType wt = parseWeapon(spec.substring("weapon:".length()));
                    if (wt != null) {
                        final WeaponState ws = gp.getWeapon(wt);
                        gp.rememberWeaponForm(wt);
                        final int oc = ws == null ? 0 : ws.getOverclockLevel();
                        player.getInventory().setItem(slot, state.weaponItems().create(wt, lang, oc));
                    }
                } else if (spec.startsWith("skill:")) {
                    final SkillType st = parseSkill(spec.substring("skill:".length()));
                    if (st != null) {
                        gp.setSkill(st);
                        player.getInventory().setItem(HotbarLayout.SKILL_SLOT, state.skillItems().create(st, lang));
                    }
                }
            }
        }
        if (sp.heldSlot >= 0 && sp.heldSlot <= 8) {
            player.getInventory().setHeldItemSlot(sp.heldSlot);
        }

        // Apply armor, perks, HP, and teleport to saved position (or keep dead/spectator if downed/dead at pause)
        if (gp.getArmorTier() != null) {
            state.m4Runtime().applyArmor(player, gp);
        }
        host.syncPerkEffects(player, gp);
        if (sp.dead || sp.downed || sp.quit) {
            // Prevent free full-HP revives via /zb pause -> /zb continue: keep DEAD until next round!
            gp.markRejoinedDead();
            player.setGameMode(org.bukkit.GameMode.SPECTATOR);
            player.teleport(sp.hasLocation
                    ? new Location(world, sp.x, sp.y, sp.z, sp.yaw, sp.pitch)
                    : fallbackSpawn);
            return;
        }
        final AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
        final double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : gp.getMaxHealth();
        if (sp.health > 0.0) {
            player.setHealth(Math.max(1.0, Math.min(maxHp, sp.health)));
        } else {
            player.setHealth(maxHp);
        }
        if (sp.hasLocation) {
            player.teleport(new Location(world, sp.x, sp.y, sp.z, sp.yaw, sp.pitch));
        } else {
            player.teleport(fallbackSpawn);
        }
    }

    private static GameDifficulty parseDifficulty(final String raw) {
        if (raw == null) {
            return GameDifficulty.NORMAL;
        }
        for (final GameDifficulty d : GameDifficulty.values()) {
            if (d.getId().equalsIgnoreCase(raw) || d.name().equalsIgnoreCase(raw)) {
                return d;
            }
        }
        return GameDifficulty.NORMAL;
    }

    private static ArmorTier parseArmor(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final ArmorTier a : ArmorTier.values()) {
            if (a.getId().equalsIgnoreCase(raw) || a.name().equalsIgnoreCase(raw)) {
                return a;
            }
        }
        return null;
    }

    private static PerkType parsePerk(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final PerkType p : PerkType.values()) {
            if (p.getId().equalsIgnoreCase(raw) || p.name().equalsIgnoreCase(raw)) {
                return p;
            }
        }
        return null;
    }

    private static SkillType parseSkill(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final SkillType s : SkillType.values()) {
            if (s.getId().equalsIgnoreCase(raw) || s.name().equalsIgnoreCase(raw)) {
                return s;
            }
        }
        return null;
    }

    private static WeaponType parseWeapon(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final WeaponType w : WeaponType.values()) {
            if (w.getId().equalsIgnoreCase(raw) || w.name().equalsIgnoreCase(raw)) {
                return w;
            }
        }
        return null;
    }

    private static WeaponFamily parseFamily(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final WeaponFamily f : WeaponFamily.values()) {
            if (f.getId().equalsIgnoreCase(raw) || f.name().equalsIgnoreCase(raw)) {
                return f;
            }
        }
        return null;
    }

    private static PowerUpType parsePowerUp(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (final PowerUpType p : PowerUpType.values()) {
            if (p.getId().equalsIgnoreCase(raw) || p.name().equalsIgnoreCase(raw)) {
                return p;
            }
        }
        return null;
    }

    private static final class SavedPlayer {
        UUID uuid;
        String name;
        boolean companion;
        boolean downed;
        boolean dead;
        boolean quit;
        long gold;
        int kills;
        int knockedDown;
        int deaths;
        int revived;
        int doorsOpened;
        int shotsFired;
        int shotsHit;
        int headshots;
        ArmorTier armorTier;
        final List<PerkType> perks = new ArrayList<>();
        int extraHealthTier;
        int ultimatePerkTier;
        PerkType hiddenPerk;
        SkillType skill;
        long skillCooldownMillis;
        final Map<WeaponFamily, Long> specialCooldowns = new LinkedHashMap<>();
        boolean infiniteAmmo;
        boolean firearmNoCooldown;
        boolean skillNoCooldown;
        double health;
        int heldSlot;
        boolean hasLocation;
        double x, y, z;
        float yaw, pitch;
        final Map<Integer, String> hotbar = new LinkedHashMap<>();
        final Map<WeaponType, int[]> weaponAmmo = new LinkedHashMap<>();
        final Map<WeaponFamily, WeaponType> weaponForms = new LinkedHashMap<>();

        static SavedPlayer fromSection(final ConfigurationSection ps) {
            final SavedPlayer sp = new SavedPlayer();
            final String uuidStr = ps.getString("uuid", "");
            if (!uuidStr.isBlank()) {
                try {
                    sp.uuid = UUID.fromString(uuidStr);
                } catch (final IllegalArgumentException ignored) {
                }
            }
            sp.name = ps.getString("name", "");
            sp.companion = ps.getBoolean("companion", false);
            sp.downed = ps.getBoolean("downed", false);
            sp.dead = ps.getBoolean("dead", false);
            sp.quit = ps.getBoolean("quit", false);
            sp.gold = ps.getLong("gold", 0L);
            sp.kills = ps.getInt("kills", 0);
            sp.knockedDown = ps.getInt("knockedDown", 0);
            sp.deaths = ps.getInt("deaths", 0);
            sp.revived = ps.getInt("revived", 0);
            sp.doorsOpened = ps.getInt("doorsOpened", 0);
            sp.shotsFired = ps.getInt("shotsFired", 0);
            sp.shotsHit = ps.getInt("shotsHit", 0);
            sp.headshots = ps.getInt("headshots", 0);
            sp.armorTier = parseArmor(ps.getString("armorTier", ""));
            for (final String pId : ps.getStringList("perks")) {
                final PerkType pt = parsePerk(pId);
                if (pt != null) {
                    sp.perks.add(pt);
                }
            }
            sp.extraHealthTier = ps.getInt("extraHealthTier", 0);
            sp.ultimatePerkTier = ps.getInt("ultimatePerkTier", 0);
            final String hpId = ps.getString("hiddenPerk", null);
            if (hpId != null && !hpId.isBlank()) {
                for (final PerkType pt : PerkType.values()) {
                    if (pt.getId().equalsIgnoreCase(hpId)) {
                        sp.hiddenPerk = pt;
                        break;
                    }
                }
            }
            sp.skill = parseSkill(ps.getString("skill", ""));
            sp.skillCooldownMillis = ps.getLong("skillCooldownMillis", 0L);
            final ConfigurationSection scSec = ps.getConfigurationSection("specialCooldowns");
            if (scSec != null) {
                for (final String fId : scSec.getKeys(false)) {
                    final WeaponFamily family = parseFamily(fId);
                    final long remaining = scSec.getLong(fId, 0L);
                    if (family != null && remaining > 0L) {
                        sp.specialCooldowns.put(family, remaining);
                    }
                }
            }
            sp.infiniteAmmo = ps.getBoolean("infiniteAmmo", false);
            sp.firearmNoCooldown = ps.getBoolean("firearmNoCooldown", false);
            sp.skillNoCooldown = ps.getBoolean("skillNoCooldown", false);
            sp.health = ps.getDouble("health", 0.0);
            sp.heldSlot = ps.getInt("heldSlot", 0);
            final ConfigurationSection locSec = ps.getConfigurationSection("location");
            if (locSec != null) {
                sp.hasLocation = true;
                sp.x = locSec.getDouble("x");
                sp.y = locSec.getDouble("y");
                sp.z = locSec.getDouble("z");
                sp.yaw = (float) locSec.getDouble("yaw");
                sp.pitch = (float) locSec.getDouble("pitch");
            }
            final ConfigurationSection hbSec = ps.getConfigurationSection("hotbar");
            if (hbSec != null) {
                for (final String sKey : hbSec.getKeys(false)) {
                    if (sKey.startsWith("s")) {
                        try {
                            final int slot = Integer.parseInt(sKey.substring(1));
                            sp.hotbar.put(slot, hbSec.getString(sKey, ""));
                        } catch (final NumberFormatException ignored) {
                        }
                    }
                }
            }
            final ConfigurationSection wSec = ps.getConfigurationSection("weapons");
            if (wSec != null) {
                for (final String wId : wSec.getKeys(false)) {
                    final WeaponType wt = parseWeapon(wId);
                    final ConfigurationSection ws = wSec.getConfigurationSection(wId);
                    if (wt != null && ws != null) {
                        sp.weaponAmmo.put(wt, new int[]{
                                ws.getInt("mag", wt.getMagazineSize()),
                                ws.getInt("reserve", wt.getReserveAmmo()),
                                ws.getInt("overclock", 0)
                        });
                    }
                }
            }
            final ConfigurationSection wfSec = ps.getConfigurationSection("weaponForms");
            if (wfSec != null) {
                for (final String fId : wfSec.getKeys(false)) {
                    final WeaponFamily family = parseFamily(fId);
                    final WeaponType wt = parseWeapon(wfSec.getString(fId, ""));
                    if (family != null && wt != null && wt.getFamily() == family) {
                        sp.weaponForms.put(family, wt);
                    }
                }
            }
            return sp;
        }
    }
}
