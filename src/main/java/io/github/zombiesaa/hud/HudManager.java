package io.github.zombiesaa.hud;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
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
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * HUD layer: per-player sidebar ({@link PlayerHud}), vanilla XP-bar ammo /
 * cooldown display and action-bar feedback. Ammo = XP level (magazine +
 * reserve), cooldown = XP progress (0%..99.98% while cooling, 99.99% ready).
 * Hit gold is sent to chat by {@code WeaponCombat}, not to the action bar.
 */

public abstract class HudManager extends GameRuntimeBase {

    /** Top bossbar per active timed power-up (original puts countdowns here, not in the sidebar). */
    private final Map<UUID, Map<PowerUpType, BossBar>> powerUpBars = new HashMap<>();
    /** Original sidebar row 1: date in MM/dd/yy (2026-12-19 client capture §一/§六). */
    private static final DateTimeFormatter SIDEBAR_DATE = DateTimeFormatter.ofPattern("MM/dd/yy");

    protected HudManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }
    protected void updateHud() {
        if (session == null) {
            return;
        }
        final List<GamePlayer> players = session.getPlayers();
        for (final GamePlayer gp : players) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null) {
                continue;
            }
            PlayerHud hud = huds.get(gp.getUuid());
            if (hud == null) {
                hud = new PlayerHud(player);
                huds.put(gp.getUuid(), hud);
            }
            // Downed players are represented by a lying Mannequin corpse; the
            // real player is hidden in spectator (2026-12-19 corpse feedback).
            // This also covers a reconnect that restored the old lobby mode.
            if (gp.isDowned() && player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
            final long now = System.currentTimeMillis();
            final List<String> lines = new ArrayList<>();
            // 2026-12-19 newest client evidence (`右侧面板显示内容.md` §一 + §六,
            // updated 22:23): the original in-game sidebar order is
            // date (server id omitted per user request) / Round (+ wave
            // progress as text) / Zombies Left / one row per participant /
            // Time / Kills / Area. Ammo stays on the EXP bar and timed power-ups
            // on the top bossbar, so none of the old remake rows stay here.
            lines.add("\u00a77" + LocalDate.now().format(SIDEBAR_DATE));
            switch (session.getPhase()) {
                case COUNTDOWN -> lines.add("\u00a7fStarting in \u00a7e"
                        + Math.max(0, countdownLeft) + "s");
                case RUNNING -> {
                    if (roundTransitionPending) {
                        lines.add("\u00a7fRound \u00a7a" + session.getRound() + " \u00a77cleared");
                    } else {
                        final StringBuilder roundLine = new StringBuilder("\u00a7fRound \u00a7e")
                                .append(session.getRound());
                        if (wavesTotal > 0) {
                            // Round progress stays TEXT in the scoreboard (the
                            // original never used a bossbar for it).
                            roundLine.append(" \u00a77(").append(wavesSpawned).append("/")
                                    .append(wavesTotal).append(")");
                        }
                        lines.add(roundLine.toString());
                        lines.add("\u00a7fZombies Left: \u00a7c" + session.getRemainingZombies());
                    }
                }
                case GAME_OVER -> lines.add("\u00a7fStatus: "
                        + (session.isVictory() ? "\u00a7aVICTORY" : "\u00a7cGAME OVER"));
            }
            for (final GamePlayer row : players) {
                if (row.isDowned()) {
                    lines.add("\u00a7f" + row.getName() + ": \u00a7cREVIVE");
                } else {
                    lines.add("\u00a7f" + row.getName() + ": \u00a7e" + formatGold(row.getGold()));
                }
            }
            lines.add("\u00a7fTime: \u00a7e" + formatClock(session.getElapsedMillis(now)));
            lines.add("\u00a7fKills: \u00a7e" + gp.getKills());
            lines.add("\u00a7fArea: \u00a7f" + AARegions.areaAt(
                    player.getLocation().getX(), player.getLocation().getZ()));
            hud.update(lines);
            updatePowerUpBars(player, session, now);
            updateXpBar(player, gp, now);
            // Transient actionbar feedback (reload, purchases, errors) is held
            // for actionBarUntil; once that expires clear the bar. The periodic
            // gun/ammo text was removed: magazine ammo and the shoot cooldown
            // now live on the vanilla XP bar (level = magazine, progress = cd),
            // and hit gold is a chat message.
            final Long until = actionBarUntil.get(gp.getUuid());
            if (until != null && now >= until) {
                actionBarUntil.remove(gp.getUuid());
                player.sendActionBar(Component.empty());
            }
        }
    }

    /**
     * Original-style top bossbars for active timed power-ups (Insta-Kill 10 s,
     * Double Gold 30 s, Shopping Spree 20 s): the bar name shows the remaining
     * seconds and the progress is the remaining fraction of the full duration.
     * Instant power-ups (Max Ammo / Carpenter / Bonus Gold) never create a bar.
     */
    private void updatePowerUpBars(final Player player, final GameSession session, final long now) {
        final Map<PowerUpType, BossBar> bars = powerUpBars.computeIfAbsent(
                player.getUniqueId(), id -> new HashMap<>());
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long remaining = session.getPowerUpRemainingMillis(type, now);
            BossBar bar = bars.get(type);
            if (remaining <= 0L) {
                if (bar != null) {
                    player.hideBossBar(bar);
                    bars.remove(type);
                }
                continue;
            }
            if (bar == null) {
                bar = BossBar.bossBar(Component.empty(), 1.0f,
                        bossBarColor(type), BossBar.Overlay.PROGRESS);
                bars.put(type, bar);
                player.showBossBar(bar);
            }
            bar.name(Component.text(type.getDisplayName() + " — " + ceilSeconds(remaining) + "s",
                    NamedTextColor.WHITE));
            bar.progress(Math.max(0.0f, Math.min(1.0f,
                    (float) ((double) remaining / (double) type.getDurationMillis()))));
        }
        if (bars.isEmpty()) {
            powerUpBars.remove(player.getUniqueId());
        }
    }

    private static BossBar.Color bossBarColor(final PowerUpType type) {
        return switch (type) {
            case INSTA_KILL -> BossBar.Color.RED;
            case DOUBLE_GOLD -> BossBar.Color.YELLOW;
            case SHOPPING_SPREE -> BossBar.Color.GREEN;
            default -> BossBar.Color.WHITE;
        };
    }

    /** Hides every power-up bossbar (session cleanup). */
    protected void clearPowerUpBars() {
        for (final Map.Entry<UUID, Map<PowerUpType, BossBar>> entry : powerUpBars.entrySet()) {
            final Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            for (final BossBar bar : entry.getValue().values()) {
                player.hideBossBar(bar);
            }
        }
        powerUpBars.clear();
    }

    /** Hides one player's power-up bossbars (quit during a session). */
    protected void clearPowerUpBars(final UUID playerId) {
        final Map<PowerUpType, BossBar> bars = powerUpBars.remove(playerId);
        if (bars == null) {
            return;
        }
        final Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        for (final BossBar bar : bars.values()) {
            player.hideBossBar(bar);
        }
    }

    /** Original scoreboard prints comma-separated gold ("5,207"). */
    private static String formatGold(final long gold) {
        return String.format(Locale.ROOT, "%,d", gold);
    }

    /** Elapsed game time as MM:SS for the original "Time:" row. */
    private static String formatClock(final long millis) {
        final long totalSeconds = Math.max(0L, millis) / 1000L;
        return String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    /**
     * Vanilla XP bar as the gun ammo / cooldown display (original-server style):
     * <ul>
     *   <li>XP level = the held firearm's total remaining ammo (magazine + reserve);</li>
     *   <li>XP progress = shoot cooldown: 0% at the moment of firing, rising to
     *       99.98% just before ready; once the cooldown is over it rests at
     *       99.99% (never an empty bar).</li>
     * </ul>
     * Melee, skills, empty slots, downed players and non-RUNNING phases show
     * level 0 / progress 0. Called every tick for the held weapon so the bar
     * animates smoothly, and from updateHud for state changes.
     */
    protected void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        final boolean firearm = held != null && held.isFirearm();
        if (session == null || gp.isDowned() || session.getPhase() != GamePhase.RUNNING || !firearm) {
            if (player.getLevel() != 0) {
                player.setLevel(0);
            }
            if (player.getExp() != 0.0f) {
                player.setExp(0.0f);
            }
            return;
        }
        final WeaponState state = gp.getWeapon(held);
        if (state == null) {
            return;
        }
        // Original server shows the gun's TOTAL remaining ammo on the XP level
        // (magazine + reserve), not just the magazine count.
        final int level = Math.max(0, state.getAmmoInMagazine() + state.getReserveAmmo());
        final long interval = Math.max(1L, gp.getFireIntervalMillis(held));
        final long next = state.getNextFireAtMillis();
        final float progress;
        if (next == Long.MIN_VALUE || now >= next) {
            // Cooldown finished: 99.99%, not an empty bar.
            progress = 0.9999f;
        } else {
            final long remaining = Math.min(interval, next - now);
            final double elapsedRatio = (double) (interval - remaining) / (double) interval;
            progress = (float) Math.max(0.0, Math.min(0.9998, elapsedRatio * 0.9998));
        }
        if (player.getLevel() != level) {
            player.setLevel(level);
        }
        if (Math.abs(player.getExp() - progress) > 0.00005f) {
            player.setExp(progress);
        }
    }

    /**
     * Keeps the passive perk effects in sync with the pure {@link GamePlayer}
     * state. Called at the start of each RUNNING tick and right after a perk
     * purchase. Quick Fire is applied in {@link #handleFire} via
     * {@link GamePlayer#getFireIntervalMillis(WeaponType)}; Frozen Bullets is
     * applied on hit; Quick Revive is exposed by
     * {@link GamePlayer#getReviveDurationMillis()}.
     */
    protected void syncPerkEffects(final Player player, final GamePlayer gp) {
        if (gp.hasPerk(PerkType.SPEED)) {
            final PotionEffect current = player.getPotionEffect(PotionEffectType.SPEED);
            if (current == null || current.getDuration() != PotionEffect.INFINITE_DURATION
                    || current.getAmplifier() != 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                        PotionEffect.INFINITE_DURATION, 0, false, false, true));
            }
        } else {
            final PotionEffect current = player.getPotionEffect(PotionEffectType.SPEED);
            if (current != null && current.getDuration() == PotionEffect.INFINITE_DURATION) {
                player.removePotionEffect(PotionEffectType.SPEED);
            }
        }
        final AttributeInstance maxHealthAttribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttribute != null) {
            final double target = gp.getMaxHealth();
            final double oldBase = maxHealthAttribute.getBaseValue();
            if (Math.abs(oldBase - target) > 0.0001) {
                maxHealthAttribute.setBaseValue(target);
                if (target > oldBase) {
                    player.setHealth(Math.min(target, player.getHealth() + (target - oldBase)));
                } else if (player.getHealth() > target) {
                    player.setHealth(target);
                }
            }
        }
        renderHotbarPlaceholders(player, gp);
    }

    /**
     * Keeps the original hotbar layout (2026-12-19 feedback): the first empty
     * gun slot shows the captured "Gun #2" placeholder, the remaining empty gun
     * slots stay air, and the three Perk display slots show owned perk icons
     * (in acquisition order) or the "Perk #1-3" placeholders. A bought gun /
     * perk naturally replaces its placeholder.
     */
    protected void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        // Every empty gun slot shows "Gun #N": AA has three gun slots from the
        // start (Pistol + Gun #2 + Gun #3 placeholders until bought).
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= HotbarLayout.LAST_GUN_SLOT; slot++) {
            final ItemStack current = player.getInventory().getItem(slot);
            if (weaponItems.weaponOf(current) != null) {
                continue;
            }
            final ItemStack desired = HotbarPlaceholders.gunSlot(slot);
            if (!desired.equals(current)) {
                player.getInventory().setItem(slot, desired);
            }
        }
        // Skill slot: keep the equipped skill, otherwise the gray-dye placeholder.
        final ItemStack skillItem = player.getInventory().getItem(HotbarLayout.SKILL_SLOT);
        if (skillItems.skillOf(skillItem) == null) {
            final ItemStack desiredSkill = HotbarPlaceholders.skillSlot();
            if (!desiredSkill.equals(skillItem)) {
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT, desiredSkill);
            }
        }
        final List<PerkType> owned = new ArrayList<>();
        for (final PerkType perk : PerkType.values()) {
            if (gp.hasPerk(perk)) {
                owned.add(perk);
            }
        }
        for (int i = 0; i < HotbarLayout.PERK_DISPLAY_SLOT_COUNT; i++) {
            final int slot = HotbarLayout.FIRST_PERK_SLOT + i;
            final ItemStack desired = i < owned.size()
                    ? HotbarPlaceholders.perkIcon(owned.get(i))
                    : HotbarPlaceholders.perkSlot(i + 1);
            if (!desired.equals(player.getInventory().getItem(slot))) {
                player.getInventory().setItem(slot, desired);
            }
        }
    }
}
