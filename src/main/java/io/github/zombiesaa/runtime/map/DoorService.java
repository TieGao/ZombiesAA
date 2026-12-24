package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import static io.github.zombiesaa.map.MapRuntime.doorOpenedMessage;
import static io.github.zombiesaa.map.MapRuntime.doorOpenedTitle;

/**
 * Door service (R4-02b): door purchases, door name/price holograms, door-gated
 * spawn-area activation and door block restore. Owns
 * {@code doorPriceHolograms}/{@code doorHologramLanguages} in the shared
 * {@link MapServiceState}; block changes go through
 * {@link MapInteractionService#setSessionBlock} and the shared hologram line
 * helpers are static methods of {@link ComponentDisplayService}.
 */
public final class DoorService {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final MapHost host;
    /** The single shared owner of the 10 former MapRuntime instance fields. */
    private final MapServiceState state;
    /** Explicit inter-service collaborator (same package, no state copy). */
    private final MapInteractionService interactionService;

    public DoorService(final MapHost host, final MapServiceState state, final MapInteractionService interactionService) {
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

    // ----------------------------------------------------------------- doors

    public void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        final GameSession.DoorResult result = host.session().tryOpenDoor(door.id(), door.cost(), gp.getUuid());
        switch (result.outcome()) {
            case OPENED -> {
                for (final BlockPos pos : door.blocks()) {
                    final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
                    interactionService.setSessionBlock(block, Material.AIR.createBlockData());
                }
                // 2026-12-20 in-game chat screenshot: "<player> opened <door>!"
                // (player AQUA, "opened"/"!" gray, door name bold green). The
                // cost/remaining-gold sentence is replaced; charging and the
                // door-open sound are unchanged; the [door] opened log is FINE
                // (2026-12-20 log-noise cleanup, hidden under INFO).
                broadcastDoorOpened(player.getName(), door.name());
                for (final Player online : host.onlineParticipants()) {
                    // 2026-12-20 sound fidelity: the original door is wood, so
                    // use the wooden-door creak (was BLOCK_IRON_DOOR_OPEN).
                    // 2026-12-20 14:5x xAlign in-game listening: wooden_door.open
                    // with pitch 2.0 (volume stays 1.0).
                    online.playSound(online.getLocation(), Sound.BLOCK_WOODEN_DOOR_OPEN, 1.0f, 2.0f);
                }
                host.plugin().getLogger().fine("[door] opened " + door.id() + " by " + player.getName()
                        + " for " + result.cost() + " G (blocks=" + door.blocks().size() + ")");
                removeDoorHologram(door.id());
                host.refreshHud();
            }
            case ALREADY_OPEN -> host.feedback(player, lang -> Component.text(TextLang.fmt(lang,
                    "{0} is already open.", "{0} 已经打开了。",
                    TextNames.area(door.name(), lang)), NamedTextColor.YELLOW));
            case INSUFFICIENT_GOLD -> {
                host.feedback(player, lang -> Component.text(TextLang.fmt(lang,
                        "Need {0} G to open {1} (you have {2} G).",
                        "需要 {0} 金币才能打开 {1}（你拥有 {2} 金币）。",
                        door.cost(), TextNames.area(door.name(), lang), result.remainingGold()),
                        NamedTextColor.RED));
                host.plugin().getLogger().fine("[door] " + player.getName() + " lacked gold for " + door.id()
                        + " need=" + result.cost() + " have=" + result.remainingGold());
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            }
            case NOT_RUNNING -> host.feedback(player, lang -> Component.text(TextLang.pick(lang,
                    "The game is not running.", "游戏未在进行中。"), NamedTextColor.RED));
            default -> host.feedback(player, lang -> Component.text(TextLang.pick(lang,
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
        for (final Player online : host.onlineParticipants()) {
            if (online != null && online.isOnline()) {
                final String lang = LocalizedText.lang(online);
                online.sendMessage(doorOpenedMessage(playerName, doorName, lang));
                online.showTitle(doorOpenedTitle(playerName, doorName, lang));
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Area a spawn point belongs to, resolved through its owning window. */
    public String spawnAreaOf(final SpawnPointDefinition point) {
        final String wid = point.windowId();
        if (wid != null && !wid.isBlank() && host.activeMap() != null) {
            for (final WindowDefinition window : host.activeMap().windows()) {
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
    public boolean isSpawnAreaActive(final String area) {
        if (area == null || area.isBlank()) {
            return true;
        }
        if (host.activeMap() == null) {
            // No active map (legacy path): preserve AA's hard-coded Park Entrance.
            if (area.equalsIgnoreCase("park_entrance")) {
                return true;
            }
        } else if (host.activeMap().isStartArea(area)) {
            // Configured start-areas (aa.yml: [park_entrance]); maps without
            // start-areas keep the legacy park_entrance fallback inside
            // MapDefinition.isStartArea.
            return true;
        }
        if (host.activeMap() != null && host.session() != null) {
            for (final DoorDefinition door : host.activeMap().doors()) {
                if (area.equalsIgnoreCase(door.area()) && host.session().isDoorOpen(door.id())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Door interaction: clicking the trigger OR any of the door's body blocks opens it. */
    public Optional<DoorDefinition> doorForInteraction(final BlockPos pos) {
        if (pos == null || host.activeMap() == null) {
            return Optional.empty();
        }
        for (final DoorDefinition door : host.activeMap().doors()) {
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
    public Optional<DoorDefinition> doorNear(final BlockPos pos, final double radius) {
        if (pos == null || host.activeMap() == null || radius <= 0.0) {
            return Optional.empty();
        }
        DoorDefinition best = null;
        double bestDist = radius * radius;
        for (final DoorDefinition door : host.activeMap().doors()) {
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
    public void spawnDoorHolograms() {
        clearDoorHolograms();
        if (host.activeWorld() == null || host.activeMap() == null) {
            return;
        }
        for (final DoorDefinition door : host.activeMap().doors()) {
            final BlockPos t = door.trigger();
            final Location loc = new Location(host.activeWorld(), t.centerX(), t.y() + 2.2, t.centerZ());
            final String lang = ComponentDisplayService.nearestParticipantLanguage(host, loc);
            try {
                // 2026-12-20 screenshot 04_11.44.18 / 11.47.41: doors use the
                // same two-line style as machines — green door name over a gold
                // "1,500 Gold" price — with the same plain marker ArmorStand
                // style as the Lucky Chest floating text (no background, no
                // TextDisplay scale).
                // task-49: initial door holograms use the nearest participant's
                // language (EN when nobody is nearby); refreshed on HUD ticks.
                final org.bukkit.entity.ArmorStand priceStand = ComponentDisplayService.spawnHologramLine(host, 
                        loc.clone(), Component.text(ComponentHologramText.gold(door.cost(), lang),
                                NamedTextColor.GOLD), true);
                final org.bukkit.entity.ArmorStand nameStand = ComponentDisplayService.spawnHologramLine(host, 
                        loc.clone().add(0.0, 0.25, 0.0),
                        Component.text(TextNames.area(door.name(), lang), NamedTextColor.GREEN), true);
                host.doorHolograms().put(door.id(), nameStand.getUniqueId());
                state.doorPriceHolograms.put(door.id(), priceStand.getUniqueId());
                state.doorHologramLanguages.put(door.id(), lang);
            } catch (final RuntimeException ex) {
                host.plugin().getLogger().log(Level.WARNING, "Could not spawn door hologram for " + door.id(), ex);
            }
        }
    }

    public void clearDoorHolograms() {
        if (host.activeWorld() != null) {
            for (final UUID id : host.doorHolograms().values()) {
                final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
                if (entity != null) {
                    entity.remove();
                }
            }
            for (final UUID id : state.doorPriceHolograms.values()) {
                final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
                if (entity != null) {
                    entity.remove();
                }
            }
        }
        host.doorHolograms().clear();
        state.doorPriceHolograms.clear();
        state.doorHologramLanguages.clear();
    }

    public void removeDoorHologram(final String doorId) {
        state.doorHologramLanguages.remove(doorId);
        final UUID id = host.doorHolograms().remove(doorId);
        if (id != null) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        final UUID priceId = state.doorPriceHolograms.remove(doorId);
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
    /** Package-private: ComponentDisplayService refreshes the door price texts when label visibility changes. */
    void updateDoorHologramTexts() {
        if (host.session() == null || host.activeMap() == null) {
            return;
        }
        for (final DoorDefinition door : host.activeMap().doors()) {
            final UUID nameId = host.doorHolograms().get(door.id());
            if (nameId == null) {
                continue;
            }
            final Entity nameEntity = Bukkit.getEntity(nameId);
            if (!(nameEntity instanceof org.bukkit.entity.ArmorStand nameStand)
                    || !nameStand.isValid()) {
                continue;
            }
            final String lang = ComponentDisplayService.nearestParticipantLanguage(host, nameStand.getLocation());
            if (lang.equals(state.doorHologramLanguages.get(door.id()))) {
                continue;
            }
            state.doorHologramLanguages.put(door.id(), lang);
            nameStand.customName(Component.text(TextNames.area(door.name(), lang),
                    NamedTextColor.GREEN));
            final UUID priceId = state.doorPriceHolograms.get(door.id());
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
     * Removes leftover map-authoring clutter that belongs to the saved waiting
     * hall rather than a match: leaderboard / prize armor stands, item frames,
     * the two practice-dummy zombies, and the old M2 demo spruce fixtures.
     * Runs once per game start so the arena is clean.
     */
    /** Deterministically re-seal every door to its archive materials (self-heal / reset). */
    public void restoreDoorBlocks() {
        if (host.activeWorld() == null || host.activeMap() == null) {
            return;
        }
        int restored = 0;
        for (final DoorDefinition door : host.activeMap().doors()) {
            final List<BlockPos> blocks = door.blocks();
            final List<String> mats = door.blockMaterials();
            for (int i = 0; i < blocks.size(); i++) {
                final BlockPos p = blocks.get(i);
                final String mat = i < mats.size() ? mats.get(i) : "";
                if (mat == null || mat.isBlank()) {
                    continue;
                }
                try {
                    host.activeWorld().getChunkAt(p.x() >> 4, p.z() >> 4).load();
                    host.activeWorld().getBlockAt(p.x(), p.y(), p.z())
                            .setBlockData(Bukkit.createBlockData(mat), false);
                    restored++;
                } catch (final RuntimeException ex) {
                    host.plugin().getLogger().log(Level.WARNING, "Could not restore door block " + p, ex);
                }
            }
        }
        host.plugin().getLogger().info("Door restore: sealed " + restored + " door blocks.");
    }
}
