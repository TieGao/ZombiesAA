package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.SkillRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.content.ZombieSoakerRules;
import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.zombie.ZombieTags;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cast-time effects for the three Enhanced+ remake-only skills.
 *
 * <p>Every timed effect owns a Bukkit task tracked here, separate from the
 * weapon burst set. {@link #cancelEffects()} is the single cleanup hook used
 * by session teardown: it cancels all pending skill work and restores every
 * temporary armor transformation. Each task also checks the frozen session
 * round so it cannot leak damage or stat modifiers into the next round.</p>
 *
 * <p>Damage always settles through {@link WeaponHost#damageZombieFromSession}.
 * The user-supplied values live in {@link SkillRules}; Minecraft-only shape,
 * range, visual and timing choices are marked {@code [remake]} there.</p>
 */
final class SkillEffectService {
    private final WeaponHost host;
    private final Set<BukkitTask> tasks = new HashSet<>();
    private final Map<UUID, ArmorBuff> armorBuffs = new HashMap<>();
    private final Map<UUID, FrozenBulletAura> frozenBulletAuras = new HashMap<>();
    private final Map<UUID, Long> swordReadyAtMillis = new HashMap<>();
    /** Makes every cast's slow modifier key unique so overlapping casts clean up independently. */
    private long slowKeySequence;
    private int iceParticleTick;

    SkillEffectService(final WeaponHost host) {
        this.host = host;
    }

    private NamespacedKey nextSlowKey(final String prefix) {
        return new NamespacedKey(host.plugin(), prefix + "_50_" + (++slowKeySequence));
    }

    /** One participant's temporary Netherite + Protection IV armor window. */
    private static final class ArmorBuff {
        private final UUID playerId;
        private final int castRound;
        private final ArmorTier armorTierAtCast;
        private final ItemStack[] savedArmor;
        private BukkitTask task;
        private int ticksRemaining;

        private ArmorBuff(final UUID playerId, final int castRound,
                          final ArmorTier armorTierAtCast, final ItemStack[] savedArmor,
                          final int durationTicks) {
            this.playerId = playerId;
            this.castRound = castRound;
            this.armorTierAtCast = armorTierAtCast;
            this.savedArmor = savedArmor;
            this.ticksRemaining = durationTicks;
        }
    }

    /** /zgui / Frozen Bullets slow aura: refreshed by each hit that applies the perk. */
    private static final class FrozenBulletAura {
        private final LivingEntity target;
        private final long expiresAtMillis;

        private FrozenBulletAura(final LivingEntity target, final long expiresAtMillis) {
            this.target = target;
            this.expiresAtMillis = expiresAtMillis;
        }
    }

    // ------------------------------------------------------------------
    // Ice Bind
    // ------------------------------------------------------------------

    /**
     * Freezes every live session zombie in the active world for 5 seconds,
     * deals 75% maximum-health damage to fire-type zombies at cast, then
     * applies a 50% movement-speed slow for another 5 seconds.
     *
     * @return whether at least one zombie was present (the caster's cooldown
     *         should only start on a successful cast)
     */
    boolean castIceBind(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return false;
        }
        final List<LivingEntity> targets = liveSessionZombies(world);
        if (targets.isEmpty()) {
            return false;
        }
        final int castRound = session.getRound();
        final NamespacedKey slowKey = nextSlowKey("skill_ice_bind_slow");
        int fireHits = 0;
        for (final LivingEntity target : targets) {
            final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
            if (tracked == null || !isFireTarget(tracked.kind(), target)) {
                continue;
            }
            final double damage = maxHealth(target)
                    * SkillRules.ICE_BIND_FIRE_MAX_HEALTH_FRACTION;
            if (damage > 0.0) {
                fireHits++;
                host.damageZombieFromSession(target, player, damage);
            }
        }

        final List<LivingEntity> frozen = new ArrayList<>();
        for (final LivingEntity target : targets) {
            if (!isLive(target)) {
                continue;
            }
            frozen.add(target);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    SkillRules.ICE_BIND_FREEZE_TICKS, SkillRules.ICE_BIND_ROOT_AMPLIFIER,
                    false, false, false));
            target.setVelocity(new Vector(0.0, 0.0, 0.0));
            world.spawnParticle(Particle.SNOWFLAKE, center(target),
                    SkillRules.ICE_FROZEN_PARTICLE_COUNT,
                    0.35, 0.5, 0.35, 0.01);
        }
        world.playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 0.75f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Ice Bind: froze {0} zombies; fire burst hit {1}.",
                "冰封：全场冻结 {0} 只怪物；火焰系爆发命中 {1} 只。",
                frozen.size(), fireHits), NamedTextColor.AQUA);

        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            final boolean emitIcePulse = elapsed[0]
                    % SkillRules.ICE_VISUAL_INTERVAL_TICKS == 0;
            if (!roundActive(castRound, world)) {
                removeSlow(frozen, slowKey);
                finishTask(task[0]);
                return;
            }
            if (elapsed[0] <= SkillRules.ICE_BIND_FREEZE_TICKS) {
                for (final LivingEntity target : frozen) {
                    if (isLive(target)) {
                        target.setVelocity(new Vector(0.0, 0.0, 0.0));
                    }
                }
                if (elapsed[0] == SkillRules.ICE_BIND_FREEZE_TICKS) {
                    for (final LivingEntity target : frozen) {
                        if (!isLive(target)) {
                            continue;
                        }
                        // Leave the root Slowness to expire naturally; a later
                        // overlapping cast may have refreshed it for longer.
                        applySlow(target, slowKey, -0.5);
                    }
                }
                if (emitIcePulse) {
                    for (final LivingEntity target : frozen) {
                        if (isLive(target)) {
                            spawnIceParticles(target, true);
                        }
                    }
                }
            } else if (emitIcePulse) {
                for (final LivingEntity target : frozen) {
                    if (isLive(target)) {
                        spawnIceParticles(target, false);
                    }
                }
            }
            if (elapsed[0] >= SkillRules.ICE_BIND_FREEZE_TICKS
                    + SkillRules.ICE_BIND_SLOW_TICKS) {
                removeSlow(frozen, slowKey);
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    /** Refreshes the Frozen Bullets slow aura for its 4s Slowness window. */
    void applyFrozenBulletsAura(final LivingEntity target, final long now) {
        if (target == null || !isLive(target)) {
            return;
        }
        frozenBulletAuras.put(target.getUniqueId(), new FrozenBulletAura(target,
                now + Math.max(0L, CombatRules.FROZEN_BULLETS_DURATION_MILLIS)));
    }

    /**
     * Driven by the existing 1-tick weapon task. The slow aura uses exactly
     * 25% of the Ice Bind frozen-phase particle count per pulse and stops when
     * the 4s Frozen Bullets window expires or the target dies/leaves.
     */
    void tickFrozenBulletAuras(final long now) {
        final GameSession session = host.session();
        if (session == null || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            frozenBulletAuras.clear();
            return;
        }
        if (frozenBulletAuras.isEmpty()) {
            return;
        }
        iceParticleTick++;
        final boolean emit = iceParticleTick % SkillRules.ICE_VISUAL_INTERVAL_TICKS == 0;
        for (final UUID id : new ArrayList<>(frozenBulletAuras.keySet())) {
            final FrozenBulletAura aura = frozenBulletAuras.get(id);
            if (aura == null) {
                continue;
            }
            if (now >= aura.expiresAtMillis || !isLive(aura.target)) {
                frozenBulletAuras.remove(id);
                continue;
            }
            if (emit) {
                spawnIceParticles(aura.target, false);
            }
        }
    }

    private static void spawnIceParticles(final LivingEntity target, final boolean frozen) {
        final int count = frozen ? SkillRules.ICE_FROZEN_PARTICLE_COUNT
                : SkillRules.ICE_SLOW_PARTICLE_COUNT;
        target.getWorld().spawnParticle(Particle.SNOWFLAKE, center(target), count,
                0.35, 0.55, 0.35, 0.01);
    }

    // ------------------------------------------------------------------
    // Magic Armor
    // ------------------------------------------------------------------

    /**
     * Applies the 8-second full Netherite + Protection IV armor set and returns
     * the cooldown calculated from the pre-cast armor tier / Protection IV tier.
     *
     * @return cooldown in milliseconds, or {@code -1} when there is no running session
     */
    long castMagicArmor(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return -1L;
        }
        final UUID playerId = player.getUniqueId();
        finishArmorBuff(playerId);
        final boolean protectionTierEnabled =
                GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER.appliesTo(session.getMapId())
                        && session.getGameplayOptions().isEnabled(
                        GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER);
        final long cooldown = SkillRules.magicArmorCooldownMillis(gp.getArmorTier(),
                hasFullProtectionFourArmor(player), protectionTierEnabled);
        final ArmorBuff buff = new ArmorBuff(playerId, session.getRound(), gp.getArmorTier(),
                snapshotArmor(player), SkillRules.MAGIC_ARMOR_DURATION_TICKS);
        applyMagicArmorSet(player);
        armorBuffs.put(playerId, buff);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center(player), 36, 0.65, 0.9, 0.65, 0.025);
        world.spawnParticle(Particle.END_ROD, center(player), 16, 0.45, 0.75, 0.45, 0.015);
        world.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.25f, 0.75f);
        world.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.65f, 1.15f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Magic Armor: Netherite + Protection IV for 8s (CD {0}s). Right-click melee: throw giant sword (2s CD).",
                "魔铠：下界合金甲 + 保护 IV，持续 8 秒（冷却 {0} 秒）。近战右键：掷出巨剑（2 秒冷却）。",
                cooldown / 1000L), NamedTextColor.DARK_PURPLE);
        buff.task = schedule(() -> tickArmorBuff(buff), 1L);
        return cooldown;
    }

    /**
     * Magic Armor special (not the skill cast itself): right-click while
     * holding a melee weapon hurls the giant sword at the aimed ground point.
     * It has its own 2-second cooldown, independent from the skill cooldown.
     *
     * @return true when the right-click was consumed (thrown, cooling down, or
     *         the stale buff cleanup path ran)
     */
    boolean tryUseGiantSword(final Player player, final GamePlayer gp, final WeaponType weapon) {
        if (player == null || weapon == null || !weapon.isMelee()) {
            return false;
        }
        final UUID playerId = player.getUniqueId();
        final ArmorBuff buff = armorBuffs.get(playerId);
        if (buff == null) {
            return false;
        }
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (session == null || world == null || session.getPhase() != GamePhase.RUNNING
                || session.getRound() != buff.castRound || host.cleaningUp()
                || gp == null || gp.isDowned()) {
            finishArmorBuff(playerId);
            return false;
        }
        final long now = System.currentTimeMillis();
        final Long readyAt = swordReadyAtMillis.get(playerId);
        if (readyAt != null && now < readyAt) {
            if (player.isOnline()) {
                final long remaining = readyAt - now;
                host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                        "Giant sword cooldown: {0}s",
                        "巨剑冷却中：{0} 秒",
                        Math.max(1L, (remaining + 999L) / 1000L)), NamedTextColor.YELLOW);
            }
            return true;
        }
        final Location impact = aimedGroundPoint(player,
                SkillRules.MAGIC_ARMOR_SWORD_THROW_RANGE,
                SkillRules.MAGIC_ARMOR_SWORD_MIN_TARGET_DISTANCE);
        swordReadyAtMillis.put(playerId, now + SkillRules.MAGIC_ARMOR_SWORD_COOLDOWN_MILLIS);
        final Location eye = player.getEyeLocation();
        final Location origin = eye.clone().add(eye.getDirection().normalize().multiply(0.75));
        world.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.9f, 0.55f);
        final int castRound = buff.castRound;
        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            if (!roundActive(castRound, world) || !armorBuffs.containsKey(playerId)) {
                finishTask(task[0]);
                return;
            }
            final double progress = Math.min(1.0, elapsed[0]
                    / (double) SkillRules.MAGIC_ARMOR_SWORD_THROW_TICKS);
            spawnThrownSword(world, origin, impact, progress);
            if (elapsed[0] >= SkillRules.MAGIC_ARMOR_SWORD_THROW_TICKS) {
                impactGiantSword(player, world, impact);
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    private void tickArmorBuff(final ArmorBuff buff) {
        final Player player = Bukkit.getPlayer(buff.playerId);
        final GameSession session = host.session();
        final GamePlayer gp = session == null ? null : session.getPlayer(buff.playerId);
        if (player == null || !player.isOnline() || session == null
                || session.getPhase() != GamePhase.RUNNING
                || session.getRound() != buff.castRound || host.cleaningUp()
                || gp == null || gp.isDowned()) {
            finishArmorBuff(buff.playerId);
            return;
        }
        buff.ticksRemaining--;
        if (buff.ticksRemaining <= 0) {
            finishArmorBuff(buff.playerId);
            return;
        }
        // Keep the remaining duration visible in the action bar throughout the
        // buff (refresh faster than the 0.5s HUD clear pass).
        if (buff.ticksRemaining % 5 == 0) {
            final String remaining = String.format(Locale.ROOT, "%.1f",
                    buff.ticksRemaining / 20.0);
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "Magic Armor: " + remaining + "s",
                    "魔铠：" + remaining + " 秒"), NamedTextColor.DARK_PURPLE);
        }
        // Persistent soul-fire body aura while the armor transformation is up.
        if ((buff.ticksRemaining & 1) == 0) {
            player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, center(player),
                    4, 0.35, 0.65, 0.35, 0.015);
        }
    }

    private void finishArmorBuff(final UUID playerId) {
        final ArmorBuff buff = armorBuffs.remove(playerId);
        if (buff == null) {
            return;
        }
        finishTask(buff.task);
        final Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        final GameSession session = host.session();
        final GamePlayer gp = session == null ? null : session.getPlayer(playerId);
        if (gp == null || buff.armorTierAtCast == gp.getArmorTier()) {
            restoreArmorSnapshot(player, buff.savedArmor);
        } else if (gp.getArmorTier() == null) {
            // Armor was explicitly cleared while the buff was active; do not
            // leave the temporary Netherite set behind.
            player.getInventory().setHelmet(null);
            player.getInventory().setChestplate(null);
            player.getInventory().setLeggings(null);
            player.getInventory().setBoots(null);
        } else {
            // A purchase while the buff was active changed the authoritative
            // armor tier; restore that newer set instead of the stale snapshot.
            host.m4Runtime().applyArmor(player, gp);
        }
    }

    private static ItemStack[] snapshotArmor(final Player player) {
        return new ItemStack[]{
                cloneOrNull(player.getInventory().getHelmet()),
                cloneOrNull(player.getInventory().getChestplate()),
                cloneOrNull(player.getInventory().getLeggings()),
                cloneOrNull(player.getInventory().getBoots())
        };
    }

    private static ItemStack cloneOrNull(final ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static void restoreArmorSnapshot(final Player player, final ItemStack[] armor) {
        if (armor == null || armor.length != 4) {
            return;
        }
        player.getInventory().setHelmet(cloneOrNull(armor[0]));
        player.getInventory().setChestplate(cloneOrNull(armor[1]));
        player.getInventory().setLeggings(cloneOrNull(armor[2]));
        player.getInventory().setBoots(cloneOrNull(armor[3]));
    }

    private static void applyMagicArmorSet(final Player player) {
        player.getInventory().setHelmet(protectionFourPiece(org.bukkit.Material.NETHERITE_HELMET));
        player.getInventory().setChestplate(protectionFourPiece(org.bukkit.Material.NETHERITE_CHESTPLATE));
        player.getInventory().setLeggings(protectionFourPiece(org.bukkit.Material.NETHERITE_LEGGINGS));
        player.getInventory().setBoots(protectionFourPiece(org.bukkit.Material.NETHERITE_BOOTS));
    }

    private static ItemStack protectionFourPiece(final org.bukkit.Material material) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.PROTECTION,
                    SkillRules.MAGIC_ARMOR_PROTECTION_LEVEL, true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** True only when all four worn armor pieces carry Protection IV or better. */
    static boolean hasFullProtectionFourArmor(final Player player) {
        if (player == null) {
            return false;
        }
        final ItemStack[] pieces = {
                player.getInventory().getHelmet(),
                player.getInventory().getChestplate(),
                player.getInventory().getLeggings(),
                player.getInventory().getBoots()
        };
        for (final ItemStack piece : pieces) {
            if (piece == null || piece.getType().isAir()
                    || piece.getEnchantmentLevel(Enchantment.PROTECTION)
                    < SkillRules.MAGIC_ARMOR_PROTECTION_LEVEL) {
                return false;
            }
        }
        return true;
    }

    private static Location thrownSwordPoint(final Location origin, final Location impact,
                                             final double progress) {
        final double t = Math.max(0.0, Math.min(1.0, progress));
        final Location end = impact.clone().add(0.0, 0.8, 0.0);
        final double x = origin.getX() + (end.getX() - origin.getX()) * t;
        final double z = origin.getZ() + (end.getZ() - origin.getZ()) * t;
        final double y = origin.getY() + (end.getY() - origin.getY()) * t
                + Math.sin(Math.PI * t) * SkillRules.MAGIC_ARMOR_SWORD_ARC_HEIGHT;
        return new Location(impact.getWorld(), x, y, z);
    }

    private static void spawnThrownSword(final World world, final Location origin,
                                         final Location impact, final double progress) {
        final Location at = thrownSwordPoint(origin, impact, progress);
        world.spawnParticle(Particle.ITEM, at, 4, 0.08, 0.08, 0.08, 0.0,
                new ItemStack(Material.NETHERITE_SWORD));
        world.spawnParticle(Particle.END_ROD, at, 3, 0.05, 0.05, 0.05, 0.01);
        world.spawnParticle(Particle.CRIT, at, 2, 0.08, 0.08, 0.08, 0.02);
    }

    private void impactGiantSword(final Player player, final World world,
                                  final Location impact) {
        final Location ground = impact.clone().add(0.0, 0.8, 0.0);
        world.spawnParticle(Particle.SWEEP_ATTACK, ground, 18, 1.9, 0.35, 1.9, 0.0);
        world.spawnParticle(Particle.EXPLOSION, ground, 2, 1.4, 0.2, 1.4, 0.0);
        world.playSound(ground, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.15f, 0.72f);
        world.playSound(ground, Sound.ITEM_TRIDENT_THUNDER, 0.65f, 1.5f);
        final double radius = SkillRules.MAGIC_ARMOR_SWORD_RADIUS;
        final double radiusSquared = radius * radius;
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world
                    || target.getLocation().distanceSquared(impact) > radiusSquared) {
                continue;
            }
            host.damageZombieFromSession(target, player,
                    SkillRules.MAGIC_ARMOR_SWORD_DAMAGE,
                    SkillRules.MAGIC_ARMOR_SWORD_DAMAGE);
            hits++;
        }
        if (hits > 0) {
            host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                    "Giant sword: {0} targets hit for 100 armor-ignoring damage.",
                    "巨剑：命中 {0} 个目标，造成 100 点无视护甲伤害。", hits), NamedTextColor.GOLD);
        }
    }

    // ------------------------------------------------------------------
    // Meteor Strike
    // ------------------------------------------------------------------

    /**
     * Drops the Nether-Star meteor field at the point the player is aiming at.
     * Every live session zombie inside the 5-block radius and vertical band
     * gets a 50% movement-speed slow; a 40-damage pulse lands every second for
     * ten seconds. Targets entering later are picked up on the next check tick,
     * and targets leaving lose the slow.
     *
     * @return whether the field was placed (a valid aimed location was found)
     */
    boolean castMeteor(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return false;
        }
        final Location center = aimedGroundPoint(player,
                SkillRules.METEOR_TARGET_RANGE, SkillRules.METEOR_MIN_TARGET_DISTANCE);
        if (center == null) {
            return false;
        }
        final int castRound = session.getRound();
        final NamespacedKey slowKey = nextSlowKey("skill_meteor_slow");
        final int[] elapsed = {0};
        final Map<UUID, LivingEntity> slowed = new HashMap<>();
        final BukkitTask[] task = new BukkitTask[1];
        world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 1.1f, 0.55f);
        world.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.55f, 0.75f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Meteor Strike: 5-block field placed for 10s.",
                "陨星：已在前方落点展开半径 5 格的陨星场，持续 10 秒。"),
                NamedTextColor.LIGHT_PURPLE);
        task[0] = schedule(() -> {
            elapsed[0] += SkillRules.METEOR_CHECK_TICKS;
            if (!roundActive(castRound, world)) {
                removeSlow(new ArrayList<>(slowed.values()), slowKey);
                finishTask(task[0]);
                return;
            }
            final Map<UUID, LivingEntity> inField = liveZombiesInMeteorField(world, center);
            for (final Map.Entry<UUID, LivingEntity> entry
                    : new ArrayList<>(slowed.entrySet())) {
                if (!inField.containsKey(entry.getKey()) || !isLive(entry.getValue())) {
                    removeSlow(entry.getValue(), slowKey);
                    slowed.remove(entry.getKey());
                }
            }
            for (final LivingEntity target : inField.values()) {
                applySlow(target, slowKey, -0.5);
                slowed.put(target.getUniqueId(), target);
            }
            spawnMeteorVisual(world, center);
            if (elapsed[0] % SkillRules.METEOR_PULSE_TICKS == 0) {
                for (final LivingEntity target : inField.values()) {
                    if (!isLive(target)) {
                        continue;
                    }
                    host.damageZombieFromSession(target, player,
                            SkillRules.METEOR_DAMAGE_PER_SECOND);
                }
                world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 0.7f, 1.25f);
            }
            if (elapsed[0] >= SkillRules.METEOR_DURATION_TICKS) {
                removeSlow(new ArrayList<>(slowed.values()), slowKey);
                slowed.clear();
                finishTask(task[0]);
            }
        }, SkillRules.METEOR_CHECK_TICKS);
        return true;
    }

    /** [remake] Ground-clamped crosshair target shared by meteor / thrown sword. */
    private static Location aimedGroundPoint(final Player player, final double maxRange,
                                             final double minFallbackDistance) {
        final World world = player.getWorld();
        final Location eye = player.getEyeLocation();
        final Vector direction = eye.getDirection().clone().normalize();
        final RayTraceResult blockHit = world.rayTraceBlocks(eye, direction,
                maxRange, FluidCollisionMode.NEVER, true);
        final Location aimed;
        if (blockHit != null && blockHit.getHitBlock() != null) {
            aimed = blockHit.getHitBlock().getRelative(BlockFace.UP).getLocation()
                    .add(0.5, 0.0, 0.5);
        } else {
            final double distance = Math.max(minFallbackDistance, maxRange);
            aimed = eye.clone().add(direction.multiply(distance));
        }
        // If the aim ends in air, drop a short ground probe below it so the
        // field sits on the floor rather than halfway up a wall.
        final Location probeFrom = aimed.clone().add(0.0, 3.0, 0.0);
        final RayTraceResult groundHit = world.rayTraceBlocks(probeFrom,
                new Vector(0.0, -1.0, 0.0), 32.0, FluidCollisionMode.NEVER, true);
        if (groundHit != null && groundHit.getHitBlock() != null) {
            return groundHit.getHitBlock().getRelative(BlockFace.UP).getLocation()
                    .add(0.5, 0.0, 0.5);
        }
        return aimed;
    }

    private static boolean inMeteorField(final LivingEntity target, final Location center) {
        final double dx = target.getLocation().getX() - center.getX();
        final double dz = target.getLocation().getZ() - center.getZ();
        final double dy = target.getLocation().getY() - center.getY();
        return dx * dx + dz * dz <= SkillRules.METEOR_RADIUS * SkillRules.METEOR_RADIUS
                && Math.abs(dy) <= SkillRules.METEOR_VERTICAL_TOLERANCE;
    }

    private Map<UUID, LivingEntity> liveZombiesInMeteorField(final World world,
                                                              final Location center) {
        final Map<UUID, LivingEntity> result = new HashMap<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (isLive(entity) && entity.getWorld() == world
                    && inMeteorField(entity, center)) {
                result.put(entity.getUniqueId(), entity);
            }
        }
        return result;
    }

    private static void spawnMeteorVisual(final World world, final Location center) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final ItemStack star = new ItemStack(Material.NETHER_STAR);
        final double cloudY = center.getY() + SkillRules.METEOR_FALL_HEIGHT;
        // Thin cloud ring at the (now 5-block-high) fall ceiling.
        for (int i = 0; i < 3; i++) {
            final double angle = random.nextDouble() * Math.PI * 2.0;
            final double radius = Math.sqrt(random.nextDouble())
                    * SkillRules.METEOR_RADIUS * 0.75;
            world.spawnParticle(Particle.CLOUD, new Location(world,
                    center.getX() + Math.cos(angle) * radius, cloudY,
                    center.getZ() + Math.sin(angle) * radius),
                    1, 0.06, 0.02, 0.06, 0.0);
        }
        // Two Nether-star heads per tick (40/s, up from 4 per 5 ticks = 16/s),
        // each with a short downward trail so the falling motion is readable.
        for (int i = 0; i < 2; i++) {
            final double angle = random.nextDouble() * Math.PI * 2.0;
            final double radius = Math.sqrt(random.nextDouble()) * SkillRules.METEOR_RADIUS;
            final double x = center.getX() + Math.cos(angle) * radius;
            final double z = center.getZ() + Math.sin(angle) * radius;
            final double y = cloudY - (1.0 + random.nextDouble() * 0.9);
            for (int trail = 0; trail < 3; trail++) {
                final Location at = new Location(world, x, y - trail * 0.55, z);
                world.spawnParticle(Particle.ITEM, at, 1, 0.02, 0.03, 0.02, 0.0, star);
                if (trail == 0) {
                    world.spawnParticle(Particle.END_ROD, at, 1, 0.0, 0.02, 0.0, 0.01);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Timed task helpers
    // ------------------------------------------------------------------

    private BukkitTask schedule(final Runnable body, final long periodTicks) {
        final long period = Math.max(1L, periodTicks);
        final BukkitTask scheduled = Bukkit.getScheduler()
                .runTaskTimer(host.plugin(), body, period, period);
        tasks.add(scheduled);
        return scheduled;
    }

    private void finishTask(final BukkitTask task) {
        if (task == null) {
            return;
        }
        try {
            task.cancel();
        } catch (final RuntimeException ignored) {
            // Already cancelled.
        }
        tasks.remove(task);
    }

    /** Session-teardown hook: cancel every pending timed skill effect. */
    void cancelEffects() {
        frozenBulletAuras.clear();
        swordReadyAtMillis.clear();
        iceParticleTick = 0;
        for (final UUID playerId : new ArrayList<>(armorBuffs.keySet())) {
            finishArmorBuff(playerId);
        }
        for (final BukkitTask task : new ArrayList<>(tasks)) {
            finishTask(task);
        }
        tasks.clear();
    }

    private boolean roundActive(final int castRound, final World world) {
        final GameSession session = host.session();
        return !host.cleaningUp() && session != null
                && session.getPhase() == GamePhase.RUNNING
                && session.getRound() == castRound
                && host.activeWorld() == world;
    }

    // ------------------------------------------------------------------
    // Entity / attribute helpers
    // ------------------------------------------------------------------

    private List<LivingEntity> liveSessionZombies(final World world) {
        final List<LivingEntity> result = new ArrayList<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (isLive(entity) && entity.getWorld() == world) {
                result.add(entity);
            }
        }
        return result;
    }

    private static boolean isLive(final LivingEntity entity) {
        return entity != null && entity.isValid() && !entity.isDead()
                && entity.getHealth() > 0.0;
    }

    private static boolean isFireTarget(final ZombieKind kind, final LivingEntity target) {
        return ZombieSoakerRules.isFireTarget(kind,
                ZombieTags.profileIdFromTags(target.getScoreboardTags()));
    }

    private static double maxHealth(final LivingEntity target) {
        final AttributeInstance max = target.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? target.getHealth() : max.getValue();
    }

    private static Location center(final LivingEntity target) {
        return target.getLocation().clone().add(0.0, target.getHeight() * 0.5, 0.0);
    }

    private static void applySlow(final LivingEntity target, final NamespacedKey key,
                                  final double scalar) {
        final AttributeInstance speed = target.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(key) == null) {
            speed.addTransientModifier(new AttributeModifier(key, scalar,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    private static void removeSlow(final List<LivingEntity> targets, final NamespacedKey key) {
        for (final LivingEntity target : targets) {
            if (target == null) {
                continue;
            }
            try {
                final AttributeInstance speed = target.getAttribute(Attribute.MOVEMENT_SPEED);
                if (speed != null) {
                    speed.removeModifier(key);
                }
            } catch (final RuntimeException ignored) {
                // Entity already removed during cleanup.
            }
        }
    }

    private static void removeSlow(final LivingEntity target, final NamespacedKey key) {
        removeSlow(List.of(target), key);
    }
}
