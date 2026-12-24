package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Scoreboard-tag identity for the plugin's monsters (2026-12-22).
 *
 * <p>User decision: monsters must carry <b>no custom name at all</b>.
 * {@code CustomNameVisible=false} is not enough because the vanilla client
 * still draws a custom-named mob's name tag while that mob is the crosshair
 * target. Kill attribution / knock-down text therefore comes from vanilla
 * scoreboard tags, which can also be queried directly with {@code /tag} and
 * entity selectors such as {@code @e[tag=zombiesaa_kind_worm_zombie]}.</p>
 *
 * <p>Tag names use only {@code [a-z0-9_]}: they need no quoting in a vanilla
 * {@code /tag} command or selector. There are two kind dimensions:</p>
 * <ul>
 *   <li>{@code zombiesaa_kind_<id>} is the entity's actual {@link ZombieKind}
 *       (e.g. a split child is {@code zombiesaa_kind_earthworm});</li>
 *   <li>{@code zombiesaa_name_<id>} is the kind used as the damage-source
 *       display name. It normally matches the kind, except a split Earthworm
 *       keeps its parent's name: {@code zombiesaa_name_worm_zombie}.</li>
 * </ul>
 * <p>This class is pure JDK logic (no Bukkit types) so it is covered by the
 * dependency-free self tests; {@code ZombieManager} writes/reads the tags on
 * real entities.</p>
 */
public final class ZombieTags {
    /** Marker on every tracked enemy spawned by the plugin. */
    public static final String MONSTER = "zombiesaa_monster";
    /** Marker on the hidden, untracked zombie carrying a Chagluglu squid. */
    public static final String CARRIER = "zombiesaa_carrier";
    /** Prefix for the actual kind id. */
    public static final String KIND_PREFIX = "zombiesaa_kind_";
    /** Prefix for the kind name used by damage-source / knock-down attribution. */
    public static final String NAME_PREFIX = "zombiesaa_name_";
    /**
     * Prefix for a per-map profile override tag ({@code zombiesaa_profile_<appearanceId>}),
     * written only when a map's {@code zombie-skins} override resolved a custom
     * appearance for a spawn (P7 R7-02). AA spawns have no such override and
     * therefore never carry a profile tag.
     */
    public static final String PROFILE_PREFIX = "zombiesaa_profile_";

    private ZombieTags() {
    }

    /**
     * Kind used as the damage-source display name. A Worm Zombie's split
     * Earthworm keeps the parent's "Worm Zombie" name instead of its own
     * "Earthworm" kind name; the actual kind stays {@link ZombieKind#EARTHWORM}
     * in {@code zombiesaa_kind_earthworm}.
     */
    public static ZombieKind attributionKind(final ZombieKind kind) {
        if (kind == null) {
            return null;
        }
        return kind == ZombieKind.EARTHWORM ? ZombieKind.WORM_ZOMBIE : kind;
    }

    /** Tag for the actual kind id, e.g. {@code zombiesaa_kind_worm_zombie}. */
    public static String kindTag(final ZombieKind kind) {
        return kind == null ? null : KIND_PREFIX + kind.id();
    }

    /** Tag for a kind used as the damage-source name. */
    public static String nameTag(final ZombieKind kind) {
        return kind == null ? null : NAME_PREFIX + kind.id();
    }

    /**
     * All tags for a tracked monster spawn: the generic marker, the actual
     * kind, and the attribution-name kind. For an Earthworm this yields
     * {@code [zombiesaa_monster, zombiesaa_kind_earthworm,
     * zombiesaa_name_worm_zombie]}.
     */
    public static List<String> monsterTags(final ZombieKind kind) {
        return monsterTags(kind, null);
    }

    /**
     * Monster tags plus an optional map-profile tag when {@code profileId} is
     * non-blank (letters/digits/underscores normalised).
     */
    public static List<String> monsterTags(final ZombieKind kind, final String profileId) {
        if (kind == null) {
            return List.of();
        }
        final List<String> tags = new ArrayList<>(4);
        tags.add(MONSTER);
        tags.add(kindTag(kind));
        tags.add(nameTag(attributionKind(kind)));
        final String profileTag = profileTag(profileId);
        if (profileTag != null) {
            tags.add(profileTag);
        }
        return List.copyOf(tags);
    }

    /** Sanitised profile tag for a profile/appearance id, or null when blank/invalid. */
    public static String profileTag(final String profileId) {
        if (profileId == null) {
            return null;
        }
        final String normalized = profileId.trim().toLowerCase(java.util.Locale.ROOT)
                .replace('-', '_').replace(' ', '_');
        if (!normalized.matches("[a-z0-9_]+")) {
            return null;
        }
        return PROFILE_PREFIX + normalized;
    }

    /** Profile id encoded in {@code tags}, or null when the entity has no profile tag. */
    public static String profileIdFromTags(final Collection<String> tags) {
        if (tags == null) {
            return null;
        }
        for (final String tag : tags) {
            if (tag != null && tag.startsWith(PROFILE_PREFIX) && tag.length() > PROFILE_PREFIX.length()) {
                return tag.substring(PROFILE_PREFIX.length());
            }
        }
        return null;
    }

    /** All tags for the hidden Chagluglu carrier (not included in MONSTER). */
    public static List<String> carrierTags(final ZombieKind kind) {
        if (kind == null) {
            return List.of();
        }
        final List<String> tags = new ArrayList<>(3);
        tags.add(CARRIER);
        tags.add(kindTag(kind));
        tags.add(nameTag(attributionKind(kind)));
        return List.copyOf(tags);
    }

    /** Actual kind encoded by {@code zombiesaa_kind_<id>}, or null. */
    public static ZombieKind kindFromTags(final Collection<String> tags) {
        if (tags == null) {
            return null;
        }
        for (final String tag : tags) {
            if (tag == null || !tag.startsWith(KIND_PREFIX)) {
                continue;
            }
            final ZombieKind kind = ZombieKind.byId(tag.substring(KIND_PREFIX.length()));
            if (kind != null) {
                return kind;
            }
        }
        return null;
    }

    /**
     * Kind encoded by {@code zombiesaa_name_<id>} (the attribution name), or
     * null. Falls back to the actual-kind tag when no name tag is present.
     */
    public static ZombieKind displayKindFromTags(final Collection<String> tags) {
        if (tags == null) {
            return null;
        }
        for (final String tag : tags) {
            if (tag == null || !tag.startsWith(NAME_PREFIX)) {
                continue;
            }
            final ZombieKind kind = ZombieKind.byId(tag.substring(NAME_PREFIX.length()));
            if (kind != null) {
                return kind;
            }
        }
        return kindFromTags(tags);
    }
}
