package io.github.zombiesaa.i18n;

import java.util.Locale;

/**
 * Pure-JDK language selection and bilingual text helpers (task-49, 阶段 A).
 *
 * <p>This is the single source of truth for the plugin's language rule:
 * any locale / language tag whose language part is {@code zh} or begins with
 * {@code zh_} / {@code zh-} (Simplified or Traditional Chinese: zh, zh_CN,
 * zh_TW, zh-Hans, ...) selects Chinese; every other value (including
 * {@code null}) falls back to English. {@code GameIntroText} and
 * {@code MapInterfaceText} delegate their historical helpers here so the two
 * previously divergent checks (tolerant {@code startsWith("zh")} vs exact
 * {@code "zh"}) can no longer disagree.</p>
 *
 * <p>No Bukkit or Adventure types are referenced, so this class (and the text
 * catalogs that use it) can be compiled and tested with only the JDK and the
 * plugin's {@code target/classes} directory on the classpath.</p>
 */
public final class TextLang {
    /** English language key (default for every non-Chinese client). */
    public static final String EN = "en";
    /** Simplified-Chinese language key (client language {@code zh}). */
    public static final String ZH = "zh";

    private TextLang() {
    }

    /**
     * Picks the text language from a client locale: {@code zh} (zh_CN, zh_TW,
     * zh_HK, ...) → {@link #ZH}, every other locale (or {@code null}) →
     * {@link #EN}. Mirrors Paper {@code Player.locale().getLanguage()}.
     */
    public static String languageFor(final Locale locale) {
        if (locale == null) {
            return EN;
        }
        return rawIsChinese(locale.getLanguage()) ? ZH : EN;
    }

    /**
     * Normalises a language key or a full locale tag ({@code "zh"},
     * {@code "ZH"}, {@code "zh_CN"}, {@code "zh-TW"}, ...) to {@link #EN} or
     * {@link #ZH}. Null, blank and non-Chinese tags map to English.
     */
    public static String normalize(final String langOrTag) {
        return rawIsChinese(langOrTag) ? ZH : EN;
    }

    /** Whether {@code langOrTag} selects Chinese (tolerant of full tags and case). */
    public static boolean isChinese(final String langOrTag) {
        return rawIsChinese(langOrTag);
    }

    /** Selects {@code zh} for Chinese languages and {@code en} otherwise. */
    public static String pick(final String langOrTag, final String en, final String zh) {
        return rawIsChinese(langOrTag) ? (zh == null ? "" : zh) : (en == null ? "" : en);
    }

    /**
     * Formats the pattern for the selected language. Placeholders are
     * {@code {0}}, {@code {1}}, ... (literal digits between braces); a
     * placeholder with no matching argument is left untouched. {@link String#format}
     * is deliberately not used so player names and translations containing
     * {@code %} or other format metacharacters are safe.
     */
    public static String fmt(final String langOrTag, final String enPattern,
                             final String zhPattern, final Object... args) {
        final String pattern = rawIsChinese(langOrTag) ? zhPattern : enPattern;
        return format(pattern, args);
    }

    /** Replaces {@code {n}} placeholders in {@code pattern}; pure-JDK, null-safe. */
    public static String format(final String pattern, final Object... args) {
        if (pattern == null) {
            return "";
        }
        if (args == null || args.length == 0 || pattern.indexOf('{') < 0) {
            return pattern;
        }
        final StringBuilder out = new StringBuilder(pattern.length() + 16);
        int i = 0;
        while (i < pattern.length()) {
            final char c = pattern.charAt(i);
            if (c == '{') {
                int j = i + 1;
                while (j < pattern.length() && pattern.charAt(j) >= '0' && pattern.charAt(j) <= '9') {
                    j++;
                }
                if (j > i + 1 && j < pattern.length() && pattern.charAt(j) == '}') {
                    final int index;
                    try {
                        index = Integer.parseInt(pattern.substring(i + 1, j));
                    } catch (final NumberFormatException ex) {
                        out.append(c);
                        i++;
                        continue;
                    }
                    if (index >= 0 && index < args.length) {
                        out.append(args[index] == null ? "" : String.valueOf(args[index]));
                        i = j + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static boolean rawIsChinese(final String tag) {
        if (tag == null) {
            return false;
        }
        final String trimmed = tag.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        return "zh".equals(lower) || lower.startsWith("zh_") || lower.startsWith("zh-");
    }
}
