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
            // A player who quit and reconnected during this session has no
            // snapshot any more (it was restored on quit). Keep them visually
            // and mechanically downed instead of walking around in their old
            // lobby mode; the cleanup fallback below removes their HUD later.
            if (gp.isDowned() && player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
            final List<String> lines = new ArrayList<>();
            lines.add("\u00a76Alien Arcadium");
            switch (session.getPhase()) {
                case COUNTDOWN -> lines.add("\u00a7fStatus: \u00a7eStarting in " + Math.max(0, countdownLeft) + "s");
                case RUNNING -> {
                    if (roundTransitionPending) {
                        lines.add("\u00a7fStatus: \u00a7aRound " + session.getRound() + " cleared");
                    } else {
                        lines.add("\u00a7fRound: \u00a7e" + session.getRound());
                        if (wavesTotal > 0) {
                            final StringBuilder waveLine = new StringBuilder("\u00a7fWave: \u00a7e")
                                    .append(wavesSpawned).append("\u00a77/\u00a7e").append(wavesTotal);
                            if (hasPendingWaves()) {
                                final long remainingMillis = nextWaveAtMillis - System.currentTimeMillis();
                                waveLine.append(" \u00a77next in \u00a7e")
                                        .append(ceilSeconds(remainingMillis)).append("s");
                            }
                            lines.add(waveLine.toString());
                        }
                        lines.add("\u00a7fZombies left: \u00a7c" + session.getRemainingZombies());
                    }
                }
                case GAME_OVER -> lines.add("\u00a7fStatus: "
                        + (session.isVictory() ? "\u00a7aVICTORY" : "\u00a7cGAME OVER"));
            }
            lines.add("\u00a7fGold: \u00a7e" + gp.getGold());
            lines.add("\u00a7fKills: \u00a7e" + gp.getKills());
            lines.add("\u00a7fHealth: \u00a7c" + formatDamage(Math.ceil(player.getHealth()))
                    + " \u00a78/\u00a7c " + formatDamage(gp.getMaxHealth()));
            if (gp.isDowned()) {
                lines.add("\u00a7cDOWN");
                lines.add("\u00a77Waiting for game over...");
            } else {
                final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
                final String weaponName = held == null ? "Fists" : held.getDisplayName();
                final WeaponState heldState = held == null ? null : gp.getWeapon(held);
                final String ammo;
                if (held != null && !held.isInfiniteAmmo() && heldState != null) {
                    ammo = heldState.getAmmoInMagazine() + " \u00a77/ \u00a7f" + heldState.getReserveAmmo();
                } else {
                    ammo = "\u00a7f\u221e";
                }
                lines.add("\u00a7fWeapon: \u00a7b" + weaponName);
                lines.add("\u00a7fAmmo: \u00a7b" + ammo);
                if (heldState != null && heldState.isReloading(System.currentTimeMillis())) {
                    lines.add("\u00a7eReloading...");
                }
                final long now = System.currentTimeMillis();
                final SkillType skill = gp.getSkill();
                if (skill != null) {
                    final long remaining = gp.getSkillCooldownRemainingMillis(now);
                    lines.add("\u00a7fSkill: \u00a7b" + skill.getDisplayName()
                            + (remaining > 0 ? " \u00a77" + ceilSeconds(remaining) + "s"
                            : " \u00a7aREADY"));
                }
                if (!gp.getPerks().isEmpty()) {
                    lines.add("\u00a7fPerks: \u00a7d" + perkSummary(gp));
                }
            }
            hud.update(lines);
            final long now = System.currentTimeMillis();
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
    }
}
