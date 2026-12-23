package io.github.zombiesaa.core.map;

import java.util.List;
import java.util.Locale;

/**
 * Pure bilingual intro / waiting-lobby text profile for one map rule set.
 * Extracted from the AA-only {@code game.GameIntroText} so the intro texts
 * are map data, not global AA constants. Pure JDK: no Bukkit, Adventure,
 * command, runtime or i18n imports.
 *
 * <p><b>Language rule.</b> Identical to {@code i18n.TextLang}: any tag whose
 * trimmed, lower-cased form is {@code zh} or starts with {@code zh_} /
 * {@code zh-} selects Chinese; everything else (including {@code null} and
 * blank) selects English. The rule is re-implemented here with a Javadoc
 * cross-reference instead of importing the i18n package, keeping
 * {@code core.map} JDK-only.</p>
 *
 * <p><b>AA profile</b> ({@link #alienArcadium(String)}) reproduces
 * {@code GameIntroText} byte-for-byte for every method: title
 * {@code Zombies}/{@code 僵尸末日}, polling header
 * {@code ZOMBIES}/{@code 僵尸末日}, pink bossbar
 * {@code Playing ZOMBIES}/{@code 体验僵尸末日}, the three strictly paired
 * EN/ZH quotes, the Chinese AA map name {@code 外星游乐园} (independent of
 * the English display name) and the broadcast sentence.</p>
 *
 * <p><b>Standard30 profile</b> ({@link #standard(String)}) keeps the same
 * generic title / header / bossbar / quotes, but shows the map's own
 * {@code displayName} in <b>both</b> languages — the AA Chinese name is never
 * hard-coded for other maps. The waiting-lobby body labels (date, Map /
 * Players / Starting in) are shared generic text and are not AA-specific.</p>
 *
 * <p>The record is immutable. Quotes are 0-indexed and may be indexed with
 * any integer (wrapping via {@link Math#floorMod(int, int)}); EN and ZH lists
 * must have the same size and stay in the same index order so one random
 * index per game yields a matching quote in every player's language.</p>
 *
 * @param titleEn        intro {@code /title} main line, English
 * @param titleZh        intro {@code /title} main line, Chinese
 * @param lobbyHeaderEn  waiting-lobby sidebar header, English
 * @param lobbyHeaderZh  waiting-lobby sidebar header, Chinese
 * @param bossBarEn      waiting-lobby pink bossbar plain text, English
 * @param bossBarZh      waiting-lobby pink bossbar plain text, Chinese
 * @param quotesEn       rotating subtitle quotes, English (>= 1)
 * @param quotesZh       rotating subtitle quotes, Chinese (same size/order)
 * @param mapNameEn      map name shown to English clients (normally displayName)
 * @param mapNameZh      map name shown to Chinese clients (AA override or displayName)
 */
public record MapIntroProfile(String titleEn, String titleZh,
                              String lobbyHeaderEn, String lobbyHeaderZh,
                              String bossBarEn, String bossBarZh,
                              List<String> quotesEn, List<String> quotesZh,
                              String mapNameEn, String mapNameZh) {

    /** English language key (default for every non-Chinese client). */
    public static final String EN = "en";
    /** Simplified-Chinese language key (client language {@code zh}). */
    public static final String ZH = "zh";

    public static final String TITLE_EN = "Zombies";
    public static final String TITLE_ZH = "僵尸末日";
    /** Waiting-lobby sidebar header: all-caps game name (English) / localised name (Chinese). */
    public static final String LOBBY_HEADER_EN = "ZOMBIES";
    public static final String LOBBY_HEADER_ZH = "僵尸末日";
    /** Plain text of the PINK waiting-lobby bossbar (server address removed 2026-12-20). */
    public static final String BOSS_BAR_EN = "Playing ZOMBIES";
    public static final String BOSS_BAR_ZH = "体验僵尸末日";
    /** Chinese name of the AA map shown in the Chinese waiting-lobby sidebar (client capture). */
    public static final String AA_MAP_NAME_ZH = "外星游乐园";
    /** English default display name of the AA map (matches {@code maps/aa.yml}). */
    public static final String AA_DISPLAY_NAME = "Alien Arcadium";

    /**
     * The three rotating subtitle quotes, English, strictly paired by index
     * with {@link #QUOTES_ZH} (2026-12-20 09:23 user confirmation removed
     * only the {@code Your nightmare comes true.}/{@code 害怕吧。} pair):
     * <ol start="0">
     *   <li>{@code Be afraid.}</li>
     *   <li>{@code The fallen have come back for their revenge.}</li>
     *   <li>{@code What should you be most afraid of? The dead... or the living?}</li>
     * </ol>
     */
    public static final List<String> QUOTES_EN = List.of(
            "Be afraid.",
            "The fallen have come back for their revenge.",
            "What should you be most afraid of? The dead... or the living?");

    /** The same three quotes in Simplified Chinese, same index order as {@link #QUOTES_EN}. */
    public static final List<String> QUOTES_ZH = List.of(
            "你的梦魇将会化为现实。",
            "堕落之人就此回归，不为别的，只为了报仇。",
            "你最该害怕的是什么？是死者……还是生者？");

    /**
     * Distinct invisible spacer rows for the waiting-lobby sidebar. A
     * scoreboard keys rows by their exact string, so literal {@code ""} rows
     * would collapse into one line; different runs of reset ({@code §r})
     * codes keep each spacer a separate row while still rendering blank.
     */
    public static final String BLANK_ROW_1 = "\u00a7r";
    public static final String BLANK_ROW_2 = "\u00a7r\u00a7r";

    public MapIntroProfile {
        titleEn = requireText(titleEn, "titleEn");
        titleZh = requireText(titleZh, "titleZh");
        lobbyHeaderEn = requireText(lobbyHeaderEn, "lobbyHeaderEn");
        lobbyHeaderZh = requireText(lobbyHeaderZh, "lobbyHeaderZh");
        bossBarEn = requireText(bossBarEn, "bossBarEn");
        bossBarZh = requireText(bossBarZh, "bossBarZh");
        quotesEn = copyQuotes(quotesEn, "quotesEn");
        quotesZh = copyQuotes(quotesZh, "quotesZh");
        if (quotesEn.size() != quotesZh.size()) {
            throw new IllegalArgumentException("quotesEn (" + quotesEn.size()
                    + ") and quotesZh (" + quotesZh.size() + ") must have the same size");
        }
        mapNameEn = mapNameEn == null ? "" : mapNameEn;
        mapNameZh = mapNameZh == null ? "" : mapNameZh;
    }

    private static String requireText(final String value, final String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static List<String> copyQuotes(final List<String> source, final String name) {
        if (source == null || source.isEmpty()) {
            throw new IllegalArgumentException(name + " must contain at least one quote");
        }
        for (final String quote : source) {
            if (quote == null) {
                throw new IllegalArgumentException(name + " contains a null quote");
            }
        }
        return List.copyOf(source);
    }

    /**
     * The AA profile: AA constants with the given English map name (normally
     * the map's {@code displayName}); Chinese always shows
     * {@link #AA_MAP_NAME_ZH}. A null English name becomes {@code ""}, matching
     * the historical {@code GameIntroText.mapNameFor} fallback.
     */
    public static MapIntroProfile alienArcadium(final String englishMapName) {
        return new MapIntroProfile(TITLE_EN, TITLE_ZH, LOBBY_HEADER_EN, LOBBY_HEADER_ZH,
                BOSS_BAR_EN, BOSS_BAR_ZH, QUOTES_EN, QUOTES_ZH,
                englishMapName == null ? "" : englishMapName, AA_MAP_NAME_ZH);
    }

    /** Convenience: the AA profile with the bundled map's display name. */
    public static MapIntroProfile alienArcadium() {
        return alienArcadium(AA_DISPLAY_NAME);
    }

    /**
     * The Standard30 (DE/BB/PR) profile: shared generic texts and quotes,
     * with {@code displayName} shown unchanged in both English and Chinese
     * (no AA Chinese-name override).
     */
    public static MapIntroProfile standard(final String displayName) {
        final String name = displayName == null ? "" : displayName;
        return new MapIntroProfile(TITLE_EN, TITLE_ZH, LOBBY_HEADER_EN, LOBBY_HEADER_ZH,
                BOSS_BAR_EN, BOSS_BAR_ZH, QUOTES_EN, QUOTES_ZH, name, name);
    }

    /** Whether {@code langOrTag} selects Chinese (same rule as {@code TextLang.isChinese}). */
    public static boolean isChinese(final String langOrTag) {
        if (langOrTag == null) {
            return false;
        }
        final String trimmed = langOrTag.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        return "zh".equals(lower) || lower.startsWith("zh_") || lower.startsWith("zh-");
    }

    /** Intro {@code /title} main line in {@code lang}. */
    public String title(final String lang) {
        return isChinese(lang) ? titleZh : titleEn;
    }

    /** Waiting-lobby sidebar header in {@code lang}. */
    public String lobbyHeader(final String lang) {
        return isChinese(lang) ? lobbyHeaderZh : lobbyHeaderEn;
    }

    /** Plain text of the PINK waiting-lobby bossbar in {@code lang}. */
    public String bossBarText(final String lang) {
        return isChinese(lang) ? bossBarZh : bossBarEn;
    }

    /** The rotating subtitle quotes of {@code lang}, in the shared index order. */
    public List<String> quotes(final String lang) {
        return isChinese(lang) ? quotesZh : quotesEn;
    }

    /** Number of rotating subtitle quotes (same in both languages). */
    public int quoteCount() {
        return quotesEn.size();
    }

    /** Quote for one game; any integer wraps, so negative values are safe. */
    public String quoteFor(final String lang, final int index) {
        final List<String> list = quotes(lang);
        return list.get(Math.floorMod(index, list.size()));
    }

    /** Map name shown in the waiting-lobby sidebar in {@code lang}. */
    public String mapName(final String lang) {
        return isChinese(lang) ? mapNameZh : mapNameEn;
    }

    /**
     * Intro chat countdown line in {@code lang}:
     * {@code The game starts in N seconds!} / {@code 游戏将在N秒后开始！}.
     * Negative values clamp to 0.
     */
    public String startBroadcast(final String lang, final int countdownSeconds) {
        return startBroadcastText(lang, countdownSeconds);
    }

    /** Static form of {@link #startBroadcast(String, int)} (generic, map-independent). */
    public static String startBroadcastText(final String lang, final int countdownSeconds) {
        final int seconds = Math.max(0, countdownSeconds);
        return isChinese(lang)
                ? "游戏将在" + seconds + "秒后开始！"
                : "The game starts in " + seconds + " seconds!";
    }

    /**
     * Waiting-lobby sidebar body rows for this profile's map in {@code lang}
     * (the header is the scoreboard objective's display name, not a row):
     *
     * <pre>
     * en: [gray] MM/dd/yy / blank / Map: &lt;mapNameEn&gt; / Players: n/max / blank /
     *     Starting in Ns
     * zh: [gray] MM/dd/yy / blank / 地图: &lt;mapNameZh&gt; / 玩家: n/max / blank /
     *     即将开始: N秒
     * </pre>
     *
     * Labels are white, values green, the date gray; there is no website /
     * server-address row (removed 2026-12-20).
     */
    public List<String> waitingLobbyBodyLines(final String lang, final String date,
                                              final int players, final int maxPlayers,
                                              final int countdownLeft) {
        return waitingLobbyBodyLines(lang, date, mapName(lang), players, maxPlayers, countdownLeft);
    }

    /**
     * Static form taking an explicit pre-resolved map name. Kept for the
     * legacy {@code GameIntroText.waitingLobbyBodyLines(lang, date, mapId,
     * displayName, ...)} facade whose map name depends on {@code mapId}:
     * the caller resolves the name with its historical rule and passes the
     * result here so the body layout has a single implementation.
     */
    public static List<String> waitingLobbyBodyLines(final String lang, final String date,
                                                     final String mapName, final int players,
                                                     final int maxPlayers, final int countdownLeft) {
        final boolean zh = isChinese(lang);
        final String safeDate = date == null ? "" : date;
        final String safeMap = mapName == null ? "" : mapName;
        final int safePlayers = Math.max(0, players);
        final int safeMax = Math.max(0, maxPlayers);
        final int safeLeft = Math.max(0, countdownLeft);
        return List.of(
                "\u00a77" + safeDate,
                BLANK_ROW_1,
                zh ? "\u00a7f地图: \u00a7a" + safeMap
                        : "\u00a7fMap: \u00a7a" + safeMap,
                zh ? "\u00a7f玩家: \u00a7a" + safePlayers + "/" + safeMax
                        : "\u00a7fPlayers: \u00a7a" + safePlayers + "/" + safeMax,
                BLANK_ROW_2,
                zh ? "\u00a7f即将开始: \u00a7a" + safeLeft + "秒"
                        : "\u00a7fStarting in \u00a7a" + safeLeft + "s");
    }
}
