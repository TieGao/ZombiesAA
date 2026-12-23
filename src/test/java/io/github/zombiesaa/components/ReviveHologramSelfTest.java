package io.github.zombiesaa.components;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Pure-JDK checks for the 2026-12-23 downed-corpse revive hologram:
 *
 * <ul>
 *   <li>{@link ReviveHologramRules}: 2.0-block high anchor, two 15-square
 *       yellow emphasis rows, yellow {@code 蹲下以救援} / {@code HOLD SNEAK TO
 *       REVIVE!}, red one-decimal countdown clamped at {@code 0.0s};</li>
 *   <li>static wiring in {@link ReviveService}: centered transparent
 *       billboard TextDisplay, four colored lines, 2.0 offset, per-tick
 *       countdown refresh, cleanup on revive/quit/session end/window expiry,
 *       stale-sweep tag, and removal of the old Mannequin description prompt.</li>
 * </ul>
 *
 * <p>No running Bukkit server is needed (Adventure is already on the test
 * classpath); run through {@code scripts/test.ps1 -Suite component} or
 * {@code -Suite all}.</p>
 */
public final class ReviveHologramSelfTest {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static void near(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1e-9) {
            throw new AssertionError("FAIL: " + name + " expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static String readSource(final String relative) {
        final Path start = Paths.get("").toAbsolutePath();
        Path dir = start;
        while (dir != null) {
            final Path[] candidates = {
                    dir.resolve(relative),
                    dir.resolve("plugin").resolve(relative),
                    dir.resolve("09_AA复刻").resolve("plugin").resolve(relative)
            };
            for (final Path candidate : candidates) {
                if (Files.isRegularFile(candidate)) {
                    try {
                        return WHITESPACE.matcher(Files.readString(candidate)).replaceAll(" ");
                    } catch (final IOException ex) {
                        throw new IllegalStateException("cannot read " + candidate, ex);
                    }
                }
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("cannot locate source '" + relative + "' from " + start);
    }

    public static void main(final String[] args) {
        testLayoutAndText();
        testCountdownFormatting();
        testAdventureComponent();
        testReviveServiceWiring();
        System.out.println("REVIVE_HOLOGRAM_SELFTEST_PASS=" + passed);
    }

    private static void testLayoutAndText() {
        near(2.0, ReviveHologramRules.ANCHOR_ABOVE_CORPSE, "hologram anchor is 2.0 above corpse");
        near(74.0, ReviveHologramRules.anchorY(72.0), "corpse y=72 -> hologram y=74");
        near(66.0625, ReviveHologramRules.anchorY(64.0625), "fractional corpse y keeps +2.0");
        eq(15, ReviveHologramRules.EMPHASIS_BLOCKS, "reference screenshot has 15 squares per row");
        eq("■", ReviveHologramRules.EMPHASIS_BLOCK, "yellow emphasis glyph is a filled square");
        final String row = ReviveHologramRules.emphasisRow();
        eq(15, row.length(), "emphasis row has 15 glyphs");
        eq("■".repeat(15), row, "emphasis row repeats the square glyph exactly");
        eq("蹲下以救援", ReviveHologramRules.PROMPT_ZH, "exact requested Chinese prompt");
        eq("HOLD SNEAK TO REVIVE!", ReviveHologramRules.PROMPT_EN,
                "English prompt matches the reference screenshot");
        eq("蹲下以救援", ReviveHologramRules.prompt("zh_CN"), "zh_CN selects Chinese prompt");
        eq("HOLD SNEAK TO REVIVE!", ReviveHologramRules.prompt("en_US"),
                "en_US selects English prompt");

        final List<ReviveHologramRules.Line> zh = ReviveHologramRules.lines("zh", 7400L);
        eq(4, zh.size(), "four centered lines");
        eq(row, zh.get(0).text(), "line 1 is emphasis row");
        eq(ReviveHologramRules.LineColor.YELLOW, zh.get(0).color(), "line 1 is yellow");
        eq("蹲下以救援", zh.get(1).text(), "line 2 is Chinese prompt");
        eq(ReviveHologramRules.LineColor.YELLOW, zh.get(1).color(), "line 2 is yellow");
        eq(row, zh.get(2).text(), "line 3 is emphasis row");
        eq(ReviveHologramRules.LineColor.YELLOW, zh.get(2).color(), "line 3 is yellow");
        eq("7.4s", zh.get(3).text(), "line 4 is remaining seconds");
        eq(ReviveHologramRules.LineColor.RED, zh.get(3).color(), "line 4 is red");

        eq(row + "\n蹲下以救援\n" + row + "\n7.4s",
                ReviveHologramRules.plainText("zh", 7400L), "plain four-line Chinese text");
        eq(row + "\nHOLD SNEAK TO REVIVE!\n" + row + "\n25.0s",
                ReviveHologramRules.plainText("en", 25000L), "plain four-line English text");
    }

    private static void testCountdownFormatting() {
        eq("25.0s", ReviveHologramRules.formatRemainingSeconds(25000L), "window start 25.0s");
        eq("7.4s", ReviveHologramRules.formatRemainingSeconds(7400L), "reference 7.4s");
        eq("0.8s", ReviveHologramRules.formatRemainingSeconds(800L), "one decimal");
        eq("0.5s", ReviveHologramRules.formatRemainingSeconds(500L), "half second");
        eq("0.0s", ReviveHologramRules.formatRemainingSeconds(0L), "zero clamped");
        eq("0.0s", ReviveHologramRules.formatRemainingSeconds(-250L), "negative clamped");
    }

    private static void testAdventureComponent() {
        final String row = ReviveHologramRules.emphasisRow();
        final Component zh = ReviveService.reviveHologramText("zh", 7400L);
        final String zhPlain = PlainTextComponentSerializer.plainText().serialize(zh);
        eq(row + "\n蹲下以救援\n" + row + "\n7.4s", zhPlain,
                "Adventure component renders exact Chinese four-line text");
        eq(7, zh.children().size(), "Adventure component has 4 lines + 3 newlines");
        eq(NamedTextColor.YELLOW, zh.children().get(0).color(), "Adventure row 1 yellow");
        eq(NamedTextColor.YELLOW, zh.children().get(2).color(), "Adventure prompt yellow");
        eq(NamedTextColor.YELLOW, zh.children().get(4).color(), "Adventure row 2 yellow");
        eq(NamedTextColor.RED, zh.children().get(6).color(), "Adventure timer red");
        for (final int index : new int[]{0, 2, 4, 6}) {
            eq(TextDecoration.State.FALSE,
                    zh.children().get(index).decoration(TextDecoration.ITALIC),
                    "Adventure text line " + index + " is explicitly upright");
        }
        final String enPlain = PlainTextComponentSerializer.plainText()
                .serialize(ReviveService.reviveHologramText("en", 25000L));
        eq(row + "\nHOLD SNEAK TO REVIVE!\n" + row + "\n25.0s", enPlain,
                "Adventure component renders exact English four-line text");
    }

    private static void testReviveServiceWiring() {
        final String rs = readSource(
                "src/main/java/io/github/zombiesaa/components/ReviveService.java");
        check(rs.contains("this.hologramKey = new NamespacedKey(host.plugin, \"m4_revive_holo\");"),
                "ReviveService declares persistent hologram PDC key");
        check(rs.contains("spawnHologram(player.getLocation().clone(), targetId, LocalizedText.lang(player), expiresAtTick, REVIVE_WINDOW_MILLIS);"),
                "onDown spawns the shared hologram using the downed player's language and 25s window");
        check(rs.contains("anchor.setY(ReviveHologramRules.anchorY(deathSpot.getY()));"),
                "hologram anchor uses the 2.0-block-above rule");
        check(rs.contains("t.setBillboard(Display.Billboard.CENTER);"),
                "hologram is center-billboarded");
        check(rs.contains("t.setAlignment(TextDisplay.TextAlignment.CENTER);"),
                "hologram lines are center-aligned");
        check(rs.contains("t.setSeeThrough(false);"), "hologram is not rendered through walls");
        check(rs.contains("t.setShadowed(true);"), "hologram text is shadowed");
        check(rs.contains("t.setDefaultBackground(false);"), "hologram uses no default background");
        check(rs.contains("t.setBackgroundColor(Color.fromARGB(0));"),
                "hologram background is fully transparent");
        check(rs.contains("t.setLineWidth(ReviveHologramRules.LINE_WIDTH);"),
                "hologram line width prevents wrapping");
        check(rs.contains("t.setGravity(false);") && rs.contains("t.setInvulnerable(true);")
                        && rs.contains("t.setSilent(true);"),
                "hologram is stationary, invulnerable and silent");
        check(rs.contains("t.getPersistentDataContainer().set(hologramKey, PersistentDataType.STRING, targetId.toString());"),
                "hologram carries the target tag for stale cleanup");
        check(rs.contains("result = result.append(Component.text(line.text(), color) .decoration(TextDecoration.ITALIC, false));"),
                "hologram builds upright Adventure text with per-line color");
        check(rs.contains("NamedTextColor.RED : NamedTextColor.YELLOW;"),
                "countdown maps to red and all other lines to yellow");

        final int tick = rs.indexOf("private void tickRevives() {");
        final int update = rs.indexOf("updateReviveHolograms(session, Bukkit.getCurrentTick());", tick);
        final int progressLoop = rs.indexOf("final Iterator<Map.Entry<UUID, ReviveProgress>> iterator", tick);
        check(tick >= 0 && update > tick && progressLoop > update,
                "tickRevives refreshes the corpse countdown every tick");
        check(rs.contains("final List<UUID> stale = new ArrayList<>();"),
                "tick refresh handles invalid entities without map-iteration mutation");
        check(rs.contains("if (countdown.equals(hologramLastCountdown.get(targetId))) { continue; }"),
                "tick refresh sends text only when the 0.1s countdown changes");
        check(rs.contains("hologram.text(reviveHologramText(lang, remainingMillis));"),
                "tick refresh writes the updated four-line countdown");
        check(rs.contains("final long remainingMillis = Math.max(0L, expiresAtTick - nowTick) * 50L;"),
                "countdown uses the tick-clock deadline and clamps at 0");
        check(rs.contains("final long expiresAtTick = Bukkit.getCurrentTick() + REVIVE_WINDOW_TICKS;"),
                "holo deadline is synchronized with the 500-tick expiry task");
        check(rs.contains("removeHologram(targetId); cancelProgressForTarget(targetId);"),
                "expired revive window removes hologram before DEAD handling");
        check(rs.contains("private void removeMarker(final UUID targetId) { removeHologram(targetId);"),
                "removeMarker also removes its hologram");
        check(rs.contains("removeAllHolograms(); clearAllReviveActionBars(); reviveProgress.clear();"),
                "leaving RUNNING removes revive holograms");
        check(rs.contains("if (pdc.has(markerKey, PersistentDataType.BYTE) || pdc.has(hologramKey, PersistentDataType.STRING)) { entity.remove(); }"),
                "stale-marker sweep removes orphaned holograms");
        check(rs.contains("removeAllHolograms(); downedMarkers.clear(); markerToDowned.clear();"),
                "session-end cleanup removes every hologram");

        check(rs.contains("m.setDescription(Component.empty());"),
                "corpse clears the Mannequin description so the old prompt cannot duplicate");
        check(!rs.contains("descriptionFor("),
                "old Mannequin revive/dead description helper is gone");
        check(!rs.contains("+ \" — 按住 SHIFT 救援\""),
                "old hold-Shift corpse label is removed");
    }
}
