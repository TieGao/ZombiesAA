package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import io.github.zombiesaa.core.session.TextNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Pure-JDK tests for the 2026-12-22 "no monster name tags, use scoreboard tags
 * for damage-source attribution" switch.
 *
 * <p>Covers the tag naming / parsing rules for every {@link ZombieKind} and a
 * source audit that the real spawn path writes those tags, removes custom
 * names instead of only setting CustomNameVisible=false, keeps the Dinnerbone
 * name only for the upside-down Ghast (hidden by a NEVER-name-tag team), and
 * resolves killerDisplayName() from the tags first. Prints
 * {@code ZOMBIE_TAGS_SELFTEST_PASS=<n>}.</p>
 */
public final class ZombieTagsSelfTest {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern SELECTOR_FRIENDLY = Pattern.compile("[a-z0-9_]+");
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
        eq(null, ZombieTags.attributionKind(null), "null attribution kind");
        eq(null, ZombieTags.kindTag(null), "null kind tag");
        eq(null, ZombieTags.nameTag(null), "null name tag");
        eq(null, ZombieTags.kindFromTags(null), "null kind parse");
        eq(null, ZombieTags.displayKindFromTags(null), "null display parse");
        check(ZombieTags.monsterTags(null).isEmpty(), "null monster tags empty");
        check(ZombieTags.carrierTags(null).isEmpty(), "null carrier tags empty");

        final List<String> allTags = new ArrayList<>();
        for (final ZombieKind kind : ZombieKind.values()) {
            final ZombieKind display = ZombieTags.attributionKind(kind);
            final List<String> tags = ZombieTags.monsterTags(kind);
            eq(List.of(ZombieTags.MONSTER, ZombieTags.kindTag(kind), ZombieTags.nameTag(display)),
                    tags, kind.id() + " monster tag list");
            eq(kind, ZombieTags.kindFromTags(tags), kind.id() + " actual kind round-trip");
            eq(display, ZombieTags.displayKindFromTags(tags), kind.id() + " attribution rename round-trip");
            check(tags.contains(ZombieTags.kindTag(kind)),
                    kind.id() + " has its kind tag for /tag selectors");

            final List<String> carry = ZombieTags.carrierTags(kind);
            eq(List.of(ZombieTags.CARRIER, ZombieTags.kindTag(kind), ZombieTags.nameTag(display)),
                    carry, kind.id() + " carrier tag list");
            eq(kind, ZombieTags.kindFromTags(carry), kind.id() + " carrier actual kind");
            eq(display, ZombieTags.displayKindFromTags(carry), kind.id() + " carrier attribution kind");
            check(!carry.contains(ZombieTags.MONSTER),
                    kind.id() + " carrier is not included in the tracked-monster selector");

            allTags.addAll(tags);
            allTags.addAll(carry);
            eq(ZombieTags.nameTag(kind), ZombieTags.NAME_PREFIX + kind.id(),
                    kind.id() + " name prefix uses stable id");
        }

        // 2026-12-22 explicit user rule: Worm Zombie's split Earthworm keeps "Worm Zombie".
        final List<String> wormChild = ZombieTags.monsterTags(ZombieKind.EARTHWORM);
        eq(List.of("zombiesaa_monster", "zombiesaa_kind_earthworm", "zombiesaa_name_worm_zombie"),
                wormChild, "split earthworm tag triple");
        eq(ZombieKind.EARTHWORM, ZombieTags.kindFromTags(wormChild), "earthworm actual kind remains EARTHWORM");
        eq(ZombieKind.WORM_ZOMBIE, ZombieTags.displayKindFromTags(wormChild),
                "earthworm attribution is Worm Zombie");
        eq("Worm Zombie", ZombieKind.WORM_ZOMBIE.displayName(), "canonical English attribution name");
        eq("蠕虫僵尸", TextNames.zombie(ZombieKind.WORM_ZOMBIE, "zh"),
                "Chinese attribution name after ReviveService localisation");
        eq("小蠕虫（召唤物）", TextNames.zombie(ZombieKind.EARTHWORM, "zh"),
                "EARTHWORM kind's own display name is intentionally not renamed globally");

        // Parsing must be tolerant of unrelated / malformed tags and prefer the name tag.
        eq(null, ZombieTags.kindFromTags(List.of()), "empty tags");
        eq(null, ZombieTags.kindFromTags(List.of("zombiesaa_monster", "zombiesaa_kind_nonsense", "other")),
                "unknown kind tag ignored");
        eq(ZombieKind.EARTHWORM, ZombieTags.displayKindFromTags(List.of("zombiesaa_kind_earthworm")),
                "display kind falls back to actual kind when name tag is absent");
        eq(ZombieKind.WORM_ZOMBIE, ZombieTags.displayKindFromTags(
                        List.of("zombiesaa_kind_earthworm", "zombiesaa_name_worm_zombie")),
                "name tag wins over kind tag");
        eq(ZombieKind.WORM_ZOMBIE, ZombieTags.displayKindFromTags(
                        List.of("zombiesaa_name_worm_zombie", "zombiesaa_kind_earthworm")),
                "name tag wins regardless of order");
        eq(ZombieKind.GHAST, ZombieTags.displayKindFromTags(List.of("zombiesaa_kind_ghast")),
                "ghast can be found by kind tag");

        for (final String tag : allTags) {
            check(SELECTOR_FRIENDLY.matcher(tag).matches(),
                    "tag is usable directly in /tag and selectors without quoting: " + tag);
            check(tag.startsWith("zombiesaa_"), "tag is namespaced: " + tag);
        }

        // Source wiring audit: the runtime spawn / carrier / attributions must stay connected.
        final String zm = readSource(
                "src/main/java/io/github/zombiesaa/zombie/ZombieManager.java");
        final String spawn = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieSpawnService.java");
        final String life = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieLifecycleService.java");
        final String carrier = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieCarrierService.java");
        final String hidden = readSource(
                "src/main/java/io/github/zombiesaa/zombie/HiddenNameTagTeams.java");
        final String hud = readSource(
                "src/main/java/io/github/zombiesaa/runtime/hud/PlayerHud.java");
        check(spawn.contains("living.customName(null); living.setCustomNameVisible(false);"),
                "spawn removes the custom name entirely (CustomNameVisible=false alone is not enough)");
        check(!spawn.contains("TextNames.zombie(kind, nearestParticipantLanguage(living.getLocation()))")
                        && !zm.contains("TextNames.zombie(kind, nearestParticipantLanguage(living.getLocation()))")
                        && !life.contains("TextNames.zombie(kind, nearestParticipantLanguage(living.getLocation()))"),
                "old localized red spawn name is gone");
        check(spawn.contains("for (final String tag : ZombieTags.monsterTags(kind, profileId)) { living.addScoreboardTag(tag); }"),
                "every tracked spawn writes its scoreboard tags (including any DE profile tag)");
        check(carrier.contains("carrier.customName(null); carrier.setCustomNameVisible(false);"),
                "hidden Chagluglu carrier has no custom name either");
        check(carrier.contains("for (final String tag : ZombieTags.carrierTags(kind)) { carrier.addScoreboardTag(tag); }"),
                "hidden carrier gets its own attribution tags");
        check(spawn.contains("ghast.customName(Component.text(\"Dinnerbone\")); ghast.setCustomNameVisible(false); "
                        + "ZombieFxService.hideFloatingNameTag(ghast);"),
                "only the Ghast keeps Dinnerbone for the vanilla upside-down renderer and hides it via team");
        check(spawn.indexOf("customName(Component") == spawn.lastIndexOf("customName(Component")
                        && spawn.indexOf("customName(Component") >= 0
                        && !zm.contains("customName(Component") && !life.contains("customName(Component")
                        && !carrier.contains("customName(Component"),
                "Ghast Dinnerbone is the sole Component customName left in ZombieManager/Spawn/Lifecycle/Carrier");
        check(hidden.contains("team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);"),
                "Ghast name-tag-hiding team uses NameTagVisibility.NEVER");
        check(hidden.contains("for (final Player player : Bukkit.getOnlinePlayers()) { applyTo(player.getScoreboard()); }"),
                "hide applies the team to every online player's active per-player HUD board");
        check(hidden.contains("private static final Set<String> HIDDEN_ENTRIES = new LinkedHashSet<>();")
                        && hidden.contains("for (final String entry : HIDDEN_ENTRIES) { team.addEntry(entry); }"),
                "new per-player boards receive all live hidden Ghast entries");
        check(hud.contains("HiddenNameTagTeams.applyTo(this.board);"),
                "PlayerHud installs the hidden-name team on every newly created private board");
        check(life.contains("final ZombieKind taggedDisplayKind = "
                        + "ZombieTags.displayKindFromTags(entity.getScoreboardTags());"),
                "killerDisplayName resolves attribution from scoreboard tags first");
        check(life.contains("return ZombieTags.attributionKind(tracked.kind()).displayName();"),
                "untagged tracked fallback uses the Earthworm -> Worm Zombie attribution mapping");
        check(life.contains("releaseFloatingNameTag(event.getEntity());"),
                "a dying mob's hidden-name-tag team entry is released");
        check(life.contains("releaseFloatingNameTag(tracked.entity());"),
                "clearZombies releases hidden-name-tag team entries");

        System.out.println("ZOMBIE_TAGS_SELFTEST_PASS=" + passed);
    }
}
