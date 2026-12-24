package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.core.content.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Zombie boss service (R4-03 safe subslice): the R101 World Ender spawn,
 * wipe deadline and countdown that used to live inside {@code ZombieManager}.
 * Owns {@code worldEnderId}, {@code worldEnderDeadlineAt} and
 * {@code worldEnderWipeTask}; the live runtime is reached through the
 * {@link ZombieManager} host (no state is copied).
 */
public final class ZombieBossService implements ZombieOperations.BossOperations {

    private final GameManager host;
    private UUID worldEnderId;
    private long worldEnderDeadlineAt;
    private BukkitTask worldEnderWipeTask;


    public ZombieBossService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    private static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }

// ---------------------------------------- R101-R105 endgame (G-01, 2026-12-20)
    // World Ender (R101) fixed red-carpet/midfield spawn + 5.0 s team wipe,
    // paper Old One (R102-R105) stat/hand overrides + R102 ammo refill and
    // the R105 "You Win!" banner. Numbers/messages live in EndgameRules.

    /** Cancels any pending R101 wipe task and forgets the World Ender; safe at any time / phase. */
    public void resetWorldEnderState() {
        cancelTask(worldEnderWipeTask);
        worldEnderWipeTask = null;
        worldEnderId = null;
        worldEnderDeadlineAt = 0L;
    }

    /** Fixed R101 World Ender spawn: the midfield plaza centre (see EndgameRules for the red-carpet evidence). */
    public Location worldEnderSpawnLocation() {
        return new Location(host.activeWorld(), EndgameRules.WORLD_ENDER_SPAWN_X, EndgameRules.WORLD_ENDER_SPAWN_Y,
                EndgameRules.WORLD_ENDER_SPAWN_Z, EndgameRules.WORLD_ENDER_SPAWN_YAW, 0.0f);
    }

    /**
     * Starts the R101 World Ender wipe deadline right after the boss spawned
     * at the fixed midfield point. One-shot task after the archived 5.0 s
     * ({@link EndgameRules#WORLD_ENDER_WIPE_DELAY_TICKS} ticks); guarded by the
     * wave generation so a replaced round's stale task never fires.
     */
    public void onWorldEnderSpawned(final LivingEntity boss) {
        // R2-04 defensive gate: never arm the R101 wipe deadline (or its
        // scheduled task) on a map whose rules disable the Endgame.
        if (!host.currentMapRules().endgameEnabled()) {
            resetWorldEnderState();
            return;
        }
        resetWorldEnderState();
        final UUID bossId = boss.getUniqueId();
        worldEnderId = bossId;
        worldEnderDeadlineAt = System.currentTimeMillis() + EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS;
        final int generation = host.waveGeneration();
        worldEnderWipeTask = Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
            worldEnderWipeTask = null;
            if (generation != host.waveGeneration()) {
                return;
            }
            triggerWorldEnderWipe(bossId);
        }, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS);
        final Location at = boss.getLocation();
        host.plugin().getLogger().info("[endgame] World Ender spawned at " + at.getBlockX() + "," + at.getBlockY()
                + "," + at.getBlockZ() + " (round " + host.session().getRound() + "); wipe in "
                + EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS + "ms unless slain");
        host.showTitleAllLocalized(lang -> Component.text(EndgameRules.worldEnderName(lang), NamedTextColor.RED),
                lang -> Component.text(EndgameRules.worldEnderSpawnSubtitle(lang), NamedTextColor.YELLOW),
                NamedTextColor.RED, NamedTextColor.YELLOW);
    }

    /**
     * R101 wipe deadline reached while the World Ender is still alive:
     * lightning effect + thunder sound on every online participant, then every
     * still-alive participant is knocked down through the existing
     * {@link #downPlayer(Player, String)} (killer "World Ender"): the last one
     * flips the session() to GAME_OVER via the normal all-down path
     * ({@code handleGameOverAfterState(false)}), preserving GAME OVER chat,
     * sidebar status and the cleanup countdown. No blocks are affected
     * ({@code strikeLightningEffect} is visual/sound only).
     */
    private void triggerWorldEnderWipe(final UUID bossId) {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || !bossId.equals(worldEnderId)) {
            resetWorldEnderState();
            return;
        }
        final TrackedZombie tracked = host.zombies().get(bossId);
        final LivingEntity boss = tracked == null ? null : tracked.entity();
        if (tracked == null || tracked.kind() != ZombieKind.WORLD_ENDER || boss == null
                || !boss.isValid() || boss.isDead()) {
            resetWorldEnderState();
            return;
        }
        final Location at = boss.getLocation().clone();
        worldEnderDeadlineAt = 0L; // stop the actionbar countdown
        host.plugin().getLogger().info("[endgame] World Ender wipe -> all players downed at " + at.getBlockX()
                + "," + at.getBlockY() + "," + at.getBlockZ() + " (5.0s ran out)");
        final List<Player> online = host.onlineParticipants();
        for (final Player player : online) {
            final World world = player.getWorld();
            if (world != null) {
                world.strikeLightningEffect(player.getLocation());
            }
            player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.75f);
            player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1.0f, 0.9f);
        }
        host.broadcastLocalized(lang -> Component.text(EndgameRules.worldEnderWipeBroadcast(lang),
                NamedTextColor.RED));
        // Existing all-down -> GAME_OVER flow: down every still-alive participant;
        // the last downPlayer() flips the session() to GAME_OVER and runs
        // handleGameOverAfterState(false) (GAME OVER chat/sidebar + cleanup timer).
        for (final GamePlayer gp : new ArrayList<>(host.session().getPlayers())) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline()) {
                continue;
            }
            host.downPlayer(player, EndgameRules.WORLD_ENDER_NAME);
        }
        // The wipe banner is shown AFTER downPlayer so the last title the team
        // sees is the lightning one (downPlayer shows REVIVE, and the final
        // all-down GAME OVER title would otherwise overwrite it); the GAME OVER
        // broadcast and sidebar "Status: GAME OVER" still carry the outcome.
        final Title.Times wipeTimes = Title.Times.times(Duration.ofMillis(200),
                Duration.ofMillis(1200), Duration.ofMillis(400));
        for (final Player player : online) {
            if (player != null && player.isOnline()) {
                final String lang = LocalizedText.lang(player);
                player.showTitle(Title.title(
                        Component.text(EndgameRules.worldEnderName(lang),
                                NamedTextColor.RED, TextDecoration.BOLD),
                        Component.text(EndgameRules.worldEnderWipeSubtitle(lang), NamedTextColor.GRAY),
                        wipeTimes));
            }
        }
        if (host.session() != null && host.session().getPhase() == GamePhase.RUNNING) {
            host.updateHud();
        }
        resetWorldEnderState();
    }

    /**
     * R101 countdown hint, driven by the existing HUD tick ({@link #maintainZombies})
     * so no extra repeating task is needed: while the wipe deadline is pending
     * and its World Ender is alive, every online participant sees the
     * remaining seconds on the actionbar ({@code "World Ender — 4.2s"}).
     */
    public void tickWorldEnderWarning(final long now) {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || worldEnderDeadlineAt <= 0L || worldEnderId == null) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(worldEnderId);
        if (tracked == null || tracked.kind() != ZombieKind.WORLD_ENDER || tracked.entity() == null
                || !tracked.entity().isValid() || tracked.entity().isDead()) {
            return;
        }
        final long remaining = EndgameRules.remainingWipeMillis(worldEnderDeadlineAt, now);
        for (final Player player : host.onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String lang = LocalizedText.lang(player);
            player.sendActionBar(Component.text(EndgameRules.worldEnderName(lang), NamedTextColor.RED)
                    .append(Component.text(" — " + EndgameRules.wipeCountdownLabel(remaining, lang),
                            NamedTextColor.YELLOW)));
        }
    }

    /**
     * R101 World Ender killed before the 5.0 s deadline: cancel the pending
     * wipe and log it. The normal {@link #handleEntityDeath} round-clear path
     * then runs the normal round-clear path and moves to R102 (paper Old One).
     */
    public void onWorldEnderSlain() {
        final long remaining = EndgameRules.remainingWipeMillis(worldEnderDeadlineAt, System.currentTimeMillis());
        final boolean pending = worldEnderWipeTask != null && worldEnderDeadlineAt > 0L;
        resetWorldEnderState();
        host.plugin().getLogger().info("[endgame] World Ender slain in time"
                + (pending ? " (" + remaining + "ms before the wipe)" : "")
                + " -> round " + (host.session() == null ? "?" : host.session().getRound()) + " clear");
    }
}
