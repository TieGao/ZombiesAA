package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.session.ReviveRules;

import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.HungerLock;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.core.content.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Teammate revive markers: a downed participant becomes a <b>lying corpse</b>
 * (2026-12-19 feedback "死了表现应该为横躺的尸体 还原它"). The corpse is a
 * vanilla {@link Mannequin} — the 26.2 player-model entity — spawned at the
 * death spot with the player's skin/profile, equipped with the player's armor
 * and set to {@link Pose#SLEEPING}, so it reads as a body lying on the ground.
 *
 * <p><b>Revive input is HOLD SHIFT</b> (2026-12-19 feedback "救援应当为shift
 * 而不是右键"): a living teammate who sneaks within {@link #REVIVE_RADIUS}
 * blocks of the corpse revives the downed player after
 * {@link GamePlayer#getReviveDurationMillis()} (1.5 s normally, 0.3 s with
 * Quick Revive). Releasing Shift or stepping away interrupts the revive.
 * Right-clicking the corpse does nothing.</p>
 *
 * <p><b>Actionbar countdown</b> (2026-12-20 feedback "复活应当有物品栏上方字提示
 * 救援xxx 还要有0.xs秒数提示"): while a revive is in progress the reviver sees
 * {@code Reviving <name>... 0.8s} / {@code 正在救援 <name>... 0.8s} above the
 * hotbar, and the downed teammate sees {@code <name> is reviving you... 0.8s} /
 * {@code 正在被 <name> 救援... 0.8s}. The 0.x second countdown is refreshed
 * every tick and cleared when the revive finishes or is interrupted; it
 * replaces the old {@code "Reviving ... — keep holding Shift..."} chat line.</p>
 *
 * <p><b>Corpse hologram</b> (2026-12-23 feedback with screenshot): a shared
 * {@link TextDisplay} floats at the death spot + 2.0 blocks while the player
 * is downed and still revivable. It renders four centered lines: a yellow
 * 15-square emphasis row, yellow {@code 蹲下以救援} (EN: {@code HOLD SNEAK TO
 * REVIVE!} for the downed player's client language), the same yellow emphasis
 * row, and the red remaining revivable seconds (for example {@code 7.4s}).
 * The entity is billboarded, transparent-backed, shadowed and refreshed every
 * tick (one-decimal seconds only change every 100 ms). It is removed when the
 * player is revived, quits, the session ends, or the 25 s window expires
 * (DEAD); the lying corpse remains after expiry without a misleading prompt.
 * The old Mannequin below-name description prompt is cleared so there is only
 * one revive prompt.</p>
 *
 * <p><b>25 s revive window → DEAD → next round:</b> a downed player has
 * {@link #REVIVE_WINDOW_SECONDS} seconds to be revived. When the window runs
 * out they become DEAD: the sidebar shows {@code DEAD}, the corpse stays as a
 * marker but can no longer be revived by teammates or the Team Machine. At
 * the start of the next round every still-downed / DEAD participant is
 * revived at the active spawn with half health (task-34: 50% of their max
 * health, at least 1.0 HP), armor and perk effects.</p>
 *
 * <p><b>Perk retention (task-41):</b> going down no longer wipes perks — the
 * downed player keeps every Perk and Extra Health tier while waiting for a
 * revive; the next-round auto revive keeps them too. Only running out of the
 * 25 s revive window (DEAD, via {@code GamePlayer.markDead()}) and the Team
 * Machine Full Revive clear the perks / Extra Health tiers. Weapons, skill,
 * upgrades and armor are kept through every down/dead transition.</p>
 *
 * <p>The reviver also gets the original post-revive Speed II boost (about
 * 3–5 s). The service is also used by the Team Machine's Full Revive service
 * and by the startup stale-marker sweep.</p>
 */
public final class ReviveService {
    /** Post-revive Speed II given to the reviver (original ~3-5 s; 4 s here). */
    private static final int REVIVE_SPEED_TICKS = 80;
    private static final int REVIVE_SPEED_AMPLIFIER = 1;
    /**
     * Seconds a downed player stays revivable before becoming DEAD. 25 s per
     * the 2026-12-20 in-game chat screenshots ("You have 25s to get revived!"
     * / "You have 25s to revive them!"), replacing the earlier 30 s guess.
     */
    public static final long REVIVE_WINDOW_SECONDS = 25L;
    private static final long REVIVE_WINDOW_TICKS = REVIVE_WINDOW_SECONDS * 20L;
    private static final long REVIVE_WINDOW_MILLIS = REVIVE_WINDOW_SECONDS * 1000L;
    /** Max distance (blocks) between reviver and corpse while holding Shift. */
    public static final double REVIVE_RADIUS = 3.0;
    /** How often the hold-Shift revive progress is checked (1 tick = 50 ms). */
    private static final long REVIVE_TICK_PERIOD = 1L;
    private static final Title.Times DOWN_TITLE_TIMES =
            Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofMillis(300));

    /** A revive currently in progress (keyed by reviver UUID): either hold-Shift or hands-free hitbox hit. */
    private static final class ReviveProgress {
        private final UUID target;
        private final long startedAtMillis;
        private final long durationMillis;
        private final boolean handsFree;

        private ReviveProgress(final UUID target, final long startedAtMillis,
                               final long durationMillis, final boolean handsFree) {
            this.target = target;
            this.startedAtMillis = startedAtMillis;
            this.durationMillis = durationMillis;
            this.handsFree = handsFree;
        }
    }

    private final M4Runtime host;
    private final NamespacedKey markerKey;
    private final NamespacedKey hologramKey;
    /** corpse entity UUID -> downed player UUID (reverse lookup for cleanup). */
    private final Map<UUID, UUID> markerToDowned = new HashMap<>();
    /** downed player UUID -> lying Mannequin corpse. */
    private final Map<UUID, Mannequin> downedMarkers = new HashMap<>();
    /** downed player UUID -> locked spectator anchor at (deathX, deathY - 1.0, deathZ). */
    private final Map<UUID, Location> downedAnchors = new HashMap<>();
    /** downed player UUID -> fly speed saved before locking spectator speed to 0.0f. */
    private final Map<UUID, Float> savedFlySpeeds = new HashMap<>();
    /** downed player UUID -> shared floating revive hologram. */
    private final Map<UUID, TextDisplay> downedHolograms = new HashMap<>();
    /** downed player UUID -> server-tick deadline of the 25 s revive window. */
    private final Map<UUID, Long> downExpiresAtTicks = new HashMap<>();
    /** downed player UUID -> language chosen once for its shared hologram. */
    private final Map<UUID, String> hologramLang = new HashMap<>();
    /** downed player UUID -> last formatted countdown (avoids 20 identical updates/s). */
    private final Map<UUID, String> hologramLastCountdown = new HashMap<>();
    /** downed player UUID -> 25 s revive-window expiry task. */
    private final Map<UUID, BukkitTask> downDeadlines = new HashMap<>();
    /** reviver UUID -> hold-Shift revive in progress. */
    private final Map<UUID, ReviveProgress> reviveProgress = new HashMap<>();
    private BukkitTask reviveTickTask;

    ReviveService(final M4Runtime host) {
        this.host = host;
        this.markerKey = new NamespacedKey(host.plugin, "m4_revive_marker");
        this.hologramKey = new NamespacedKey(host.plugin, "m4_revive_holo");
    }

    // ------------------------------------------------------------------
    // Going down: corpse + revive window
    // ------------------------------------------------------------------

    /**
     * Called when the runtime marks a participant downed. Also called for the
     * last player whose down flips the session to GAME_OVER: they still get a
     * corpse for the short game-over pause (no revive window / no Shift revive
     * in GAME_OVER).
     *
     * <p>Legacy overload for callers without a killer: uses "Unknown".</p>
     */
    public void onDown(final Player player, final GamePlayer gp) {
        onDown(player, gp, "Unknown");
    }

    /**
     * Marks {@code player} downed: spawns the corpse, starts the 25 s revive
     * window (RUNNING only) and sends the original down chat lines (2026-12-20
     * in-game chat screenshots):
     *
     * <ul>
     *   <li>to every online participant: {@code <player> was knocked down by
     *       <killer> in <Area>!} — player aqua, "was knocked down by" / "in" /
     *       "!" yellow, killer red, area green ({@link AARegions#areaAt});</li>
     *   <li>to the downed player (RUNNING only): {@code You have 25s to get
     *       revived!} — "You have " / " to get revived!" yellow, "25s" red;</li>
     *   <li>to every other online participant (RUNNING only): {@code You have
     *       25s to revive them!} — same colours.</li>
     * </ul>
     *
     * @param killerName display name of the tracked zombie kind (Sentinel /
     *                   Blob / Alien ...) or other attacker; null/blank becomes
     *                   "Unknown"
     */
    public void onDown(final Player player, final GamePlayer gp, final String killerName) {
        final GameSession session = host.game.currentSession();
        if (session == null) {
            return;
        }
        final GamePhase phase = session.getPhase();
        if (phase != GamePhase.RUNNING && phase != GamePhase.GAME_OVER) {
            return;
        }
        final UUID targetId = player.getUniqueId();
        removeMarker(targetId);
        cancelDeadline(targetId);
        cancelProgressForTarget(targetId);
        final Location deathSpot = resolveGroundedDeathSpot(session, player.getLocation());
        spawnCorpse(player, deathSpot);
        if (phase == GamePhase.RUNNING) {
            final Location anchor = deathSpot.clone();
            anchor.setY(anchor.getY() - 1.0);
            downedAnchors.put(targetId, anchor);
            savedFlySpeeds.putIfAbsent(targetId, player.getFlySpeed());
            player.setFlySpeed(0.0f);
            player.setSpectatorTarget(null);
            player.teleport(anchor);
            final long expiresAtTick = Bukkit.getCurrentTick() + REVIVE_WINDOW_TICKS;
            spawnHologram(deathSpot.clone(), targetId, LocalizedText.lang(player),
                    expiresAtTick, REVIVE_WINDOW_MILLIS);
            scheduleDeadline(targetId);
            ensureTickTask();
        }
        announceDown(session, player, gp, phase, killerName);
    }

    /**
     * Sends the original knocked-down broadcast plus the personal 25 s lines.
     * In GAME_OVER (the last player downed the team) only the broadcast is
     * sent: there is no revive window and nobody can revive them.
     */
    private void announceDown(final GameSession session, final Player player,
                              final GamePlayer gp, final GamePhase phase,
                              final String killerName) {
        final MapDefinition map = host.game.currentMap();
        final double areaX = player.getLocation().getX();
        final double areaZ = player.getLocation().getZ();
        final UUID targetId = player.getUniqueId();
        for (final GamePlayer member : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(member.getUuid());
            if (online == null || !online.isOnline()) {
                continue;
            }
            // task-49: every recipient's copy is rendered in that player's own
            // client language (killer kind / area name included). The area name
            // comes from the active map's configured areas; legacy maps without
            // areas keep the AARegions fallback.
            final String lang = LocalizedText.lang(online);
            final String area = map != null
                    ? map.areaNameAt(areaX, areaZ, lang)
                    : TextNames.area(AARegions.areaAt(areaX, areaZ), lang);
            online.sendMessage(knockedDownMessage(lang, gp.getName(), killerName, area));
            if (phase != GamePhase.RUNNING) {
                continue;
            }
            online.sendMessage(online.getUniqueId().equals(targetId)
                    ? reviveSelfMessage(lang) : reviveTeammatesMessage(lang));
        }
    }

    /**
     * Builds the original knocked-down broadcast:
     * {@code <player> was knocked down by <killer> in <Area>!} — player aqua,
     * "was knocked down by" / "in" / "!" yellow, killer red, area green.
     * A null/blank killer becomes "Unknown".
     */
    static Component knockedDownMessage(final String playerName, final String killerName,
                                        final String area) {
        return knockedDownMessage(TextLang.EN, playerName, killerName, area);
    }

    /** task-49: localised knocked-down broadcast; colours mirror the EN original. */
    static Component knockedDownMessage(final String lang, final String playerName,
                                        final String killerName, final String area) {
        final String killer = localizedKillerName(killerName, lang);
        if (TextLang.isChinese(lang)) {
            final String localizedArea = TextNames.area(area, lang);
            return Component.text(playerName, NamedTextColor.AQUA)
                    .append(Component.text(" 在 ", NamedTextColor.YELLOW))
                    .append(Component.text(localizedArea, NamedTextColor.GREEN))
                    .append(Component.text(" 被 ", NamedTextColor.YELLOW))
                    .append(Component.text(killer, NamedTextColor.RED))
                    .append(Component.text(" 击倒了！", NamedTextColor.YELLOW));
        }
        return Component.text(playerName, NamedTextColor.AQUA)
                .append(Component.text(" was knocked down by ", NamedTextColor.YELLOW))
                .append(Component.text(killer, NamedTextColor.RED))
                .append(Component.text(" in ", NamedTextColor.YELLOW))
                .append(Component.text(area, NamedTextColor.GREEN))
                .append(Component.text("!", NamedTextColor.YELLOW));
    }

    /** Builds the downed player's line: {@code You have 25s to get revived!} (25s red, rest yellow). */
    static Component reviveSelfMessage() {
        return reviveSelfMessage(TextLang.EN);
    }

    /** task-49: localised personal revive-window line (seconds stay red). */
    static Component reviveSelfMessage(final String lang) {
        if (TextLang.isChinese(lang)) {
            return Component.text("你有 ", NamedTextColor.YELLOW)
                    .append(Component.text(REVIVE_WINDOW_SECONDS + "s", NamedTextColor.RED))
                    .append(Component.text(" 的时间等待被救援！", NamedTextColor.YELLOW));
        }
        return Component.text("You have ", NamedTextColor.YELLOW)
                .append(Component.text(REVIVE_WINDOW_SECONDS + "s", NamedTextColor.RED))
                .append(Component.text(" to get revived!", NamedTextColor.YELLOW));
    }

    /** Builds the teammates' line: {@code You have 25s to revive them!} (25s red, rest yellow). */
    static Component reviveTeammatesMessage() {
        return reviveTeammatesMessage(TextLang.EN);
    }

    /** task-49: localised teammates revive-window line (seconds stay red). */
    static Component reviveTeammatesMessage(final String lang) {
        if (TextLang.isChinese(lang)) {
            return Component.text("你有 ", NamedTextColor.YELLOW)
                    .append(Component.text(REVIVE_WINDOW_SECONDS + "s", NamedTextColor.RED))
                    .append(Component.text(" 的时间去救援队友！", NamedTextColor.YELLOW));
        }
        return Component.text("You have ", NamedTextColor.YELLOW)
                .append(Component.text(REVIVE_WINDOW_SECONDS + "s", NamedTextColor.RED))
                .append(Component.text(" to revive them!", NamedTextColor.YELLOW));
    }

    /**
     * Resolves a reachable, grounded corpse position when a player is downed (preventing
     * mid-air / awning-roof corpses when knocked upward by Giants or explosions).
     * Preserves exact walkable surface heights from block collision boxes (e.g. AA's
     * y=71.0, 71.5, 71.875, 72.0, 72.0625, 72.1875, 73.0).
     */
    private static Location resolveGroundedDeathSpot(final GameSession session, final Location raw) {
        if (raw == null || raw.getWorld() == null) {
            return raw;
        }
        final World world = raw.getWorld();
        final boolean isAa = session != null && "aa".equalsIgnoreCase(session.getMapId());
        final double maxAllowedY = isAa ? 73.25 : raw.getY() + 0.35;
        final double scanStartY = Math.min(raw.getY(), maxAllowedY);
        final double minScanY = isAa ? 70.0 : Math.max(world.getMinHeight(), raw.getY() - 12.0);
        final int bx = raw.getBlockX();
        final int bz = raw.getBlockZ();

        final double directY = findWalkableSurfaceY(world, bx, bz, scanStartY, minScanY);
        if (!Double.isNaN(directY)) {
            final Location grounded = raw.clone();
            grounded.setY(directY);
            return grounded;
        }

        // If downed directly above a solid wall/stall/pillar, search expanding rings (1..3 blocks)
        // for the closest valid open floor so teammates can always reach and revive the corpse.
        double bestDistSq = Double.MAX_VALUE;
        Location bestLoc = null;
        for (int radius = 1; radius <= 3; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    final int nx = bx + dx;
                    final int nz = bz + dz;
                    final double surfY = findWalkableSurfaceY(world, nx, nz, maxAllowedY, minScanY);
                    if (Double.isNaN(surfY)) {
                        continue;
                    }
                    final double cx = nx + 0.5;
                    final double cz = nz + 0.5;
                    final double distSq = (cx - raw.getX()) * (cx - raw.getX())
                            + (cz - raw.getZ()) * (cz - raw.getZ());
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestLoc = new Location(world, cx, surfY, cz, raw.getYaw(), raw.getPitch());
                    }
                }
            }
            if (bestLoc != null) {
                return bestLoc;
            }
        }
        final Location fallback = raw.clone();
        if (isAa && fallback.getY() > maxAllowedY) {
            fallback.setY(71.0);
        }
        return fallback;
    }

    private static double findWalkableSurfaceY(final World world, final int bx, final int bz,
                                               final double startY, final double minY) {
        final int topBy = (int) Math.floor(startY);
        final int bottomBy = (int) Math.floor(minY);
        for (int by = topBy; by >= bottomBy; by--) {
            final Block block = world.getBlockAt(bx, by, bz);
            if (block.isEmpty() || block.isLiquid()) {
                continue;
            }
            double topOffset = -1.0;
            final String typeName = block.getType().name();
            if (typeName.endsWith("_CARPET")) {
                topOffset = 0.0625;
            } else {
                for (final BoundingBox bb : block.getCollisionShape().getBoundingBoxes()) {
                    if (bb.getMaxY() > topOffset) {
                        topOffset = bb.getMaxY();
                    }
                }
            }
            if (topOffset <= 0.0) {
                continue;
            }
            final double surfaceY = by + topOffset;
            if (surfaceY > startY + 0.35) {
                continue;
            }
            // Ensure the space immediately above the surface is open (not buried inside a solid wall/pillar)
            final Block aboveFeet = world.getBlockAt(bx, (int) Math.floor(surfaceY + 0.15), bz);
            final Block aboveHead = world.getBlockAt(bx, (int) Math.floor(surfaceY + 1.15), bz);
            if (aboveFeet.getType().isOccluding() || aboveHead.getType().isOccluding()) {
                continue;
            }
            return surfaceY;
        }
        return Double.NaN;
    }

    /** Spawns the lying Mannequin corpse at the resolved grounded death spot. */
    private void spawnCorpse(final Player player, final Location deathSpot) {
        final Mannequin corpse;
        try {
            corpse = player.getWorld().spawn(deathSpot, Mannequin.class, m -> {
                // Every decoration step is guarded on its own: a failed skin /
                // pose / equipment copy must never prevent the corpse itself
                // from spawning (the user's #1 complaint: no lying body).
                try {
                    m.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
                } catch (final RuntimeException ex) {
                    host.plugin.getLogger().warning("Could not copy profile to revive corpse for "
                            + player.getName() + ": " + ex);
                }
                try {
                    m.setImmovable(true);
                    m.setGravity(false);
                    m.setInvulnerable(true);
                    m.setSilent(true);
                    m.setPersistent(true);
                    m.setRemoveWhenFarAway(false);
                } catch (final RuntimeException ex) {
                    host.plugin.getLogger().warning("Could not freeze revive corpse for "
                            + player.getName() + ": " + ex);
                }
                try {
                    m.setPose(Pose.SLEEPING);
                } catch (final RuntimeException ex) {
                    host.plugin.getLogger().warning("Could not set sleeping pose on revive corpse for "
                            + player.getName() + ": " + ex);
                }
                try {
                    // The four-line TextDisplay hologram is now the only revive
                    // prompt; an empty description hides the default Mannequin
                    // below-name text so it cannot duplicate/contradict it.
                    m.setDescription(Component.empty());
                } catch (final RuntimeException ex) {
                    host.plugin.getLogger().warning("Could not set description on revive corpse for "
                            + player.getName() + ": " + ex);
                }
                try {
                    final var equipment = m.getEquipment();
                    if (equipment != null) {
                        final var inventory = player.getInventory();
                        equipment.setHelmet(copyOf(inventory.getHelmet()));
                        equipment.setChestplate(copyOf(inventory.getChestplate()));
                        equipment.setLeggings(copyOf(inventory.getLeggings()));
                        equipment.setBoots(copyOf(inventory.getBoots()));
                        equipment.setItemInMainHand(copyOf(inventory.getItemInMainHand()));
                    }
                } catch (final RuntimeException ex) {
                    host.plugin.getLogger().warning("Could not copy equipment to revive corpse for "
                            + player.getName() + ": " + ex);
                }
            });
        } catch (final RuntimeException ex) {
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Could not create revive corpse for " + player.getName(), ex);
            return;
        }
        corpse.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        downedMarkers.put(player.getUniqueId(), corpse);
        markerToDowned.put(corpse.getUniqueId(), player.getUniqueId());
        host.plugin.getLogger().info("[revive] corpse spawned for " + player.getName() + " at "
                + deathSpot.getBlockX() + "," + deathSpot.getBlockY() + "," + deathSpot.getBlockZ()
                + " (pose=SLEEPING)");
    }

    /**
     * task-49: resolves the internal killer label to the recipient's language.
     * ZombieManager passes canonical English kind names ("Unknown" fallback);
     * known kinds map through TextNames, any other player/entity name stays.
     */
    private static String localizedKillerName(final String killerName, final String lang) {
        if (killerName == null || killerName.isBlank()) {
            return TextLang.isChinese(lang) ? "未知" : "Unknown";
        }
        if (TextLang.isChinese(lang)) {
            if ("Unknown".equals(killerName)) {
                return "未知";
            }
            for (final ZombieKind kind : ZombieKind.values()) {
                if (kind.displayName().equals(killerName)) {
                    return TextNames.zombie(kind, lang);
                }
            }
        }
        return killerName;
    }

    private static ItemStack copyOf(final ItemStack item) {
        return item == null ? new ItemStack(org.bukkit.Material.AIR) : item.clone();
    }

    /** Schedules the 25 s window after which a still-downed player becomes DEAD. */
    private void scheduleDeadline(final UUID targetId) {
        final BukkitTask task = Bukkit.getScheduler().runTaskLater(host.plugin,
                () -> expireReviveWindow(targetId), REVIVE_WINDOW_TICKS);
        downDeadlines.put(targetId, task);
    }

    private void cancelDeadline(final UUID targetId) {
        final BukkitTask task = downDeadlines.remove(targetId);
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled/finished
            }
        }
    }

    /** 25 s elapsed without a revive: mark the player DEAD (still downed). */
    private void expireReviveWindow(final UUID targetId) {
        downDeadlines.remove(targetId);
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final GamePlayer gp = session.getPlayer(targetId);
        if (gp == null || !gp.isDowned() || gp.isDead()) {
            return;
        }
        if (!session.markPlayerDead(targetId)) {
            return;
        }
        removeHologram(targetId);
        cancelProgressForTarget(targetId);
        downedAnchors.remove(targetId);
        restoreFlySpeed(targetId);
        final Player player = Bukkit.getPlayer(targetId);
        final String deadLang = player == null ? TextLang.EN : LocalizedText.lang(player);
        if (player != null && player.isOnline()) {
            // task-41: downed -> DEAD wipes the player's perks / Extra Health
            // tiers. Push that into the live player right away: drops the
            // infinite Speed effect and resets MAX_HEALTH / hotbar perk icons
            // (the downed player is already at 1 HP, so no health is lost).
            host.game.syncPerkEffects(player, gp);
            player.showTitle(Title.title(
                    Component.text(TextLang.isChinese(deadLang) ? "已死亡" : "DEAD", NamedTextColor.DARK_RED),
                    Component.text(TextLang.pick(deadLang,
                            "You will be revived next round", "你将在下一回合复活"), NamedTextColor.GRAY),
                    DOWN_TITLE_TIMES));
        }
        M4Runtime.broadcast(session, lang -> Component.text(TextLang.fmt(lang,
                "{0}'s revive time ran out — DEAD until the next round.",
                "{0} 的救援时间已耗尽——已死亡，直到下一回合。", gp.getName()), NamedTextColor.DARK_RED));
        host.plugin.getLogger().info("[revive] revive window expired for " + gp.getName()
                + " -> DEAD (round " + session.getRound() + ")");
        // 2026-12-25 tofix (1): bleeding out (25 s revive window expired without
        // rescue) during a round must NOT broadcast this player's stats block to
        // everyone. Each participant sees only their own summary in chat once
        // the game reaches GAME OVER (ZombieLifecycleService.handleGameOverAfterState
        // -> PlayerSummaryChat.send). The player still revives next round above.
        host.game.refreshHud();
    }

    // ------------------------------------------------------------------
    // Hold-Shift revive (1-tick progress loop)
    // ------------------------------------------------------------------

    private void ensureTickTask() {
        if (reviveTickTask != null && !reviveTickTask.isCancelled()) {
            return;
        }
        reviveTickTask = Bukkit.getScheduler().runTaskTimer(host.plugin,
                this::tickRevives, REVIVE_TICK_PERIOD, REVIVE_TICK_PERIOD);
    }

    private void stopTickTask() {
        if (reviveTickTask != null) {
            try {
                reviveTickTask.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
            reviveTickTask = null;
        }
    }

    /**
     * One tick of the hold-Shift revive loop: validate/complete in-progress
     * revives, then start new ones for sneaking teammates next to a corpse.
     */
    private void tickRevives() {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            // No hold-Shift revive can progress outside RUNNING (GAME_OVER
            // keeps the corpses for the pause only). Stop the 1-tick loop; a
            // later onDown() in a new RUNNING round starts it again.
            removeAllHolograms();
            clearAllReviveActionBars();
            reviveProgress.clear();
            downedAnchors.clear();
            restoreAllFlySpeeds();
            stopTickTask();
            return;
        }
        final long now = System.currentTimeMillis();
        // Keep downed (not permanently dead) spectators locked at deathPos.y - 1.0:
        // flySpeed=0.0f prevents client-side WASD/Space/Shift movement without sending
        // redundant teleport packets (keeping head rotation 100% smooth). If the client
        // scrolls wheel up or otherwise drifts > 0.001 blocks, snap back on the very
        // next tick and re-send abilities (flySpeed=0.0f) to re-zero client speed.
        final Iterator<Map.Entry<UUID, Location>> anchorIt = downedAnchors.entrySet().iterator();
        while (anchorIt.hasNext()) {
            final Map.Entry<UUID, Location> aEntry = anchorIt.next();
            final UUID dId = aEntry.getKey();
            final GamePlayer dGp = session.getPlayer(dId);
            final Player dPlayer = Bukkit.getPlayer(dId);
            if (dGp == null || !dGp.isDowned() || dGp.isDead()) {
                anchorIt.remove();
                restoreFlySpeed(dId);
                continue;
            }
            if (dPlayer != null && dPlayer.isOnline()) {
                // Respect manual gamemode changes (e.g. admin /gamemode creative or survival):
                // release flySpeed & position lock whenever the player is no longer in SPECTATOR.
                if (dPlayer.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
                    restoreFlySpeed(dId);
                    continue;
                }
                if (dPlayer.getSpectatorTarget() != null) {
                    dPlayer.setSpectatorTarget(null);
                }
                final Location anchor = aEntry.getValue();
                final Location cur = dPlayer.getLocation();
                final boolean moved = !cur.getWorld().equals(anchor.getWorld())
                        || Math.abs(cur.getX() - anchor.getX()) > 1.0e-3
                        || Math.abs(cur.getY() - anchor.getY()) > 1.0e-3
                        || Math.abs(cur.getZ() - anchor.getZ()) > 1.0e-3;
                if (moved) {
                    final Location locked = anchor.clone();
                    locked.setYaw(cur.getYaw());
                    locked.setPitch(cur.getPitch());
                    dPlayer.setVelocity(new org.bukkit.util.Vector(0.0, 0.0, 0.0));
                    // Re-send abilities packet to reset client scroll-wheel spectator speed back to 0.
                    dPlayer.setFlySpeed(0.01f);
                    dPlayer.setFlySpeed(0.0f);
                    dPlayer.teleport(locked);
                } else if (dPlayer.getFlySpeed() != 0.0f) {
                    dPlayer.setFlySpeed(0.0f);
                }
            }
        }
        updateReviveHolograms(session, Bukkit.getCurrentTick());
        final Iterator<Map.Entry<UUID, ReviveProgress>> iterator = reviveProgress.entrySet().iterator();
        final List<Map.Entry<UUID, ReviveProgress>> completed = new ArrayList<>();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, ReviveProgress> entry = iterator.next();
            final UUID reviverId = entry.getKey();
            final ReviveProgress progress = entry.getValue();
            final Player reviver = Bukkit.getPlayer(reviverId);
            final Player target = Bukkit.getPlayer(progress.target);
            final GamePlayer reviverGp = session.getPlayer(reviverId);
            final GamePlayer targetGp = session.getPlayer(progress.target);
            final boolean stillValid = reviver != null && reviver.isOnline() && reviverGp != null
                    && !reviverGp.isDowned()
                    && targetGp != null && targetGp.isDowned() && !targetGp.isDead()
                    && (progress.handsFree
                    || (reviver.isSneaking() && corpseWithinRange(reviver, progress.target)));
            if (!stillValid) {
                iterator.remove();
                // Do not leave a stale countdown on either player's actionbar.
                clearReviveActionBars(reviver, target);
                if (reviver != null && reviver.isOnline() && reviverGp != null
                        && !reviverGp.isDowned()) {
                    M4Runtime.message(reviver, lang -> Component.text(TextLang.pick(lang,
                            "Revive interrupted.", "救援已中断。"), NamedTextColor.GRAY));
                }
                continue;
            }
            if (now - progress.startedAtMillis >= progress.durationMillis) {
                iterator.remove();
                clearReviveActionBars(reviver, target);
                // Finish after the map iteration: finishRevive() ->
                // reviveRuntime() -> cancelProgressForTarget() may drop a second
                // reviver's entry aimed at the same teammate, which would throw a
                // ConcurrentModificationException from this loop's iterator.
                completed.add(Map.entry(reviverId, progress));
                continue;
            }
            // 2026-12-20 feedback "复活应当有物品栏上方字提示救援xxx 还要有0.xs秒数
            // 提示": per-tick actionbar countdown for the reviver ("Reviving X... 0.8s")
            // and the downed teammate ("X is reviving you... 0.8s"), in each player's
            // own client language. remaining is clamped so it never goes negative.
            final long remainingMillis = Math.max(0L,
                    progress.durationMillis - (now - progress.startedAtMillis));
            sendReviveActionBars(reviver, target, reviverGp.getName(), targetGp.getName(),
                    remainingMillis);
        }
        for (final Map.Entry<UUID, ReviveProgress> done : completed) {
            finishRevive(done.getValue().target, Bukkit.getPlayer(done.getKey()));
        }
        // Start new hold-Shift revives for living players who are sneaking
        // next to a downed (not DEAD) teammate's corpse.
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned() || reviveProgress.containsKey(gp.getUuid())) {
                continue;
            }
            final Player reviver = Bukkit.getPlayer(gp.getUuid());
            if (reviver == null || !reviver.isOnline() || !reviver.isSneaking()) {
                continue;
            }
            final UUID targetId = findReviveTarget(reviver, session);
            if (targetId == null) {
                continue;
            }
            final long duration = Math.max(1L, gp.getReviveDurationMillis());
            reviveProgress.put(gp.getUuid(), new ReviveProgress(targetId, now, duration, false));
            final GamePlayer targetGp = session.getPlayer(targetId);
            final String targetName = targetGp == null ? "teammate" : targetGp.getName();
            // The old "Reviving X — keep holding Shift..." chat line is replaced
            // by the actionbar countdown; send its first frame immediately so a
            // 0.3 s Quick Revive still shows 0.3s from the start.
            sendReviveActionBars(reviver, Bukkit.getPlayer(targetId), gp.getName(), targetName,
                    duration);
            reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
        }
        // Stop the 1-tick loop once nobody can be revived any more; onDown()
        // starts it again for the next downed teammate.
        if (reviveProgress.isEmpty() && !hasRevivableCorpse(session)) {
            stopTickTask();
        }
    }

    /**
     * Hands-free hitbox-hit revive: clicking or hitting a downed teammate's corpse
     * {@link Mannequin} starts an unlocked, shift-free revive that completes even
     * while the reviver keeps moving, kiting, and shooting.
     *
     * @return {@code true} if {@code clicked} is a tracked downed corpse (caller should cancel event)
     */
    boolean onInteractCorpse(final Player reviver, final org.bukkit.entity.Entity clicked) {
        if (clicked == null) {
            return false;
        }
        final UUID targetId = markerToDowned.get(clicked.getUniqueId());
        if (targetId == null) {
            return false;
        }
        if (reviver == null || !reviver.isOnline() || reviver.getUniqueId().equals(targetId)) {
            return true;
        }
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return true;
        }
        final GamePlayer reviverGp = session.getPlayer(reviver.getUniqueId());
        final GamePlayer targetGp = session.getPlayer(targetId);
        if (reviverGp == null || reviverGp.isDowned() || targetGp == null
                || !targetGp.isDowned() || targetGp.isDead()) {
            return true;
        }
        if (clicked.getWorld() == null || !clicked.getWorld().equals(reviver.getWorld())
                || clicked.getLocation().distanceSquared(reviver.getLocation()) > 4.2 * 4.2) {
            return true;
        }
        final ReviveProgress existing = reviveProgress.get(reviver.getUniqueId());
        if (existing != null && existing.handsFree && existing.target.equals(targetId)) {
            return true;
        }
        final long now = System.currentTimeMillis();
        final long duration = Math.max(1L, reviverGp.getReviveDurationMillis());
        reviveProgress.put(reviver.getUniqueId(), new ReviveProgress(targetId, now, duration, true));
        sendReviveActionBars(reviver, Bukkit.getPlayer(targetId), reviverGp.getName(),
                targetGp.getName(), duration);
        reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
        ensureTickTask();
        return true;
    }

    /** True while at least one downed, not-DEAD participant has a valid corpse or hologram. */
    private boolean hasRevivableCorpse(final GameSession session) {
        for (final Map.Entry<UUID, Mannequin> entry : downedMarkers.entrySet()) {
            final GamePlayer gp = session.getPlayer(entry.getKey());
            final Mannequin marker = entry.getValue();
            if (gp != null && gp.isDowned() && !gp.isDead() && marker != null && marker.isValid()) {
                return true;
            }
        }
        for (final Map.Entry<UUID, TextDisplay> entry : downedHolograms.entrySet()) {
            final GamePlayer gp = session.getPlayer(entry.getKey());
            final TextDisplay hologram = entry.getValue();
            if (gp != null && gp.isDowned() && !gp.isDead() && hologram != null
                    && hologram.isValid()) {
                return true;
            }
        }
        return false;
    }

    /** Closest revivable (downed, not DEAD) corpse within {@link #REVIVE_RADIUS}, or null. */
    private UUID findReviveTarget(final Player reviver, final GameSession session) {
        UUID best = null;
        double bestDistanceSq = REVIVE_RADIUS * REVIVE_RADIUS;
        for (final Map.Entry<UUID, Mannequin> entry : downedMarkers.entrySet()) {
            final UUID targetId = entry.getKey();
            final GamePlayer targetGp = session.getPlayer(targetId);
            if (targetGp == null || !targetGp.isDowned() || targetGp.isDead()) {
                continue;
            }
            final Mannequin marker = entry.getValue();
            if (marker == null || !marker.isValid() || marker.getWorld() != reviver.getWorld()) {
                continue;
            }
            final double distanceSq = marker.getLocation().distanceSquared(reviver.getLocation());
            if (distanceSq <= bestDistanceSq) {
                bestDistanceSq = distanceSq;
                best = targetId;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Actionbar countdown helpers (pure text + Bukkit delivery)
    // ------------------------------------------------------------------

    /**
     * Formats a remaining revive time as {@code "0.8s"} — one decimal place,
     * never negative. Pure formatting helper for the countdown text.
     */
    public static String formatRemainingSeconds(final long remainingMillis) {
        return ReviveHologramRules.formatRemainingSeconds(remainingMillis);
    }

    // ------------------------------------------------------------------
    // Corpse hologram: four centered lines at death spot + 2.0 blocks
    // ------------------------------------------------------------------

    /**
     * Builds the four centered Adventure lines for the corpse hologram:
     * yellow emphasis row, yellow prompt, yellow emphasis row, red countdown.
     * Public and Bukkit-free so the exact wording/colours can be inspected
     * without needing a connected player.
     */
    public static Component reviveHologramText(final String lang, final long remainingMillis) {
        final List<ReviveHologramRules.Line> lines =
                ReviveHologramRules.lines(lang, remainingMillis);
        Component result = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                result = result.append(Component.newline());
            }
            final ReviveHologramRules.Line line = lines.get(i);
            final NamedTextColor color = line.color() == ReviveHologramRules.LineColor.RED
                    ? NamedTextColor.RED : NamedTextColor.YELLOW;
            result = result.append(Component.text(line.text(), color)
                    .decoration(TextDecoration.ITALIC, false));
        }
        return result;
    }

    /**
     * Spawns the shared billboard above {@code deathSpot}. The entity itself
     * carries {@link #hologramKey} so the stale-marker sweep can clean it up
     * after a crash; the service tracks it by downed player UUID for per-tick
     * countdown updates and immediate removal.
     */
    private void spawnHologram(final Location deathSpot, final UUID targetId,
                               final String lang, final long expiresAtTick,
                               final long initialRemainingMillis) {
        if (deathSpot == null || deathSpot.getWorld() == null) {
            return;
        }
        final Location anchor = deathSpot.clone();
        anchor.setY(ReviveHologramRules.anchorY(deathSpot.getY()));
        final String langKey = TextLang.normalize(lang);
        downExpiresAtTicks.put(targetId, expiresAtTick);
        hologramLang.put(targetId, langKey);
        hologramLastCountdown.put(targetId,
                ReviveHologramRules.formatRemainingSeconds(initialRemainingMillis));
        try {
            final TextDisplay hologram = deathSpot.getWorld().spawn(anchor, TextDisplay.class, t -> {
                t.text(reviveHologramText(langKey, initialRemainingMillis));
                t.setBillboard(Display.Billboard.CENTER);
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setSeeThrough(false);
                t.setShadowed(true);
                t.setDefaultBackground(false);
                t.setBackgroundColor(Color.fromARGB(0));
                t.setLineWidth(ReviveHologramRules.LINE_WIDTH);
                t.setViewRange(3.0f);
                t.setGravity(false);
                t.setPersistent(true);
                t.setInvulnerable(true);
                t.setSilent(true);
                t.getPersistentDataContainer().set(hologramKey, PersistentDataType.STRING,
                        targetId.toString());
            });
            downedHolograms.put(targetId, hologram);
        } catch (final RuntimeException ex) {
            downExpiresAtTicks.remove(targetId);
            hologramLang.remove(targetId);
            hologramLastCountdown.remove(targetId);
            host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "Could not create revive hologram for " + targetId, ex);
        }
    }

    /**
     * Refreshes every live revivable corpse hologram. Only a changed one-decimal
     * countdown calls {@code TextDisplay#text}, so the 1-tick revive loop emits
     * about ten text updates per second per downed player rather than twenty.
     */
    private void updateReviveHolograms(final GameSession session, final long nowTick) {
        final List<UUID> stale = new ArrayList<>();
        for (final Map.Entry<UUID, TextDisplay> entry : downedHolograms.entrySet()) {
            final UUID targetId = entry.getKey();
            final TextDisplay hologram = entry.getValue();
            final GamePlayer gp = session.getPlayer(targetId);
            if (gp == null || !gp.isDowned() || gp.isDead() || hologram == null
                    || !hologram.isValid()) {
                stale.add(targetId);
                continue;
            }
            final Long expiresAtTick = downExpiresAtTicks.get(targetId);
            if (expiresAtTick == null) {
                continue;
            }
            // Tick-clock countdown stays aligned with scheduleDeadline's 500-tick
            // task even if the server TPS drops (wall-clock would hit 0.0s while
            // the scheduled DEAD task is still pending).
            final long remainingMillis = Math.max(0L, expiresAtTick - nowTick) * 50L;
            final String countdown =
                    ReviveHologramRules.formatRemainingSeconds(remainingMillis);
            if (countdown.equals(hologramLastCountdown.get(targetId))) {
                continue;
            }
            final String lang = hologramLang.getOrDefault(targetId, TextLang.EN);
            try {
                hologram.text(reviveHologramText(lang, remainingMillis));
                hologramLastCountdown.put(targetId, countdown);
            } catch (final RuntimeException ex) {
                host.plugin.getLogger().log(java.util.logging.Level.WARNING,
                        "Could not update revive hologram for " + targetId, ex);
            }
        }
        for (final UUID targetId : stale) {
            removeHologram(targetId);
        }
    }

    /**
     * Actionbar line for the reviver: EN {@code Reviving Ice_Axe... 0.8s},
     * ZH {@code 正在救援 Ice_Axe... 0.8s}.
     */
    public static String reviverActionBarText(final String lang, final String targetName,
                                              final long remainingMillis) {
        final String name = displayName(targetName, lang);
        return TextLang.isChinese(lang)
                ? "正在救援 " + name + "... " + formatRemainingSeconds(remainingMillis)
                : "Reviving " + name + "... " + formatRemainingSeconds(remainingMillis);
    }

    /**
     * Actionbar line for the downed teammate: EN
     * {@code Ice_Axe is reviving you... 0.8s}, ZH
     * {@code 正在被 Ice_Axe 救援... 0.8s}.
     */
    public static String downedActionBarText(final String lang, final String reviverName,
                                             final long remainingMillis) {
        final String name = displayName(reviverName, lang);
        return TextLang.isChinese(lang)
                ? "正在被 " + name + " 救援... " + formatRemainingSeconds(remainingMillis)
                : name + " is reviving you... " + formatRemainingSeconds(remainingMillis);
    }

    private static String displayName(final String name, final String lang) {
        if (name != null && !name.isBlank()) {
            return name;
        }
        return TextLang.isChinese(lang) ? "队友" : "teammate";
    }

    /**
     * Sends the countdown to the reviver and the downed teammate. A player who
     * went offline / vanished is skipped; {@code sendActionBar} works for the
     * downed player's SPECTATOR state too.
     */
    private static void sendReviveActionBars(final Player reviver, final Player target,
                                             final String reviverName, final String targetName,
                                             final long remainingMillis) {
        if (reviver != null && reviver.isOnline()) {
            reviver.sendActionBar(Component.text(
                    reviverActionBarText(GameIntroText.languageFor(reviver.locale()), targetName,
                            remainingMillis), NamedTextColor.YELLOW));
        }
        if (target != null && target.isOnline()) {
            target.sendActionBar(Component.text(
                    downedActionBarText(GameIntroText.languageFor(target.locale()), reviverName,
                            remainingMillis), NamedTextColor.YELLOW));
        }
    }

    /** Clears a finished/interrupted revive prompt so no stale countdown remains. */
    private static void clearReviveActionBars(final Player reviver, final Player target) {
        if (reviver != null && reviver.isOnline()) {
            reviver.sendActionBar(Component.empty());
        }
        if (target != null && target.isOnline()) {
            target.sendActionBar(Component.empty());
        }
    }

    /** Clears the actionbar for every in-progress revive (map itself untouched). */
    private void clearAllReviveActionBars() {
        for (final Map.Entry<UUID, ReviveProgress> entry : reviveProgress.entrySet()) {
            clearReviveActionBars(Bukkit.getPlayer(entry.getKey()),
                    Bukkit.getPlayer(entry.getValue().target));
        }
    }

    private boolean corpseWithinRange(final Player reviver, final UUID targetId) {
        final Mannequin marker = downedMarkers.get(targetId);
        if (marker == null || !marker.isValid() || marker.getWorld() != reviver.getWorld()) {
            return false;
        }
        return marker.getLocation().distanceSquared(reviver.getLocation())
                <= REVIVE_RADIUS * REVIVE_RADIUS;
    }

    /** Speed II + levelup for the reviver and the chat line a successful revive produces. */
    private void finishRevive(final UUID targetId, final Player reviver) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final GamePlayer targetGp = session.getPlayer(targetId);
        final GamePlayer reviverGp = reviver == null ? null : session.getPlayer(reviver.getUniqueId());
        if (targetGp == null || !targetGp.isDowned() || targetGp.isDead() || reviver == null
                || !reviver.isOnline() || reviverGp == null || reviverGp.isDowned()) {
            return;
        }
        final Mannequin marker = downedMarkers.get(targetId);
        final Location location = marker != null && marker.isValid()
                ? marker.getLocation().clone() : null;
        if (!session.revivePlayer(targetId)) {
            return;
        }
        final Player target = Bukkit.getPlayer(targetId);
        reviveRuntime(target, targetGp, location);
        reviverGp.recordRevivedPlayer();
        M4Runtime.broadcast(session, lang -> Component.text(TextLang.fmt(lang,
                "{0} was revived by {1}.", "{0} 已被 {1} 复活。",
                targetGp.getName(), reviver.getName()), NamedTextColor.GREEN));
        // Original post-revive boost: the reviver gets Speed II for ~4 s.
        reviver.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, REVIVE_SPEED_TICKS,
                REVIVE_SPEED_AMPLIFIER, false, true, true));
        reviver.playSound(reviver.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.9f);
        host.game.refreshHud();
    }

    /** Drops any in-progress Shift revive aimed at {@code targetId}. */
    private void cancelProgressForTarget(final UUID targetId) {
        final Iterator<Map.Entry<UUID, ReviveProgress>> iterator = reviveProgress.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, ReviveProgress> entry = iterator.next();
            if (entry.getValue().target.equals(targetId)) {
                iterator.remove();
                clearReviveActionBars(Bukkit.getPlayer(entry.getKey()),
                        Bukkit.getPlayer(targetId));
            }
        }
    }

    // ------------------------------------------------------------------
    // Next-round resurrection
    // ------------------------------------------------------------------

    /**
     * Brings back every still-downed / DEAD participant at the start of a new
     * round: clears DOWNED + DEAD in the session, removes their corpse and
     * revive-window tasks, and restores the online player at {@code spawn}
     * (ADVENTURE, full health, armor, perk effects). Returns how many were
     * brought back.
     */
    public int reviveAtRoundStart(final Location spawn) {
        final GameSession session = host.game.currentSession();
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return 0;
        }
        final Location destination = spawn != null ? spawn : host.game.activeSpawn();
        final java.util.List<UUID> revived = session.reviveAllAtRoundStart();
        if (revived.isEmpty()) {
            return 0;
        }
        final StringBuilder names = new StringBuilder();
        for (final UUID id : revived) {
            final GamePlayer gp = session.getPlayer(id);
            final Player target = Bukkit.getPlayer(id);
            if (gp != null) {
                reviveRuntime(target, gp, destination);
                if (names.length() > 0) {
                    names.append(", ");
                }
                names.append(gp.getName());
            }
        }
        host.plugin.getLogger().info("[revive] round " + session.getRound()
                + " auto-revived " + revived.size() + " player(s) at "
                + (destination == null ? "no-spawn" : destination.getBlockX() + ","
                + destination.getBlockY() + "," + destination.getBlockZ())
                + ": " + names);
        return revived.size();
    }

    // ------------------------------------------------------------------
    // Revive health (task-34)
    // ------------------------------------------------------------------

    /**
     * Health a revived participant gets back: half of their maximum health,
     * never below 1.0 HP. All three revive paths (hold-Shift rescue, Team
     * Machine Full Revive and next-round auto revive) go through
     * {@link #reviveRuntime}; rejoin is deliberately NOT changed by this rule.
     * Pure helper for the revival health table.
     */
    public static double reviveHealth(final double maxHealth) {
        return io.github.zombiesaa.core.session.ReviveRules.reviveHealth(maxHealth);
    }

    /** Restores a downed player at {@code location} (also used by Team Machine Full Revive). */
    void reviveRuntime(final Player target, final GamePlayer gp, final Location location) {
        // A revived player must never keep a pending DEAD deadline or an
        // in-progress hold-Shift revive aimed at them, whichever path revived
        // them (Shift, Team Machine Full Revive, next-round resurrection).
        cancelDeadline(gp.getUuid());
        cancelProgressForTarget(gp.getUuid());
        removeMarker(gp.getUuid());
        if (target == null || !target.isOnline()) {
            return;
        }
        target.setGameMode(org.bukkit.GameMode.ADVENTURE);
        if (location != null) {
            target.teleport(location);
        }
        final AttributeInstance maxHealth = target.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(gp.getMaxHealth());
        }
        // task-34: every revive path comes back at half health (50% of max,
        // at least 1.0 HP). MAX_HEALTH stays at the full value. The base value
        // is written BEFORE syncPerkEffects() below, so its "attribute changed"
        // branch sees oldBase == target and does not bump health back to full.
        target.setHealth(reviveHealth(gp.getMaxHealth()));
        target.setFireTicks(0);
        target.setFallDistance(0.0f);
        // task-43: every revive path (Shift rescue, Team Machine Full Revive,
        // next-round auto revive) re-pins foodLevel=20 / saturation=20 in case
        // hunger drained while the player was downed or spectating.
        if (!HungerLock.isLocked(target.getFoodLevel(), target.getSaturation())) {
            target.setFoodLevel(HungerLock.FOOD_LEVEL);
            target.setSaturation(HungerLock.SATURATION);
        }
        host.applyArmor(target, gp);
        host.game.syncPerkEffects(target, gp);
    }

    // ------------------------------------------------------------------
    // Cleanup / stale markers
    // ------------------------------------------------------------------

    /**
     * Removes revive markers left behind by a previous crash/restart. Normal
     * session end and quit already remove their own markers; this is only a
     * safety sweep over currently loaded worlds at enable/reload time.
     */
    void sweepStaleMarkers() {
        for (final World world : Bukkit.getWorlds()) {
            for (final org.bukkit.entity.Entity entity : world.getEntities()) {
                final var pdc = entity.getPersistentDataContainer();
                if (pdc.has(markerKey, PersistentDataType.BYTE)
                        || pdc.has(hologramKey, PersistentDataType.STRING)) {
                    entity.remove();
                }
            }
        }
    }

    /** True while {@code playerId} is downed (not yet DEAD) and locked to their death anchor. */
    boolean isDownedAnchored(final UUID playerId) {
        return playerId != null && downedAnchors.containsKey(playerId);
    }

    private void restoreFlySpeed(final UUID playerId) {
        final Float prev = savedFlySpeeds.remove(playerId);
        if (prev == null) {
            return;
        }
        final Player p = Bukkit.getPlayer(playerId);
        if (p != null && p.isOnline()) {
            p.setFlySpeed(Math.max(0.05f, Math.min(1.0f, prev)));
        }
    }

    private void restoreAllFlySpeeds() {
        for (final UUID id : new ArrayList<>(savedFlySpeeds.keySet())) {
            restoreFlySpeed(id);
        }
        savedFlySpeeds.clear();
    }

    private void removeMarker(final UUID targetId) {
        removeHologram(targetId);
        downedAnchors.remove(targetId);
        restoreFlySpeed(targetId);
        final Mannequin marker = downedMarkers.remove(targetId);
        if (marker != null) {
            markerToDowned.remove(marker.getUniqueId());
            if (marker.isValid()) {
                marker.remove();
            }
        }
    }

    /** Removes only the floating prompt, keeping the lying corpse for DEAD. */
    private void removeHologram(final UUID targetId) {
        final TextDisplay hologram = downedHolograms.remove(targetId);
        downExpiresAtTicks.remove(targetId);
        hologramLang.remove(targetId);
        hologramLastCountdown.remove(targetId);
        if (hologram != null && hologram.isValid()) {
            hologram.remove();
        }
    }

    /** Removes every floating prompt but keeps the lying corpses (GAME_OVER / session end). */
    private void removeAllHolograms() {
        for (final TextDisplay hologram : downedHolograms.values()) {
            if (hologram != null && hologram.isValid()) {
                hologram.remove();
            }
        }
        downedHolograms.clear();
        downExpiresAtTicks.clear();
        hologramLang.clear();
        hologramLastCountdown.clear();
    }

    void onPlayerQuit(final UUID playerId) {
        removeMarker(playerId);
        cancelDeadline(playerId);
        cancelProgressForTarget(playerId);
        final ReviveProgress ownProgress = reviveProgress.remove(playerId);
        if (ownProgress != null) {
            clearReviveActionBars(Bukkit.getPlayer(playerId),
                    Bukkit.getPlayer(ownProgress.target));
        }
    }

    void onSessionEnd() {
        stopTickTask();
        for (final BukkitTask task : downDeadlines.values()) {
            if (task != null) {
                try {
                    task.cancel();
                } catch (final RuntimeException ignored) {
                    // already cancelled
                }
            }
        }
        downDeadlines.clear();
        clearAllReviveActionBars();
        reviveProgress.clear();
        for (final Mannequin marker : downedMarkers.values()) {
            if (marker != null && marker.isValid()) {
                marker.remove();
            }
        }
        removeAllHolograms();
        downedMarkers.clear();
        markerToDowned.clear();
        downedAnchors.clear();
        restoreAllFlySpeeds();
    }
}
