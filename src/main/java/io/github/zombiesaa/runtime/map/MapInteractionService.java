package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import io.github.zombiesaa.runtime.RuntimeSupport.BlockChange;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.map.FloatingShopInteractionRules;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.VendingInteractionRules;

/**
 * Map interaction service (R4-02b): owns the per-player actionbar interaction
 * hints ({@code interactionHintTargets}/{@code interactionHintSession}) and the
 * map environment helpers (block-change journal, arena decor cleanup) that the
 * other map services call through {@link #setSessionBlock}.
 *
 * <p>All live runtime state is read through {@link MapHost}; the only state
 * kept here is the interaction-hint bookkeeping held in the shared
 * {@link MapServiceState} instance.</p>
 */
public final class MapInteractionService {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final MapHost host;
    /** The single shared owner of the 10 former MapRuntime instance fields. */
    private final MapServiceState state;

    public MapInteractionService(final MapHost host, final MapServiceState state) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        if (state == null) {
            throw new NullPointerException("state");
        }
        this.host = host;
        this.state = state;
    }

    public void restoreBlocks() {
        final World world = host.activeWorld();
        if (world == null) {
            return;
        }
        for (int i = host.blockChanges().size() - 1; i >= 0; i--) {
            final BlockChange change = host.blockChanges().get(i);
            try {
                world.getBlockAt(change.pos().x(), change.pos().y(), change.pos().z())
                        .setBlockData(change.original().clone(), false);
            } catch (final RuntimeException ex) {
                host.plugin().getLogger().log(Level.WARNING, "Could not restore block at " + change.pos(), ex);
            }
        }
    }

    public void setSessionBlock(final Block block, final BlockData data) {
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (host.recordedChanges().add(pos)) {
            host.blockChanges().add(new BlockChange(pos, block.getBlockData().clone()));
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
    public void restoreSessionBlocks(final java.util.Set<BlockPos> positions) {
        final World world = host.activeWorld();
        if (world == null || positions == null || positions.isEmpty()) {
            return;
        }
        for (int i = host.blockChanges().size() - 1; i >= 0; i--) {
            final BlockChange change = host.blockChanges().get(i);
            if (!positions.contains(change.pos())) {
                continue;
            }
            try {
                world.getBlockAt(change.pos().x(), change.pos().y(), change.pos().z())
                        .setBlockData(change.original().clone(), false);
            } catch (final RuntimeException ex) {
                host.plugin().getLogger().log(Level.WARNING,
                        "Could not restore UFO block at " + change.pos(), ex);
            }
            host.blockChanges().remove(i);
            host.recordedChanges().remove(change.pos());
        }
    }

    /**
     * One actionbar prompt target: a language-independent target {@code key}
     * (used for change detection/caching) and a renderer that produces the
     * yellow line in the receiving player's language at send time.
     */
    private record InteractionHint(String key, Function<String, String> text) {
    }

    public boolean hasInteractionHint(final UUID playerId) {
        return playerId != null && state.interactionHintTargets.containsKey(playerId);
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
    public void tickInteractionHints() {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING
                || host.activeMap() == null || host.activeWorld() == null) {
            return;
        }
        if (state.interactionHintSession != host.session()) {
            state.interactionHintTargets.clear();
            state.interactionHintSession = host.session();
        }
        final Set<UUID> online = new HashSet<>();
        for (final GamePlayer gp : host.session().getPlayers()) {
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
            final Long holdUntil = host.actionBarUntil(gp.getUuid());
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
                host.plugin().getLogger().fine("[hint] interactionHintFor failed for "
                        + player.getName() + ": " + ex);
                continue;
            }
            final String key = hint == null ? null : hint.key();
            final String previous = state.interactionHintTargets.get(gp.getUuid());
            if (Objects.equals(key, previous)) {
                continue;
            }
            if (key == null) {
                state.interactionHintTargets.remove(gp.getUuid());
                player.sendActionBar(Component.empty());
            } else {
                state.interactionHintTargets.put(gp.getUuid(), key);
                player.sendActionBar(Component.text(
                        hint.text().apply(LocalizedText.lang(player)), NamedTextColor.YELLOW));
            }
        }
        state.interactionHintTargets.keySet().removeIf(id -> !online.contains(id));
    }

    /** Drops one player's cached hint target and clears the actionbar. */
    private void clearInteractionHint(final Player player) {
        if (player == null) {
            return;
        }
        if (state.interactionHintTargets.remove(player.getUniqueId()) != null) {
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
        if (host.activeWorld() == null || player == null || player.getWorld() != host.activeWorld()) {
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
        final RayTraceResult hit = host.activeWorld().rayTraceBlocks(player.getEyeLocation(),
                player.getEyeLocation().getDirection(), 5.0, FluidCollisionMode.NEVER, true);
        if (hit != null && hit.getHitBlock() != null) {
            final BlockPos pos = new BlockPos(hit.getHitBlock().getX(),
                    hit.getHitBlock().getY(), hit.getHitBlock().getZ());
            final ComponentDefinition component = componentFor(pos);
            if (component != null && canInteractWithComponent(player, component)) {
                return componentInteraction(component);
            }
            final DoorDefinition door = doorForBlock(pos);
            if (door != null && (host.session() == null || !host.session().isDoorOpen(door.id()))) {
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
        if (door != null && (host.session() == null || !host.session().isDoorOpen(door.id()))) {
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
        final Optional<ComponentDefinition> exact = host.activeMap().componentAt(pos);
        if (exact.isPresent() && exact.get().confirmed()) {
            return exact.get();
        }
        final Optional<ComponentDefinition> near = host.activeMap().componentNear(pos);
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
        for (final ComponentDefinition component : host.activeMap().components()) {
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
    public ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        if (host.activeWorld() == null || host.activeMap() == null || player == null
                || player.getWorld() != host.activeWorld() || !(reach > 0.0)) {
            return null;
        }
        final double maxDistance = Math.min(reach,
                FloatingShopInteractionRules.MAX_INTERACTION_REACH);
        final Location eye = player.getEyeLocation();
        final Vector direction = eye.getDirection();
        final ComponentDefinition aimed = FloatingShopInteractionRules.firstHit(
                host.activeMap().components(), eye.getX(), eye.getY(), eye.getZ(),
                direction.getX(), direction.getY(), direction.getZ(), maxDistance);
        if (aimed == null) {
            return null;
        }
        final RayTraceResult blockHit = host.activeWorld().rayTraceBlocks(eye, direction, maxDistance,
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
        if (pos == null || host.activeMap() == null) {
            return null;
        }
        for (final DoorDefinition door : host.activeMap().doors()) {
            if (door.trigger().equals(pos) || door.blocks().contains(pos)) {
                return door;
            }
        }
        return null;
    }

    /** Nearest unopened door within 3.5 blocks of the player. */
    private DoorDefinition nearestDoor(final Player player) {
        DoorDefinition best = null;
        double bestDistance = 3.5 * 3.5;
        final Location loc = player.getLocation();
        for (final DoorDefinition door : host.activeMap().doors()) {
            if (host.session() != null && host.session().isDoorOpen(door.id())) {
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
        for (final WindowDefinition window : host.activeMap().windows()) {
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
        for (final WindowDefinition window : host.activeMap().windows()) {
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
        final WindowRuntime runtime = host.liveWindowRuntimes().get(windowId);
        return runtime != null && runtime.totalBoards() > 0
                && runtime.remainingIntact() < runtime.totalBoards();
    }

    public void cleanupArenaDecor() {
        if (host.activeWorld() == null || host.activeMap() == null) {
            return;
        }
        final double sx = host.activeMap().spawn().x();
        final double sy = host.activeMap().spawn().y();
        final double sz = host.activeMap().spawn().z();
        // Stray wild wolves left in the saved map attack our Skeleton (Eye
        // Hunter) zombies, so the two infight. Sweep them every game start.
        int wolves = 0;
        for (final org.bukkit.entity.Entity entity : host.activeWorld().getEntities()) {
            if (entity instanceof org.bukkit.entity.Wolf) {
                entity.remove();
                wolves++;
            }
        }
        if (wolves > 0) {
            host.plugin().getLogger().info("Arena decor cleanup: removed " + wolves + " stray wolf/wolves.");
        }
        // 2026-12-22 user: "移除所有僵尸可能存在的原版特殊变种". Vanilla
        // chicken-jockey chickens are persistent and stay behind when their
        // baby zombie dies (live server check found four IsChickenJockey
        // chickens in the arena). Remove them at every game start.
        int jockeyChickens = 0;
        for (final org.bukkit.entity.Entity entity : host.activeWorld().getEntities()) {
            if (entity instanceof org.bukkit.entity.Chicken chicken && chicken.isChickenJockey()) {
                chicken.eject();
                entity.remove();
                jockeyChickens++;
            }
        }
        if (jockeyChickens > 0) {
            host.plugin().getLogger().info("Arena decor cleanup: removed " + jockeyChickens
                    + " leftover chicken-jockey chicken(s).");
        }
        int removed = 0;
        for (final org.bukkit.entity.Entity entity : host.activeWorld().getEntities()) {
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
            final double d2 = l.distanceSquared(new Location(host.activeWorld(), sx, sy, sz));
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
        host.plugin().getLogger().info("Arena decor cleanup: removed " + removed + " leftover entities.");
    }
}
