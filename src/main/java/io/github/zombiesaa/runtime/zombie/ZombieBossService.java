package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.core.content.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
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

    // R135 RIP Final Boss: Herobrine (non-stationary 3-phase boss state)
    private UUID herobrineId;
    private UUID herobrineCloneId;
    private long herobrineSpawnedAt;
    private long nextHerobrineTeleportAt;
    private long nextHerobrineSummonAt;
    private long nextCloneTeleportAt;
    private boolean herobrineTriggered75;
    private boolean herobrineTriggered50;
    private boolean herobrineTriggered25;
    private boolean herobrineShieldActive;
    private final Set<UUID> herobrineAnchorIds = new HashSet<>();
    private final Set<UUID> herobrineMinionIds = new HashSet<>();
    private BukkitTask pendingTeleportTask;
    private net.kyori.adventure.bossbar.BossBar herobrineBossBar;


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
        resetHerobrineState();
    }

    private void resetHerobrineState() {
        cancelTask(pendingTeleportTask);
        pendingTeleportTask = null;
        herobrineId = null;
        herobrineCloneId = null;
        herobrineSpawnedAt = 0L;
        nextHerobrineTeleportAt = 0L;
        nextHerobrineSummonAt = 0L;
        nextCloneTeleportAt = 0L;
        herobrineTriggered75 = false;
        herobrineTriggered50 = false;
        herobrineTriggered25 = false;
        herobrineShieldActive = false;
        herobrineAnchorIds.clear();
        herobrineMinionIds.clear();
        clearHerobrineBossBar();
    }

    private void createOrUpdateHerobrineBossBar(final float progress) {
        final float clamped = Math.max(0.0f, Math.min(1.0f, progress));
        final Component title = Component.text("Herobrine", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD);
        final net.kyori.adventure.bossbar.BossBar.Color color = herobrineShieldActive
                ? net.kyori.adventure.bossbar.BossBar.Color.PURPLE
                : net.kyori.adventure.bossbar.BossBar.Color.RED;
        if (herobrineBossBar == null) {
            herobrineBossBar = net.kyori.adventure.bossbar.BossBar.bossBar(
                    title, clamped, color, net.kyori.adventure.bossbar.BossBar.Overlay.NOTCHED_10);
        } else {
            herobrineBossBar.name(title);
            herobrineBossBar.progress(clamped);
            herobrineBossBar.color(color);
        }
        for (final Player p : host.onlineParticipants()) {
            if (p != null && p.isOnline()) {
                p.showBossBar(herobrineBossBar);
            }
        }
    }

    private void clearHerobrineBossBar() {
        if (herobrineBossBar == null) {
            return;
        }
        for (final Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(herobrineBossBar);
        }
        herobrineBossBar = null;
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
        tickHerobrine(now);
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

    // ---------------------------------------- R135 RIP Final Boss: Herobrine

    @Override
    public void onHerobrineSpawned(final LivingEntity boss) {
        if (boss == null) {
            return;
        }
        resetHerobrineState();
        final long now = System.currentTimeMillis();
        herobrineId = boss.getUniqueId();
        herobrineSpawnedAt = now;
        nextHerobrineTeleportAt = now + 7_500L;
        nextHerobrineSummonAt = now + 11_000L;
        if (boss.getWorld() != null) {
            boss.getWorld().strikeLightningEffect(boss.getLocation());
        }
        for (final Player p : host.onlineParticipants()) {
            if (p != null && p.isOnline()) {
                if (p.getWorld() != null) {
                    p.getWorld().strikeLightningEffect(p.getLocation());
                }
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.7f);
                p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.85f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20, 0, false, false, false));
            }
        }
        createOrUpdateHerobrineBossBar(1.0f);
        host.plugin().getLogger().info("[endgame] Herobrine (R135 RIP Final Boss) spawned!");
    }

    private void tickHerobrine(final long now) {
        if (herobrineId == null || host.session() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(herobrineId);
        final LivingEntity boss = tracked == null ? null : tracked.entity();
        if (tracked == null || boss == null || !boss.isValid() || boss.isDead()) {
            return;
        }
        final AttributeInstance maxAttr = boss.getAttribute(Attribute.MAX_HEALTH);
        final double maxHp = maxAttr != null && maxAttr.getValue() > 0.0 ? maxAttr.getValue() : 1.0;
        final double hpRatio = Math.max(0.0, boss.getHealth() / maxHp);
        createOrUpdateHerobrineBossBar((float) Math.max(0.0, Math.min(1.0, hpRatio)));

        // 1. Escalating speed over time (NamuWiki Bad Blood mechanic) + P3 frenzy boost
        final long elapsedSec = Math.max(0L, (now - herobrineSpawnedAt) / 1000L);
        final double baseEscalated = Math.min(EndgameRules.HEROBRINE_MAX_SPEED,
                EndgameRules.HEROBRINE_BASE_SPEED + (elapsedSec / 15L) * EndgameRules.HEROBRINE_SPEED_STEP);
        final double targetSpeed = herobrineTriggered25
                ? Math.max(0.44, baseEscalated) : baseEscalated;
        final AttributeInstance speedAttr = boss.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speedAttr != null && Math.abs(speedAttr.getBaseValue() - targetSpeed) > 0.005) {
            speedAttr.setBaseValue(targetSpeed);
        }

        // 2. Shadow Anchor shield maintenance (P2 50% HP)
        if (herobrineShieldActive) {
            herobrineAnchorIds.removeIf(id -> {
                final TrackedZombie a = host.zombies().get(id);
                return a == null || a.entity() == null || !a.entity().isValid() || a.entity().isDead();
            });
            if (herobrineAnchorIds.isEmpty()) {
                herobrineShieldActive = false;
                boss.removePotionEffect(PotionEffectType.RESISTANCE);
                for (final Player p : host.onlineParticipants()) {
                    if (p != null && p.isOnline()) {
                        p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.9f, 1.2f);
                    }
                }
            } else {
                boss.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 30, 2, false, true, true));
                // Visual purple tether beam from each live Shadow Anchor to Herobrine
                final Location bossEye = boss.getLocation().add(0, 1.3, 0);
                final World bw = boss.getWorld();
                if (bw != null) {
                    for (final UUID anchorId : herobrineAnchorIds) {
                        final TrackedZombie a = host.zombies().get(anchorId);
                        if (a == null || a.entity() == null || !a.entity().isValid() || a.entity().isDead()) {
                            continue;
                        }
                        final Location from = a.entity().getLocation().add(0, 1.6, 0);
                        final Vector delta = bossEye.toVector().subtract(from.toVector());
                        final int steps = 10;
                        for (int s = 1; s < steps; s++) {
                            final double t = (double) s / steps;
                            bw.spawnParticle(Particle.WITCH,
                                    from.getX() + delta.getX() * t,
                                    from.getY() + delta.getY() * t,
                                    from.getZ() + delta.getZ() * t,
                                    1, 0.05, 0.05, 0.05, 0.0);
                        }
                    }
                }
            }
        }

        // 3. HP threshold events: 75% / 50% (P2 anchors) / 25% (P3 shadow clone + frenzy)
        if (!herobrineTriggered75 && hpRatio <= 0.75) {
            herobrineTriggered75 = true;
            triggerHerobrineLightning(boss, "75%");
        }
        if (!herobrineTriggered50 && hpRatio <= 0.50) {
            herobrineTriggered50 = true;
            triggerHerobrineLightning(boss, "50%");
            spawnHerobrineAnchors(boss);
        }
        if (!herobrineTriggered25 && hpRatio <= 0.25) {
            herobrineTriggered25 = true;
            triggerHerobrineLightning(boss, "25%");
            spawnHerobrineClone(boss);
        }

        // 4. Shadow Teleport (7-9s CD, 5s in P3) — telegraphs 0.6s before flanking behind a live player
        if (now >= nextHerobrineTeleportAt) {
            final long cd = herobrineTriggered25 ? 5_000L : ThreadLocalRandom.current().nextLong(7_000L, 9_500L);
            nextHerobrineTeleportAt = now + cd;
            scheduleShadowTeleport(boss);
        }

        // 5. Minion Summons (12s CD, capped at 4 live summoned minions)
        if (now >= nextHerobrineSummonAt) {
            nextHerobrineSummonAt = now + 12_000L;
            herobrineMinionIds.removeIf(id -> {
                final TrackedZombie m = host.zombies().get(id);
                return m == null || m.entity() == null || !m.entity().isValid() || m.entity().isDead();
            });
            if (herobrineMinionIds.size() < 4) {
                final Location base = boss.getLocation();
                final LivingEntity m1 = spawnHerobrineSummon(ZombieKind.HEROBRINE_MINION, base.clone().add(1.2, 0, 0), -1.0);
                if (m1 != null) {
                    herobrineMinionIds.add(m1.getUniqueId());
                }
                if (herobrineMinionIds.size() < 4) {
                    final LivingEntity m2 = spawnHerobrineSummon(ZombieKind.INVISIBLE_ZOMBIE, base.clone().add(-1.2, 0, 0), -1.0);
                    if (m2 != null) {
                        herobrineMinionIds.add(m2.getUniqueId());
                    }
                }
            }
        }

        // 6. P3 Herobrine Shadow Clone teleport
        if (herobrineCloneId != null && now >= nextCloneTeleportAt) {
            final TrackedZombie cloneTracked = host.zombies().get(herobrineCloneId);
            if (cloneTracked != null && cloneTracked.entity() != null
                    && cloneTracked.entity().isValid() && !cloneTracked.entity().isDead()) {
                nextCloneTeleportAt = now + 7_000L;
                scheduleShadowTeleport(cloneTracked.entity());
            } else {
                herobrineCloneId = null;
            }
        }
    }

    private void scheduleShadowTeleport(final LivingEntity actor) {
        final List<Player> alive = new ArrayList<>();
        for (final Player p : host.onlineParticipants()) {
            if (p != null && p.isOnline()) {
                final GamePlayer gp = host.session().getPlayer(p.getUniqueId());
                if (gp != null && !gp.isDowned() && !gp.isDead()) {
                    alive.add(p);
                }
            }
        }
        if (alive.isEmpty() || actor.getWorld() == null) {
            return;
        }
        final Player target = alive.get(ThreadLocalRandom.current().nextInt(alive.size()));
        final Vector back = target.getLocation().getDirection().setY(0.0);
        if (back.lengthSquared() < 0.01) {
            back.setX(1.0);
        }
        back.normalize().multiply(-4.5);
        final Location dest = target.getLocation().clone().add(back);
        dest.setY(target.getLocation().getY());
        if (dest.getBlock().getType().isSolid()) {
            dest.setX(target.getLocation().getX());
            dest.setZ(target.getLocation().getZ());
        }
        final World w = actor.getWorld();
        w.spawnParticle(Particle.PORTAL, dest.clone().add(0, 1.0, 0), 35, 0.5, 0.8, 0.5, 0.1);
        w.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.65f);
        final int gen = host.waveGeneration();
        final UUID actorId = actor.getUniqueId();
        pendingTeleportTask = Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
            if (gen != host.waveGeneration() || host.session() == null
                    || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
            final TrackedZombie tz = host.zombies().get(actorId);
            if (tz == null || tz.entity() == null || !tz.entity().isValid() || tz.entity().isDead()) {
                return;
            }
            tz.entity().teleport(dest);
            w.spawnParticle(Particle.WITCH, dest.clone().add(0, 1.0, 0), 25, 0.4, 0.6, 0.4, 0.05);
            w.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.15f);
        }, 12L);
    }

    private void triggerHerobrineLightning(final LivingEntity boss, final String phaseTag) {
        for (final Player p : host.onlineParticipants()) {
            if (p == null || !p.isOnline()) {
                continue;
            }
            final GamePlayer gp = host.session().getPlayer(p.getUniqueId());
            if (gp == null || gp.isDowned() || gp.isDead()) {
                continue;
            }
            if (p.getWorld() != null) {
                p.getWorld().strikeLightningEffect(p.getLocation());
            }
            p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.8f);
            p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20, 0, false, false, false));
            final double dmg = (p.isBlocking() || p.isHandRaised()) ? 5.0 : 12.0;
            p.damage(dmg, boss);
        }
    }

    private LivingEntity spawnHerobrineSummon(final ZombieKind kind, final Location loc, final double healthOverride) {
        final LivingEntity entity = host.spawnZombieAt(kind, loc, -1, healthOverride, -1.0);
        if (entity == null) {
            return null;
        }
        if (!host.session().addRemainingZombies(1)) {
            host.zombies().remove(entity.getUniqueId());
            entity.remove();
            return null;
        }
        return entity;
    }

    private void spawnHerobrineAnchors(final LivingEntity boss) {
        herobrineShieldActive = true;
        final Location at = boss.getLocation();
        final LivingEntity a1 = spawnHerobrineSummon(ZombieKind.RAINBOW_GIANT, at.clone().add(3.0, 0, 0), -1.0);
        final LivingEntity a2 = spawnHerobrineSummon(ZombieKind.IRON_GOLEM, at.clone().add(-3.0, 0, 0), -1.0);
        if (a1 != null) {
            herobrineAnchorIds.add(a1.getUniqueId());
        }
        if (a2 != null) {
            herobrineAnchorIds.add(a2.getUniqueId());
        }
    }

    private void spawnHerobrineClone(final LivingEntity boss) {
        final double cloneHp = Math.max(400.0, EndgameRules.herobrineMaxHealth(
                host.session().getPlayers().size()) * 0.25);
        final LivingEntity clone = spawnHerobrineSummon(ZombieKind.HEROBRINE,
                boss.getLocation().clone().add(2.0, 0, 2.0), cloneHp);
        if (clone != null) {
            herobrineCloneId = clone.getUniqueId();
            nextCloneTeleportAt = System.currentTimeMillis() + 6_000L;
        }
    }

    @Override
    public void onHerobrineSlain(final UUID entityId) {
        if (entityId == null) {
            return;
        }
        if (entityId.equals(herobrineCloneId)) {
            herobrineCloneId = null;
            return;
        }
        if (!entityId.equals(herobrineId)) {
            return;
        }
        // Main Herobrine slain: clean up clone so round finishes cleanly
        if (herobrineCloneId != null) {
            final TrackedZombie ct = host.zombies().get(herobrineCloneId);
            if (ct != null && ct.entity() != null && ct.entity().isValid() && !ct.entity().isDead()) {
                ct.entity().setHealth(0.0);
            }
        }
        resetHerobrineState();
        host.broadcastLocalized(lang -> Component.text(TextLang.pick(lang,
                "HEROBRINE HAS BEEN VANQUISHED!",
                "HEROBRINE 已被彻底击败！"), NamedTextColor.GOLD, TextDecoration.BOLD));
        host.plugin().getLogger().info("[endgame] Herobrine (R135 RIP Final Boss) slain!");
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
