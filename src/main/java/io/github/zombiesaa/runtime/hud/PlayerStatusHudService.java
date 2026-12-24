package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GameDifficulty;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.game.GameIntroText;
import io.github.zombiesaa.game.HungerLock;
import io.github.zombiesaa.game.MapDifficultyRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.core.map.MapIntroProfile;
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
import io.github.zombiesaa.weapon.ReloadFeedbackRules;
import io.github.zombiesaa.weapon.WeaponCooldownRules;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import java.util.Comparator;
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
import io.github.zombiesaa.map.AARegions;

import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.HudManager.PowerUpBarView;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import static io.github.zombiesaa.hud.HudManager.difficultyLabel;
import static io.github.zombiesaa.hud.HudManager.introBossBarTitle;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import static io.github.zombiesaa.hud.HudManager.powerUpBarView;
import static io.github.zombiesaa.hud.HudManager.reloadingActionBar;
import static io.github.zombiesaa.hud.HudManager.tabNameComponent;

/**
 * P5 (R5-03): per-player XP-bar ammo/cooldown, perk effects and hotbar
 * placeholders, extracted from {@code HudService}. Package-private; HudService
 * remains the sole public HUD entry point.
 */
final class PlayerStatusHudService {

    private final HudHost host;

    PlayerStatusHudService(final HudHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    private MapRules currentMapRules() {
        return host.mapRules();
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
    public void updateXpBar(final Player player, final GamePlayer gp, final long now) {
        final GameSession session = host.session();
        final WeaponItemFactory weaponItems = host.weaponItems();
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
            final double elapsedRatio = WeaponCooldownRules.progress(now, next, interval);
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
    public void syncPerkEffects(final Player player, final GamePlayer gp) {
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
     * perk naturally replaces its placeholder. The equipped skill's stack count
     * mirrors its remaining cooldown seconds (2026-12-20 14:0x feedback).
     */
    public void renderHotbarPlaceholders(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final WeaponItemFactory weaponItems = host.weaponItems();
        final SkillItemFactory skillItems = host.skillItems();
        // COUNTDOWN uses the separate pre-game layout (Guide + Pistol 10/999 +
        // centre Settings) and deliberately has no in-game slot placeholders.
        if (session != null && session.getPhase() == GamePhase.COUNTDOWN) {
            return;
        }
        // task-49: placeholders / perk icons belong to this player's hotbar only,
        // so they render in that player's own client language.
        final String language = LocalizedText.lang(player);
        // Every empty gun slot shows "Gun #N": AA has three gun slots from the
        // start (Pistol + Gun #2 + Gun #3 placeholders until bought). R2-04:
        // the active rules' HotbarPolicy bounds the loop — Standard30 has two
        // gun slots until the Extra Weapon perk exists (hasExtraWeapon=false),
        // so index 3 is never touched; AA still loops 1..3 unchanged.
        final int lastGunSlot = HotbarLayout.lastGunSlot(currentMapRules(), false);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= lastGunSlot; slot++) {
            final ItemStack current = player.getInventory().getItem(slot);
            if (weaponItems.weaponOf(current) != null) {
                continue;
            }
            final ItemStack desired = HotbarPlaceholders.gunSlot(slot, language);
            if (!desired.equals(current)) {
                player.getInventory().setItem(slot, desired);
            }
        }
        // Skill slot: keep the equipped skill, otherwise the gray-dye placeholder.
        // 2026-12-20 14:0x user feedback ("技能倒计时会以技能物品堆叠慢慢减少的形式
        // 呈现"): the equipped skill's stack count is the remaining cooldown in
        // whole seconds (ceil, 1..64); once ready it returns to 1.
        final ItemStack skillItem = player.getInventory().getItem(HotbarLayout.SKILL_SLOT);
        final SkillType itemSkill = skillItems.skillOf(skillItem);
        final SkillType equippedSkill = gp.getSkill();
        if (equippedSkill != null && itemSkill == equippedSkill) {
            final int stackAmount = SkillItemFactory.cooldownStackAmount(
                    gp.getSkillCooldownRemainingMillis(System.currentTimeMillis()));
            if (skillItem.getAmount() != stackAmount) {
                // clone() deep-copies the ItemMeta (customName/lore/PDC); only
                // the amount field is changed, then the slot is replaced.
                final ItemStack updated = skillItem.clone();
                updated.setAmount(stackAmount);
                player.getInventory().setItem(HotbarLayout.SKILL_SLOT, updated);
            }
        } else if (itemSkill == null) {
            final ItemStack desiredSkill = HotbarPlaceholders.skillSlot(language);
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
                    ? HotbarPlaceholders.perkIcon(owned.get(i), language)
                    : HotbarPlaceholders.perkSlot(i + 1, language);
            if (!desired.equals(player.getInventory().getItem(slot))) {
                player.getInventory().setItem(slot, desired);
            }
        }
    }
}
