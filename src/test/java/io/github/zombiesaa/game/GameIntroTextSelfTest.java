package io.github.zombiesaa.game;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Dependency-free self-test for the bilingual opening-intro / waiting-lobby
 * text helper ({@link GameIntroText}). Run with plain javac/java against
 * {@code plugin/target/classes} (no Paper API needed):
 *
 * <pre>
 * javac -encoding UTF-8 -cp plugin/target/classes -d plugin/target/test-classes \
 *     plugin/src/test/java/io/github/zombiesaa/game/GameIntroTextSelfTest.java
 * java -cp "plugin/target/test-classes;plugin/target/classes" \
 *     io.github.zombiesaa.game.GameIntroTextSelfTest
 * </pre>
 */
public final class GameIntroTextSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static String stripFormatting(final String line) {
        return line.replaceAll("\u00a7.", "");
    }

    public static void main(final String[] args) {
        // ---- language keys / title / header / bossbar plain text ----
        eq("en", GameIntroText.EN, "EN language key");
        eq("zh", GameIntroText.ZH, "ZH language key");
        eq("Zombies", GameIntroText.title(GameIntroText.EN), "English title is Zombies (capital Z only)");
        eq("僵尸末日", GameIntroText.title(GameIntroText.ZH), "Chinese title");
        eq("ZOMBIES", GameIntroText.lobbyHeader(GameIntroText.EN), "English sidebar header is all-caps ZOMBIES");
        eq("僵尸末日", GameIntroText.lobbyHeader(GameIntroText.ZH), "Chinese sidebar header");
        // 2026-12-20 second correction: the MC.HYPIXEL.NET address is gone.
        eq("Playing ZOMBIES", GameIntroText.bossBarText(GameIntroText.EN),
                "English intro bossbar plain text (no server address)");
        eq("体验僵尸末日", GameIntroText.bossBarText(GameIntroText.ZH),
                "Chinese intro bossbar plain text (no server address)");
        check(!GameIntroText.bossBarText(GameIntroText.EN).contains("HYPIXEL")
                        && !GameIntroText.bossBarText(GameIntroText.ZH).contains("HYPIXEL")
                        && !GameIntroText.bossBarText(GameIntroText.EN).contains("MC."),
                "bossbar text no longer contains the Hypixel server address");

        // ---- 3 quotes, strictly paired (2026-12-20 09:23 user correction:
        //      only the Your nightmare comes true. / 害怕吧。 pair was removed) ----
        eq(3, GameIntroText.quoteCount(), "three rotating quotes");
        eq(List.of(
                "Be afraid.",
                "The fallen have come back for their revenge.",
                "What should you be most afraid of? The dead... or the living?"),
                GameIntroText.quotes(GameIntroText.EN), "English quote list");
        eq(List.of(
                "你的梦魇将会化为现实。",
                "堕落之人就此回归，不为别的，只为了报仇。",
                "你最该害怕的是什么？是死者……还是生者？"),
                GameIntroText.quotes(GameIntroText.ZH), "Chinese quote list");
        eq("Be afraid.", GameIntroText.quoteFor(GameIntroText.EN, 0), "EN quote 0 = Be afraid.");
        eq("你的梦魇将会化为现实。", GameIntroText.quoteFor(GameIntroText.ZH, 0),
                "ZH quote 0 = 你的梦魇将会化为现实。 (Be afraid. per user)");
        eq("The fallen have come back for their revenge.", GameIntroText.quoteFor(GameIntroText.EN, 1),
                "EN quote 1 = A-level Alien Arcadium line");
        eq("堕落之人就此回归，不为别的，只为了报仇。", GameIntroText.quoteFor(GameIntroText.ZH, 1),
                "ZH quote 1 = revenge line per user");
        eq("What should you be most afraid of? The dead... or the living?",
                GameIntroText.quoteFor(GameIntroText.EN, 2), "EN quote 2 = third line kept");
        eq("你最该害怕的是什么？是死者……还是生者？", GameIntroText.quoteFor(GameIntroText.ZH, 2),
                "ZH quote 2 = third line kept");
        check(!GameIntroText.quotes(GameIntroText.EN).contains("Your nightmare comes true.")
                        && !GameIntroText.quotes(GameIntroText.ZH).contains("害怕吧。"),
                "only the Your nightmare comes true. / 害怕吧。 pair is removed");

        // One index per game must select the matching translation for every player.
        for (int i = 0; i < GameIntroText.quoteCount(); i++) {
            eq(GameIntroText.quotes(GameIntroText.EN).get(i), GameIntroText.quoteFor(GameIntroText.EN, i),
                    "EN index " + i);
            eq(GameIntroText.quotes(GameIntroText.ZH).get(i), GameIntroText.quoteFor(GameIntroText.ZH, i),
                    "ZH index " + i);
        }
        eq("Be afraid.", GameIntroText.quoteFor(GameIntroText.EN, 3), "quote index wraps (3 -> 0)");
        eq("你的梦魇将会化为现实。", GameIntroText.quoteFor(GameIntroText.ZH, 3), "ZH quote index wraps (3 -> 0)");
        eq("The fallen have come back for their revenge.", GameIntroText.quoteFor(GameIntroText.EN, 4),
                "quote index wraps (4 -> 1)");
        eq("What should you be most afraid of? The dead... or the living?",
                GameIntroText.quoteFor(GameIntroText.EN, -1), "negative quote index wraps (-1 -> 2)");
        eq("你最该害怕的是什么？是死者……还是生者？", GameIntroText.quoteFor(GameIntroText.ZH, -1),
                "negative Chinese quote index wraps (-1 -> 2)");

        // ---- client locale -> language (player.locale().getLanguage() startsWith "zh") ----
        eq("zh", GameIntroText.languageFor(Locale.SIMPLIFIED_CHINESE), "zh_CN -> Chinese");
        eq("zh", GameIntroText.languageFor(Locale.TRADITIONAL_CHINESE), "zh_TW -> Chinese");
        eq("zh", GameIntroText.languageFor(new Locale("zh", "HK")), "zh_HK -> Chinese");
        eq("en", GameIntroText.languageFor(Locale.US), "en_US -> English");
        eq("en", GameIntroText.languageFor(Locale.UK), "en_GB -> English");
        eq("en", GameIntroText.languageFor(Locale.JAPAN), "ja_JP -> English (default)");
        eq("en", GameIntroText.languageFor(Locale.GERMANY), "de_DE -> English (default)");
        eq("en", GameIntroText.languageFor(null), "null locale -> English");
        check(GameIntroText.isChinese("zh") && GameIntroText.isChinese("ZH") && GameIntroText.isChinese("zh_CN"),
                "isChinese accepts zh / ZH / zh_CN");
        check(!GameIntroText.isChinese("en") && !GameIntroText.isChinese(null) && !GameIntroText.isChinese(""),
                "isChinese rejects en / null / empty");

        // ---- waiting-lobby sidebar body rows, English ----
        final List<String> en = GameIntroText.waitingLobbyBodyLines(
                GameIntroText.EN, "12/19/26", "aa", "Alien Arcadium", 4, 4, 17);
        eq(6, en.size(), "English waiting-lobby body = 6 rows (4 content + 2 blanks; no website)");
        eq("12/19/26", stripFormatting(en.get(0)), "EN row 0 = date");
        check(en.get(0).startsWith("\u00a77"), "EN date is gray");
        eq("", stripFormatting(en.get(1)), "EN row 1 = blank spacer");
        eq("Map: Alien Arcadium", stripFormatting(en.get(2)), "EN row 2 = Map: Alien Arcadium");
        check(en.get(2).contains("\u00a7fMap: \u00a7aAlien Arcadium"),
                "EN Map label white + value green: " + en.get(2));
        eq("Players: 4/4", stripFormatting(en.get(3)), "EN row 3 = Players: 4/4");
        check(en.get(3).contains("\u00a7fPlayers: \u00a7a4/4"),
                "EN Players label white + value green: " + en.get(3));
        eq("", stripFormatting(en.get(4)), "EN row 4 = blank spacer");
        eq("Starting in 17s", stripFormatting(en.get(5)), "EN row 5 = Starting in 17s");
        check(en.get(5).contains("\u00a7fStarting in \u00a7a17s"),
                "EN Starting label white + value green: " + en.get(5));
        check(en.stream().noneMatch(row -> row.contains("hypixel.net") || row.contains("HYPIXEL")),
                "EN lobby rows contain no website / server address");

        // ---- waiting-lobby sidebar body rows, Simplified Chinese ----
        final List<String> zh = GameIntroText.waitingLobbyBodyLines(
                GameIntroText.ZH, "12/19/26", "aa", "Alien Arcadium", 1, 4, 20);
        eq(6, zh.size(), "Chinese waiting-lobby body = 6 rows (4 content + 2 blanks; no website)");
        eq("12/19/26", stripFormatting(zh.get(0)), "ZH row 0 = date");
        eq("", stripFormatting(zh.get(1)), "ZH row 1 = blank spacer");
        eq("地图: 外星游乐园", stripFormatting(zh.get(2)), "ZH row 2 = 地图: 外星游乐园");
        check(zh.get(2).contains("\u00a7f地图: \u00a7a外星游乐园"),
                "ZH Map label white + value green: " + zh.get(2));
        eq("玩家: 1/4", stripFormatting(zh.get(3)), "ZH row 3 = 玩家: 1/4");
        check(zh.get(3).contains("\u00a7f玩家: \u00a7a1/4"),
                "ZH Players label white + value green: " + zh.get(3));
        eq("", stripFormatting(zh.get(4)), "ZH row 4 = blank spacer");
        eq("即将开始: 20秒", stripFormatting(zh.get(5)), "ZH row 5 = 即将开始: 20秒");
        check(zh.get(5).contains("\u00a7f即将开始: \u00a7a20秒"),
                "ZH Starting label white + value green: " + zh.get(5));
        check(zh.stream().noneMatch(row -> row.contains("hypixel.net") || row.contains("HYPIXEL")),
                "ZH lobby rows contain no website / server address");

        // The two spacer rows must be distinct scoreboard keys ("" x2 would collapse)
        // while all rendering blank.
        final Set<String> blanks = new HashSet<>();
        blanks.add(en.get(1));
        blanks.add(en.get(4));
        eq(2, blanks.size(), "two distinct blank-row strings (scoreboard keys must differ)");
        for (final String blank : blanks) {
            eq("", stripFormatting(blank), "blank spacer renders empty: " + blank);
            check(!blank.isEmpty(), "blank spacer is a non-empty scoreboard key");
        }
        eq(blanks.size(), Set.copyOf(new HashSet<>(List.of(zh.get(1), zh.get(4)))).size(),
                "Chinese uses the same distinct spacer keys");

        // ---- map display name: AA Chinese capture name, everything else falls back ----
        eq("外星游乐园", GameIntroText.mapNameFor(GameIntroText.ZH, "aa", "Alien Arcadium"),
                "AA -> 外星游乐园 for Chinese clients");
        eq("Alien Arcadium", GameIntroText.mapNameFor(GameIntroText.EN, "aa", "Alien Arcadium"),
                "AA -> Alien Arcadium for English clients");
        eq("Dead End", GameIntroText.mapNameFor(GameIntroText.ZH, "deadend", "Dead End"),
                "non-AA maps fall back to the English displayName in Chinese");
        eq("Prison", GameIntroText.mapNameFor(GameIntroText.ZH, "prison", "Prison"),
                "prison falls back to its displayName");
        eq("外星游乐园", GameIntroText.mapNameFor(GameIntroText.ZH, "aa", null),
                "null display name is safe (AA still gets its Chinese name)");
        eq("", GameIntroText.mapNameFor(GameIntroText.EN, "aa", null),
                "null display name is safe (English AA falls back to empty)");
        final List<String> otherMap = GameIntroText.waitingLobbyBodyLines(
                GameIntroText.ZH, "12/19/26", "deadend", "Dead End", 2, 4, 9);
        eq("地图: Dead End", stripFormatting(otherMap.get(2)),
                "other maps show their English displayName under the Chinese label");

        // ---- chat line at countdown start ----
        eq("The game starts in 30 seconds!", GameIntroText.startBroadcast(GameIntroText.EN, 30),
                "English start broadcast");
        eq("The game starts in 20 seconds!", GameIntroText.startBroadcast(GameIntroText.EN, 20),
                "English start broadcast (screenshot Bad Blood: 20 seconds)");
        eq("游戏将在20秒后开始！", GameIntroText.startBroadcast(GameIntroText.ZH, 20),
                "Chinese start broadcast");
        eq("游戏将在30秒后开始！", GameIntroText.startBroadcast(GameIntroText.ZH, 30),
                "Chinese start broadcast at the default 30 s");
        eq("游戏将在0秒后开始！", GameIntroText.startBroadcast(GameIntroText.ZH, -3),
                "negative countdown clamps to 0");

        // ---- HAT countdown tick sounds ONLY in the final 5 seconds ----
        eq(5, GameIntroText.COUNTDOWN_TICK_SOUND_LAST_SECONDS, "last-seconds window is 5 s");
        for (int left = 30; left >= 6; left--) {
            check(!GameIntroText.isCountdownTickSoundSecond(left), "no HAT tick at " + left + "s left");
        }
        for (int left = 1; left <= 5; left++) {
            check(GameIntroText.isCountdownTickSoundSecond(left), "HAT tick at " + left + "s left");
        }
        check(!GameIntroText.isCountdownTickSoundSecond(0), "no HAT tick at 0s");
        check(!GameIntroText.isCountdownTickSoundSecond(-1), "no HAT tick for negative seconds");
        int tickCount = 0;
        for (int left = 30; left >= 1; left--) {
            if (GameIntroText.isCountdownTickSoundSecond(left)) {
                tickCount++;
            }
        }
        eq(5, tickCount, "a 30 s countdown has exactly 5 HAT ticks (5,4,3,2,1)");
        // Initial-tick rule: a countdown of <= 5 s sounds at t=0, a longer one does not.
        check(GameIntroText.isCountdownTickSoundSecond(5) && GameIntroText.isCountdownTickSoundSecond(3)
                && !GameIntroText.isCountdownTickSoundSecond(30), "initial tick only when starting <= 5 s");

        System.out.println("INTRO_SELFTEST_PASS=" + passed);
    }
}
