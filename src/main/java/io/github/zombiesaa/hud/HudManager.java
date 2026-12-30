package io.github.zombiesaa.hud;

import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HungerLock;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.weapon.ReloadFeedbackRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Static HUD helpers and the {@link PowerUpBarView} snapshot record.
 *
 * <p>Since R4-01 this class holds <b>no instance state and takes no part in
 * the runtime inheritance chain</b>: the HUD behaviour lives in
 * {@code runtime.hud.HudService}. These pure helpers keep their historical
 * public signatures (used by the runtime HUD and by
 * {@code HudService}) and their output is unchanged.</p>
 */
public final class HudManager {

    private HudManager() {
    }

    /**
     * Actionbar shown while the held gun is reloading (2026-12-20 task-50):
     * red bold {@code RELOADING} (§c§l), the exact text in
     * {@link ReloadFeedbackRules#RELOADING_TEXT}. Built fresh per send; no
     * state is mutated here.
     */
    public static Component reloadingActionBar() {
        return Component.text(ReloadFeedbackRules.RELOADING_TEXT, NamedTextColor.RED, TextDecoration.BOLD);
    }

    // ------------------------------------------------------------------
    // task-43: hunger lock (foodLevel=20, saturation=20)
    // ------------------------------------------------------------------

    /**
     * Pins one participant's hunger to the task-43 lock values:
     * {@code foodLevel = 20}, {@code saturation = 20.0}. Called for every
     * online participant on each HUD tick (inside {@link #updateHud()}) and
     * explicitly on the revive / rejoin / forcejoin / round-start paths.
     * Values are only written when they actually drifted, so the lock does not
     * spam packets while the player is already full. Nothing else (health,
     * potions, speed, exhaustion) is touched.
     */
    public static void lockHunger(final Player player) {
        if (player == null) {
            return;
        }
        if (!HungerLock.isLocked(player.getFoodLevel(), player.getSaturation())) {
            player.setFoodLevel(HungerLock.FOOD_LEVEL);
            player.setSaturation(HungerLock.SATURATION);
        }
    }

    /**
     * Tab-list component for one participant: white player name, a space, then
     * the kill count in gray (e.g. {@code Ice_Axe 12}; {@code 0} is shown).
     * Pure formatting; the string rule lives in {@link TabDisplayName}.
     */
    public static Component tabNameComponent(final String name, final int kills) {
        return tabNameComponent(name, kills, NamedTextColor.WHITE);
    }

    /**
     * Tab name with a rank-derived name colour; the kill count stays gray.
     *
     * @param name      player name
     * @param kills     kill count
     * @param nameColor colour drawn from the player's rank team, or null for white
     * @return formatted tab component
     */
    public static Component tabNameComponent(final String name, final int kills,
                                             final NamedTextColor nameColor) {
        final String safeName = name == null ? "" : name;
        final NamedTextColor resolvedNameColor = nameColor == null ? NamedTextColor.WHITE : nameColor;
        return Component.text(safeName, resolvedNameColor)
                .append(Component.text(" ", NamedTextColor.WHITE))
                .append(Component.text(String.valueOf(TabDisplayName.clampedKills(kills)),
                        NamedTextColor.GRAY));
    }

    /**
     * 2026-12-20 feedback (user screenshot {@code Double Gold, Insta Kill - 6.6s}):
     * every active timed power-up is merged into <b>one</b> BossBar per player.
     *
     * <ul>
     *   <li>Title: active names in a fixed order — ascending display name
     *       (Double Gold, Insta Kill, Shopping Spree), which matches the
     *       reference screenshot and keeps the order stable while the seconds
     *       tick down — joined with {@code ", "}. Each name uses its theme
     *       colour (Insta Kill red, Double Gold gold, Shopping Spree dark
     *       purple); the suffix {@code " - X.Xs"} is green with 0.1 s precision
     *       (rounded up, so an active buff never shows 0.0s).</li>
     *   <li>Number: the <b>longest still-active</b> power-up's remaining time
     *       (the maximum / latest expiry). Per the user's 2026-12-20
     *       clarification — "激活道具上方的时间会优先展示最长的" — the single
     *       shared countdown shows how long the longest-running active buff
     *       still lasts, so it does not jump down when a shorter buff (Insta
     *       Kill, 10 s) runs alongside Double Gold (30 s) / Shopping Spree
     *       (20 s).</li>
     *   <li>Bar: PINK with overlay PROGRESS (matches the screenshot). Progress =
     *       that longest remaining / the same power-up's full duration, clamped
     *       to 0..1, so the bar drains together with the displayed number until
     *       the longest buff ends.</li>
     * </ul>
     *
     * <p>Instant power-ups (Max Ammo / Carpenter / Bonus Gold) never create a
     * bar. When nothing timed is active the bar is hidden and its map entry
     * removed.</p>
     */

    /** Merged-bar content for one player at a moment in time. */
    public record PowerUpBarView(List<PowerUpType> active, Component title, float progress) {
    }

    /**
     * Pure snapshot of the merged power-up bossbar for {@code session} at
     * {@code now} — the active timed types, the merged title and the progress
     * — or {@code null} when no timed power-up is active. No Bukkit calls, so
     * callers can inspect exactly what the HUD renders.
     */
    public static PowerUpBarView powerUpBarView(final GameSession session, final long now) {
        return powerUpBarView(TextLang.EN, session, now);
    }

    /**
     * task-49: localised snapshot of the merged power-up bossbar. The legacy
     * two-argument overload stays the exact English display contract.
     */
    public static PowerUpBarView powerUpBarView(final String lang, final GameSession session,
                                                final long now) {
        if (session == null) {
            return null;
        }
        final List<PowerUpType> active = new ArrayList<>();
        long longestRemaining = Long.MIN_VALUE;
        PowerUpType longest = null;
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long remaining = session.getPowerUpRemainingMillis(type, now);
            if (remaining <= 0L) {
                continue;
            }
            active.add(type);
            if (remaining > longestRemaining) {
                longestRemaining = remaining;
                longest = type;
            }
        }
        if (longest == null) {
            return null;
        }
        final float progress = Math.max(0.0f, Math.min(1.0f,
                (float) ((double) longestRemaining / (double) longest.getDurationMillis())));
        return new PowerUpBarView(List.copyOf(active), powerUpBarTitle(lang, active, longestRemaining),
                progress);
    }

    /**
     * Builds the merged title: names in fixed ascending display-name order
     * (Double Gold, Insta Kill, Shopping Spree), each in its theme colour,
     * followed by {@code " - X.Xs"} in green. Duplicate/null/non-timed entries
     * are ignored.
     */
    public static Component powerUpBarTitle(final List<PowerUpType> active, final long displayRemainingMillis) {
        return powerUpBarTitle(TextLang.EN, active, displayRemainingMillis);
    }

    /**
     * task-49: localised merged title. Order/theme colours are unchanged; the
     * EN output equals the legacy two-argument overload byte for byte, while
     * ZH renders localised names and a {@code 秒} suffix.
     */
    public static Component powerUpBarTitle(final String lang, final List<PowerUpType> active,
                                            final long displayRemainingMillis) {
        final List<PowerUpType> ordered = new ArrayList<>();
        if (active != null) {
            for (final PowerUpType type : active) {
                if (type != null && type.isTimed() && !ordered.contains(type)) {
                    ordered.add(type);
                }
            }
        }
        ordered.sort(Comparator.comparing(PowerUpType::getDisplayName));
        Component title = Component.empty();
        for (int i = 0; i < ordered.size(); i++) {
            if (i > 0) {
                title = title.append(Component.text(", "));
            }
            final PowerUpType type = ordered.get(i);
            title = title.append(Component.text(TextNames.powerUp(type, lang), powerUpBarNameColor(type)));
        }
        return title.append(Component.text(" - " + formatPowerUpSeconds(displayRemainingMillis)
                        + (TextLang.isChinese(lang) ? "秒" : "s"),
                NamedTextColor.GREEN));
    }

    /** Theme colour of a timed power-up name inside the merged bossbar title. */
    private static NamedTextColor powerUpBarNameColor(final PowerUpType type) {
        return switch (type) {
            case INSTA_KILL -> NamedTextColor.RED;
            case DOUBLE_GOLD -> NamedTextColor.GOLD;
            case SHOPPING_SPREE -> NamedTextColor.DARK_PURPLE;
            default -> NamedTextColor.WHITE;
        };
    }

    /**
     * Remaining seconds for the merged title at 0.1 s precision, rounded
     * <b>up</b> so an active buff never displays 0.0s: 6600 ms → "6.6",
     * 6543 ms → "6.6", 6601 ms → "6.7", 10000 ms → "10.0".
     */
    public static String formatPowerUpSeconds(final long remainingMillis) {
        if (remainingMillis <= 0L) {
            return "0.0";
        }
        final long tenths = (remainingMillis + 99L) / 100L;
        return (tenths / 10L) + "." + (tenths % 10L);
    }

    /**
     * Title of the COUNTDOWN waiting-lobby bossbar, in the player's client
     * language (2026-12-20 English + Simplified-Chinese screenshots). The
     * MC.HYPIXEL.NET server address was removed on the user's second
     * correction ("服务器信息" = Hypixel address):
     * <ul>
     *   <li>en — {@code Playing ZOMBIES}: {@code Playing } gold,
     *       {@code ZOMBIES} gold + bold;</li>
     *   <li>zh — {@code 体验僵尸末日}: {@code 体验} gold, {@code 僵尸末日}
     *       white.</li>
     * </ul>
     * The bar itself is PINK / overlay PROGRESS / progress 1.0 in both.
     */
    public static Component introBossBarTitle(final String language) {
        // Legacy API (tests / callers without a map): the AA profile, whose
        // bossbar strings are identical to the historical literals.
        return introBossBarTitle(MapIntroProfile.alienArcadium(), language);
    }

    /**
     * Rules-aware form of {@link #introBossBarTitle(String)}: the plain text
     * comes from {@code intro.bossBarText(language)} and keeps the captured
     * styling — en: gold {@code Playing } + gold-bold {@code ZOMBIES}; zh:
     * gold {@code 体验} + white {@code 僵尸末日}. AA and Standard30 share the
     * same generic bossbar words today, so the AA output is byte-identical to
     * the old literals.
     */
    public static Component introBossBarTitle(final MapIntroProfile intro, final String language) {
        final MapIntroProfile profile = intro == null ? MapIntroProfile.alienArcadium() : intro;
        final String text = profile.bossBarText(language);
        if (GameIntroText.isChinese(language)) {
            final String prefix = "体验";
            if (text.startsWith(prefix)) {
                return Component.text(prefix, NamedTextColor.GOLD)
                        .append(Component.text(text.substring(prefix.length()), NamedTextColor.WHITE));
            }
            return Component.text(text, NamedTextColor.WHITE);
        }
        final String prefix = "Playing ";
        if (text.startsWith(prefix)) {
            return Component.text(prefix, NamedTextColor.GOLD)
                    .append(Component.text(text.substring(prefix.length()), NamedTextColor.GOLD)
                            .decorate(TextDecoration.BOLD));
        }
        return Component.text(text, NamedTextColor.GOLD);
    }

    /** Sidebar labels: EZ / Normal / RIP. */
    public static String difficultyLabel(final GameDifficulty difficulty, final boolean zh) {
        final GameDifficulty value = difficulty == null ? GameDifficulty.EZ : difficulty;
        return switch (value) {
            case EZ -> zh ? "EZ 模式" : "EZ";
            case NORMAL -> zh ? "普通模式" : "Normal";
            case RIP -> "RIP";
        };
    }
}
