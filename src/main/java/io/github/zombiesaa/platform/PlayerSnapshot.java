package io.github.zombiesaa.platform;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything M2 changes on a player before a session starts. Restoring this
 * snapshot returns inventory, stats, game mode, effects and scoreboard; the
 * caller chooses the destination (lobby spawn for a normal end, or the
 * pre-join location when the player quits).
 */
public final class PlayerSnapshot {
    private final Location location;
    private final ItemStack[] contents;
    private final GameMode gameMode;
    private final double health;
    private final int foodLevel;
    private final float saturation;
    private final float exp;
    private final int level;
    private final int fireTicks;
    private final int heldItemSlot;
    private final Scoreboard scoreboard;
    private final List<PotionEffect> potionEffects;
    /** Base max-health value before the session (Extra Health mutates it during a game). */
    private final double maxHealthBase;

    private PlayerSnapshot(final Location location, final ItemStack[] contents,
                           final GameMode gameMode, final double health, final int foodLevel,
                           final float saturation, final float exp, final int level,
                           final int fireTicks, final int heldItemSlot, final Scoreboard scoreboard,
                           final List<PotionEffect> potionEffects, final double maxHealthBase) {
        this.location = location;
        this.contents = contents;
        this.gameMode = gameMode;
        this.health = health;
        this.foodLevel = foodLevel;
        this.saturation = saturation;
        this.exp = exp;
        this.level = level;
        this.fireTicks = fireTicks;
        this.heldItemSlot = heldItemSlot;
        this.scoreboard = scoreboard;
        this.potionEffects = potionEffects;
        this.maxHealthBase = maxHealthBase;
    }

    public static PlayerSnapshot capture(final Player player) {
        final ItemStack[] raw = player.getInventory().getContents();
        final ItemStack[] copy = new ItemStack[raw.length];
        for (int i = 0; i < raw.length; i++) {
            copy[i] = raw[i] == null ? null : raw[i].clone();
        }
        final List<PotionEffect> effects = new ArrayList<>();
        for (final PotionEffect effect : player.getActivePotionEffects()) {
            effects.add(effect);
        }
        final AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        final double maxHealthBase = maxHealth == null ? 20.0 : maxHealth.getBaseValue();
        return new PlayerSnapshot(player.getLocation().clone(), copy, player.getGameMode(),
                player.getHealth(), player.getFoodLevel(), player.getSaturation(),
                player.getExp(), player.getLevel(), player.getFireTicks(),
                player.getInventory().getHeldItemSlot(), player.getScoreboard(), effects,
                maxHealthBase);
    }

    Location location() {
        return location.clone();
    }

    /**
     * Restores all captured state. {@code destination} is where the player
     * should end up (normally the lobby spawn); if null, the pre-join location
     * is used.
     */
    public void restore(final Player player, final Location destination) {
        player.setGameMode(gameMode);
        player.getInventory().clear();
        final ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            copy[i] = contents[i] == null ? null : contents[i].clone();
        }
        player.getInventory().setContents(copy);
        player.getInventory().setHeldItemSlot(heldItemSlot);
        player.setFoodLevel(foodLevel);
        player.setSaturation(saturation);
        player.setExp(exp);
        player.setLevel(level);
        player.setFireTicks(fireTicks);
        player.setFallDistance(0.0f);
        for (final PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(effect.getType());
        }
        for (final PotionEffect effect : potionEffects) {
            player.addPotionEffect(effect);
        }
        final AttributeInstance maxHealthAttribute = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttribute != null) {
            maxHealthAttribute.setBaseValue(maxHealthBase);
            final var modifiers = new ArrayList<>(maxHealthAttribute.getModifiers());
            for (final var modifier : modifiers) {
                maxHealthAttribute.removeModifier(modifier);
            }
        }
        final double maxHealth = maxHealthAttribute == null ? 20.0 : maxHealthAttribute.getValue();
        player.setHealth(Math.max(1.0, Math.min(health, maxHealth)));
        final Location target = destination == null ? location : destination;
        player.teleport(target);
        player.setScoreboard(scoreboard == null
                ? Bukkit.getScoreboardManager().getMainScoreboard() : scoreboard);
        player.sendActionBar(Component.empty());
        player.resetTitle();
    }
}
