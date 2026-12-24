package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Thin facade over the four focused map services (R4-02b):
 * {@link MapInteractionService}, {@link WindowService}, {@link DoorService}
 * and {@link ComponentDisplayService}.
 *
 * <p>It creates the one shared {@link MapServiceState} owner and the four
 * services, then delegates every old public MapService method in one line.
 * No business logic or HUD/map state lives here. {@code RuntimeSupport}'s
 * 26 map forwarders and {@code GameManager.hudInteractionHint} keep calling
 * this facade, so existing signatures stay unchanged.</p>
 */
public final class MapService {

    /** Single owner of the 10 former MapRuntime instance fields. */
    private final MapServiceState state = new MapServiceState();
    private final MapInteractionService interactionService;
    private final WindowService windowService;
    private final DoorService doorService;
    private final ComponentDisplayService componentDisplayService;

    public MapService(final MapHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.interactionService = new MapInteractionService(host, state);
        this.windowService = new WindowService(host, state, interactionService);
        this.doorService = new DoorService(host, state, interactionService);
        this.componentDisplayService = new ComponentDisplayService(host, state, doorService);
    }

    public WindowRuntime nearestWindowTo(final Location loc, final double radius) {
        return windowService.nearestWindowTo(loc, radius);
    }

    public boolean isInteriorSide(final WindowRuntime runtime, final Location loc) {
        return windowService.isInteriorSide(runtime, loc);
    }

    public Location interiorWindowSpot(final WindowRuntime runtime) {
        return windowService.interiorWindowSpot(runtime);
    }

    public boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        return windowService.breakWindowBoardAt(runtime, index);
    }

    public void initWindowRuntimes() {
        windowService.initWindowRuntimes();
    }

    public void tickSneakRepairs() {
        windowService.tickSneakRepairs();
    }

    public void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        doorService.handleDoorClick(player, gp, door);
    }

    public String spawnAreaOf(final SpawnPointDefinition point) {
        return doorService.spawnAreaOf(point);
    }

    public boolean isSpawnAreaActive(final String area) {
        return doorService.isSpawnAreaActive(area);
    }

    public Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        return doorService.doorForInteraction(pos);
    }

    public void spawnDoorHolograms() {
        doorService.spawnDoorHolograms();
    }

    public void clearDoorHolograms() {
        doorService.clearDoorHolograms();
    }

    public void restoreDoorBlocks() {
        doorService.restoreDoorBlocks();
    }

    public void restoreBlocks() {
        interactionService.restoreBlocks();
    }

    public void setSessionBlock(final Block block, final BlockData data) {
        interactionService.setSessionBlock(block, data);
    }

    public void restoreSessionBlocks(final java.util.Set<BlockPos> positions) {
        interactionService.restoreSessionBlocks(positions);
    }

    public void cleanupArenaDecor() {
        interactionService.cleanupArenaDecor();
    }

    public void tickInteractionHints() {
        interactionService.tickInteractionHints();
    }

    public ComponentDefinition floatingShopLookingAt(final Player player, final double reach) {
        return interactionService.floatingShopLookingAt(player, reach);
    }

    public boolean hasInteractionHint(final UUID playerId) {
        return interactionService.hasInteractionHint(playerId);
    }

    public void spawnComponentDisplays() {
        componentDisplayService.spawnComponentDisplays();
    }

    public void clearComponentDisplays() {
        componentDisplayService.clearComponentDisplays();
    }

    public boolean isComponentDisplayEntity(final java.util.UUID entityId) {
        return componentDisplayService.isComponentDisplayEntity(entityId);
    }

    public ComponentDefinition armorShopForEntity(final java.util.UUID entityId) {
        return componentDisplayService.armorShopForEntity(entityId);
    }

    public ComponentDefinition floatingShopForEntity(final java.util.UUID entityId) {
        return componentDisplayService.floatingShopForEntity(entityId);
    }

    public void updateArmorDisplays() {
        componentDisplayService.updateArmorDisplays();
    }

    public void updateComponentLabelVisibility() {
        componentDisplayService.updateComponentLabelVisibility();
    }
}
