package io.github.zombiesaa.components;

import io.github.zombiesaa.i18n.TextLang;

import java.util.List;
import java.util.Locale;

/**
 * Pure-JDK layout and text rules for the floating revive prompt above a
 * downed player's corpse (2026-12-23 feedback with the in-game reference
 * screenshot):
 *
 * <pre>
 * ■■■■■■■■■■■■■■■   yellow
 * 蹲下以救援        yellow  (EN: HOLD SNEAK TO REVIVE!)
 * ■■■■■■■■■■■■■■■   yellow
 * 7.4s             red
 * </pre>
 *
 * <p>The four-line {@code TextDisplay} is anchored <b>2.0 blocks above</b>
 * the death spot, matching the project's "两格高" convention used by
 * {@link PowerUpDisplayRules} (a display at {@code y + 2.0}, default text
 * scale — the reference screenshot is the vanilla-scale four-line hologram,
 * not a two-block-tall font). Lines are centered by the runtime's
 * {@code TextDisplay.TextAlignment.CENTER}; the countdown is the remaining
 * 25 s revive window with one decimal place, clamped at {@code 0.0s}.</p>
 */
public final class ReviveHologramRules {
    /** Vertical anchor offset above the corpse/death spot (the "2格高" location). */
    public static final double ANCHOR_ABOVE_CORPSE = 2.0;

    /**
     * Number of square emphasis glyphs on each decorative row. The supplied
     * reference screenshot shows exactly 15 yellow squares on both rows.
     */
    public static final int EMPHASIS_BLOCKS = 15;

    /** The yellow emphasis glyph used for the two decorative rows. */
    public static final String EMPHASIS_BLOCK = "■";

    /** Chinese middle line (the requested exact wording). */
    public static final String PROMPT_ZH = "蹲下以救援";

    /** English middle line, kept as the client-language counterpart of the reference. */
    public static final String PROMPT_EN = "HOLD SNEAK TO REVIVE!";

    /**
     * TextDisplay line width in font pixels. The 15-square row is ~135 px and
     * the English prompt ~120 px, so 200 px disables wrapping without changing
     * centered rendering (centered lines are translated back around origin).
     */
    public static final int LINE_WIDTH = 200;

    /** Semantic line colours; the runtime maps them to yellow / red Adventure colours. */
    public enum LineColor {
        YELLOW,
        RED
    }

    /** One rendered line of the hologram. */
    public record Line(String text, LineColor color) {
    }

    private static final String EMPHASIS_ROW = EMPHASIS_BLOCK.repeat(EMPHASIS_BLOCKS);

    private ReviveHologramRules() {
    }

    /** One yellow decorative row: 15 square glyphs. */
    public static String emphasisRow() {
        return EMPHASIS_ROW;
    }

    /** Middle prompt for the downed player's client language. */
    public static String prompt(final String lang) {
        return TextLang.isChinese(lang) ? PROMPT_ZH : PROMPT_EN;
    }

    /** Y coordinate of the hologram anchor for a corpse at {@code corpseY}. */
    public static double anchorY(final double corpseY) {
        return corpseY + ANCHOR_ABOVE_CORPSE;
    }

    /**
     * Formats the remaining revivable time as {@code "7.4s"}: one decimal, never
     * negative. Shared by the corpse hologram and the existing actionbar tests.
     */
    public static String formatRemainingSeconds(final long remainingMillis) {
        return String.format(Locale.ROOT, "%.1fs", Math.max(0L, remainingMillis) / 1000.0);
    }

    /**
     * The four centered lines in top-to-bottom order: yellow emphasis row,
     * yellow prompt, yellow emphasis row, red remaining-time countdown.
     */
    public static List<Line> lines(final String lang, final long remainingMillis) {
        return List.of(
                new Line(EMPHASIS_ROW, LineColor.YELLOW),
                new Line(prompt(lang), LineColor.YELLOW),
                new Line(EMPHASIS_ROW, LineColor.YELLOW),
                new Line(formatRemainingSeconds(remainingMillis), LineColor.RED));
    }

    /** Plain-text representation of the four lines (for logs and runtime self-test). */
    public static String plainText(final String lang, final long remainingMillis) {
        final StringBuilder out = new StringBuilder();
        final List<Line> lines = lines(lang, remainingMillis);
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(lines.get(i).text());
        }
        return out.toString();
    }
}
