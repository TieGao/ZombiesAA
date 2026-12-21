package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameFeedbackText;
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
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
 * Skill layer (slot 5): Heal and Lightning Rod casting, target search and
 * cooldown consumption.
 */
public abstract class WeaponSkills extends WeaponEffects {

    protected WeaponSkills(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }

    /**
     * Uses the active skill in hotbar slot 5 (inventory index 4). Heal restores
     * 8 hearts to the user and 4 hearts to nearby teammates (30 s cooldown);
     * Lightning Rod deals 80 damage to the aimed zombie and up to ~50 zombies
     * near it (20 s cooldown). Cooldown state is pure
     * {@link GamePlayer#getSkillCooldownRemainingMillis(long)}; this method
     * only applies the Bukkit effects.
     */
    protected void handleSkillUse(final Player player, final GamePlayer gp, final SkillType skill) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        if (gp.getSkill() != skill) {
            final String lang = LocalizedText.lang(player);
            feedback(player, TextLang.fmt(lang,
                    "{0} is not equipped in your skill slot.",
                    "{0}未装备在技能槽中。", TextNames.skill(skill, lang)), NamedTextColor.RED);
            return;
        }
        final long now = System.currentTimeMillis();
        final long remaining = gp.getSkillCooldownRemainingMillis(now);
        if (remaining > 0L) {
            final String lang = LocalizedText.lang(player);
            feedback(player, TextLang.fmt(lang,
                    "{0} cooldown: {1}s", "{0}冷却中：{1} 秒",
                    TextNames.skill(skill, lang), ceilSeconds(remaining)), NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        if (skill == SkillType.LIGHTNING_ROD) {
            final List<LivingEntity> targets = findLightningRodTargets(player);
            if (targets.isEmpty()) {
                feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Lightning Rod: no zombie in front.",
                        "电击棒：前方没有僵尸。"), NamedTextColor.YELLOW);
                return;
            }
            gp.startSkillCooldown(now);
            // 2026-12-20 in-game screenshots: every successful cast (non-empty
            // targets, at least one struck zombie) pays the caster +50 Gold
            // (Lightning Rod), scaled by Double Gold. It is credited up front,
            // like weapon hit gold, so the cast that kills the final round's
            // last zombie still pays before the session can move to GAME_OVER;
            // the strike line and the source-tagged gold line are sent after
            // the hits in the screenshot's order. Insta Kill's own per-kill
            // reward from damageZombieFromSession is separate and unaffected.
            final long castGold = session.awardSkillGold(gp.getUuid(),
                    GameSession.LIGHTNING_ROD_SKILL_GOLD, now);
            final Location origin = player.getEyeLocation();
            Location previous = origin.clone();
            Location firstLocation = null;
            int hit = 0;
            String struckName = null;
            for (final LivingEntity target : targets) {
                if (target == null || !target.isValid() || target.isDead() || target.getHealth() <= 0.0
                        || session == null || session.getPhase() != GamePhase.RUNNING) {
                    continue;
                }
                final Location center = target.getLocation().clone()
                        .add(0.0, target.getHeight() * 0.55, 0.0);
                final Location targetLocation = target.getLocation().clone();
                if (hit == 0) {
                    // Single-target "You struck <Name>" line: tracked kind's
                    // display name (Worm Zombie -> "Worm"), else the entity name.
                    final TrackedZombie tracked = zombies.get(target.getUniqueId());
                    struckName = GameFeedbackText.lightningRodTargetName(
                            tracked == null ? null : tracked.kind(), target.getName(),
                            LocalizedText.lang(player));
                }
                damageZombieFromSession(target, player, LIGHTNING_ROD_DAMAGE);
                hit++;
                drawParticleLine(previous, center, 0.35, Particle.ELECTRIC_SPARK);
                activeWorld.spawnParticle(Particle.ELECTRIC_SPARK, center, 12, 0.25, 0.35, 0.25, 0.1);
                if (firstLocation == null) {
                    firstLocation = targetLocation;
                }
                previous = center;
            }
            if (firstLocation != null) {
                activeWorld.strikeLightningEffect(firstLocation);
                activeWorld.playSound(firstLocation, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.15f);
            }
            if (hit > 0) {
                // Chat (not the actionbar): strike line first, then the cast
                // gold "+50 Gold (Lightning Rod)" (gold, no balance tail, no
                // critical tag). The old "80 HP x N" actionbar text is gone.
                player.sendMessage(lightningRodStrikeMessage(hit, struckName, LocalizedText.lang(player)));
                if (castGold > 0L) {
                    sendGoldChat(player, castGold, false, GameFeedbackText.LIGHTNING_ROD_SOURCE);
                }
            }
            updateHud();
            return;
        }
        if (skill == SkillType.HEAL) {
            gp.startSkillCooldown(now);
            applyHeal(player);
            updateHud();
        }
    }

    /**
     * Coloured Lightning Rod strike chat line (2026-12-20 in-game screenshots):
     * {@code You struck <N> enemies with your Lightning Rod Skill!} for two or
     * more struck enemies ("You struck " / " enemies with your " / " Skill!"
     * green, the number yellow, "Lightning Rod" bold aqua) or
     * {@code You struck <Name> with your Lightning Rod Skill!} for exactly one
     * (name red). The plain text matches
     * {@link GameFeedbackText#lightningRodStrikeLine(int, String)}.
     */
    static Component lightningRodStrikeMessage(final int hit, final String singleTargetName) {
        return lightningRodStrikeMessage(hit, singleTargetName, TextLang.EN);
    }

    /** task-49: localised Lightning Rod strike chat line (same colours/segments as EN). */
    static Component lightningRodStrikeMessage(final int hit, final String singleTargetName,
                                               final String lang) {
        if (TextLang.isChinese(lang)) {
            final String skill = TextNames.skill(SkillType.LIGHTNING_ROD, lang);
            final Component zhMessage = Component.text("你用", NamedTextColor.GREEN)
                    .append(Component.text(skill, NamedTextColor.AQUA, TextDecoration.BOLD))
                    .append(Component.text("技能击中了", NamedTextColor.GREEN));
            if (hit >= 2) {
                return zhMessage
                        .append(Component.text(String.valueOf(hit), NamedTextColor.YELLOW))
                        .append(Component.text("个敌人！", NamedTextColor.GREEN));
            }
            final String name = singleTargetName == null || singleTargetName.isBlank()
                    ? "僵尸" : singleTargetName;
            return zhMessage
                    .append(Component.text(name, NamedTextColor.RED))
                    .append(Component.text("！", NamedTextColor.GREEN));
        }
        final Component message = Component.text("You struck ", NamedTextColor.GREEN);
        if (hit >= 2) {
            return message
                    .append(Component.text(String.valueOf(hit), NamedTextColor.YELLOW))
                    .append(Component.text(" enemies with your ", NamedTextColor.GREEN))
                    .append(Component.text(GameFeedbackText.LIGHTNING_ROD_SOURCE, NamedTextColor.AQUA,
                            TextDecoration.BOLD))
                    .append(Component.text(" Skill!", NamedTextColor.GREEN));
        }
        final String name = singleTargetName == null || singleTargetName.isBlank()
                ? GameFeedbackText.UNKNOWN_TARGET_NAME : singleTargetName;
        return message
                .append(Component.text(name, NamedTextColor.RED))
                .append(Component.text(" with your ", NamedTextColor.GREEN))
                .append(Component.text(GameFeedbackText.LIGHTNING_ROD_SOURCE, NamedTextColor.AQUA,
                        TextDecoration.BOLD))
                .append(Component.text(" Skill!", NamedTextColor.GREEN));
    }

    /** Zombies hit by Lightning Rod: primary aimed target plus nearby ones, capped at 50. */
    protected List<LivingEntity> findLightningRodTargets(final Player player) {
        final Location eye = player.getEyeLocation();
        final Vector aim = eye.getDirection().normalize();
        LivingEntity primary = null;
        final PelletTrace trace = tracePellet(eye, aim);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        if (hitEntity instanceof LivingEntity living && living.isValid()
                && !living.isDead() && living.getHealth() > 0.0) {
            primary = living;
        }
        if (primary == null) {
            final List<ShotgunTarget> candidates = findConeTargets(eye, aim,
                    LIGHTNING_ROD_AIM_CONE_DEGREES, WEAPON_RANGE, true);
            if (!candidates.isEmpty()) {
                primary = candidates.get(0).entity();
            }
        }
        if (primary == null || !primary.isValid() || primary.isDead() || primary.getHealth() <= 0.0) {
            return List.of();
        }
        final List<Map.Entry<Double, LivingEntity>> nearby = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity other = tracked.entity();
            if (other == primary || !other.isValid() || other.isDead() || other.getHealth() <= 0.0) {
                continue;
            }
            final double distance = other.getLocation().distanceSquared(primary.getLocation());
            if (distance <= LIGHTNING_ROD_CHAIN_RADIUS * LIGHTNING_ROD_CHAIN_RADIUS) {
                nearby.add(Map.entry(distance, other));
            }
        }
        nearby.sort((a, b) -> Double.compare(a.getKey(), b.getKey()));
        final List<LivingEntity> result = new ArrayList<>(Math.min(LIGHTNING_ROD_MAX_TARGETS,
                1 + nearby.size()));
        result.add(primary);
        for (final Map.Entry<Double, LivingEntity> entry : nearby) {
            if (result.size() >= LIGHTNING_ROD_MAX_TARGETS) {
                break;
            }
            result.add(entry.getValue());
        }
        return result;
    }

    /** Heal skill: self +16 HP (8 hearts), nearby teammates +8 HP (4 hearts) within 8 blocks. */
    protected void applyHeal(final Player player) {
        final AttributeInstance selfMax = player.getAttribute(Attribute.MAX_HEALTH);
        final double selfCap = selfMax == null ? 20.0 : selfMax.getValue();
        final double selfBefore = player.getHealth();
        final double selfAfter = Math.min(selfCap, selfBefore + HEAL_SELF_HP);
        player.setHealth(selfAfter);
        int alliesHealed = 0;
        for (final GamePlayer other : session.getPlayers()) {
            if (other.getUuid().equals(player.getUniqueId()) || other.isDowned()) {
                continue;
            }
            final Player ally = Bukkit.getPlayer(other.getUuid());
            if (ally == null || !ally.isOnline() || ally.isDead() || ally.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (ally.getWorld() != player.getWorld()) {
                continue;
            }
            if (ally.getLocation().distanceSquared(player.getLocation()) > HEAL_ALLY_RADIUS * HEAL_ALLY_RADIUS) {
                continue;
            }
            final AttributeInstance allyMax = ally.getAttribute(Attribute.MAX_HEALTH);
            final double allyCap = allyMax == null ? 20.0 : allyMax.getValue();
            final double allyBefore = ally.getHealth();
            final double allyAfter = Math.min(allyCap, allyBefore + HEAL_ALLY_HP);
            ally.setHealth(allyAfter);
            alliesHealed++;
            ally.playSound(ally.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.7f);
            activeWorld.spawnParticle(Particle.HEART, ally.getLocation().clone().add(0.0, 1.8, 0.0),
                    8, 0.4, 0.3, 0.4, 0.02);
            final String allyLang = LocalizedText.lang(ally);
            feedback(ally, TextLang.fmt(allyLang,
                    "Heal from {0}  +{1} HP",
                    "来自{0}的治疗  +{1} 点生命",
                    player.getName(), formatDamage(allyAfter - allyBefore)), NamedTextColor.GREEN);
        }
        activeWorld.spawnParticle(Particle.HEART, player.getLocation().clone().add(0.0, 1.8, 0.0),
                12, 0.5, 0.35, 0.5, 0.02);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.55f);
        final String selfLang = LocalizedText.lang(player);
        final String selfHeal = formatDamage(selfAfter - selfBefore);
        final String healLine = TextLang.isChinese(selfLang)
                ? "治疗：+" + selfHeal + " 点生命"
                        + (alliesHealed > 0 ? "  |  附近 " + alliesHealed + " 名队友获得治疗" : "")
                : "Heal: +" + selfHeal + " HP"
                        + (alliesHealed > 0 ? "  |  " + alliesHealed + " nearby healed" : "");
        feedback(player, healLine, NamedTextColor.GREEN);
    }
}
