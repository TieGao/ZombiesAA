package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;

import java.time.Duration;

/**
 * Static map-layer helpers kept for {@code RuntimeSelfTest} and for
 * {@code runtime.map.MapService}.
 *
 * <p>Since R4-02 this class holds <b>no instance state and takes no part in
 * the runtime inheritance chain</b>: the map windows/doors/holograms/component
 * displays/block journal/interaction hints live in the single
 * {@code runtime.map.MapService} (reached through {@code runtime.map.MapHost},
 * implemented by {@code GameManager}). Only pure formatting/icon helpers
 * remain here; their signatures and output are unchanged.</p>
 */
public final class MapRuntime {

    private MapRuntime() {
    }

    /**
     * Builds the door-opened centre-screen banner: an empty big title, the
     * original door line as the subtitle, and the unchanged ≈4 s timing
     * (500 ms fade-in / 3000 ms stay / 500 ms fade-out). Exposed as a pure
     * factory so {@code RuntimeSelfTest} can assert title/subtitle/timing.
     */
    public static Title doorOpenedTitle(final String playerName, final String doorName) {
        return doorOpenedTitle(playerName, doorName, TextLang.EN);
    }

    /**
     * task-49: localised door-opened banner (empty big title, localised door
     * message as subtitle, unchanged 4 s timing 500/3000/500).
     */
    public static Title doorOpenedTitle(final String playerName, final String doorName,
                                        final String lang) {
        return Title.title(Component.empty(), doorOpenedMessage(playerName, doorName, lang),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(3000), Duration.ofMillis(500)));
    }

    /** Builds the original door line: player aqua, "opened" gray, door bold green, "!" gray. */
    public static Component doorOpenedMessage(final String playerName, final String doorName) {
        return doorOpenedMessage(playerName, doorName, TextLang.EN);
    }

    /**
     * task-49: localised door line. EN keeps the original segments; ZH renders
     * {@code <player> 打开了 <door>！} with the same AQUA / GRAY / GREEN-bold /
     * GRAY colour roles and a localised door display name.
     */
    public static Component doorOpenedMessage(final String playerName, final String doorName,
                                              final String lang) {
        final String displayDoor = TextNames.area(doorName, lang);
        if (TextLang.isChinese(lang)) {
            return Component.text(playerName, NamedTextColor.AQUA)
                    .append(Component.text(" 打开了 ", NamedTextColor.GRAY))
                    .append(Component.text(displayDoor, NamedTextColor.GREEN, TextDecoration.BOLD))
                    .append(Component.text("！", NamedTextColor.GRAY));
        }
        return Component.text(playerName, NamedTextColor.AQUA)
                .append(Component.text(" opened ", NamedTextColor.GRAY))
                .append(Component.text(displayDoor, NamedTextColor.GREEN, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.GRAY));
    }

    /**
     * Material of the floating drop-item icon spawned above a component;
     * {@code null} means no drop Item at all. 2026-12-20 17:2x feedback
     * “删终极机器悬浮铁砧”: the Ultimate Machine joins the Armor Shop and the
     * Lucky Chest in spawning no floating drop Item; its name/price hologram
     * and right-click interaction are untouched. The type table lives in the
     * pure {@link ComponentDisplayRules} so the offline self-tests can assert
     * it; only a Weapon Shop resolves its icon dynamically from the sold base
     * gun (a missing/unknown weaponId falls back to a CHEST). The Ammo Refill
     * icon is PLAYER_HEAD: ComponentDisplayService replaces that plain
     * material with the textured "Refill Ammo" head
     * ({@code platform.SpecialHead.REFILL_AMMO}), since a Material cannot carry
     * a skull profile.
     */
    public static Material componentDisplayIcon(final ComponentType type, final String weaponId) {
        return switch (ComponentDisplayRules.iconKind(type)) {
            case NONE -> null;
            case ENCHANTED_BOOK -> Material.ENCHANTED_BOOK;
            case COMPARATOR -> Material.COMPARATOR;
            case LEVER -> Material.LEVER;
            case REFILL_AMMO_HEAD -> Material.PLAYER_HEAD;
            case WEAPON -> {
                final WeaponType shopWeapon = WeaponType.byId(weaponId);
                yield shopWeapon == null ? Material.CHEST : WeaponItemFactory.materialFor(shopWeapon);
            }
        };
    }
}
