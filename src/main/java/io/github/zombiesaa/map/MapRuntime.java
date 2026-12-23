package io.github.zombiesaa.map;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.GameRuntimeBase.TrackedZombie;
import io.github.zombiesaa.game.GameIntroText;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Map layer: real AA windows and doors, holograms, component displays, block
 * change journal and rollback, and spawn-area activation gating.
 */

public abstract class MapRuntime extends HudManager {

    protected MapRuntime(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }
    /** Last hologram text written per label stand (avoids re-setting the name every tick). */
    private final Map<UUID, String> componentLabelTexts = new HashMap<>();
    /**
     * task-49: last price Component written per component name-stand. Used to
     * detect when LuckyChestClaimService has temporarily repurposed the price
     * line ({@code <opener> is rolling...}): MapRuntime must not overwrite that
     * roll prompt; it retries once the service restores this exact Component.
     */
    private final Map<UUID, Component> componentLabelPriceComponents = new HashMap<>();
    /**
     * Last interaction target per player so the right-click / sneak prompt is
     * sent once when the target changes (2026-12-20: no per-tick actionbar
     * spam; the original shows a single yellow line while aiming at a machine).
     */
    private final Map<UUID, String> interactionHintTargets = new HashMap<>();
    /** Session that {@link #interactionHintTargets} belongs to; reset on a new game. */
    private GameSession interactionHintSession;
    /**
     * Name-stand UUID -> price-stand UUID for the two-line component holograms.
     * The name stand is the one tracked in {@code componentLabels}; the price
     * stand is its twin 0.25 blocks lower (same two-ArmorStand style as the
     * Lucky Chest claim text / the original map entity dumps).
     */
    private final Map<UUID, UUID> componentLabelPriceStands = new HashMap<>();
    /**
     * Visible floating-shop drop Item UUID -> component id. Only shops with
     * explicit interactionCells are registered, so right-clicking the actual
     * floating icon works for the Aim-cell shops without giving every other
     * display entity purchase behaviour.
     */
    private final Map<UUID, String> floatingShopDisplayComponents = new HashMap<>();
    /** Door id -> price-stand UUID; the name stand stays in {@code doorHolograms}. */
    private final Map<String, UUID> doorPriceHolograms = new HashMap<>();
    /** task-49: language last rendered on each door hologram (name + price). */
    private final Map<String, String> doorHologramLanguages = new HashMap<>();
    /**
     * Facing of the armor-shop set-preview stand: 180 degrees from the raw spawn
     * yaw (2026-12-19 feedback "把盔甲架调转180度"), so the sold set looks at
     * the player standing in front of the machine instead of at the wall.
     */
    private static final float ARMOR_DISPLAY_YAW = 180.0f;
    /**
     * Extra Y lift for the Armor Shop's hologram marker. After the Armor Shop's
     * drop Item was removed (2026-12-19 latest feedback "把盔甲店的物品删了")
     * the marker shared triggerY with the small gear armor stand at
     * (6.5, 72, 27.5) and its text was hidden by the stand model. A small armor
     * stand is ~0.99 block tall, so lifting the marker (and with it the name
     * tag rendered above it) by 1.6 keeps the label clearly above its head.
     */
    private static final double ARMOR_LABEL_LIFT = 1.6;
    /**
     * Extra Y lift for the Lucky Chest's hologram text only. 2026-12-20 15:34
     * user feedback ("Lucky Chest全息字给y提升1就完美了(默认和抽奖状态都提)"):
     * the whole text stack (static name/price and the roll/claim lines derived
     * from them in {@link io.github.zombiesaa.components.LuckyChestDisplayRules})
     * moves up 1.0, while the floating reward item stays at triggerY+0.9
     * (y 71.9 for the bundled y=71 double chest).
     */
    private static final double LUCKY_LABEL_LIFT = 1.0;

    /**
     * 2026-12-20 NamuWiki repair rules: per-window repair state — at most one
     * owner player plus that owner's single 1 s board timer
     * ({@link WindowRepairRules#advanceRepair}). This replaces the old
     * per-player {@code sneakRepairNextAt} timer, which let several players
     * repair the same window in parallel and sped it up.
     */
    private final Map<String, WindowRepairRules.RepairState> windowRepairStates = new HashMap<>();
    /** Session that {@link #windowRepairStates} belongs to; state is reset when a new session starts. */
    private GameSession windowRepairSession;

    /** Nearest window (by any board block) within {@code radius}, or null. */
    protected WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        WindowRuntime best = null;
        double bestDist = radius * radius;
        for (final WindowRuntime runtime : windowRuntimes.values()) {
            for (final BlockPos p : runtime.positions) {
                final double dx = loc.getX() - p.centerX();
                final double dy = loc.getY() - p.y();
                final double dz = loc.getZ() - p.centerZ();
                final double d = dx * dx + dy * dy + dz * dz;
                if (d < bestDist) {
                    bestDist = d;
                    best = runtime;
                    break;
                }
            }
        }
        return best;
    }

    /**
     * Whether {@code loc} is on the arena-interior side of a window. The interior
     * trigger (repair carpet) sits inside; the board centroid sits on the wall
     * plane, so the centroid -> trigger vector points inward.
     */
    protected boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
        if (runtime == null || runtime.positions.isEmpty()) {
            return true;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (final BlockPos p : runtime.positions) {
            cx += p.centerX();
            cz += p.centerZ();
        }
        cx /= runtime.positions.size();
        cz /= runtime.positions.size();
        final BlockPos t = runtime.definition.trigger();
        double nx = t.centerX() - cx;
        double nz = t.centerZ() - cz;
        final double len = Math.hypot(nx, nz);
        if (len < 1.0e-6) {
            return true;
        }
        nx /= len;
        nz /= len;
        return (loc.getX() - cx) * nx + (loc.getZ() - cz) * nz > 0.0;
    }

    /**
     * Interior standing spot at a window's repair trigger, used as the
     * pathfinding waypoint for a zombie walking through a fully broken window.
     * The trigger block is the light-gray carpet at floor level, so its block
     * Y is the standing Y (never the nearest player's Y, which may be on a
     * different level).
     */
    protected Location interiorWindowSpot(final WindowRuntime runtime) {
        if (activeWorld == null || runtime == null) {
            return null;
        }
        final BlockPos t = runtime.definition.trigger();
        return new Location(activeWorld, t.centerX(), t.y(), t.centerZ());
    }

    protected boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        if (runtime == null || session == null || session.getPhase() != GamePhase.RUNNING) {
            return false;
        }
        if (index < 0 || index >= runtime.positions.size() || runtime.broken[index]) {
            return false;
        }
        if (!session.breakWindowBoard(runtime.definition.id(), runtime.totalBoards())) {
            return false;
        }
        runtime.broken[index] = true;
        final BlockPos pos = runtime.positions.get(index);
        final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
        setSessionBlock(block, Material.AIR.createBlockData());
        playWorldSound(block.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 1.0f, 1.0f);
        return true;
    }

    // --------------------------------------------------------------- windows

    protected void initWindowRuntimes() {
        windowRuntimes.clear();
        for (final WindowDefinition definition : activeMap.windows()) {
            final WindowRuntime runtime = new WindowRuntime(definition);
            for (final BlockPos pos : definition.blocks()) {
                final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                BlockData original = block.getBlockData().clone();
                if (block.getType().isAir()) {
                    if (definition.boardBlock().isBlank()) {
                        plugin.getLogger().warning("Window '" + definition.id()
                                + "' board at " + pos + " is already air and has no board-block; skipping");
                        continue;
                    }
                    try {
                        original = Bukkit.createBlockData(definition.boardBlock());
                        plugin.getLogger().info("Window '" + definition.id() + "' board at " + pos
                                + " is air at start; will use configured " + definition.boardBlock()
                                + " when repaired");
                    } catch (final IllegalArgumentException ex) {
                        plugin.getLogger().warning("Window '" + definition.id()
                                + "' has invalid board-block '" + definition.boardBlock() + "'; skipping " + pos);
                        continue;
                    }
                }
                runtime.positions.add(pos);
                runtime.originalData.add(original.clone());
            }
            // Decorative sill (lower oak-slab row): left strictly in place, never
            // broken, reset or counted in repairs. Only warn if it is missing
            // from the live world so a mis-marked window is easy to spot.
            for (final BlockPos sillPos : definition.sill()) {
                final Block sillBlock = activeWorld.getBlockAt(sillPos.x(), sillPos.y(), sillPos.z());
                if (sillBlock.getType().isAir()) {
                    plugin.getLogger().warning("Window '" + definition.id() + "' sill at " + sillPos
                            + " is air in the live world (decorative; left as-is)");
                }
            }
            if (runtime.positions.isEmpty()) {
                plugin.getLogger().warning("Window '" + definition.id()
                        + "' has no non-air board blocks in the live world; repair disabled for this window");
            } else {
                windowRuntimes.put(definition.id(), runtime);
            }
        }
    }

    protected void handleWindowClick(final Player player, final GamePlayer gp, final WindowDefinition window) {
        final WindowRuntime runtime = windowRuntimes.get(window.id());
        if (runtime == null || runtime.totalBoards() == 0) {
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "This window has no repairable boards.",
                    "这扇窗户没有可修复的窗板。"), NamedTextColor.RED));
            return;
        }
        final GameSession.WindowRepairResult result = session.repairWindowBoard(
                window.id(), runtime.totalBoards(), gp.getUuid());
        switch (result.outcome()) {
            case REPAIRED -> {
                final int index = runtime.lastBroken();
                if (index >= 0) {
                    runtime.broken[index] = false;
                    final BlockPos pos = runtime.positions.get(index);
                    final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                    setSessionBlock(block, runtime.originalData.get(index).clone());
                    playWorldSound(block.getLocation(), Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.85f, 1.5f);
                    if (result.brokenBoards() == 0) {
                        playWorldSound(block.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.9f, 4.0f);
                    }
                }
                // 2026-12-20 text fidelity C-4: the old "+N G  Window repaired
                // (fully repaired|N broken left)" actionbar is replaced by the
                // original chat wording. Every board still pays, and the final
                // board announces the fully repaired window.
                if (result.brokenBoards() == 0) {
                    player.sendMessage(Component.text(
                            MapInterfaceText.windowFullyRepaired(LocalizedText.lang(player)),
                            NamedTextColor.GREEN));
                }
                // 2026-12-20 09:xx feedback ("修窗户显示的金币也应该显示在聊天栏
                // 中"): the repair reward is already credited by
                // repairWindowBoard — including the Double Gold multiplier
                // (10 G -> 20 G) — so also send the standard gold chat line
                // "+10 Gold" / "+20 Gold" (gold colour, no running-balance
                // suffix, no Critical Hit / source tag, matching other gold
                // lines). The original's progress lines are chat, not actionbar.
                if (result.reward() > 0L) {
                    sendGoldChat(player, result.reward(), false);
                }
                updateHud();
            }
            case NO_DAMAGE -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "This window is intact.", "这扇窗户完好无损。"), NamedTextColor.YELLOW));
            case NOT_RUNNING -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            default -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "You cannot repair that window.", "你无法修复那扇窗户。"), NamedTextColor.RED));
        }
    }

    // ----------------------------------------------------------------- doors

    protected void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        final GameSession.DoorResult result = session.tryOpenDoor(door.id(), door.cost(), gp.getUuid());
        switch (result.outcome()) {
            case OPENED -> {
                for (final BlockPos pos : door.blocks()) {
                    final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                    setSessionBlock(block, Material.AIR.createBlockData());
                }
                // 2026-12-20 in-game chat screenshot: "<player> opened <door>!"
                // (player AQUA, "opened"/"!" gray, door name bold green). The
                // cost/remaining-gold sentence is replaced; charging and the
                // door-open sound are unchanged; the [door] opened log is FINE
                // (2026-12-20 log-noise cleanup, hidden under INFO).
                broadcastDoorOpened(player.getName(), door.name());
                for (final Player online : onlineParticipants()) {
                    // 2026-12-20 sound fidelity: the original door is wood, so
                    // use the wooden-door creak (was BLOCK_IRON_DOOR_OPEN).
                    // 2026-12-20 14:5x xAlign in-game listening: wooden_door.open
                    // with pitch 2.0 (volume stays 1.0).
                    online.playSound(online.getLocation(), Sound.BLOCK_WOODEN_DOOR_OPEN, 1.0f, 2.0f);
                }
                plugin.getLogger().fine("[door] opened " + door.id() + " by " + player.getName()
                        + " for " + result.cost() + " G (blocks=" + door.blocks().size() + ")");
                removeDoorHologram(door.id());
                updateHud();
            }
            case ALREADY_OPEN -> feedback(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already open.", "{0} 已经打开了。",
                    TextNames.area(door.name(), lang)), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                feedback(player, lang -> Component.text(TextLang.fmt(lang,
                        "Need {0} G to open {1} (you have {2} G).",
                        "需要 {0} 金币才能打开 {1}（你拥有 {2} 金币）。",
                        door.cost(), TextNames.area(door.name(), lang), result.remainingGold()),
                        NamedTextColor.RED));
                plugin.getLogger().fine("[door] " + player.getName() + " lacked gold for " + door.id()
                        + " need=" + result.cost() + " have=" + result.remainingGold());
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            }
            case NOT_RUNNING -> feedback(player, lang -> Component.text(TextLang.pick(lang,
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            default -> feedback(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot open that door.", "你无法打开那扇门。"), NamedTextColor.RED));
        }
    }

    /**
     * [remake] Original door-opened chat line (2026-12-20 screenshot):
     * {@code <player> opened <door>!} — player name aqua, "opened" and "!" gray,
     * door name bold green (e.g. {@code PanGibson opened Bumper Cars!}).
     * Sent to every online participant.
     */
    private void broadcastDoorOpened(final String playerName, final String doorName) {
        // 2026-12-20 screenshot 04_12.16.12: the same line appears twice — once
        // as the centre-screen banner and once in the bottom-left chat. User
        // feedback 13:5x: the banner stays visible for about 4 s (500/3000/500).
        // 2026-12-20 17:2x feedback (“开门提示改子标题”): the big title line is
        // left EMPTY and the "<player> opened <door>!" line is the SUBTITLE;
        // duration and the chat line are unchanged.
        // task-49: both the chat line and the subtitle are rendered per player
        // in that player's own language; the door display name is localised too.
        for (final Player online : onlineParticipants()) {
            if (online != null && online.isOnline()) {
                final String lang = LocalizedText.lang(online);
                online.sendMessage(doorOpenedMessage(playerName, doorName, lang));
                online.showTitle(doorOpenedTitle(playerName, doorName, lang));
            }
        }
    }

    /**
     * Builds the door-opened centre-screen banner: an empty big title, the
     * original door line as the subtitle, and the unchanged ≈4 s timing
     * (500 ms fade-in / 3000 ms stay / 500 ms fade-out). Exposed as a pure
     * factory so {@code RuntimeSelfTest} can assert title/subtitle/timing.
     */
    public static Title doorOpenedTitle(final String playerName, final String doorName) {
        return doorOpenedTitle(playerName, doorName, TextLang.EN);
    }

    /**
     * task-49: localised door-opened banner (empty big title, localised door
     * message as subtitle, unchanged 4 s timing 500/3000/500).
     */
    public static Title doorOpenedTitle(final String playerName, final String doorName,
                                        final String lang) {
        return Title.title(Component.empty(), doorOpenedMessage(playerName, doorName, lang),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(3000), Duration.ofMillis(500)));
    }

    /** Builds the original door line: player aqua, "opened" gray, door bold green, "!" gray. */
    public static Component doorOpenedMessage(final String playerName, final String doorName) {
        return doorOpenedMessage(playerName, doorName, TextLang.EN);
    }

    /**
     * task-49: localised door line. EN keeps the original segments; ZH renders
     * {@code <player> 打开了 <door>！} with the same AQUA / GRAY / GREEN-bold /
     * GRAY colour roles and a localised door display name.
     */
    public static Component doorOpenedMessage(final String playerName, final String doorName,
                                              final String lang) {
        final String displayDoor = TextNames.area(doorName, lang);
        if (TextLang.isChinese(lang)) {
            return Component.text(playerName, NamedTextColor.AQUA)
                    .append(Component.text(" 打开了 ", NamedTextColor.GRAY))
                    .append(Component.text(displayDoor, NamedTextColor.GREEN, TextDecoration.BOLD))
                    .append(Component.text("！", NamedTextColor.GRAY));
        }
        return Component.text(playerName, NamedTextColor.AQUA)
                .append(Component.text(" opened ", NamedTextColor.GRAY))
                .append(Component.text(displayDoor, NamedTextColor.GREEN, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.GRAY));
    }

    protected void restoreBlocks() {
        final World world = activeWorld;
        if (world == null) {
            return;
        }
        for (int i = blockChanges.size() - 1; i >= 0; i--) {
            final BlockChange change = blockChanges.get(i);
            try {
                world.getBlockAt(change.pos().x(), change.pos().y(), change.pos().z())
                        .setBlockData(change.original().clone(), false);
            } catch (final RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Could not restore block at " + change.pos(), ex);
            }
        }
    }

    protected void setSessionBlock(final Block block, final BlockData data) {
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (recordedChanges.add(pos)) {
            blockChanges.add(new BlockChange(pos, block.getBlockData().clone()));
        }
        block.setBlockData(data, false);
    }

    /**
     * Task-39 UFO-only selective rollback: restores and forgets session blocks
     * at exactly {@code positions}, leaving every other recorded change intact
     * (broken windows, opened doors, task-45/46/48 and i18n changes must never
     * be rolled back at a normal round boundary). Only positions previously
     * changed through {@link #setSessionBlock(Block, BlockData)} have a record;
     * unknown positions are ignored. Do not call {@link #restoreBlocks()} for
     * transient UFO visuals at round end — that method intentionally restores
     * the whole session.
     */
    protected void restoreSessionBlocks(final java.util.Set<BlockPos> positions) {
        final World world = activeWorld;
        if (world == null || positions == null || positions.isEmpty()) {
            return;
        }
        for (int i = blockChanges.size() - 1; i >= 0; i--) {
            final BlockChange change = blockChanges.get(i);
            if (!positions.contains(change.pos())) {
                continue;
            }
            try {
                world.getBlockAt(change.pos().x(), change.pos().y(), change.pos().z())
                        .setBlockData(change.original().clone(), false);
            } catch (final RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING,
                        "Could not restore UFO block at " + change.pos(), ex);
            }
            blockChanges.remove(i);
            recordedChanges.remove(change.pos());
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Area a spawn point belongs to, resolved through its owning window. */
    protected String spawnAreaOf(final SpawnPointDefinition point) {
        final String wid = point.windowId();
        if (wid != null && !wid.isBlank() && activeMap != null) {
            for (final WindowDefinition window : activeMap.windows()) {
                if (window.id().equals(wid)) {
                    return window.area();
                }
            }
        }
        return "";
    }

    /**
     * A spawn area is active when it is the always-open Park Entrance, or when
     * the door that unlocks it has already been bought in this session. This is
     * how zombies are kept to the main area before doors are implemented, while
     * still supporting the future free-roam door system.
     */
    protected boolean isSpawnAreaActive(final String area) {
        if (area == null || area.isBlank()) {
            return true;
        }
        if (activeMap == null) {
            // No active map (legacy path): preserve AA's hard-coded Park Entrance.
            if (area.equalsIgnoreCase("park_entrance")) {
                return true;
            }
        } else if (activeMap.isStartArea(area)) {
            // Configured start-areas (aa.yml: [park_entrance]); maps without
            // start-areas keep the legacy park_entrance fallback inside
            // MapDefinition.isStartArea.
            return true;
        }
        if (activeMap != null && session != null) {
            for (final DoorDefinition door : activeMap.doors()) {
                if (area.equalsIgnoreCase(door.area()) && session.isDoorOpen(door.id())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Shift-to-repair, aligned with the NamuWiki original rules (2026-12-20):
     * hold sneak for 1 s → one board repaired and +10 G.
     *
     * <ul>
     *   <li><b>Repair carpet plus one block around it</b>
     *       ({@link WindowRepairRules#withinRepairRange}): horizontal distance
     *       to the repair-trigger block centre ≤ 2.0 (the 1×3 AA carpet ends are
     *       at 1.0, the user-required ring outside it at 2.0), feet on the
     *       trigger's floor / the floor right next to it. Replaces the old
     *       1.0-block centre-only radius.</li>
     *   <li><b>Blocked only by a zombie that can break this window</b>
     *       ({@link #windowUnderAttack} → {@link WindowRepairRules#canBreakWindow}):
     *       a live tracked zombie on the EXTERIOR side within
     *       {@code windowBreakRadius} of an intact board of this window (break
     *       cooldown irrelevant). Interior zombies (inside the room) and
     *       distant zombies never block — you can still repair with enemies
     *       inside. The old “any zombie within 4 blocks of the player”
     *       interrupt is gone.</li>
     *   <li><b>One repairer per window</b> ({@link WindowRepairRules#advanceRepair}):
     *       the window has one owner (current owner kept while eligible; when
     *       free, the nearest eligible sneaker claims it, ties by participant
     *       order). Other players squatting at the same window are silently
     *       ignored — no extra progress, no gold. Only the owner's 1 s timer
     *       advances, so four players at one window still repair one board per
     *       second in total.</li>
     *   <li>1 s per board: first board after a 1 s preamble, then one per second
     *       while the owner stays sneaking in range. The +10 G reward (Double
     *       Gold ×2) and the gold chat line come from
     *       {@link GameSession#repairWindowBoard} / {@code handleWindowClick}.</li>
     *   <li>[remake] A blocking zombie resets the window's progress (owner and
     *       timer cleared). The first tick of a blocking episode sends one red
     *       “Repair blocked — zombies are breaking this window!” plus a
     *       villager-no sound to the (would-be) repairer; further blocked ticks
     *       do not repeat it.</li>
     * </ul>
     */
    protected void tickSneakRepairs() {
        if (session == null || session.getPhase() != GamePhase.RUNNING || activeWorld == null || activeMap == null) {
            return;
        }
        // A new game gets a fresh GameSession: drop the previous game's
        // per-window owners/timers (this also covers cleanup paths without
        // touching the old sneakRepairNextAt cleanup hooks).
        if (windowRepairSession != session) {
            windowRepairStates.clear();
            windowRepairSession = session;
        }
        final long now = System.currentTimeMillis();
        // Forget windows that are no longer damaged (repaired / missing) so a
        // future break of the same window starts with a fresh owner + 1 s timer.
        windowRepairStates.keySet().removeIf(id -> {
            final WindowRuntime rt = windowRuntimes.get(id);
            return rt == null || rt.remainingIntact() == rt.totalBoards();
        });
        for (final WindowDefinition window : activeMap.windows()) {
            final WindowRuntime runtime = windowRuntimes.get(window.id());
            if (runtime == null || runtime.totalBoards() == 0
                    || runtime.remainingIntact() == runtime.totalBoards()) {
                windowRepairStates.remove(window.id());
                continue;
            }
            // Eligible = online participant, sneaking, not downed, within the
            // repair reach of this window's trigger (the 1×3 carpet plus one
            // block around it). Ordered nearest-first (ties keep the session
            // participant order), so a free window goes to the closest sneaker.
            final BlockPos trigger = window.trigger();
            final List<UUID> candidates = new ArrayList<>();
            for (final GamePlayer gp : session.getPlayers()) {
                final Player p = Bukkit.getPlayer(gp.getUuid());
                if (p == null || !p.isOnline() || !p.isSneaking() || gp.isDowned()) {
                    continue;
                }
                final Location loc = p.getLocation();
                if (WindowRepairRules.withinRepairRange(loc.getX(), loc.getY(), loc.getZ(),
                        trigger.x(), trigger.y(), trigger.z())) {
                    candidates.add(gp.getUuid());
                }
            }
            if (candidates.size() > 1) {
                candidates.sort(java.util.Comparator.comparingDouble(pid -> {
                    final Player p = Bukkit.getPlayer(pid);
                    if (p == null) {
                        return Double.MAX_VALUE;
                    }
                    final Location l = p.getLocation();
                    final double dx = l.getX() - trigger.centerX();
                    final double dz = l.getZ() - trigger.centerZ();
                    return dx * dx + dz * dz;
                }));
            }
            final boolean blocked = windowUnderAttack(runtime);
            final WindowRepairRules.RepairState previousRepair = windowRepairStates.get(window.id());
            final WindowRepairRules.RepairTick tick = WindowRepairRules.advanceRepair(
                    previousRepair, candidates, blocked, now);
            if (tick.outcome() == WindowRepairRules.RepairOutcome.IDLE) {
                windowRepairStates.remove(window.id());
            } else {
                windowRepairStates.put(window.id(), tick.state());
            }
            if (tick.started() && tick.actor() != null) {
                final Player owner = Bukkit.getPlayer(tick.actor());
                if (owner != null) {
                    // User feedback: the crouch/repair sound plays as soon as the
                    // player starts repairing (not only when the board pops).
                    playWorldSound(owner.getLocation(), Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.9f, 1.5f);
                    // 2026-12-20 text fidelity C-4: the original tells the
                    // repairer to keep holding sneak when the 1 s repair starts.
                    owner.sendMessage(Component.text(
                            MapInterfaceText.repairing(LocalizedText.lang(owner)), NamedTextColor.GREEN));
                }
            }
            // The pure state machine has one generic IDLE outcome; the map layer
            // distinguishes the two original stop messages from the player's
            // state at that moment.
            if (tick.outcome() == WindowRepairRules.RepairOutcome.IDLE
                    && previousRepair != null && previousRepair.owner() != null) {
                final Player stopped = Bukkit.getPlayer(previousRepair.owner());
                if (stopped != null && stopped.isOnline()) {
                    final GamePlayer stoppedGp = session.getPlayer(previousRepair.owner());
                    if (stoppedGp == null || !stoppedGp.isDowned()) {
                        final Location loc = stopped.getLocation();
                        final boolean stillInRange = WindowRepairRules.withinRepairRange(
                                loc.getX(), loc.getY(), loc.getZ(),
                                trigger.x(), trigger.y(), trigger.z());
                        final String stoppedLang = LocalizedText.lang(stopped);
                        final String line = stopped.isSneaking() && !stillInRange
                                ? MapInterfaceText.repairStoppedOutOfRange(stoppedLang)
                                : MapInterfaceText.repairStoppedSneak(stoppedLang);
                        stopped.sendMessage(Component.text(line, NamedTextColor.RED));
                    }
                }
            }
            if (tick.notifyBlocked() && tick.actor() != null) {
                final Player target = Bukkit.getPlayer(tick.actor());
                if (target != null) {
                    // 2026-12-20 text fidelity C-4: the original chat line.
                    target.sendMessage(Component.text(
                            MapInterfaceText.repairBlockedByEnemies(LocalizedText.lang(target)),
                            NamedTextColor.RED));
                    target.playSound(target.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                }
            }
            if (tick.outcome() == WindowRepairRules.RepairOutcome.REPAIR && tick.actor() != null) {
                final Player owner = Bukkit.getPlayer(tick.actor());
                final GamePlayer gp = session.getPlayer(tick.actor());
                if (owner != null && gp != null) {
                    handleWindowClick(owner, gp, window);
                }
            }
        }
    }

    /**
     * Whether any live tracked zombie is in a “can break this window” state for
     * {@code runtime}: NOT on the interior side of the window and within
     * {@code windowBreakRadius} of at least one intact board of this window
     * ({@link WindowRepairRules#canBreakWindow}).
     *
     * <p>2026-12-20 NamuWiki: “적들이 창문을 부술 수 있는 상태에서는 수리되지
     * 않는다” — enemies that can break the window block the repair, but enemies
     * INSIDE the room do not (the original still lets you repair with zombies
     * inside), and distant enemies do not either. A zombie waiting out its
     * break cooldown next to the boards still counts (the cooldown is not
     * consulted). The window-break loop in ZombieManager uses the same
     * predicate, so an interior zombie neither blocks nor breaks.</p>
     */
    protected boolean windowUnderAttack(final WindowRuntime runtime) {
        if (runtime == null || runtime.remainingIntact() == 0 || zombies.isEmpty()) {
            return false;
        }
        final List<BlockPos> intactBoards = new ArrayList<>();
        for (int i = 0; i < runtime.positions.size(); i++) {
            if (!runtime.broken[i]) {
                intactBoards.add(runtime.positions.get(i));
            }
        }
        if (intactBoards.isEmpty()) {
            return false;
        }
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead() || entity.getHealth() <= 0.0) {
                continue;
            }
            final Location loc = entity.getLocation();
            if (WindowRepairRules.canBreakWindow(isInteriorSide(runtime, loc),
                    loc.getX(), loc.getY(), loc.getZ(), intactBoards, windowBreakRadius)) {
                return true;
            }
        }
        return false;
    }

    /** Door interaction: clicking the trigger OR any of the door's body blocks opens it. */
    protected Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        if (pos == null || activeMap == null) {
            return Optional.empty();
        }
        for (final DoorDefinition door : activeMap.doors()) {
            if (door.trigger().equals(pos) || door.blocks().contains(pos)) {
                return Optional.of(door);
            }
        }
        return Optional.empty();
    }

    /**
     * Forgiving door interaction (2026-12-19 19:4x rework after "木门还是打不开"):
     * also match the nearest door when the clicked block is within {@code radius}
     * of the door trigger or any of its body blocks. The re-marked door bodies do
     * not always cover every visible wooden/stair block the player naturally
     * right-clicks, so a 2.5-block halo keeps the door usable without hijacking
     * component clicks (components are checked first).
     */
    protected Optional<DoorDefinition> doorNear(final BlockPos pos, final double radius) {
        if (pos == null || activeMap == null || radius <= 0.0) {
            return Optional.empty();
        }
        DoorDefinition best = null;
        double bestDist = radius * radius;
        for (final DoorDefinition door : activeMap.doors()) {
            double d = distanceSquared(pos, door.trigger());
            if (d <= bestDist) {
                bestDist = d;
                best = door;
            }
            for (final BlockPos block : door.blocks()) {
                d = distanceSquared(pos, block);
                if (d <= bestDist) {
                    bestDist = d;
                    best = door;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static double distanceSquared(final BlockPos a, final BlockPos b) {
        final double dx = a.x() - b.x();
        final double dy = a.y() - b.y();
        final double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }

    /** Floating name/price holograms above each door (removed on cleanup/opened). */
    protected void spawnDoorHolograms() {
        clearDoorHolograms();
        if (activeWorld == null || activeMap == null) {
            return;
        }
        for (final DoorDefinition door : activeMap.doors()) {
            final BlockPos t = door.trigger();
            final Location loc = new Location(activeWorld, t.centerX(), t.y() + 2.2, t.centerZ());
            final String lang = nearestParticipantLanguage(loc);
            try {
                // 2026-12-20 screenshot 04_11.44.18 / 11.47.41: doors use the
                // same two-line style as machines — green door name over a gold
                // "1,500 Gold" price — with the same plain marker ArmorStand
                // style as the Lucky Chest floating text (no background, no
                // TextDisplay scale).
                // task-49: initial door holograms use the nearest participant's
                // language (EN when nobody is nearby); refreshed on HUD ticks.
                final org.bukkit.entity.ArmorStand priceStand = spawnHologramLine(
                        loc.clone(), Component.text(ComponentHologramText.gold(door.cost(), lang),
                                NamedTextColor.GOLD), true);
                final org.bukkit.entity.ArmorStand nameStand = spawnHologramLine(
                        loc.clone().add(0.0, 0.25, 0.0),
                        Component.text(TextNames.area(door.name(), lang), NamedTextColor.GREEN), true);
                doorHolograms.put(door.id(), nameStand.getUniqueId());
                doorPriceHolograms.put(door.id(), priceStand.getUniqueId());
                doorHologramLanguages.put(door.id(), lang);
            } catch (final RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Could not spawn door hologram for " + door.id(), ex);
            }
        }
    }

    protected void clearDoorHolograms() {
        if (activeWorld != null) {
            for (final UUID id : doorHolograms.values()) {
                final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
                if (entity != null) {
                    entity.remove();
                }
            }
            for (final UUID id : doorPriceHolograms.values()) {
                final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
                if (entity != null) {
                    entity.remove();
                }
            }
        }
        doorHolograms.clear();
        doorPriceHolograms.clear();
        doorHologramLanguages.clear();
    }

    protected void removeDoorHologram(final String doorId) {
        doorHologramLanguages.remove(doorId);
        final UUID id = doorHolograms.remove(doorId);
        if (id != null) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        final UUID priceId = doorPriceHolograms.remove(doorId);
        if (priceId != null) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(priceId);
            if (entity != null) {
                entity.remove();
            }
        }
    }

    /**
     * task-49: refreshes each door's name/price hologram in its nearest
     * participant's language. Language is cached per door; the shared
     * ArmorStand text is rewritten only when the selected language changes
     * (no per-tick metadata churn, no flicker). EN when nobody is nearby.
     */
    private void updateDoorHologramTexts() {
        if (session == null || activeMap == null) {
            return;
        }
        for (final DoorDefinition door : activeMap.doors()) {
            final UUID nameId = doorHolograms.get(door.id());
            if (nameId == null) {
                continue;
            }
            final Entity nameEntity = Bukkit.getEntity(nameId);
            if (!(nameEntity instanceof org.bukkit.entity.ArmorStand nameStand)
                    || !nameStand.isValid()) {
                continue;
            }
            final String lang = nearestParticipantLanguage(nameStand.getLocation());
            if (lang.equals(doorHologramLanguages.get(door.id()))) {
                continue;
            }
            doorHologramLanguages.put(door.id(), lang);
            nameStand.customName(Component.text(TextNames.area(door.name(), lang),
                    NamedTextColor.GREEN));
            final UUID priceId = doorPriceHolograms.get(door.id());
            if (priceId != null) {
                final Entity priceEntity = Bukkit.getEntity(priceId);
                if (priceEntity instanceof org.bukkit.entity.ArmorStand priceStand
                        && priceStand.isValid()) {
                    priceStand.customName(Component.text(
                            ComponentHologramText.gold(door.cost(), lang), NamedTextColor.GOLD));
                }
            }
        }
    }

    /**
     * Floating icon + name/price above every purchasable machine/shop
     * (perk machine, perk vending machine, ultimate, lucky chest, team machine,
     * power switch, ammo refill point, weapon shops), mirroring the original
     * "floating item + hologram" style. The float position is the centroid of
     * the component's main and extra triggers, so a double-chest display
     * (Lucky Chest) floats midway between its two halves.
     *
     * <p>The Armor Shop (2026-12-19 “把盔甲店的物品删了”), the Lucky Chest
     * (14:4x: its own double chest is the machine body) and — since 2026-12-20
     * 17:2x feedback “删终极机器悬浮铁砧” — the Ultimate Machine deliberately
     * get no floating drop Item: only their name/price hologram remains (plus
     * the Armor Shop's small armor-stand gear preview). See
     * {@link #componentDisplayIcon}.</p>
     */
    protected void spawnComponentDisplays() {
        clearComponentDisplays();
        if (activeWorld == null || activeMap == null) {
            return;
        }
        int index = 0;
        for (final ComponentDefinition component : activeMap.components()) {
            // Provisional practice-hall fixtures are hidden from the arena HUD:
            // they cluster around the spawn and their long labels piled up on
            // top of the real Armor Shop. Real machines keep their holograms.
            if (!component.confirmed()) {
                index++;
                continue;
            }
            // Displays float over the average of every trigger block (main +
            // extra-triggers), so the double Lucky Chest's label is centered
            // between its two halves; single-trigger components are unchanged.
            final List<BlockPos> triggers = component.allTriggers();
            double sx = 0.0;
            double sy = 0.0;
            double sz = 0.0;
            for (final BlockPos p : triggers) {
                sx += p.centerX();
                sy += p.y();
                sz += p.centerZ();
            }
            final double count = triggers.size();
            final Location loc = new Location(activeWorld, sx / count, sy / count, sz / count);
            // 2026-12-19 (rework after feedback "纠正 y 轴怎么把 x 搞乱了"): keep
            // the X/Z exactly at the trigger centroid — only the Y offset was
            // wrong. Do NOT re-anchor horizontally.
            final Location displayBase = loc.clone();
            // 2026-12-20 14:5x user feedback: `/setblock 15 76 -8` — the Bumper
            // Cars vending machine's hologram must sit exactly at block
            // (15,76,-8), i.e. display center (15.5, 76.0, -7.5), instead of
            // following the oak_button trigger at (14,72,-7).
            final boolean vendingHologram = component.type() == ComponentType.PERK_VENDING;
            if (vendingHologram) {
                displayBase.setX(15.5);
                displayBase.setY(76.0);
                displayBase.setZ(-7.5);
            }
            // 2026-12-20 15:4x user feedback: `/setblock 20 75 32` — the Ultimate
            // Machine's hologram TEXT (name + price) must sit at block (20,75,32),
            // i.e. label center (20.5, 75.0, 32.5): price line y=75.0, name line
            // y=75.25. Only the description moves; the Ultimate Machine's
            // floating ANVIL drop icon is removed entirely (2026-12-20 17:2x
            // feedback “删终极机器悬浮铁砧”), so it spawns no drop Item at all.
            final boolean ultimateHologram = component.type() == ComponentType.ULTIMATE_MACHINE;
            final Location labelBase = displayBase.clone();
            if (ultimateHologram) {
                labelBase.setX(20.5);
                labelBase.setY(75.0);
                labelBase.setZ(32.5);
            }
            final boolean armorShop = component.type() == ComponentType.ARMOR_SHOP;
            // Floating drop-item icon for this component type; null = no drop
            // Item at all (Armor Shop, Lucky Chest, Ultimate Machine). The
            // type -> icon table lives in the pure ComponentDisplayRules.
            final Material icon = componentDisplayIcon(component.type(), component.weaponId());
            // Live text: the Ammo Refill price follows the current round and the
            // armor ladder / weapon ownership follow the nearest player, so the
            // hologram is refreshed every HUD tick (see
            // updateComponentLabelVisibility).
            // task-49: the shared two-line label uses the nearest participant's
            // language at spawn (EN if none); updateComponentLabelVisibility
            // re-renders it per tick and includes the language in its cache key.
            final String labelLang = nearestParticipantLanguage(labelBase);
            final ComponentHologramText.Hologram hologram = componentHologram(component, null,
                    session == null ? 0 : session.getRound(), false, labelLang);
            // 2026-12-19 20:0x user feedback ("悬浮物品仍然高一格"): put the
            // dropped item in the air block the trigger sits in (directly above
            // the machine's top face) instead of one block higher. When the
            // trigger block itself is solid, hover one block above it so the item
            // never spawns inside the machine.
            final Block baseBlock = activeWorld.getBlockAt(displayBase.getBlockX(),
                    displayBase.getBlockY(), displayBase.getBlockZ());
            final double standOffset = 0.0;
            // 2026-12-19 newest feedback: every machine display is standardised
            // to the Park Entrance quartz-stair look — the dropped item floats
            // at triggerY+1 (=y 73 for the y72 machines) and the hologram text
            // sits on the quartz stair at triggerY (=y 72). A solid machine body
            // under the display (a full opaque block, or a chest — see
            // isSolidTriggerBlock) keeps item at triggerY+2 and label at
            // triggerY+1 so neither is buried inside the block.
            //
            // 2026-12-19 audit fix: the old test was just Material.isOccluding().
            // Paper 26.2 derives that from BlockState.isRedstoneConductor on the
            // default block state; a chest is not a full collision cube (14/16
            // high), so isOccluding() is false even though the chest is clearly a
            // solid machine body. The Lucky Chest's double-chest centroid
            // (-23, 71, 32) therefore dropped its item at y72 and label at y71,
            // buried inside the chest. isSolidTriggerBlock() lists chests
            // explicitly; stairs/buttons/air triggers stay item y+1 / label y.
            final boolean solidTrigger = isSolidTriggerBlock(baseBlock.getType());
            final double itemOffset = solidTrigger ? 2.0 : 1.0;
            // The Armor Shop has no drop Item any more (icon == null below), so
            // its marker would sit exactly on the gear stand at triggerY and be
            // swallowed by the model; ARMOR_LABEL_LIFT raises it above the head.
            // The vending hologram has an exact user-specified block, so keep
            // its price line at y76.0 / name line at y76.25 regardless of the
            // block under it; every other machine keeps the existing offset.
            final boolean luckyChest = component.type() == ComponentType.LUCKY_CHEST;
            // 2026-12-20 15:34 feedback: Lucky Chest hologram text (static and
            // roll/claim states) goes one block higher; the floating reward item
            // offset (itemOffset) is untouched. Other machines keep their offset.
            // 2026-12-20 15:4x: the Ultimate Machine's text is pinned to its own
            // fixed labelBase (20.5, 75.0, 32.5), so it takes no extra offset.
            final double labelOffset = vendingHologram ? 0.0
                    : ultimateHologram ? 0.0
                            : (solidTrigger ? 1.0 : 0.0)
                                    + (armorShop ? ARMOR_LABEL_LIFT : 0.0)
                                    + (luckyChest ? LUCKY_LABEL_LIFT : 0.0);
            try {
                // 2026-12-20 13:5x feedback: use the exact Lucky Chest floating
                // text style — two independent invisible marker ArmorStands with
                // one plain line each (name above price), no background and the
                // default name-tag font size. The distance-based "only the
                // nearest machine is visible" rule still toggles both stands.
                final Component priceComponent = Component.text(hologram.price(), NamedTextColor.GOLD);
                final org.bukkit.entity.ArmorStand priceStand = spawnHologramLine(
                        labelBase.clone().add(0.0, labelOffset, 0.0), priceComponent, false);
                final org.bukkit.entity.ArmorStand nameStand = spawnHologramLine(
                        labelBase.clone().add(0.0, labelOffset + 0.25, 0.0),
                        Component.text(hologram.name(), nameColor(hologram)), false);
                componentDisplays.add(nameStand.getUniqueId());
                componentDisplays.add(priceStand.getUniqueId());
                componentLabels.add(new ComponentLabel(index, labelBase.clone(), nameStand.getUniqueId()));
                componentLabelPriceStands.put(nameStand.getUniqueId(), priceStand.getUniqueId());
                componentLabelPriceComponents.put(nameStand.getUniqueId(), priceComponent);
                componentLabelTexts.put(nameStand.getUniqueId(),
                        componentLabelCacheKey(labelLang, hologram));
                // 2026-12-19 19:2x 用户反馈：悬浮图标应该是"掉落的物品"实体停在
                // 石英倒台阶上方，而不是一个顶着物品的隐形盔甲架。物品实体用
                // 无重力/不可拾取/不老化，全息字仍由上面的 marker 盔甲架显示。
                // 2026-12-20: 两行文字分别由上面的两个 marker 盔甲架显示。
                // Components without a floating drop Item (icon == null: Armor
                // Shop, Lucky Chest, Ultimate Machine) skip this drop Item
                // entirely, so nothing is dropped or registered; every other
                // machine still gets one.
                if (icon != null) {
                    final org.bukkit.entity.Item drop = activeWorld.dropItem(
                            displayBase.clone().add(0.0, itemOffset, 0.0), new ItemStack(icon));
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
                    componentDisplays.add(drop.getUniqueId());
                    if (FloatingShopInteractionRules.usesAimCells(component)) {
                        floatingShopDisplayComponents.put(drop.getUniqueId(), component.id());
                    }
                }
                if (armorShop) {
                    // The original armor shop shows a small armor stand wearing
                    // the set that is currently for sale.
                    final Location gearPos = displayBase.clone().add(0.0, standOffset, 0.0);
                    gearPos.setYaw(ARMOR_DISPLAY_YAW);
                    final org.bukkit.entity.ArmorStand gear = activeWorld.spawn(
                            gearPos,
                            org.bukkit.entity.ArmorStand.class, s -> {
                                s.setInvisible(false);
                                s.setMarker(false);
                                s.setSmall(true);
                                s.setGravity(false);
                                s.setInvulnerable(true);
                                s.setBasePlate(false);
                                s.setArms(true);
                                applyArmorSet(s, ArmorTier.LEATHER_SET);
                            });
                    componentDisplays.add(gear.getUniqueId());
                    armorDisplays.add(new ArmorDisplay(loc.clone(), gear.getUniqueId(), component.id()));
                }
            } catch (final RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Could not spawn display for " + component.id(), ex);
            }
            index++;
        }
    }

    /**
     * Whether a trigger block counts as a solid machine body for the display
     * offset rule (item at triggerY+2, label at triggerY+1). Plain
     * {@link Material#isOccluding()} is not enough: Paper 26.2 implements it as
     * {@code BlockState.isRedstoneConductor} on the default block state, which
     * requires a motion-blocking <em>full</em> collision cube. A chest is only
     * 14/16 blocks tall, so it reports {@code false} and must be listed here
     * explicitly (CHEST/TRAPPED_CHEST/ENDER_CHEST). Stairs, buttons and air
     * triggers deliberately stay non-solid so the Park Entrance machines keep
     * the item y+1 / label y look.
     */
    private static boolean isSolidTriggerBlock(final Material type) {
        if (type == null) {
            return false;
        }
        if (type.isOccluding()) {
            return true;
        }
        return switch (type) {
            case CHEST, TRAPPED_CHEST, ENDER_CHEST -> true;
            default -> false;
        };
    }

    /**
     * Two-line hologram for one confirmed component. Only the nearest player's
     * armor/perk tiers and weapon-shop ownership are player-specific; the
     * generic Ammo Refill label follows the current round. {@code gp} may be
     * null (initial spawn), in which case the first armor tier and a not-yet-
     * owned weapon shop are shown until the first HUD tick refreshes it.
     */
    private static ComponentHologramText.Hologram componentHologram(final ComponentDefinition component,
                                                                     final GamePlayer gp, final int round,
                                                                     final boolean ownsWeapon,
                                                                     final String lang) {
        final ArmorTier armorTier = gp == null ? null : gp.getArmorTier();
        final int extraHealthTier = gp == null ? 0 : gp.getExtraHealthTier();
        return ComponentHologramText.hologram(component, armorTier, extraHealthTier, round, ownsWeapon,
                lang);
    }

    /** task-49: cache key for one shared label: normalised language + rendered text. */
    private static String componentLabelCacheKey(final String lang,
                                                 final ComponentHologramText.Hologram hologram) {
        return TextLang.normalize(lang) + "\n" + hologram.plainText();
    }

    /**
     * Spawns one plain floating-text line exactly like
     * {@code LuckyChestClaimService.spawnTextLine}: invisible marker ArmorStand,
     * no background, default name-tag font size. The caller spawns two of these
     * per machine/door (name above price) and toggles visibility by distance.
     */
    private org.bukkit.entity.ArmorStand spawnHologramLine(final Location location,
                                                            final Component name,
                                                            final boolean visible) {
        return activeWorld.spawn(location, org.bukkit.entity.ArmorStand.class, s -> {
            s.setInvisible(true);
            s.setMarker(true);
            s.setSmall(true);
            s.setGravity(false);
            s.setInvulnerable(true);
            s.setSilent(true);
            s.setBasePlate(false);
            s.setCustomNameVisible(visible);
            s.setRemoveWhenFarAway(false);
            s.customName(name);
        });
    }

    /** Name-line colour: dark purple for Vending / Lucky / Carpenter-class machines, green otherwise. */
    private static NamedTextColor nameColor(final ComponentHologramText.Hologram hologram) {
        return hologram.purpleName() ? NamedTextColor.DARK_PURPLE : NamedTextColor.GREEN;
    }

    /**
     * Material of the floating drop-item icon spawned above a component;
     * {@code null} means no drop Item at all. 2026-12-20 17:2x feedback
     * “删终极机器悬浮铁砧”: the Ultimate Machine joins the Armor Shop and the
     * Lucky Chest in spawning no floating drop Item; its name/price hologram
     * and right-click interaction are untouched. The type table lives in the
     * pure {@link ComponentDisplayRules} so the offline self-tests can assert
     * it; only a Weapon Shop resolves its icon dynamically from the sold base
     * gun (a missing/unknown weaponId falls back to a CHEST).
     */
    public static Material componentDisplayIcon(final ComponentType type, final String weaponId) {
        return switch (ComponentDisplayRules.iconKind(type)) {
            case NONE -> null;
            case ENCHANTED_BOOK -> Material.ENCHANTED_BOOK;
            case COMPARATOR -> Material.COMPARATOR;
            case LEVER -> Material.LEVER;
            case ARROW -> Material.ARROW;
            case WEAPON -> {
                final WeaponType shopWeapon = WeaponType.byId(weaponId);
                yield shopWeapon == null ? Material.CHEST : WeaponItemFactory.materialFor(shopWeapon);
            }
        };
    }

    protected void clearComponentDisplays() {
        for (final UUID id : componentDisplays) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        componentDisplays.clear();
        componentLabels.clear();
        componentLabelTexts.clear();
        componentLabelPriceComponents.clear();
        componentLabelPriceStands.clear();
        floatingShopDisplayComponents.clear();
        armorDisplays.clear();
    }

    /**
     * True when {@code entityId} belongs to one of the decorative machine/shop
     * displays. Used to cancel armor-stand manipulation: 2026-12-19 19:2x
     * user feedback — the armor-shop mini stand's armour must not be removable.
     */
    public boolean isComponentDisplayEntity(final java.util.UUID entityId) {
        return entityId != null && componentDisplays.contains(entityId);
    }

    /**
     * The armor-shop {@link ComponentDefinition} whose visible preview mini
     * armor stand is {@code entityId}, or {@code null} when the entity is not
     * an armor-shop display. Used to turn a right-click on the mini stand into
     * a purchase (2026-12-20 user feedback: buy by clicking the mini armor
     * stand instead of the old hidden trigger block/area).
     */
    public ComponentDefinition armorShopForEntity(final java.util.UUID entityId) {
        if (entityId == null || activeMap == null) {
            return null;
        }
        for (final ArmorDisplay display : armorDisplays) {
            if (entityId.equals(display.standId())) {
                for (final ComponentDefinition component : activeMap.components()) {
                    if (component.id().equals(display.componentId())) {
                        return component;
                    }
                }
                return null;
            }
        }
        return null;
    }

    /**
     * The floating-shop component (Ammo Refill / Rifle / Shotgun) owning a
     * visible dropped-icon entity, or null. Armor's visible mini stand keeps
     * using {@link #armorShopForEntity(UUID)}.
     */
    public ComponentDefinition floatingShopForEntity(final java.util.UUID entityId) {
        if (entityId == null || activeMap == null) {
            return null;
        }
        final String componentId = floatingShopDisplayComponents.get(entityId);
        if (componentId == null) {
            return null;
        }
        return activeMap.component(componentId)
                .filter(FloatingShopInteractionRules::usesAimCells)
                .orElse(null);
    }

    /** Equips the four armor pieces of {@code tier} onto a (mini) armor stand. */
    protected static void applyArmorSet(final org.bukkit.entity.ArmorStand stand, final ArmorTier tier) {
        if (stand == null || tier == null) {
            return;
        }
        final EntityEquipment eq = stand.getEquipment();
        if (eq == null) {
            return;
        }
        final int order = tier.getOrder();
        eq.setHelmet(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_HELMET;
            case 2 -> Material.GOLDEN_HELMET;
            case 3, 4 -> Material.IRON_HELMET;
            default -> Material.DIAMOND_HELMET;
        }));
        eq.setChestplate(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_CHESTPLATE;
            case 2 -> Material.GOLDEN_CHESTPLATE;
            case 3, 4, 5, 6 -> Material.IRON_CHESTPLATE;
            default -> Material.DIAMOND_CHESTPLATE;
        }));
        eq.setLeggings(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_LEGGINGS;
            case 2 -> Material.GOLDEN_LEGGINGS;
            case 3, 4, 5 -> Material.IRON_LEGGINGS;
            default -> Material.DIAMOND_LEGGINGS;
        }));
        eq.setBoots(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_BOOTS;
            case 2 -> Material.GOLDEN_BOOTS;
            case 3 -> Material.IRON_BOOTS;
            default -> Material.DIAMOND_BOOTS;
        }));
    }

    // ------------------------------------------------- task-49 language helpers

    /** Stable tie-break key for equidistant/near-equidistant participants. */
    private static String nearestTieKey(final Player player) {
        return player == null ? "" : player.getUniqueId().toString();
    }

    /**
     * True when {@code candidate} should replace {@code current} as the
     * nearest participant: strictly nearer, or within 1e-6 of a tie and
     * lexicographically smaller by UUID (deterministic, so two co-located
     * players never flap the shared label's language from tick to tick).
     */
    private static boolean isPreferredNearest(final Player candidate, final double candidateDistSq,
                                              final Player current, final double currentDistSq) {
        if (current == null) {
            return true;
        }
        if (candidateDistSq < currentDistSq - 1.0e-6) {
            return true;
        }
        if (Math.abs(candidateDistSq - currentDistSq) <= 1.0e-6) {
            return nearestTieKey(candidate).compareTo(nearestTieKey(current)) < 0;
        }
        return false;
    }

    /**
     * task-49: language of the nearest online session participant to {@code at};
     * English when there is no session/player or no one is in the same world.
     * Used for shared world displays (door/component holograms) whose single
     * entity cannot be rendered per-player.
     */
    private String nearestParticipantLanguage(final Location at) {
        if (session == null || at == null || at.getWorld() == null) {
            return TextLang.EN;
        }
        Player nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            final Player candidate = Bukkit.getPlayer(gp.getUuid());
            if (candidate == null || !candidate.isOnline()
                    || candidate.getWorld() != at.getWorld()) {
                continue;
            }
            final double distSq;
            try {
                distSq = candidate.getLocation().distanceSquared(at);
            } catch (final RuntimeException ignored) {
                continue;
            }
            if (isPreferredNearest(candidate, distSq, nearest, bestDistSq)) {
                nearest = candidate;
                bestDistSq = distSq;
            }
        }
        return nearest == null ? TextLang.EN : LocalizedText.lang(nearest);
    }

    /** Keeps each armor-shop display showing the set the nearest player would buy. */
    protected void updateArmorDisplays() {
        if (armorDisplays.isEmpty() || session == null) {
            return;
        }
        for (final ArmorDisplay display : armorDisplays) {
            final Entity entity = Bukkit.getEntity(display.standId());
            if (!(entity instanceof org.bukkit.entity.ArmorStand stand)) {
                continue;
            }
            Player nearest = null;
            double bestDist = Double.MAX_VALUE;
            for (final GamePlayer gp : session.getPlayers()) {
                final Player p = Bukkit.getPlayer(gp.getUuid());
                if (p == null || !p.isOnline()) {
                    continue;
                }
                // 2026-12-21 21:26 incident: same cross-world guard as
                // updateComponentLabelVisibility — a participant still in the
                // lobby/overworld must not make distance() throw.
                if (display.pos().getWorld() != p.getWorld()) {
                    continue;
                }
                final double d = p.getLocation().distanceSquared(display.pos());
                if (d < bestDist) {
                    bestDist = d;
                    nearest = p;
                }
            }
            ArmorTier tier = ArmorTier.LEATHER_SET;
            if (nearest != null) {
                final GamePlayer gp = session.getPlayer(nearest.getUniqueId());
                final ArmorTier next = ArmorTier.next(gp == null ? null : gp.getArmorTier());
                tier = next != null ? next : ArmorTier.DIAMOND_CHESTPLATE;
            }
            applyArmorSet(stand, tier);
        }
    }

    /**
     * Shows only the single nearest real component's text to each player so the
     * practice-hall fixtures / adjacent machines can no longer stack long
     * hologram lines on screen at once.
     *
     * <p>The text is recomputed every HUD tick from the nearest player and the
     * current round, so the Ammo Refill (and an owned weapon shop's ammo price)
     * follows the 400/500/600 G brackets live and the armor shop shows the next
     * tier's real price. Names are only re-applied when the text actually
     * changed, so this does not churn entity metadata.</p>
     */
    protected void updateComponentLabelVisibility() {
        // task-49: refresh door holograms in the same HUD pass (doors exist
        // independently of the component-label list).
        updateDoorHologramTexts();
        if (componentLabels.isEmpty() || session == null || activeMap == null) {
            return;
        }
        final List<ComponentDefinition> components = activeMap.components();
        final int round = session.getRound();
        final Set<Integer> visible = new HashSet<>();
        final Map<Integer, GamePlayer> nearestPlayers = new HashMap<>();
        final Map<Integer, Player> nearestPlayerEntities = new HashMap<>();
        final Map<Integer, Double> nearestDistances = new HashMap<>();
        for (final GamePlayer gp : session.getPlayers()) {
            final Player p = Bukkit.getPlayer(gp.getUuid());
            if (p == null || !p.isOnline()) {
                continue;
            }
            // 2026-12-21 21:26 incident (Task #27 tickSession): a participant
            // standing in another world (lobby/overworld during a session) made
            // label.pos().distanceSquared(p.getLocation()) throw
            // "Cannot measure distance between zombiesaa and overworld", which
            // aborted the whole HUD tick (maintainZombies never ran). Only a
            // label in the player's own world may be measured for that player.
            ComponentLabel best = null;
            double bestDist = 6.0 * 6.0;
            for (final ComponentLabel label : componentLabels) {
                if (label.pos().getWorld() != p.getWorld()) {
                    continue;
                }
                final double d = label.pos().distanceSquared(p.getLocation());
                if (d < bestDist) {
                    bestDist = d;
                    best = label;
                }
                // The nearest player to a hologram drives its live price, exactly
                // like the armor-stand preview in updateArmorDisplays.
                final Double previous = nearestDistances.get(label.componentIndex());
                final Player previousPlayer = nearestPlayerEntities.get(label.componentIndex());
                if (previous == null || isPreferredNearest(p, d, previousPlayer, previous)) {
                    nearestDistances.put(label.componentIndex(), d);
                    nearestPlayers.put(label.componentIndex(), gp);
                    nearestPlayerEntities.put(label.componentIndex(), p);
                }
            }
            if (best != null) {
                visible.add(best.componentIndex());
            }
        }
        for (final ComponentLabel label : componentLabels) {
            final Entity entity = Bukkit.getEntity(label.standId());
            if (!(entity instanceof org.bukkit.entity.ArmorStand nameStand)) {
                continue;
            }
            org.bukkit.entity.ArmorStand priceStand = null;
            final UUID priceId = componentLabelPriceStands.get(label.standId());
            if (priceId != null) {
                final Entity priceEntity = Bukkit.getEntity(priceId);
                if (priceEntity instanceof org.bukkit.entity.ArmorStand stand) {
                    priceStand = stand;
                }
            }
            final boolean show = visible.contains(label.componentIndex());
            final int index = label.componentIndex();
            if (index < 0 || index >= components.size()) {
                continue;
            }
            if (nameStand.isCustomNameVisible() != show) {
                nameStand.setCustomNameVisible(show);
            }
            if (priceStand != null && priceStand.isCustomNameVisible() != show) {
                priceStand.setCustomNameVisible(show);
            }
            if (!show) {
                continue;
            }
            final ComponentDefinition component = components.get(index);
            final Player owner = nearestPlayerEntities.get(index);
            final boolean ownsWeapon = ownsShopWeapon(owner, component);
            // task-49: language follows the same nearest participant that drives
            // the live price/ownership; ties are broken deterministically (UUID)
            // so co-located players cannot make the shared label flap.
            final String lang = owner == null ? TextLang.EN : LocalizedText.lang(owner);
            final ComponentHologramText.Hologram hologram = componentHologram(component,
                    nearestPlayers.get(index), round, ownsWeapon, lang);
            final String cacheKey = componentLabelCacheKey(lang, hologram);
            if (!cacheKey.equals(componentLabelTexts.get(label.standId()))) {
                // task-49: LuckyChestClaimService temporarily rewrites the Lucky
                // Chest price stand to "<opener> is rolling..." while a roll runs.
                // If the current customName is not the exact Component MapRuntime
                // last wrote, an external system owns the line: leave this label
                // untouched (name + roll status stay coherent) and retry after the
                // service restores the original price Component.
                final Component expectedPrice = componentLabelPriceComponents.get(label.standId());
                if (priceStand != null && expectedPrice != null
                        && !Objects.equals(priceStand.customName(), expectedPrice)) {
                    continue;
                }
                componentLabelTexts.put(label.standId(), cacheKey);
                nameStand.customName(Component.text(hologram.name(), nameColor(hologram)));
                if (priceStand != null) {
                    final Component priceComponent = Component.text(hologram.price(), NamedTextColor.GOLD);
                    priceStand.customName(priceComponent);
                    componentLabelPriceComponents.put(label.standId(), priceComponent);
                }
            }
        }
    }

    /**
     * Whether {@code player} already owns any form of the weapon-shop family
     * configured on {@code component}; used only to render the nearest
     * player's {@code Unlocked} hologram status (purchases are per player).
     */
    private boolean ownsShopWeapon(final Player player, final ComponentDefinition component) {
        if (player == null || component == null || component.type() != ComponentType.WEAPON_SHOP) {
            return false;
        }
        final WeaponType base = WeaponType.byId(component.weaponId());
        if (!WeaponShopRules.isShopWeapon(base)) {
            return false;
        }
        final List<WeaponType> inventoryTypes = new ArrayList<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = weaponItems.weaponOf(item);
            if (type != null) {
                inventoryTypes.add(type);
            }
        }
        return WeaponShopRules.ownsFamily(base, inventoryTypes);
    }

    /**
     * One actionbar prompt target: a language-independent target {@code key}
     * (used for change detection/caching) and a renderer that produces the
     * yellow line in the receiving player's language at send time.
     */
    private record InteractionHint(String key, Function<String, String> text) {
    }

    @Override
    protected boolean hasInteractionHint(final UUID playerId) {
        return playerId != null && interactionHintTargets.containsKey(playerId);
    }

    /**
     * 2026-12-20 screenshot fidelity: the original shows one yellow actionbar
     * line while the player looks at / stands next to an interactable object —
     * {@code Right-click to purchase.} at a machine, {@code Right-click to open!}
     * at the Vending machine, {@code Right-click to open.} at a door and
     * {@code Sneak to repair windows.} at a broken window.
     *
     * <p>Only a changed target sends a line (the previous key is cached per
     * player), so standing in one spot never spams the actionbar every HUD
     * tick. A ray trace covers "look at"; a short proximity fallback covers
     * the original's "stand close and aim roughly at it" interaction radius.</p>
     */
    protected void tickInteractionHints() {
        if (session == null || session.getPhase() != GamePhase.RUNNING
                || activeMap == null || activeWorld == null) {
            return;
        }
        if (interactionHintSession != session) {
            interactionHintTargets.clear();
            interactionHintSession = session;
        }
        final Set<UUID> online = new HashSet<>();
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            online.add(gp.getUuid());
            if (gp.isDowned()) {
                clearInteractionHint(player);
                continue;
            }
            // Never overwrite a purchase / door / repair feedback that is still
            // inside its own actionbar hold window; the hint is sent on the
            // first HUD tick after that hold expires.
            final Long holdUntil = actionBarUntil.get(gp.getUuid());
            if (holdUntil != null && System.currentTimeMillis() < holdUntil) {
                continue;
            }
            // 2026-12-21 22:2x live crash: a participant who is in the lobby /
            // overworld while the arena session is RUNNING made
            // interactionHintFor() ray-trace with that player's eye location
            // against `activeWorld` -> IllegalArgumentException "Location start
            // cannot be in a different world" every HUD tick, which aborted
            // tickSession() BEFORE maintainZombies(). Guarded inside
            // interactionHintFor(), and belt-and-braces here so a single
            // player's prompt can never kill the whole session tick again.
            final InteractionHint hint;
            try {
                hint = interactionHintFor(player);
            } catch (final RuntimeException ex) {
                plugin.getLogger().fine("[hint] interactionHintFor failed for "
                        + player.getName() + ": " + ex);
                continue;
            }
            final String key = hint == null ? null : hint.key();
            final String previous = interactionHintTargets.get(gp.getUuid());
            if (Objects.equals(key, previous)) {
                continue;
            }
            if (key == null) {
                interactionHintTargets.remove(gp.getUuid());
                player.sendActionBar(Component.empty());
            } else {
                interactionHintTargets.put(gp.getUuid(), key);
                player.sendActionBar(Component.text(
                        hint.text().apply(LocalizedText.lang(player)), NamedTextColor.YELLOW));
            }
        }
        interactionHintTargets.keySet().removeIf(id -> !online.contains(id));
    }

    /** Drops one player's cached hint target and clears the actionbar. */
    private void clearInteractionHint(final Player player) {
        if (player == null) {
            return;
        }
        if (interactionHintTargets.remove(player.getUniqueId()) != null) {
            player.sendActionBar(Component.empty());
        }
    }

    /** Key + language-independent renderer for a component interaction prompt. */
    private static InteractionHint componentInteraction(final ComponentDefinition component) {
        return new InteractionHint("component:" + component.id(),
                lang -> MapInterfaceText.componentHint(component.type(), lang));
    }

    /** Key + renderer for an unopened door prompt. */
    private static InteractionHint doorInteraction(final DoorDefinition door) {
        return new InteractionHint("door:" + door.id(), MapInterfaceText::doorPrompt);
    }

    /** Key + renderer for a damaged-window prompt. */
    private static InteractionHint windowInteraction(final WindowDefinition window) {
        return new InteractionHint("window:" + window.id(), MapInterfaceText::windowPrompt);
    }

    /**
     * Resolves the single highest-priority interaction prompt target for one
     * player. The returned hint carries a language-independent key and a
     * renderer; {@link #tickInteractionHints()} applies the player's own
     * language at send time (and only when the target key changed).
     */
    private InteractionHint interactionHintFor(final Player player) {
        // 2026-12-21 22:2x live fix: the ray trace below must start in the
        // arena world. A participant still in the lobby / another world is not
        // at the arena, so they simply get no prompt (previously the ray trace
        // threw "Location start cannot be in a different world" and aborted
        // the whole tickSession -> maintainZombies never ran).
        if (activeWorld == null || player == null || player.getWorld() != activeWorld) {
            return null;
        }
        // Floating-item shops (armor / ammo / rifle / shotgun): their two
        // interaction cells are air directly above a quartz stair, so normal
        // block ray tracing can never hit them. Use the shared aim-cell ray
        // before the block trace; this is the same test the right-click
        // handler uses, so prompt and purchase area match exactly.
        final ComponentDefinition aimedShop = floatingShopLookingAt(
                player, FloatingShopInteractionRules.MAX_INTERACTION_REACH);
        if (aimedShop != null && canInteractWithComponent(player, aimedShop)) {
            return componentInteraction(aimedShop);
        }
        // "Looking at" first: a 5-block block ray trace, exact trigger or the
        // component's configured interaction radius.
        final RayTraceResult hit = activeWorld.rayTraceBlocks(player.getEyeLocation(),
                player.getEyeLocation().getDirection(), 5.0, FluidCollisionMode.NEVER, true);
        if (hit != null && hit.getHitBlock() != null) {
            final BlockPos pos = new BlockPos(hit.getHitBlock().getX(),
                    hit.getHitBlock().getY(), hit.getHitBlock().getZ());
            final ComponentDefinition component = componentFor(pos);
            if (component != null && canInteractWithComponent(player, component)) {
                return componentInteraction(component);
            }
            final DoorDefinition door = doorForBlock(pos);
            if (door != null && (session == null || !session.isDoorOpen(door.id()))) {
                return doorInteraction(door);
            }
            final WindowDefinition window = windowForBlock(pos);
            if (window != null && isWindowDamaged(window.id())) {
                return windowInteraction(window);
            }
        }
        // "Standing close" fallback, nearest-first. Components win over doors
        // (same priority order as the click handler), doors over windows.
        final ComponentDefinition component = nearestComponent(player);
        if (component != null) {
            return componentInteraction(component);
        }
        final DoorDefinition door = nearestDoor(player);
        if (door != null && (session == null || !session.isDoorOpen(door.id()))) {
            return doorInteraction(door);
        }
        final WindowDefinition window = nearestDamagedWindow(player);
        if (window != null) {
            return windowInteraction(window);
        }
        return null;
    }

    /** A confirmed component matched by exact trigger or its configured radius. */
    private ComponentDefinition componentFor(final BlockPos pos) {
        final Optional<ComponentDefinition> exact = activeMap.componentAt(pos);
        if (exact.isPresent() && exact.get().confirmed()) {
            return exact.get();
        }
        final Optional<ComponentDefinition> near = activeMap.componentNear(pos);
        return near.isPresent() && near.get().confirmed() ? near.get() : null;
    }

    /**
     * Nearest confirmed component within its own interaction radius (or 2.5
     * blocks for the ordinary area machines). The Perk Vending Machine is the
     * exception: it only counts while the player is inside the legacy 15:4x
     * front body-box OR touching / right next to any one of the 29 marked
     * trigger blocks (see {@link VendingInteractionRules#isInFront}; task-25
     * 2026-12-21 union of the old front band and the 17:2x touch rule) and
     * never falls back to the generic 2.5-block proximity halo — the old
     * behaviour kept the “Right-click to open!” prompt alive from far away.
     */
    private ComponentDefinition nearestComponent(final Player player) {
        ComponentDefinition best = null;
        double bestDistance = Double.MAX_VALUE;
        final Location loc = player.getLocation();
        for (final ComponentDefinition component : activeMap.components()) {
            if (!component.confirmed()) {
                continue;
            }
            // Shops with explicit aim cells are prompted only by the shared
            // ray test above; never by the generic 2.5-block proximity halo.
            if (FloatingShopInteractionRules.usesAimCells(component)) {
                continue;
            }
            final BlockPos trigger = component.trigger();
            final double dx = loc.getX() - trigger.centerX();
            final double dy = loc.getY() - trigger.y();
            final double dz = loc.getZ() - trigger.centerZ();
            final double distance = dx * dx + dy * dy + dz * dz;
            if (component.type() == ComponentType.PERK_VENDING) {
                if (canInteractWithComponent(player, component) && distance < bestDistance) {
                    bestDistance = distance;
                    best = component;
                }
                continue;
            }
            final double radius = Math.max(2.5, component.radius());
            if (distance <= radius * radius && distance < bestDistance) {
                bestDistance = distance;
                best = component;
            }
        }
        return best;
    }

    /**
     * Nearest floating-shop component whose configured two-cell volume the
     * player's look ray hits within vanilla block reach, and which is not
     * occluded by an earlier solid block. The caller must have already checked
     * the game phase/participant state (tickInteractionHints and
     * WeaponCombat.handleInteract both do). Pure geometry lives in
     * {@link FloatingShopInteractionRules}; this wrapper only reads the
     * player's eye/direction and the world block ray.
     */
    protected ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        if (activeWorld == null || activeMap == null || player == null
                || player.getWorld() != activeWorld || !(reach > 0.0)) {
            return null;
        }
        final double maxDistance = Math.min(reach,
                FloatingShopInteractionRules.MAX_INTERACTION_REACH);
        final Location eye = player.getEyeLocation();
        final Vector direction = eye.getDirection();
        final ComponentDefinition aimed = FloatingShopInteractionRules.firstHit(
                activeMap.components(), eye.getX(), eye.getY(), eye.getZ(),
                direction.getX(), direction.getY(), direction.getZ(), maxDistance);
        if (aimed == null) {
            return null;
        }
        final RayTraceResult blockHit = activeWorld.rayTraceBlocks(eye, direction, maxDistance,
                FluidCollisionMode.NEVER, true);
        if (blockHit == null || blockHit.getHitBlock() == null) {
            return aimed;
        }
        final Block hitBlock = blockHit.getHitBlock();
        if (FloatingShopInteractionRules.isAimCell(aimed,
                new BlockPos(hitBlock.getX(), hitBlock.getY(), hitBlock.getZ()))) {
            return aimed;
        }
        final double cellDistance = FloatingShopInteractionRules.rayHitDistance(aimed,
                eye.getX(), eye.getY(), eye.getZ(),
                direction.getX(), direction.getY(), direction.getZ(), maxDistance);
        final double blockDistance = blockHit.getHitPosition().distance(eye.toVector());
        // The cells are air, so an earlier block hit means the column is behind
        // a wall/occluder and must not be purchasable through it.
        return cellDistance + 1.0e-4 < blockDistance ? aimed : null;
    }

    /**
     * Component prompt gate. 2026-12-21 22:24 user: “售货机打不开” +
     * “售货机的完整方块我都标记了 让这些方块都可以被右键交互并打开贩卖机窗口”.
     * The Perk Vending Machine now opens from a right-click on ANY of its 29
     * marked blocks regardless of where the player stands; the prompt is shown
     * only when the player is near the machine (within
     * {@link VendingInteractionRules#VENDING_HINT_RANGE} blocks of a marked
     * block) so the actionbar line does not stick from across the map.
     * Every other component type is unaffected.
     */
    private static boolean canInteractWithComponent(final Player player, final ComponentDefinition component) {
        if (player == null || component == null) {
            return false;
        }
        return component.type() != ComponentType.PERK_VENDING
                || VendingInteractionRules.isNearAnyTrigger(component,
                        player.getX(), player.getY(), player.getZ(),
                        VendingInteractionRules.VENDING_HINT_RANGE);
    }

    /** Door whose trigger/body block was hit by the ray trace. */
    private DoorDefinition doorForBlock(final BlockPos pos) {
        final Optional<DoorDefinition> exact = doorForInteraction(pos);
        return exact.orElse(null);
    }

    /** Nearest unopened door within 3.5 blocks of the player. */
    private DoorDefinition nearestDoor(final Player player) {
        DoorDefinition best = null;
        double bestDistance = 3.5 * 3.5;
        final Location loc = player.getLocation();
        for (final DoorDefinition door : activeMap.doors()) {
            if (session != null && session.isDoorOpen(door.id())) {
                continue;
            }
            double nearest = Double.MAX_VALUE;
            for (final BlockPos block : door.blocks()) {
                final double dx = loc.getX() - block.centerX();
                final double dy = loc.getY() - block.y();
                final double dz = loc.getZ() - block.centerZ();
                nearest = Math.min(nearest, dx * dx + dy * dy + dz * dz);
            }
            final BlockPos trigger = door.trigger();
            final double dx = loc.getX() - trigger.centerX();
            final double dy = loc.getY() - trigger.y();
            final double dz = loc.getZ() - trigger.centerZ();
            nearest = Math.min(nearest, dx * dx + dy * dy + dz * dz);
            if (nearest < bestDistance) {
                bestDistance = nearest;
                best = door;
            }
        }
        return best;
    }

    /** Window whose board/trigger block was hit by the ray trace. */
    private WindowDefinition windowForBlock(final BlockPos pos) {
        for (final WindowDefinition window : activeMap.windows()) {
            if (window.trigger().equals(pos) || window.blocks().contains(pos)) {
                return window;
            }
        }
        return null;
    }

    /** Nearest broken window's repair trigger within 3.5 blocks. */
    private WindowDefinition nearestDamagedWindow(final Player player) {
        WindowDefinition best = null;
        double bestDistance = 3.5 * 3.5;
        final Location loc = player.getLocation();
        for (final WindowDefinition window : activeMap.windows()) {
            if (!isWindowDamaged(window.id())) {
                continue;
            }
            final BlockPos trigger = window.trigger();
            final double dx = loc.getX() - trigger.centerX();
            final double dy = loc.getY() - trigger.y();
            final double dz = loc.getZ() - trigger.centerZ();
            final double distance = dx * dx + dy * dy + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = window;
            }
        }
        return best;
    }

    /** Whether this window currently has at least one broken board. */
    private boolean isWindowDamaged(final String windowId) {
        final WindowRuntime runtime = windowRuntimes.get(windowId);
        return runtime != null && runtime.totalBoards() > 0
                && runtime.remainingIntact() < runtime.totalBoards();
    }

    /**
     * Removes leftover map-authoring clutter that belongs to the saved waiting
     * hall rather than a match: leaderboard / prize armor stands, item frames,
     * the two practice-dummy zombies, and the old M2 demo spruce fixtures.
     * Runs once per game start so the arena is clean.
     */
    /** Deterministically re-seal every door to its archive materials (self-heal / reset). */
    protected void restoreDoorBlocks() {
        if (activeWorld == null || activeMap == null) {
            return;
        }
        int restored = 0;
        for (final DoorDefinition door : activeMap.doors()) {
            final List<BlockPos> blocks = door.blocks();
            final List<String> mats = door.blockMaterials();
            for (int i = 0; i < blocks.size(); i++) {
                final BlockPos p = blocks.get(i);
                final String mat = i < mats.size() ? mats.get(i) : "";
                if (mat == null || mat.isBlank()) {
                    continue;
                }
                try {
                    activeWorld.getChunkAt(p.x() >> 4, p.z() >> 4).load();
                    activeWorld.getBlockAt(p.x(), p.y(), p.z())
                            .setBlockData(Bukkit.createBlockData(mat), false);
                    restored++;
                } catch (final RuntimeException ex) {
                    plugin.getLogger().log(Level.WARNING, "Could not restore door block " + p, ex);
                }
            }
        }
        plugin.getLogger().info("Door restore: sealed " + restored + " door blocks.");
    }

    protected void cleanupArenaDecor() {
        if (activeWorld == null || activeMap == null) {
            return;
        }
        final double sx = activeMap.spawn().x();
        final double sy = activeMap.spawn().y();
        final double sz = activeMap.spawn().z();
        // Stray wild wolves left in the saved map attack our Skeleton (Eye
        // Hunter) zombies, so the two infight. Sweep them every game start.
        int wolves = 0;
        for (final org.bukkit.entity.Entity entity : activeWorld.getEntities()) {
            if (entity instanceof org.bukkit.entity.Wolf) {
                entity.remove();
                wolves++;
            }
        }
        if (wolves > 0) {
            plugin.getLogger().info("Arena decor cleanup: removed " + wolves + " stray wolf/wolves.");
        }
        // 2026-12-22 user: "移除所有僵尸可能存在的原版特殊变种". Vanilla
        // chicken-jockey chickens are persistent and stay behind when their
        // baby zombie dies (live server check found four IsChickenJockey
        // chickens in the arena). Remove them at every game start.
        int jockeyChickens = 0;
        for (final org.bukkit.entity.Entity entity : activeWorld.getEntities()) {
            if (entity instanceof org.bukkit.entity.Chicken chicken && chicken.isChickenJockey()) {
                chicken.eject();
                entity.remove();
                jockeyChickens++;
            }
        }
        if (jockeyChickens > 0) {
            plugin.getLogger().info("Arena decor cleanup: removed " + jockeyChickens
                    + " leftover chicken-jockey chicken(s).");
        }
        int removed = 0;
        for (final org.bukkit.entity.Entity entity : activeWorld.getEntities()) {
            if (entity instanceof org.bukkit.entity.Zombie) {
                // At game start no tracked session zombie exists yet: any
                // Zombie-family body still in the arena is either an original
                // practice dummy or a leftover vanilla special variant from a
                // previous round/session (baby, chicken jockey, zombie villager,
                // husk, drowned, zombified piglin, ...). The original arena had
                // only the two "Practice" zombies; clearing the whole family is
                // safe and prevents those variants from ever entering a game.
                // Sweep the whole world, not just the 70-block decor radius.
                entity.remove();
                removed++;
                continue;
            }
            // Machine/shop floating icons are un-pickupable item entities; purge
            // icons left behind by a previous server session before spawning the
            // fresh set, so they cannot pile up at the same display spot.
            if (entity instanceof org.bukkit.entity.Item item && item.getPickupDelay() >= 32767) {
                entity.remove();
                removed++;
                continue;
            }
            final Location l = entity.getLocation();
            final double d2 = l.distanceSquared(new Location(activeWorld, sx, sy, sz));
            if (d2 > 70.0 * 70.0) {
                continue;
            }
            boolean remove = entity instanceof org.bukkit.entity.ArmorStand
                    || entity instanceof org.bukkit.entity.ItemFrame;
            if (remove) {
                entity.remove();
                removed++;
            }
        }
        plugin.getLogger().info("Arena decor cleanup: removed " + removed + " leftover entities.");
    }
}
