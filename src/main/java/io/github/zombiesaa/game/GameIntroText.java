package io.github.zombiesaa.game;

import java.util.List;
import java.util.Locale;

/**
 * Pure (JDK-only) bilingual text data for the opening intro / waiting-lobby
 * phase (COUNTDOWN) before round 1. No Bukkit or Adventure types, so the pure
 * self-tests can load it without the Paper API on the classpath; the HUD layer
 * turns these strings into coloured Adventure components, per player language.
 *
 * <h2>2026-12-20 user screenshots (A-level, English + Simplified-Chinese clients)</h2>
 * The intro is shown in each player's own client language: Paper
 * {@code Player.locale()} with language {@code zh} → Chinese, anything else →
 * English ({@link #languageFor(Locale)}).
 *
 * <h2>English</h2>
 * <ul>
 *   <li>Title: {@code Zombies} (red; first letter capitalised, not all caps) +
 *       a gray subtitle quote (one of four per game).</li>
 *   <li>Quotes: {@code Be afraid.} and {@code The fallen have come back for
 *       their revenge.} are A-level captures; {@code Your nightmare comes
 *       true.} and {@code What should you be most afraid of? The dead... or
 *       the living?} come from the NamuWiki quote record and are [remake].</li>
 *   <li>Waiting-lobby sidebar header {@code ZOMBIES} (gold bold); body: date /
 *       blank / {@code Map: <displayName>} / {@code Players: n/max} / blank /
 *       {@code Starting in Ns} / blank / {@code www.hypixel.net}.</li>
 *   <li>PINK bossbar: {@code Playing ZOMBIES on MC.HYPIXEL.NET}.</li>
 *   <li>Chat at the start of the countdown: {@code The game starts in N
 *       seconds!}.</li>
 * </ul>
 *
 * <h2>Simplified Chinese</h2>
 * <ul>
 *   <li>Title: {@code 僵尸末日}; sidebar header the same (gold bold).</li>
 *   <li>Quotes {@code 堕落之人就此回归，不为别的，只为了报仇。} and {@code 你的梦魇
 *       将化为现实。} are A-level captures; {@code 害怕吧。} and {@code 你最该害怕的
 *       是什么？是死者……还是生者？} are [remake] translations of the English
 *       quotes (same index in both languages).</li>
 *   <li>Sidebar body: date / blank / {@code 地图: 外星游乐园} (AA only; other maps
 *       fall back to their English display name) / {@code 玩家: n/max} /
 *       blank / {@code 即将开始: N秒} / blank / {@code www.hypixel.net}.</li>
 *   <li>PINK bossbar: {@code 在MC.HYPIXEL.NET体验僵尸末日}.</li>
 *   <li>Chat: {@code 游戏将在N秒后开始！}.</li>
 * </ul>
 *
 * <p>The quote list is indexed identically in both languages, so one random
 * index chosen per game picks the matching quote for every player.</p>
 */
public final class GameIntroText {
    /** English language key (default for every non-Chinese client). */
    public static final String EN = "en";
    /** Simplified-Chinese language key (client language {@code zh}). */
    public static final String ZH = "zh";

    public static final String TITLE_EN = "Zombies";
    public static final String TITLE_ZH = "僵尸末日";
    /** Waiting-lobby sidebar header: all-caps game name (English) / localised name (Chinese). */
    public static final String LOBBY_HEADER_EN = "ZOMBIES";
    public static final String LOBBY_HEADER_ZH = "僵尸末日";
    /** Plain text of the PINK waiting-lobby bossbar. */
    public static final String BOSS_BAR_EN = "Playing ZOMBIES on MC.HYPIXEL.NET";
    public static final String BOSS_BAR_ZH = "在MC.HYPIXEL.NET体验僵尸末日";
    /** Footer of the waiting-lobby sidebar (gray). */
    public static final String WEBSITE = "www.hypixel.net";
    /** Chinese name of the AA map shown in the Chinese waiting-lobby sidebar (client capture). */
    public static final String AA_MAP_NAME_ZH = "外星游乐园";

    /**
     * Four rotating subtitle quotes, English.
     * <ol start="0">
     *   <li>{@code Be afraid.} — A-level (Prison / Bad Blood / Dead End screenshots)</li>
     *   <li>{@code The fallen have come back for their revenge.} — A-level (Alien Arcadium screenshot)</li>
     *   <li>{@code Your nightmare comes true.} — [remake] NamuWiki quote list</li>
     *   <li>{@code What should you be most afraid of? The dead... or the living?} — [remake] NamuWiki quote list</li>
     * </ol>
     */
    public static final List<String> QUOTES_EN = List.of(
            "Be afraid.",
            "The fallen have come back for their revenge.",
            "Your nightmare comes true.",
            "What should you be most afraid of? The dead... or the living?");

    /**
     * Four rotating subtitle quotes, Simplified Chinese, in the SAME index order
     * as {@link #QUOTES_EN} (so one per-game quote index localises to the
     * matching translation for every player).
     * <ol start="0">
     *   <li>{@code 害怕吧。} — [remake] translation of "Be afraid."</li>
     *   <li>{@code 堕落之人就此回归，不为别的，只为了报仇。} — A-level Chinese screenshot</li>
     *   <li>{@code 你的梦魇将化为现实。} — A-level Chinese screenshot</li>
     *   <li>{@code 你最该害怕的是什么？是死者……还是生者？} — [remake] translation</li>
     * </ol>
     */
    public static final List<String> QUOTES_ZH = List.of(
            "害怕吧。",
            "堕落之人就此回归，不为别的，只为了报仇。",
            "你的梦魇将化为现实。",
            "你最该害怕的是什么？是死者……还是生者？");

    /**
     * Distinct invisible spacer rows for the waiting-lobby sidebar. A scoreboard
     * keys rows by their exact string, so three literal {@code ""} rows would
     * collapse into a single line; different runs of reset (§r) codes keep each
     * spacer a separate row while still rendering as blank.
     */
    public static final String BLANK_ROW_1 = "\u00a7r";
    public static final String BLANK_ROW_2 = "\u00a7r\u00a7r";
    public static final String BLANK_ROW_3 = "\u00a7r\u00a7r\u00a7r";

    private GameIntroText() {
    }

    /** Whether {@code lang} selects the Simplified-Chinese texts. */
    public static boolean isChinese(final String lang) {
        return lang != null && lang.toLowerCase(Locale.ROOT).startsWith("zh");
    }

    /** Normalises any language key to {@link #EN} or {@link #ZH}. */
    public static String normalizeLanguage(final String lang) {
        return isChinese(lang) ? ZH : EN;
    }

    /**
     * Picks the intro language from a client locale: {@code zh} (zh_CN, zh_TW,
     * ...) → Chinese, every other locale (or null) → English. Mirrors Paper
     * {@code Player.locale().getLanguage().startsWith("zh")}.
     */
    public static String languageFor(final Locale locale) {
        if (locale == null) {
            return EN;
        }
        final String code = locale.getLanguage();
        return code != null && code.toLowerCase(Locale.ROOT).startsWith("zh") ? ZH : EN;
    }

    /** Intro /title main line: {@code Zombies} (en) or {@code 僵尸末日} (zh). */
    public static String title(final String lang) {
        return isChinese(lang) ? TITLE_ZH : TITLE_EN;
    }

    /** Waiting-lobby sidebar header (displayed gold + bold): ZOMBIES / 僵尸末日. */
    public static String lobbyHeader(final String lang) {
        return isChinese(lang) ? LOBBY_HEADER_ZH : LOBBY_HEADER_EN;
    }

    /** Plain text of the PINK waiting-lobby bossbar in {@code lang}. */
    public static String bossBarText(final String lang) {
        return isChinese(lang) ? BOSS_BAR_ZH : BOSS_BAR_EN;
    }

    /** The four rotating quotes of {@code lang}, in the shared index order. */
    public static List<String> quotes(final String lang) {
        return isChinese(lang) ? QUOTES_ZH : QUOTES_EN;
    }

    /** Number of rotating subtitle quotes (same in both languages). */
    public static int quoteCount() {
        return QUOTES_EN.size();
    }

    /**
     * Quote for one game; any integer works (wraps, so negative values are
     * safe). {@code GameManager.beginCountdown()} picks one random index per
     * game and passes it for every player, so everyone gets the same quote
     * index in their own language.
     */
    public static String quoteFor(final String lang, final int index) {
        final List<String> list = quotes(lang);
        return list.get(Math.floorMod(index, list.size()));
    }

    /**
     * Localised map name for the waiting-lobby sidebar: the AA map has the
     * A-level Chinese client capture name {@code 外星游乐园}; every other map
     * (no Chinese evidence) falls back to its English {@code displayName}.
     */
    public static String mapNameFor(final String lang, final String mapId, final String displayName) {
        if (isChinese(lang) && "aa".equalsIgnoreCase(mapId)) {
            return AA_MAP_NAME_ZH;
        }
        return displayName == null ? "" : displayName;
    }

    /**
     * Waiting-lobby sidebar body rows for the COUNTDOWN phase in {@code lang}
     * (the bold gold header {@link #lobbyHeader(String)} is the scoreboard
     * objective's display name, not a score row):
     *
     * <pre>
     * en: [gray] MM/dd/yy / blank / Map: &lt;displayName&gt; / Players: n/max / blank /
     *     Starting in Ns / blank / www.hypixel.net
     * zh: [gray] MM/dd/yy / blank / 地图: 外星游乐园 / 玩家: n/max / blank /
     *     即将开始: N秒 / blank / www.hypixel.net
     * </pre>
     *
     * The date is {@code MM/dd/yy}; the original's server-id suffix is omitted
     * per the user's earlier request. Labels are white, values green, date and
     * website gray.
     */
    public static List<String> waitingLobbyBodyLines(final String lang, final String date,
                                                     final String mapId, final String mapDisplayName,
                                                     final int players, final int maxPlayers,
                                                     final int countdownLeft) {
        final boolean zh = isChinese(lang);
        final String safeDate = date == null ? "" : date;
        final String mapName = mapNameFor(lang, mapId, mapDisplayName);
        final int safePlayers = Math.max(0, players);
        final int safeMax = Math.max(0, maxPlayers);
        final int safeLeft = Math.max(0, countdownLeft);
        return List.of(
                "\u00a77" + safeDate,
                BLANK_ROW_1,
                zh ? "\u00a7f地图: \u00a7a" + mapName
                        : "\u00a7fMap: \u00a7a" + mapName,
                zh ? "\u00a7f玩家: \u00a7a" + safePlayers + "/" + safeMax
                        : "\u00a7fPlayers: \u00a7a" + safePlayers + "/" + safeMax,
                BLANK_ROW_2,
                zh ? "\u00a7f即将开始: \u00a7a" + safeLeft + "秒"
                        : "\u00a7fStarting in \u00a7a" + safeLeft + "s",
                BLANK_ROW_3,
                "\u00a77" + WEBSITE);
    }

    /**
     * Chat line sent once to each player when the countdown starts:
     * {@code The game starts in N seconds!} (en) / {@code 游戏将在N秒后开始！} (zh).
     */
    public static String startBroadcast(final String lang, final int countdownSeconds) {
        final int seconds = Math.max(0, countdownSeconds);
        return isChinese(lang)
                ? "游戏将在" + seconds + "秒后开始！"
                : "The game starts in " + seconds + " seconds!";
    }
}
