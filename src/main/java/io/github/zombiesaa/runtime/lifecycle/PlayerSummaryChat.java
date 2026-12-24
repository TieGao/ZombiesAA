package io.github.zombiesaa.runtime.lifecycle;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Hypixel Zombies player game-summary chat block, reproduced from the
 * 2026-12-24 client log + screenshot:
 *
 * <pre>
 * green bar
 *                 Zombies - 15:53 (Round 14)       [zh: 僵尸末日 - 15:53 （第14回合）]
 *
 *                                Knocked Down - 3   [zh: 被击倒次数 - 3]
 *                                    Deaths - 1 ...
 * green bar
 * </pre>
 *
 * <p>The bar is 64 U+25AC BLACK RECTANGLE glyphs in bright green (the
 * question marks in the console log are that non-ASCII glyph). Layout follows
 * the Chinese screenshot exactly: the map title is yellow, the " - " and round
 * parentheses are gray, the clock is white, the round text is red, the stat
 * labels are white, the " - " separators gray and the values green. No bold is
 * used. Chinese rows keep the screenshot's exact leading-space padding; the
 * English rows are centred with a simple space-count approximation because
 * Minecraft itself owns the real glyph widths.</p>
 */
public final class PlayerSummaryChat {
    /** U+25AC BLACK RECTANGLE: the solid bar glyph of the original summary. */
    public static final String BAR_GLYPH = "\u25AC";
    /** 64 glyphs fill the original 320 px chat line. */
    public static final int BAR_COUNT = 64;
    /** Total width used by Hypixel for centring a line, in 4 px space cells. */
    private static final int CENTRE_CELLS = 80;

    private static final String ZH_TITLE = "\u50f5\u5c38\u672b\u65e5";
    private static final String EN_TITLE = "Zombies";

    private PlayerSummaryChat() {
    }

    /** The bright-green horizontal bar (64 BLACK RECTANGLE glyphs). */
    public static String bar() {
        return BAR_GLYPH.repeat(BAR_COUNT);
    }

    /**
     * The complete chat block as Adventure lines, rendered in {@code lang}
     * (zh* → the Chinese screenshot layout, everything else → English).
     */
    public static List<Component> lines(final String lang, final long elapsedMillis,
                                       final int round, final GamePlayer gp) {
        final boolean zh = TextLang.isChinese(lang);
        final List<Component> out = new ArrayList<>(13);
        out.add(Component.text(bar(), NamedTextColor.GREEN));
        out.add(header(zh, elapsedMillis, round));
        out.add(Component.empty());
        out.add(statRow(zh, 32, "被击倒次数", "Knocked Down",
                Integer.toString(gp.getKnockedDownCount())));
        out.add(statRow(zh, 35, "死亡数", "Deaths",
                Integer.toString(gp.getDeathCount())));
        out.add(statRow(zh, 31, "僵尸击杀数", "Zombie Kills",
                Integer.toString(gp.getKills())));
        out.add(statRow(zh, 31, "复活玩家数", "Players Revived",
                Integer.toString(gp.getRevivedPlayersCount())));
        out.add(statRow(zh, 35, "开门数", "Doors Opened",
                Integer.toString(gp.getDoorsOpenedCount())));
        out.add(statRow(zh, 31, "射击命中率", "Shot Accuracy",
                gp.getShotAccuracyPercent() + "%"));
        out.add(statRow(zh, 33, "爆头率", "Headshot Rate",
                gp.getHeadshotRatePercent() + "%"));
        out.add(Component.empty());
        out.add(Component.text(bar(), NamedTextColor.GREEN));
        return out;
    }

    private static Component header(final boolean zh, final long elapsedMillis, final int round) {
        final int safeRound = Math.max(0, round);
        final String clock = clock(elapsedMillis);
        final String title = zh ? ZH_TITLE : EN_TITLE;
        final String roundText = zh ? "第" + safeRound + "回合" : "Round " + safeRound;
        final int lead = zh ? 20 : Math.max(0,
                (CENTRE_CELLS - (title + " - " + clock + " (" + roundText + ")").length()) / 2);
        return Component.text(" ".repeat(lead))
                .append(Component.text(title, NamedTextColor.YELLOW))
                .append(Component.text(" - ", NamedTextColor.GRAY))
                .append(Component.text(clock, NamedTextColor.WHITE))
                .append(Component.text(" ", NamedTextColor.WHITE))
                .append(Component.text(zh ? "（" : "(", NamedTextColor.GRAY))
                .append(Component.text(roundText, NamedTextColor.RED))
                .append(Component.text(zh ? "）" : ")", NamedTextColor.GRAY));
    }

    /**
     * One stat row: white label, gray " - ", green value. Chinese rows use the
     * exact screenshot padding; English rows centre by visible text length.
     */
    private static Component statRow(final boolean zh, final int zhLead,
                                     final String zhLabel, final String enLabel,
                                     final String value) {
        final String label = zh ? zhLabel : enLabel;
        final int lead = zh ? zhLead : Math.max(0,
                (CENTRE_CELLS - (label + " - " + value).length()) / 2);
        return Component.text(" ".repeat(lead))
                .append(Component.text(label, NamedTextColor.WHITE))
                .append(Component.text(" - ", NamedTextColor.GRAY))
                .append(Component.text(value, NamedTextColor.GREEN));
    }

    /** Elapsed game time as MM:SS (same format as the in-game sidebar clock). */
    static String clock(final long elapsedMillis) {
        final long totalSeconds = Math.max(0L, elapsedMillis) / 1000L;
        return String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    /** Sends one participant's summary to {@code recipient} in their language. */
    public static void send(final Player recipient, final GameSession session, final GamePlayer subject) {
        if (recipient == null || !recipient.isOnline() || session == null || subject == null) {
            return;
        }
        final String lang = LocalizedText.lang(recipient);
        final long elapsedMillis = session.getElapsedMillis(System.currentTimeMillis());
        for (final Component line : lines(lang, elapsedMillis, session.getDisplayRound(), subject)) {
            recipient.sendMessage(line);
        }
    }

    /** Broadcasts one participant's summary to every online participant. */
    public static void broadcast(final GameSession session, final GamePlayer subject) {
        if (session == null || subject == null) {
            return;
        }
        for (final GamePlayer member : session.getPlayers()) {
            final Player online = Bukkit.getPlayer(member.getUuid());
            if (online != null && online.isOnline()) {
                send(online, session, subject);
            }
        }
    }
}
