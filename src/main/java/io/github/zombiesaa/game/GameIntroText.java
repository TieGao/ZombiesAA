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
 *       a gray subtitle quote (one of three per game).</li>
 *   <li>Quotes (three, strictly paired with the Chinese lines below):
 *       {@code Be afraid.}, {@code The fallen have come back for their
 *       revenge.} and {@code What should you be most afraid of? The dead... or
 *       the living?}.</li>
 *   <li>Waiting-lobby sidebar header {@code ZOMBIES} (gold bold); body: date /
 *       blank / {@code Map: <displayName>} / {@code Players: n/max} / blank /
 *       {@code Starting in Ns} (2026-12-20 second correction: the trailing
 *       blank + website row were removed).</li>
 *   <li>PINK bossbar: {@code Playing ZOMBIES} (the MC.HYPIXEL.NET server
 *       address was removed on 2026-12-20).</li>
 *   <li>Chat at the start of the countdown: {@code The game starts in N
 *       seconds!}.</li>
 * </ul>
 *
 * <h2>Simplified Chinese</h2>
 * <ul>
 *   <li>Title: {@code 僵尸末日}; sidebar header the same (gold bold).</li>
 *   <li>Quotes (2026-12-20 09:23 user-confirmed pairing):
 *       {@code 你的梦魇将会化为现实。} = {@code Be afraid.} and
 *       {@code 堕落之人就此回归，不为别的，只为了报仇。} = {@code The fallen have
 *       come back for their revenge.}, {@code 你最该害怕的是什么？是死者……还是生者？}
 *       = {@code What should you be most afraid of? The dead... or the living?}.</li>
 *   <li>Sidebar body: date / blank / {@code 地图: 外星游乐园} (AA only; other maps
 *       fall back to their English display name) / {@code 玩家: n/max} /
 *       blank / {@code 即将开始: N秒}.</li>
 *   <li>PINK bossbar: {@code 体验僵尸末日}.</li>
 *   <li>Chat: {@code 游戏将在N秒后开始！}.</li>
 * </ul>
 *
 * <p>The quote list has three entries, indexed identically in both languages,
 * so one random index (0..2) chosen per game picks the matching quote for
 * every player. Only the {@code Your nightmare comes true.} / {@code 害怕吧。}
 * pair was removed after the user confirmed the exact English↔Chinese pairing
 * on 2026-12-20 09:23; the other three pairs (including the third
 * "What should you be most afraid of?..." line) are kept.</p>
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
    /**
     * Plain text of the PINK waiting-lobby bossbar (2026-12-20 second
     * correction: the MC.HYPIXEL.NET server address was removed, so the bar
     * just says "Playing ZOMBIES" / "体验僵尸末日").
     */
    public static final String BOSS_BAR_EN = "Playing ZOMBIES";
    public static final String BOSS_BAR_ZH = "体验僵尸末日";
    /** Chinese name of the AA map shown in the Chinese waiting-lobby sidebar (client capture). */
    public static final String AA_MAP_NAME_ZH = "外星游乐园";

    /**
     * The three rotating subtitle quotes, English, in the same index order as
     * {@link #QUOTES_ZH} (strict one-to-one pairing; 2026-12-20 09:23 user
     * correction removed only the {@code Your nightmare comes true.} /
     * {@code 害怕吧。} pair, the third line is kept):
     * <ol start="0">
     *   <li>{@code Be afraid.} = zh {@code 你的梦魇将会化为现实。}</li>
     *   <li>{@code The fallen have come back for their revenge.} =
     *       zh {@code 堕落之人就此回归，不为别的，只为了报仇。}</li>
     *   <li>{@code What should you be most afraid of? The dead... or the
     *       living?} = zh {@code 你最该害怕的是什么？是死者……还是生者？}</li>
     * </ol>
     */
    public static final List<String> QUOTES_EN = List.of(
            "Be afraid.",
            "The fallen have come back for their revenge.",
            "What should you be most afraid of? The dead... or the living?");

    /**
     * The same three quotes in Simplified Chinese, in the same index order as
     * {@link #QUOTES_EN} (user-confirmed mapping, 2026-12-20 09:23):
     * <ol start="0">
     *   <li>{@code 你的梦魇将会化为现实。} = English {@code Be afraid.}</li>
     *   <li>{@code 堕落之人就此回归，不为别的，只为了报仇。} = English
     *       {@code The fallen have come back for their revenge.}</li>
     *   <li>{@code 你最该害怕的是什么？是死者……还是生者？} = English
     *       {@code What should you be most afraid of? The dead... or the living?}</li>
     * </ol>
     */
    public static final List<String> QUOTES_ZH = List.of(
            "你的梦魇将会化为现实。",
            "堕落之人就此回归，不为别的，只为了报仇。",
            "你最该害怕的是什么？是死者……还是生者？");

    /** Number of final seconds in which the BLOCK_NOTE_BLOCK_HAT countdown tick sounds. */
    public static final int COUNTDOWN_TICK_SOUND_LAST_SECONDS = 5;

    /**
     * Opening intro /title timing (2026-12-20 09:xx user feedback: "intro text
     * 大约只会存在4s左右"): the title is shown ONCE for about 4.0 s — 0.5 s
     * fade-in, 3.0 s stay, 0.5 s fade-out — regardless of the 30 s countdown
     * (the sidebar and PINK bossbar carry the rest of the countdown). Short
     * countdowns (&le; 4 s) cap the total to the remaining countdown via
     * {@link #introTitleTiming(int)}.
     */
    public static final long INTRO_TITLE_FADE_IN_MILLIS = 500L;
    public static final long INTRO_TITLE_STAY_MILLIS = 3000L;
    public static final long INTRO_TITLE_FADE_OUT_MILLIS = 500L;
    public static final long INTRO_TITLE_TOTAL_MILLIS = INTRO_TITLE_FADE_IN_MILLIS
            + INTRO_TITLE_STAY_MILLIS + INTRO_TITLE_FADE_OUT_MILLIS;

    /** Milliseconds of the three /title phases; {@code totalMillis()} = fadeIn + stay + fadeOut. */
    public record TitleTiming(long fadeInMillis, long stayMillis, long fadeOutMillis) {
        /** Total on-screen lifetime of the title, in milliseconds. */
        public long totalMillis() {
            return fadeInMillis + stayMillis + fadeOutMillis;
        }
    }

    /** The fixed 4.0 s intro title timing: 500 ms fade-in / 3000 ms stay / 500 ms fade-out. */
    public static TitleTiming defaultIntroTitleTiming() {
        return new TitleTiming(INTRO_TITLE_FADE_IN_MILLIS, INTRO_TITLE_STAY_MILLIS,
                INTRO_TITLE_FADE_OUT_MILLIS);
    }

    /**
     * Intro /title timing for a countdown of {@code countdownSeconds}:
     * <ul>
     *   <li>countdown &ge; 4 s (the normal 30 s intro): the fixed 4.0 s timing
     *       — 500 ms fade-in, 3000 ms stay, 500 ms fade-out;</li>
     *   <li>a very short intro (countdown &lt; 4 s): capped to the remaining
     *       countdown, fade in/out = min(500 ms, total/4) and the rest is stay
     *       (e.g. 2 s → 500/1000/500; 1 s → 250/500/250; 0 s → 0/0/0), so the
     *       title never outlives the countdown into ROUND 1.</li>
     * </ul>
     */
    public static TitleTiming introTitleTiming(final int countdownSeconds) {
        final long window = Math.max(0L, countdownSeconds) * 1000L;
        if (window >= INTRO_TITLE_TOTAL_MILLIS) {
            return defaultIntroTitleTiming();
        }
        final long fade = Math.min(INTRO_TITLE_FADE_IN_MILLIS, window / 4L);
        final long stay = Math.max(0L, window - fade * 2L);
        return new TitleTiming(fade, stay, fade);
    }

    /**
     * Distinct invisible spacer rows for the waiting-lobby sidebar. A scoreboard
     * keys rows by their exact string, so literal {@code ""} rows would
     * collapse into a single line; different runs of reset (§r) codes keep each
     * spacer a separate row while still rendering as blank. 2026-12-20 second
     * correction: the sidebar now has two spacers (the trailing blank + website
     * row were removed, so {@code BLANK_ROW_3} is gone too).
     */
    public static final String BLANK_ROW_1 = "\u00a7r";
    public static final String BLANK_ROW_2 = "\u00a7r\u00a7r";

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

    /** The three rotating quotes of {@code lang}, in the shared index order (0..2). */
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
     * Whether the BLOCK_NOTE_BLOCK_HAT countdown tick sounds at
     * {@code countdownLeft} seconds remaining. 2026-12-20 09:23 user feedback
     * ("最后5s才会有打板的音效"): ONLY the final 5 seconds sound —
     * 5, 4, 3, 2, 1 → {@code true}; 30..6 and 0 (or negative) → {@code false}.
     * {@code GameManager.beginCountdown()} uses the same predicate for the
     * initial tick (so a short countdown ≤ 5 s still ticks every second from
     * the start) and after each one-second decrement.
     */
    public static boolean isCountdownTickSoundSecond(final int countdownLeft) {
        return countdownLeft >= 1 && countdownLeft <= COUNTDOWN_TICK_SOUND_LAST_SECONDS;
    }

    /**
     * Seconds-remaining values at which the intro chat countdown line is sent
     * (2026-12-20 09:34 user feedback: "剩余5s时 左下角会进行倒计时 20s 15s 10s
     * 会各自发一次"; 2026-12-20 10:04 user correction: "将15s的挡位删掉" — the
     * 15 s announcement slot is removed): 20, 10 once each, then 5, 4, 3, 2, 1
     * every second — 7 chat lines for the default 30 s intro. Descending.
     */
    public static final List<Integer> COUNTDOWN_ANNOUNCE_SECONDS =
            List.of(20, 10, 5, 4, 3, 2, 1);

    /**
     * Whether the intro chat countdown line is sent when {@code countdownLeft}
     * seconds remain: {@code true} only for {20, 10, 5, 4, 3, 2, 1};
     * everything else (30..21, 19..11, 9..6, 15 and 0 or negative) is silent.
     * {@code GameManager.beginCountdown()} calls this for the initial value
     * (a countdown starting on one of these seconds, e.g. 10 s, announces
     * immediately) and after every one-second decrement.
     */
    public static boolean isCountdownAnnouncementSecond(final int countdownLeft) {
        return COUNTDOWN_ANNOUNCE_SECONDS.contains(countdownLeft);
    }

    /**
     * The announcement seconds a countdown starting at {@code countdownSeconds}
     * will announce, in the order they occur (descending): every value of
     * {@link #COUNTDOWN_ANNOUNCE_SECONDS} that is {@code <= countdownSeconds}.
     * Examples: 30 s or 60 s → [20, 10, 5, 4, 3, 2, 1] (7 lines); 15 s →
     * [10, 5, 4, 3, 2, 1] (6, the 15 s slot is removed); 10 s →
     * [10, 5, 4, 3, 2, 1] (6); 3 s → [3, 2, 1]; 0 s → [].
     */
    public static List<Integer> countdownAnnouncementSchedule(final int countdownSeconds) {
        return COUNTDOWN_ANNOUNCE_SECONDS.stream()
                .filter(second -> second <= countdownSeconds)
                .toList();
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
     *     Starting in Ns
     * zh: [gray] MM/dd/yy / blank / 地图: 外星游乐园 / 玩家: n/max / blank /
     *     即将开始: N秒
     * </pre>
     *
     * The date is {@code MM/dd/yy}; the original's server-id suffix is omitted
     * per the user's earlier request. Labels are white, values green, date
     * gray. There is NO website / server-address row any more (2026-12-20
     * second correction: "服务器信息" = Hypixel address was removed).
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
                        : "\u00a7fStarting in \u00a7a" + safeLeft + "s");
    }

    /**
     * Intro chat countdown line, sent to each player in their own language at
     * the announcement seconds ({@link #isCountdownAnnouncementSecond(int)}):
     * {@code The game starts in N seconds!} (en) / {@code 游戏将在N秒后开始！} (zh),
     * where N is the current {@code countdownLeft}. 2026-12-20 09:34 feedback:
     * 20/10 once each (the 15 s slot was removed on 2026-12-20 10:04), then
     * 5..1 every second. The same sentence is used for 5..1 — no special
     * final-5-seconds wording is known, so that is [remake].
     */
    public static String startBroadcast(final String lang, final int countdownSeconds) {
        final int seconds = Math.max(0, countdownSeconds);
        return isChinese(lang)
                ? "游戏将在" + seconds + "秒后开始！"
                : "The game starts in " + seconds + " seconds!";
    }
}
