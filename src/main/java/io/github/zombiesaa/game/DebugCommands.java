package io.github.zombiesaa.game;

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
 * Admin/debug commands ({@code /zombies debug ...}) used for acceptance tests.
 */

public abstract class DebugCommands extends WeaponCombat {

    protected DebugCommands(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }
    // ----------------------------------------------------- test/admin helpers

    /**
     * Admin-only M2 verification helper: adds gold directly. This exists so a
     * short test session can exercise the 1500 G door without grinding 150
     * kills before the M5 round table is available.
     */
    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to add gold to.", NamedTextColor.RED);
            return;
        }
        if (amount <= 0L || amount > 1_000_000L) {
            send(sender, "Amount must be between 1 and 1000000.", NamedTextColor.RED);
            return;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        gp.addGold(amount);
        feedback(target, "+" + amount + " G (admin test grant)", NamedTextColor.GOLD);
        send(sender, "Added " + amount + " G to " + target.getName() + " (now " + gp.getGold() + " G).",
                NamedTextColor.GREEN);
        updateHud();
    }

    /**
     * Admin-only M3 verification helper: gives a specific weapon form into a
     * weapon slot. {@code slotArg} is the 1-based original hotbar slot
     * (1 = melee, 2-4 = guns); when omitted the melee form goes to slot 1 and
     * a firearm goes to the first empty gun slot (or the currently held gun /
     * slot 2 when all three are full).
     */
    public void debugGiveWeapon(final CommandSender sender, final String playerName,
                                final String weaponId, final String slotArg) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final WeaponType type = WeaponType.byId(weaponId == null ? null
                : weaponId.trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            send(sender, "Unknown weapon id: " + weaponId + ". Use a lowercase id from WeaponType.", NamedTextColor.RED);
            return;
        }
        int slot = -1;
        if (slotArg != null && !slotArg.isBlank()) {
            try {
                slot = Integer.parseInt(slotArg.trim()) - 1;
            } catch (final NumberFormatException ex) {
                send(sender, "Slot must be an integer (1 = melee, 2-4 = guns).", NamedTextColor.RED);
                return;
            }
            if (!HotbarLayout.isWeaponSlot(slot)
                    || (type.isMelee() != (slot == HotbarLayout.MELEE_SLOT))) {
                send(sender, "Slot mismatch: melee forms use slot 1; firearms use slots 2-4.",
                        NamedTextColor.RED);
                return;
            }
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        if (slot < 0) {
            if (type.isMelee()) {
                slot = HotbarLayout.MELEE_SLOT;
            } else {
                for (int candidate = HotbarLayout.FIRST_GUN_SLOT;
                     candidate <= HotbarLayout.LAST_GUN_SLOT; candidate++) {
                    final WeaponType existing = weaponItems.weaponOf(target.getInventory().getItem(candidate));
                    if (existing == null || !existing.isFirearm()) {
                        slot = candidate;
                        break;
                    }
                }
                if (slot < 0) {
                    final int held = target.getInventory().getHeldItemSlot();
                    final WeaponType heldType = weaponItems.weaponOf(target.getInventory().getItem(held));
                    slot = HotbarLayout.isGunSlot(held) && heldType != null && heldType.isFirearm()
                            ? held : HotbarLayout.FIRST_GUN_SLOT;
                }
            }
        }
        target.getInventory().setItem(slot, weaponItems.create(type));
        gp.getWeapon(type);
        feedback(target, "Equipped " + type.getDisplayName() + " in slot " + (slot + 1) + ".",
                NamedTextColor.GREEN);
        send(sender, "Gave " + type.getId() + " (" + type.getDisplayName() + ") to "
                + target.getName() + " in hotbar slot " + (slot + 1) + ".", NamedTextColor.GREEN);
        updateHud();
    }

    /**
     * Admin-only M3 helper: runs the real Ultimate upgrade for the item in the
     * player's main hand ({@link GameSession#tryUpgradeWeapon(UUID, WeaponType)}),
     * charging 1500 G and replacing the held item with its next form.
     */
    public void debugUpgradeWeapon(final CommandSender sender, final String playerName) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final WeaponType held = weaponItems.weaponOf(target.getInventory().getItemInMainHand());
        if (held == null) {
            send(sender, "Hold a weapon in the main hand before upgrading.", NamedTextColor.RED);
            return;
        }
        final GameSession.UpgradeResult result = session.tryUpgradeWeapon(target.getUniqueId(), held);
        switch (result.outcome()) {
            case UPGRADED -> {
                target.getInventory().setItem(target.getInventory().getHeldItemSlot(),
                        weaponItems.create(result.upgraded()));
                target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
                feedback(target, "Upgraded to " + result.upgraded().getDisplayName()
                        + "  (-" + result.cost() + " G, " + result.remainingGold() + " G left)",
                        NamedTextColor.GREEN);
                send(sender, "Upgraded " + target.getName() + ": " + held.getId() + " -> "
                        + result.upgraded().getId() + " for " + result.cost() + " G.", NamedTextColor.GREEN);
                updateHud();
            }
            case MAX_TIER -> send(sender, held.getDisplayName() + " is already at its maximum tier.",
                    NamedTextColor.YELLOW);
            case NOT_UPGRADABLE -> send(sender, held.getDisplayName() + " has no upgrade chain.",
                    NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                send(sender, "Not enough gold: need " + result.cost() + " G, player has "
                        + result.remainingGold() + " G.", NamedTextColor.RED);
                feedback(target, "Not enough gold to upgrade (" + result.cost() + " G).", NamedTextColor.RED);
            }
            default -> send(sender, "Cannot upgrade right now (" + result.outcome() + ").", NamedTextColor.RED);
        }
    }

    /** Admin-only M3 helper: grant/equip a skill into hotbar slot 5 (index 4) and clear its cooldown. */
    public void debugGiveSkill(final CommandSender sender, final String playerName, final String skillId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final SkillType skill = SkillType.byId(skillId == null ? null : skillId.trim().toLowerCase(Locale.ROOT));
        if (skill == null) {
            send(sender, "Unknown skill id: " + skillId + " (heal | lightning_rod).", NamedTextColor.RED);
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        gp.setSkill(skill);
        target.getInventory().setItem(HotbarLayout.SKILL_SLOT, skillItems.create(skill));
        feedback(target, "Skill equipped: " + skill.getDisplayName() + " (right-click to use).",
                NamedTextColor.AQUA);
        send(sender, "Gave skill " + skill.getId() + " to " + target.getName()
                + " (hotbar slot 5).", NamedTextColor.GREEN);
        updateHud();
    }

    /**
     * Admin-only M3 helper: buys the next tier of a perk through the real AA
     * purchase path ({@link GameSession#tryBuyPerk(UUID, PerkType)}), deducting
     * its AA price and applying runtime effects. Machine/power gating is not
     * required for this debug helper.
     */
    public void debugBuyPerk(final CommandSender sender, final String playerName, final String perkId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final PerkType perk = PerkType.byId(perkId == null ? null : perkId.trim().toLowerCase(Locale.ROOT));
        if (perk == null) {
            send(sender, "Unknown perk id: " + perkId + " (speed | frozen_bullets | quick_fire | "
                    + "quick_revive | extra_health).", NamedTextColor.RED);
            return;
        }
        final GameSession.PerkPurchaseResult result = session.tryBuyPerk(target.getUniqueId(), perk);
        switch (result.outcome()) {
            case PURCHASED -> {
                final GamePlayer gp = session.getPlayer(target.getUniqueId());
                syncPerkEffects(target, gp);
                target.playSound(target.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.45f);
                final String label = perk == PerkType.EXTRA_HEALTH
                        ? perk.getDisplayName() + " Tier " + result.tier() : perk.getDisplayName();
                feedback(target, "Perk bought: " + label + "  (-" + result.cost() + " G, "
                        + result.remainingGold() + " G left)", NamedTextColor.GREEN);
                send(sender, "Bought " + label + " for " + target.getName() + " (" + result.cost()
                        + " G; " + result.remainingGold() + " G left).", NamedTextColor.GREEN);
                updateHud();
            }
            case INSUFFICIENT_GOLD -> {
                send(sender, "Not enough gold: need " + result.cost() + " G, player has "
                        + result.remainingGold() + " G.", NamedTextColor.RED);
                feedback(target, "Not enough gold for " + perk.getDisplayName() + " (" + result.cost()
                        + " G).", NamedTextColor.RED);
            }
            case ALREADY_OWNED -> send(sender, target.getName() + " already owns " + perk.getDisplayName() + ".",
                    NamedTextColor.YELLOW);
            case MAX_TIER -> send(sender, perk.getDisplayName() + " is already at maximum tier.",
                    NamedTextColor.YELLOW);
            default -> send(sender, "Cannot buy perk right now (" + result.outcome() + ").", NamedTextColor.RED);
        }
    }

    /** Admin-only M3 helper: free perk grant for isolated effect tests (no gold or power check). */
    public void debugGrantPerk(final CommandSender sender, final String playerName, final String perkId) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final PerkType perk = PerkType.byId(perkId == null ? null : perkId.trim().toLowerCase(Locale.ROOT));
        if (perk == null) {
            send(sender, "Unknown perk id: " + perkId + ".", NamedTextColor.RED);
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        final boolean granted;
        if (perk == PerkType.EXTRA_HEALTH) {
            granted = gp.getExtraHealthTier() < PerkType.MAX_EXTRA_HEALTH_TIER && gp.grantPerk(perk);
        } else {
            granted = gp.grantPerk(perk);
        }
        if (!granted) {
            send(sender, target.getName() + " already has " + perk.getDisplayName()
                    + (perk == PerkType.EXTRA_HEALTH ? " at max tier." : "."), NamedTextColor.YELLOW);
            return;
        }
        syncPerkEffects(target, gp);
        final String label = perk == PerkType.EXTRA_HEALTH
                ? perk.getDisplayName() + " Tier " + gp.getExtraHealthTier() : perk.getDisplayName();
        feedback(target, "Perk granted: " + label, NamedTextColor.LIGHT_PURPLE);
        send(sender, "Granted " + label + " to " + target.getName()
                + " (max_health=" + formatDamage(gp.getMaxHealth()) + ").", NamedTextColor.GREEN);
        updateHud();
    }

    /** Admin-only helper: refill every owned firearm state without paying. */
    public void debugRefill(final CommandSender sender, final String playerName) {
        final Player target = debugTarget(sender, playerName);
        if (target == null) {
            return;
        }
        final GamePlayer gp = session.getPlayer(target.getUniqueId());
        for (final WeaponState state : gp.getOwnedWeaponStates()) {
            if (!state.getType().isMelee()) {
                state.refill();
            }
        }
        feedback(target, "All firearms refilled (admin test).", NamedTextColor.GREEN);
        send(sender, "Refilled all owned firearms of " + target.getName() + ".", NamedTextColor.GREEN);
        updateHud();
    }

    /** Resolves an online participant for admin debug helpers, or sends a uniform error. */
    protected Player debugTarget(final CommandSender sender, final String playerName) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to use this debug command in.", NamedTextColor.RED);
            return null;
        }
        final Player target = playerName == null ? null : Bukkit.getPlayerExact(playerName);
        if (target == null || session.getPlayer(target.getUniqueId()) == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return null;
        }
        return target;
    }

    /**
     * Admin-only verification helper: kills all currently spawned zombies
     * with {@code killer} as the credited player. Death events go through the
     * normal handler, so kill counters, round clear and cleanup are the real
     * runtime paths (not a direct state mutation). It does not mint gold:
     * AA hit gold is paid by real weapon hits, and this helper deals its
     * damage directly without going through a gun or knife.
     */
    public void debugKillZombies(final CommandSender sender, final String playerName) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to kill zombies in.", NamedTextColor.RED);
            return;
        }
        final Player killer = Bukkit.getPlayerExact(playerName);
        if (killer == null || session.getPlayer(killer.getUniqueId()) == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        final List<TrackedZombie> snapshot = new ArrayList<>(zombies.values());
        if (snapshot.isEmpty()) {
            send(sender, "No live zombies to kill.", NamedTextColor.YELLOW);
            return;
        }
        int killed = 0;
        for (final TrackedZombie tracked : snapshot) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead()) {
                damageZombieFromSession(entity, killer, Math.max(1000.0, entity.getHealth() + 100.0));
                killed++;
            }
        }
        send(sender, "Admin test kill triggered for " + killed + " zombie(s), credited to "
                + killer.getName() + ".", NamedTextColor.GREEN);
    }

    /**
     * Admin-only M5 verification helper: jump the running game to round
     * {@code roundNumber}. Uses the normal wave-scheduler path, so the target
     * round's waves, totals and HUD behave exactly like a real round.
     */
    public void debugSetRound(final CommandSender sender, final int roundNumber) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to change the round in.", NamedTextColor.RED);
            return;
        }
        final RoundDefinition target = activeMap == null ? null : activeMap.round(roundNumber).orElse(null);
        if (target == null) {
            send(sender, "No such round: " + roundNumber + " (configured 1.."
                    + (activeMap == null ? 0 : activeMap.maxRound()) + ").", NamedTextColor.RED);
            return;
        }
        final int previous = session.getRound();
        if (!jumpToRound(roundNumber)) {
            send(sender, "Could not jump to round " + roundNumber + ".", NamedTextColor.RED);
            return;
        }
        showTitleAll("ROUND " + roundNumber, "Debug jump (" + target.totalZombies() + " zombies, "
                + target.waveCount() + " waves)", NamedTextColor.RED, NamedTextColor.GRAY);
        send(sender, "Jumped from round " + previous + " to round " + roundNumber + " ("
                + target.totalZombies() + " zombies, " + target.waveCount() + " waves, first wave at "
                + target.waves().get(0).atSeconds() + "s).", NamedTextColor.GREEN);
    }

    /** Admin-only M2 verification helper: downs a participant through the normal down path. */
    public void debugDown(final CommandSender sender, final String playerName) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to down a player in.", NamedTextColor.RED);
            return;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        if (gp.isDowned()) {
            send(sender, target.getName() + " is already down.", NamedTextColor.YELLOW);
            return;
        }
        downPlayer(target);
        send(sender, "Downed " + target.getName() + " via the runtime down path.", NamedTextColor.GREEN);
    }

    /** Admin-only M2 verification helper: break one intact board of a window. */
    public void debugBreakWindow(final CommandSender sender, final String windowId) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to damage a window in.", NamedTextColor.RED);
            return;
        }
        WindowRuntime chosen = null;
        if (windowId == null || windowId.isBlank()) {
            for (final WindowRuntime runtime : windowRuntimes.values()) {
                if (runtime.remainingIntact() > 0) {
                    chosen = runtime;
                    break;
                }
            }
        } else {
            chosen = windowRuntimes.get(windowId);
        }
        if (chosen == null) {
            send(sender, "Unknown window: " + windowId, NamedTextColor.RED);
            return;
        }
        int index = -1;
        for (int i = 0; i < chosen.positions.size(); i++) {
            if (!chosen.broken[i]) {
                index = i;
                break;
            }
        }
        if (index < 0 || !breakWindowBoardAt(chosen, index)) {
            send(sender, "Window " + chosen.definition.id() + " has no intact boards left.", NamedTextColor.YELLOW);
            return;
        }
        send(sender, "Broke one board on window " + chosen.definition.id()
                + " (broken=" + session.getBrokenBoards(chosen.definition.id()) + ").", NamedTextColor.GREEN);
        updateHud();
    }

    // ------------------------------------------------------------- M4 hooks

    /** Admin-only hook: /zombies debug powerup <player> <id>. */
    public void debugPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        m4Runtime.debugPowerUp(sender, playerName, powerUpId);
    }

    /** Admin-only hook: /zombies debug machine <player> <componentId> [teamService]. */
    public void debugMachine(final CommandSender sender, final String playerName,
                             final String componentId, final String option) {
        m4Runtime.debugMachine(sender, playerName, componentId, option);
    }

    /** Admin-only hook: /zombies debug drop <player> <powerUpId>. */
    public void debugDropPowerUp(final CommandSender sender, final String playerName, final String powerUpId) {
        m4Runtime.debugDrop(sender, playerName, powerUpId);
    }
}
