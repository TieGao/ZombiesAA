package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.WindowRepairRules;

/**
 * Window service (R4-02b): windows, the per-window repair state machine and
 * board breaking. Owns {@code windowRepairStates}/{@code windowRepairSession}
 * in the shared {@link MapServiceState}; block changes are delegated to
 * {@link MapInteractionService#setSessionBlock}.
 */
public final class WindowService {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final MapHost host;
    /** The single shared owner of the 10 former MapRuntime instance fields. */
    private final MapServiceState state;
    /** Explicit inter-service collaborator (same package, no state copy). */
    private final MapInteractionService interactionService;

    public WindowService(final MapHost host, final MapServiceState state, final MapInteractionService interactionService) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        if (state == null) {
            throw new NullPointerException("state");
        }
        if (interactionService == null) {
            throw new NullPointerException("interactionService");
        }
        this.host = host;
        this.state = state;
        this.interactionService = interactionService;
    }

    /** Nearest window (by any board block) within {@code radius}, or null. */
    public WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        WindowRuntime best = null;
        double bestDist = radius * radius;
        for (final WindowRuntime runtime : host.liveWindowRuntimes().values()) {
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
    public boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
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
    public Location interiorWindowSpot(final WindowRuntime runtime) {
        if (host.activeWorld() == null || runtime == null) {
            return null;
        }
        final BlockPos t = runtime.definition.trigger();
        return new Location(host.activeWorld(), t.centerX(), t.y(), t.centerZ());
    }

    public boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        if (runtime == null || host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return false;
        }
        if (index < 0 || index >= runtime.positions.size() || runtime.broken[index]) {
            return false;
        }
        if (!host.session().breakWindowBoard(runtime.definition.id(), runtime.totalBoards())) {
            return false;
        }
        runtime.broken[index] = true;
        final BlockPos pos = runtime.positions.get(index);
        final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
        interactionService.setSessionBlock(block, Material.AIR.createBlockData());
        host.playWorldSound(block.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 1.0f, 1.0f);
        return true;
    }

    // --------------------------------------------------------------- windows

    public void initWindowRuntimes() {
        host.liveWindowRuntimes().clear();
        for (final WindowDefinition definition : host.activeMap().windows()) {
            final WindowRuntime runtime = new WindowRuntime(definition);
            BlockData sampleBoard = null;
            for (final BlockPos pos : definition.blocks()) {
                final Block b = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
                if (!b.getType().isAir()) {
                    sampleBoard = b.getBlockData().clone();
                    break;
                }
            }
            for (final BlockPos pos : definition.blocks()) {
                final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
                BlockData original = block.getBlockData().clone();
                if (block.getType().isAir()) {
                    if (sampleBoard != null) {
                        original = sampleBoard.clone();
                    } else if (definition.boardBlock().isBlank()) {
                        host.plugin().getLogger().warning("Window '" + definition.id()
                                + "' board at " + pos + " is already air and has no board-block; skipping");
                        continue;
                    } else {
                        try {
                            original = Bukkit.createBlockData(definition.boardBlock());
                        } catch (final IllegalArgumentException ex) {
                            host.plugin().getLogger().warning("Window '" + definition.id()
                                    + "' has invalid board-block '" + definition.boardBlock() + "'; skipping " + pos);
                            continue;
                        }
                    }
                    // Physically heal any missing board blocks left behind by a prior crash/stop
                    // so every window starts with all 6 boards intact in the live world.
                    block.setBlockData(original.clone(), false);
                    host.plugin().getLogger().info("Window '" + definition.id() + "' board at " + pos
                            + " was air at start; restored " + original.getAsString());
                }
                runtime.positions.add(pos);
                runtime.originalData.add(original.clone());
            }
            // Decorative sill (lower oak-slab row): left strictly in place, never
            // broken, reset or counted in repairs. Only warn if it is missing
            // from the live world so a mis-marked window is easy to spot.
            for (final BlockPos sillPos : definition.sill()) {
                final Block sillBlock = host.activeWorld().getBlockAt(sillPos.x(), sillPos.y(), sillPos.z());
                if (sillBlock.getType().isAir()) {
                    host.plugin().getLogger().warning("Window '" + definition.id() + "' sill at " + sillPos
                            + " is air in the live world (decorative; left as-is)");
                }
            }
            if (runtime.positions.isEmpty()) {
                host.plugin().getLogger().warning("Window '" + definition.id()
                        + "' has no non-air board blocks in the live world; repair disabled for this window");
            } else {
                host.liveWindowRuntimes().put(definition.id(), runtime);
            }
        }
    }

    public void handleWindowClick(final Player player, final GamePlayer gp, final WindowDefinition window) {
        final WindowRuntime runtime = host.liveWindowRuntimes().get(window.id());
        if (runtime == null || runtime.totalBoards() == 0) {
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "This window has no repairable boards.",
                    "这扇窗户没有可修复的窗板。"), NamedTextColor.RED));
            return;
        }
        final GameSession.WindowRepairResult result = host.session().repairWindowBoard(
                window.id(), runtime.totalBoards(), gp.getUuid());
        switch (result.outcome()) {
            case REPAIRED -> {
                final int index = runtime.lastBroken();
                if (index >= 0) {
                    runtime.broken[index] = false;
                    final BlockPos pos = runtime.positions.get(index);
                    final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
                    interactionService.setSessionBlock(block, runtime.originalData.get(index).clone());
                    host.playWorldSound(block.getLocation(), Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.85f, 1.5f);
                    if (result.brokenBoards() == 0) {
                        host.playWorldSound(block.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.9f, 4.0f);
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
                    host.sendGoldChat(player, result.reward(), false);
                }
                host.refreshHud();
            }
            case NO_DAMAGE -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "This window is intact.", "这扇窗户完好无损。"), NamedTextColor.YELLOW));
            case NOT_RUNNING -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            default -> player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "You cannot repair that window.", "你无法修复那扇窗户。"), NamedTextColor.RED));
        }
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
    public void tickSneakRepairs() {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || host.activeWorld() == null || host.activeMap() == null) {
            return;
        }
        // A new game gets a fresh GameSession: drop the previous game's
        // per-window owners/timers (this also covers cleanup paths without
        // touching the old sneakRepairNextAt cleanup hooks).
        if (state.windowRepairSession != host.session()) {
            state.windowRepairStates.clear();
            state.windowRepairSession = host.session();
        }
        final long now = System.currentTimeMillis();
        // Forget windows that are no longer damaged (repaired / missing) so a
        // future break of the same window starts with a fresh owner + 1 s timer.
        state.windowRepairStates.keySet().removeIf(id -> {
            final WindowRuntime rt = host.liveWindowRuntimes().get(id);
            return rt == null || rt.remainingIntact() == rt.totalBoards();
        });
        for (final WindowDefinition window : host.activeMap().windows()) {
            final WindowRuntime runtime = host.liveWindowRuntimes().get(window.id());
            if (runtime == null || runtime.totalBoards() == 0
                    || runtime.remainingIntact() == runtime.totalBoards()) {
                state.windowRepairStates.remove(window.id());
                continue;
            }
            // Eligible = online participant, sneaking, not downed, within the
            // repair reach of this window's trigger (the 1×3 carpet plus one
            // block around it). Ordered nearest-first (ties keep the session
            // participant order), so a free window goes to the closest sneaker.
            final BlockPos trigger = window.trigger();
            final List<UUID> candidates = new ArrayList<>();
            for (final GamePlayer gp : host.session().getPlayers()) {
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
            final WindowRepairRules.RepairState previousRepair = state.windowRepairStates.get(window.id());
            final WindowRepairRules.RepairTick tick = WindowRepairRules.advanceRepair(
                    previousRepair, candidates, blocked, now);
            if (tick.outcome() == WindowRepairRules.RepairOutcome.IDLE) {
                state.windowRepairStates.remove(window.id());
            } else {
                state.windowRepairStates.put(window.id(), tick.state());
            }
            if (tick.started() && tick.actor() != null) {
                final Player owner = Bukkit.getPlayer(tick.actor());
                if (owner != null) {
                    // User feedback: the crouch/repair sound plays as soon as the
                    // player starts repairing (not only when the board pops).
                    host.playWorldSound(owner.getLocation(), Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.9f, 1.5f);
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
                    final GamePlayer stoppedGp = host.session().getPlayer(previousRepair.owner());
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
                final GamePlayer gp = host.session().getPlayer(tick.actor());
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
    public boolean windowUnderAttack(final WindowRuntime runtime) {
        if (runtime == null || runtime.remainingIntact() == 0 || host.zombies().isEmpty()) {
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
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead() || entity.getHealth() <= 0.0) {
                continue;
            }
            final Location loc = entity.getLocation();
            if (WindowRepairRules.canBreakWindow(isInteriorSide(runtime, loc),
                    loc.getX(), loc.getY(), loc.getZ(), intactBoards, host.windowBreakRadius())) {
                return true;
            }
        }
        return false;
    }
}
