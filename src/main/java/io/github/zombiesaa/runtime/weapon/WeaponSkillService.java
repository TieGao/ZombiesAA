package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import java.util.Locale;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static io.github.zombiesaa.weapon.WeaponSkills.lightningRodStrikeMessage;
import static io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE;
import static io.github.zombiesaa.runtime.RuntimeSupport.HEAL_SELF_HP;
import static io.github.zombiesaa.runtime.RuntimeSupport.HEAL_ALLY_HP;
import static io.github.zombiesaa.runtime.RuntimeSupport.HEAL_ALLY_RADIUS;
import static io.github.zombiesaa.runtime.RuntimeSupport.LIGHTNING_ROD_DAMAGE;
import static io.github.zombiesaa.runtime.RuntimeSupport.LIGHTNING_ROD_MAX_TARGETS;
import static io.github.zombiesaa.runtime.RuntimeSupport.LIGHTNING_ROD_CHAIN_RADIUS;
import static io.github.zombiesaa.runtime.RuntimeSupport.LIGHTNING_ROD_AIM_CONE_DEGREES;

/**
 * Weapon skill service (R4-04): slot-5 Heal / Lightning Rod casting plus the
 * Enhanced+ Ice Bind / Magic Armor / Meteor Strike casts and the Yuanliu Z1
 * Crushing Leap, target search and cooldown use.
 * Holds no mutable state of its own; FX helpers are delegated to the injected
 * {@link WeaponFxService}.
 */
public final class WeaponSkillService {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final WeaponHost host;
    /** Explicit FX collaborator (Ray/cone queries + particle lines). */
    private final WeaponFxService fx;
    /** Timed effects and armor state for the new Enhanced+ skills. */
    private final SkillEffectService effects;

    public WeaponSkillService(final WeaponHost host, final WeaponFxService fx) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        if (fx == null) {
            throw new NullPointerException("fx");
        }
        this.host = host;
        this.fx = fx;
        this.effects = new SkillEffectService(host);
    }

    /** Pure copy of the former inherited RuntimeSupport helper. */
    private static long ceilSeconds(final long millis) {
        return Math.max(1L, (Math.max(0L, millis) + 999L) / 1000L);
    }

    /** Pure copy of the former inherited RuntimeSupport helper. */
    private static String formatDamage(final double damage) {
        if (Math.abs(damage - Math.rint(damage)) < 0.0001) {
            return Long.toString(Math.round(damage));
        }
        return String.format(Locale.ROOT, "%.1f", damage);
    }

/**
     * Uses the active skill in hotbar slot 5 (inventory index 4). Heal restores
     * 8 hearts to the user and 4 hearts to nearby teammates (30 s cooldown);
     * Lightning Rod deals 80 damage to the aimed zombie and up to ~50 zombies()
     * near it (20 s cooldown). Cooldown state is pure
     * {@link GamePlayer#getSkillCooldownRemainingMillis(long)}; this method
     * only applies the Bukkit effects.
     */
    public void handleSkillUse(final Player player, final GamePlayer gp, final SkillType skill) {
        final GameSession activeSession = host.session();
        if (activeSession == null || activeSession.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        if (gp.getSkill() != skill) {
            final String lang = LocalizedText.lang(player);
            host.feedback(player, TextLang.fmt(lang,
                    "{0} is not equipped in your skill slot.",
                    "{0}未装备在技能槽中。", TextNames.skill(skill, lang)), NamedTextColor.RED);
            return;
        }
        final long now = System.currentTimeMillis();
        final long remaining = gp.getSkillCooldownRemainingMillis(now);
        if (remaining > 0L) {
            final String lang = LocalizedText.lang(player);
            host.feedback(player, TextLang.fmt(lang,
                    "{0} cooldown: {1}s", "{0}冷却中：{1} 秒",
                    TextNames.skill(skill, lang), ceilSeconds(remaining)), NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        if (skill == SkillType.CRUSHING_LEAP) {
            if (!effects.castCrushingLeap(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Crushing Leap: no valid landing spot.",
                        "倾注一击：前方没有可站立的落点。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.ARROW_BARRAGE) {
            if (!effects.castArrowBarrage(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Arrow Barrage: cannot cast right now.",
                        "万箭齐发：当前无法施放。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.MYRIAD_BEAM) {
            if (!effects.castMyriadBeam(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Myriad Beam: cannot cast right now.",
                        "万妙之法：当前无法施放。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.TWIN_HUNT) {
            if (!effects.castTwinHunt(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Twin Hunt: cannot cast right now.",
                        "断生双狩：当前无法施放。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.LINGERING_ECHO) {
            if (!effects.castLingeringEcho(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Lingering Echo: cannot cast right now.",
                        "余音绕梁：当前无法施放。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.PRIMORDIAL_SWORD_SURGE) {
            if (!effects.castPrimordialSwordSurge(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Primordial Sword Surge: cannot cast right now.",
                        "原初剑流破：当前无法施放。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.RUINOUS_BLADE) {
            if (effects.castRuinousBlade(player, gp)) {
                // No real cooldown: only the shared 1 s cast guard applies.
                startSkillCooldown(gp, now);
            }
            host.refreshHud();
            return;
        }
        if (skill == SkillType.ICE_BIND) {
            if (!effects.castIceBind(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Ice Bind: no zombie on the field.",
                        "冰封：场上没有可冻结的怪物。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.MAGIC_ARMOR) {
            final long cooldown = effects.castMagicArmor(player, gp);
            if (cooldown < 0L) {
                return;
            }
            startSkillCooldown(gp, now, cooldown);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.METEOR) {
            if (!effects.castMeteor(player, gp)) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Meteor Strike: no valid target point.",
                        "陨星：没有可用的落点。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            host.refreshHud();
            return;
        }
        if (skill == SkillType.LIGHTNING_ROD) {
            final List<LivingEntity> targets = findLightningRodTargets(player);
            if (targets.isEmpty()) {
                host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                        "Lightning Rod: no zombie in front.",
                        "电击棒：前方没有僵尸。"), NamedTextColor.YELLOW);
                return;
            }
            startSkillCooldown(gp, now);
            // 2026-12-20 in-game screenshots: every successful cast (non-empty
            // targets, at least one struck zombie) pays the caster +50 Gold
            // (Lightning Rod), scaled by Double Gold. It is credited up front,
            // like weapon hit gold, so the cast that kills the final round's
            // last zombie still pays before the session() can move to GAME_OVER;
            // the strike line and the source-tagged gold line are sent after
            // the hits in the screenshot's order. Insta Kill's own per-kill
            // reward from damageZombieFromSession is separate and unaffected.
            final long castGold = host.session().awardSkillGold(gp.getUuid(),
                    GameSession.LIGHTNING_ROD_SKILL_GOLD, now);
            final Location origin = player.getEyeLocation();
            Location previous = origin.clone();
            Location firstLocation = null;
            int hit = 0;
            String struckName = null;
            for (final LivingEntity target : targets) {
                if (target == null || !target.isValid() || target.isDead() || target.getHealth() <= 0.0
                        || host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                    continue;
                }
                final Location center = target.getLocation().clone()
                        .add(0.0, target.getHeight() * 0.55, 0.0);
                final Location targetLocation = target.getLocation().clone();
                if (hit == 0) {
                    // Single-target "You struck <Name>" line: tracked kind's
                    // display name (Worm Zombie -> "Worm"), else the entity name.
                    final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
                    struckName = GameFeedbackText.lightningRodTargetName(
                            tracked == null ? null : tracked.kind(), target.getName(),
                            LocalizedText.lang(player));
                }
                host.damageZombieFromSession(target, player, LIGHTNING_ROD_DAMAGE);
                hit++;
                fx.drawParticleLine(previous, center, 0.35, Particle.ELECTRIC_SPARK);
                host.activeWorld().spawnParticle(Particle.ELECTRIC_SPARK, center, 12, 0.25, 0.35, 0.25, 0.1);
                if (firstLocation == null) {
                    firstLocation = targetLocation;
                }
                previous = center;
            }
            if (firstLocation != null) {
                host.activeWorld().strikeLightningEffect(firstLocation);
                host.activeWorld().playSound(firstLocation, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.15f);
            }
            if (hit > 0) {
                // Chat (not the actionbar): strike line first, then the cast
                // gold "+50 Gold (Lightning Rod)" (gold, no balance tail, no
                // critical tag). The old "80 HP x N" actionbar text is gone.
                player.sendMessage(lightningRodStrikeMessage(hit, struckName, LocalizedText.lang(player)));
                if (castGold > 0L) {
                    host.sendGoldChat(player, castGold, false, GameFeedbackText.LIGHTNING_ROD_SOURCE);
                }
            }
            host.refreshHud();
            return;
        }
        if (skill == SkillType.HEAL) {
            startSkillCooldown(gp, now);
            applyHeal(player);
            host.refreshHud();
        }
    }

    /** Starts the normal cooldown, then applies the Z6 Convergent Arms perk (halve remaining). */
    private void startSkillCooldown(final GamePlayer gp, final long now) {
        gp.startSkillCooldown(now);
        applyConvergentArms(gp, now);
    }

    private void startSkillCooldown(final GamePlayer gp, final long now, final long cooldownMillis) {
        gp.startSkillCooldown(now, cooldownMillis);
        applyConvergentArms(gp, now);
    }

    private static void applyConvergentArms(final GamePlayer gp, final long now) {
        if (gp.hasPerk(PerkType.CONVERGENT_ARMS)) {
            gp.halveSkillCooldown(now);
        }
    }

    /** Cancels pending timed skill effects and restores temporary armor. */
    public void cancelEffects() {
        effects.cancelEffects();
    }

    /** Ends Magic Armor (armor + melee blade) before a quitting player's inventory is snapshotted. */
    public void endMagicArmorForQuit(final Player player) {
        effects.endMagicArmorForPlayer(player);
    }

    /** Skill-granted damage immunity query used by PlayerCombatService (Z2 / Z7 / Z9 / Magic Armor). */
    public boolean isSkillInvulnerable(final Player player) {
        return effects.isSkillInvulnerable(player);
    }

    /** Incoming damage multiplier from active skill forms (Magic Armor ×0.7, Z7 post-slash ×0.8). */
    public double incomingDamageMultiplier(final Player player) {
        return effects.incomingDamageMultiplier(player);
    }

    /** Outgoing damage multiplier from the upgraded Magic Armor form (×1.3). */
    public double outgoingDamageMultiplier(final Player player) {
        return effects.outgoingDamageMultiplier(player);
    }

    /** Kill hook for Ruinous Blade charge stacks (Z9). */
    public void onZombieKilledForSkill(final Player killer, final ZombieKind kind) {
        effects.onZombieKilledForSkill(killer, kind);
    }

    /** Session damage hook for Ruinous Blade hit charges and Magic Armor hit stacks. */
    public void onSessionDamageDealt(final Player attacker) {
        effects.onSessionDamageDealt(attacker);
    }

    /** Magic Armor's replaced melee blade: right-click triggers stack-free Ruinous Blade. */
    public boolean tryUseMagicArmorBlade(final Player player, final GamePlayer gp) {
        return effects.tryUseMagicArmorBlade(player, gp);
    }

    /** Base melee type saved behind Magic Armor's temporary blade item (for left-click swings). */
    public io.github.zombiesaa.core.content.WeaponType magicArmorBladeBaseWeapon(final Player player) {
        return effects.magicArmorBladeBaseWeapon(player);
    }

    /** Frozen Bullets hit rider: start/refresh the continuous slow-phase ice particles. */
    public void applyFrozenBulletsAura(final LivingEntity target, final long now) {
        effects.applyFrozenBulletsAura(target, now);
    }

    /** Called from the existing 1-tick weapon loop to animate active Frozen Bullets slows. */
    public void tickFrozenBulletAuras(final long now) {
        effects.tickFrozenBulletAuras(now);
    }

    /** Zombies hit by Lightning Rod: primary aimed target plus nearby ones, capped at 50. */
    public List<LivingEntity> findLightningRodTargets(final Player player) {
        final Location eye = player.getEyeLocation();
        final Vector aim = eye.getDirection().normalize();
        LivingEntity primary = null;
        final PelletTrace trace = fx.tracePellet(eye, aim);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        if (hitEntity instanceof LivingEntity living && living.isValid()
                && !living.isDead() && living.getHealth() > 0.0) {
            primary = living;
        }
        if (primary == null) {
            final List<ShotgunTarget> candidates = fx.findConeTargets(eye, aim,
                    LIGHTNING_ROD_AIM_CONE_DEGREES, WEAPON_RANGE, true);
            if (!candidates.isEmpty()) {
                primary = candidates.get(0).entity();
            }
        }
        if (primary == null || !primary.isValid() || primary.isDead() || primary.getHealth() <= 0.0) {
            return List.of();
        }
        final List<Map.Entry<Double, LivingEntity>> nearby = new ArrayList<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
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
    public void applyHeal(final Player player) {
        final AttributeInstance selfMax = player.getAttribute(Attribute.MAX_HEALTH);
        final double selfCap = selfMax == null ? 20.0 : selfMax.getValue();
        final double selfBefore = player.getHealth();
        final double selfAfter = Math.min(selfCap, selfBefore + HEAL_SELF_HP);
        player.setHealth(selfAfter);
        int alliesHealed = 0;
        for (final GamePlayer other : host.session().getPlayers()) {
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
            host.activeWorld().spawnParticle(Particle.HEART, ally.getLocation().clone().add(0.0, 1.8, 0.0),
                    8, 0.4, 0.3, 0.4, 0.02);
            final String allyLang = LocalizedText.lang(ally);
            host.feedback(ally, TextLang.fmt(allyLang,
                    "Heal from {0}  +{1} HP",
                    "来自{0}的治疗  +{1} 点生命",
                    player.getName(), formatDamage(allyAfter - allyBefore)), NamedTextColor.GREEN);
        }
        host.activeWorld().spawnParticle(Particle.HEART, player.getLocation().clone().add(0.0, 1.8, 0.0),
                12, 0.5, 0.35, 0.5, 0.02);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.55f);
        final String selfLang = LocalizedText.lang(player);
        final String selfHeal = formatDamage(selfAfter - selfBefore);
        final String healLine = TextLang.isChinese(selfLang)
                ? "治疗：+" + selfHeal + " 点生命"
                        + (alliesHealed > 0 ? "  |  附近 " + alliesHealed + " 名队友获得治疗" : "")
                : "Heal: +" + selfHeal + " HP"
                        + (alliesHealed > 0 ? "  |  " + alliesHealed + " nearby healed" : "");
        host.feedback(player, healLine, NamedTextColor.GREEN);
    }
}
