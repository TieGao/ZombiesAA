package io.github.zombiesaa.command;

import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponType;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Tab completion for {@code /zombies}. It adds completion for every
 * {@code /zombies debug ...} subcommand (players, weapon / perk / power-up /
 * skill / machine / window ids) and otherwise delegates to the existing
 * {@link ZombiesCommand} completer so world/spawn/tp/start keep working.
 */
public final class ZombiesAdminTabCompleter implements TabCompleter {

    private static final List<String> DEBUG_SUBCOMMANDS = List.of(
            "help", "rng", "gold", "killzombies", "down", "revive", "round", "breakwindow", "weapon", "upgrade", "skill",
            "buyperk", "grantperk", "refill", "powerup", "machine", "drop");

    private static final List<String> TEAM_MACHINE_OPTIONS = List.of(
            "ammo_supply", "full_revive", "dragons_wrath");

    private final JavaPlugin plugin;
    private final TabCompleter delegate;

    public ZombiesAdminTabCompleter(final JavaPlugin plugin, final TabCompleter delegate) {
        this.plugin = plugin;
        this.delegate = delegate;
    }

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        if (args.length >= 2 && args[0].equalsIgnoreCase("debug")) {
            return completeDebug(args);
        }
        return delegate == null ? List.of() : delegate.onTabComplete(sender, command, alias, args);
    }

    private List<String> completeDebug(final String[] args) {
        final String sub = args[1].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return filter(DEBUG_SUBCOMMANDS, args[1]);
        }
        if (args.length == 3) {
            if (sub.equals("breakwindow")) {
                return filter(windowIds(), args[2]);
            }
            if (sub.equals("round")) {
                // /zombies debug round <n> takes a round number, not a player.
                return filter(roundNumbers(), args[2]);
            }
            if (sub.equals("gold")) {
                final List<String> targets = new ArrayList<>(List.of("@a", "*", "everyone", "@s"));
                targets.addAll(playerNames());
                return filter(targets, args[2]);
            }
            // Every other debug subcommand takes <player> as its first argument.
            return filter(playerNames(), args[2]);
        }
        if (args.length == 4) {
            return switch (sub) {
                case "gold" -> filter(List.of("set", "add", "remove", "1000", "5000", "10000"), args[3]);
                case "weapon" -> filter(weaponIds(), args[3]);
                case "skill" -> filter(skillIds(), args[3]);
                case "buyperk", "grantperk" -> filter(perkIds(), args[3]);
                case "powerup", "drop" -> filter(powerUpIds(), args[3]);
                case "machine" -> filter(componentIds(), args[3]);
                default -> List.of();
            };
        }
        if (args.length == 5) {
            if (sub.equals("gold")) {
                return filter(List.of("100", "1000", "5000", "10000"), args[4]);
            }
            if (sub.equals("machine")) {
                return filter(TEAM_MACHINE_OPTIONS, args[4]);
            }
            if (sub.equals("weapon")) {
                return filter(List.of("1", "2", "3", "4"), args[4]);
            }
        }
        return List.of();
    }

    private List<String> playerNames() {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
    }

    /**
     * Configured rounds 1..30 of the bundled AA map, used by {@code /zombies
     * debug round <n>} completion and by the {@code skip}/{@code /skipround}
     * round-number completion in {@link ZombiesCommand} / {@code Plugin}.
     */
    public static List<String> roundNumbers() {
        final List<String> result = new ArrayList<>();
        for (int r = 1; r <= 30; r++) {
            result.add(Integer.toString(r));
        }
        return result;
    }

    private List<String> weaponIds() {
        return Arrays.stream(WeaponType.values()).map(WeaponType::getId).collect(Collectors.toList());
    }

    private List<String> perkIds() {
        return Arrays.stream(PerkType.values()).map(PerkType::getId).collect(Collectors.toList());
    }

    private List<String> powerUpIds() {
        return Arrays.stream(PowerUpType.values()).map(PowerUpType::getId).collect(Collectors.toList());
    }

    private List<String> skillIds() {
        return Arrays.stream(SkillType.values()).map(SkillType::getId).collect(Collectors.toList());
    }

    /** Reads {@code <key>: [{id: ...}, ...]} ids from the bundled maps/aa.yml. */
    private List<String> resourceIds(final String listKey) {
        final List<String> out = new ArrayList<>();
        try (InputStream in = plugin.getResource("maps/aa.yml")) {
            if (in == null) {
                return out;
            }
            final YamlConfiguration cfg = new YamlConfiguration();
            cfg.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (final Map<?, ?> entry : cfg.getMapList(listKey)) {
                final Object id = entry.get("id");
                if (id != null) {
                    out.add(String.valueOf(id));
                }
            }
        } catch (final Exception ignored) {
            // Completion is best-effort; never fail the command because of it.
        }
        return out;
    }

    private List<String> componentIds() {
        return resourceIds("components");
    }

    private List<String> windowIds() {
        return resourceIds("windows");
    }

    private static List<String> filter(final List<String> values, final String prefix) {
        final String p = prefix.toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(v -> v.toLowerCase(Locale.ROOT).startsWith(p))
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
