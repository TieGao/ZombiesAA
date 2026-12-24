package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import io.github.zombiesaa.core.session.GameIntroText;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Static-only compatibility shim for the former monster-layer superclass.
 *
 * <p>R4-03e final chain cut: {@code GameManager} now derives from
 * {@code RuntimeSupport} directly; this class is no longer its parent and is
 * not part of any runtime chain. The remaining instance glue that used to live
 * here (the ten operations references, shared round/spawn state and tasks, the
 * nested operations interfaces, the one-time installers and the old-name
 * delegators) was merged into {@code GameManager}, which is the one live host
 * of the ten focused {@code runtime.zombie} services. No state was copied.</p>
 *
 * <p>Only the static helper API (used by {@code RuntimeSelfTest}) and the
 * shared constants used by the services remain. Nothing here is mutable, no
 * instance API exists, and the constructor is private.</p>
 */
public final class ZombieManager {

    private ZombieManager() {
    }

    // --------------------------- Giant / Iron Golem street chasers (2026-12-20 15:5x)
    /** Centre distance (blocks) within which a Giant / Iron Golem acquires the nearest living participant. */
    public static final double HEAVY_CHASE_RANGE = 64.0;

    // ---------------------- task-22 Iron Golem authoritative melee (user 2026-12-21)
    /** Iron Golem Follow Range (user): 16.0 blocks. */
    public static final double IRON_GOLEM_FOLLOW_RANGE = 16.0;

    /**
     * A Blaze keeps its break-board-and-exit state while it is anywhere on the
     * exterior side of a known window. The search radius is intentionally
     * generous so a knockback/random drift cannot make it "lose" the window and
     * fall into the ordinary player-chase branch before it has walked inside.
     */
    public static final double BLAZE_WINDOW_EXIT_SEARCH_RADIUS = 64.0;

    // ---------------------------------------------------------- M5 UFO airdrop
    // Task-39 (2026-12-21): from round 10 onward the central UFO opens every
    // round; wave0 ordinary monsters airdrop using the existing wave counts,
    // Sentinel is always UFO-only, ordinary drops are tagged ufo_drop + fall-
    // immune, Sentinel uses Slow Falling, and all state is cleared on landing.
    /** First round that uses the central UFO: R10 (task-39; single source {@link UfoDropRules#FROM_ROUND}). */
    protected static final int UFO_FROM_ROUND = UfoDropRules.FROM_ROUND;

    /** Literal temporary scoreboard tag on every UFO-dropped zombie (task-39 confirmed). */
    public static final String UFO_DROP_TAG = "ufo_drop";

    /**
     * Plain chat line for a Mega king spawn in the given client language
     * ({@link GameIntroText#languageFor} / {@code EN} / {@code ZH}), or
     * {@code null} for every other kind — split children and ordinary blobs
     * never announce. English: {@code The Mega Blob has spawned!} /
     * {@code The Mega Magma has spawned!}; Chinese: {@code 超级史莱姆已生成！} /
     * {@code 超级岩浆怪已生成！}.
     */
    public static String megaSpawnMessage(final ZombieKind kind, final String language) {
        if (kind == ZombieKind.MEGA_BLOB) {
            return GameIntroText.isChinese(language) ? "超级史莱姆已生成！" : "The Mega Blob has spawned!";
        }
        if (kind == ZombieKind.MEGA_MAGMA) {
            return GameIntroText.isChinese(language) ? "超级岩浆怪已生成！" : "The Mega Magma has spawned!";
        }
        return null;
    }

    /**
     * Chat colour for {@link #megaSpawnMessage}: GOLD for Mega Blob, RED for
     * Mega Magma (boss warning); {@code null} for every other kind.
     */
    public static NamedTextColor megaSpawnColor(final ZombieKind kind) {
        if (kind == ZombieKind.MEGA_BLOB) {
            return NamedTextColor.GOLD;
        }
        if (kind == ZombieKind.MEGA_MAGMA) {
            return NamedTextColor.RED;
        }
        return null;
    }

    /**
     * Giant-family kind (gold/iron/diamond + R61+ dedicated rainbow giant):
     * every Giant uses the same configured fixed spawn points and 9 s warning.
     */
    public static boolean isGiantKind(final ZombieKind kind) {
        return kind == ZombieKind.GIANT || kind == ZombieKind.GIANT_IRON
                || kind == ZombieKind.GIANT_DIAMOND || kind == ZombieKind.RAINBOW_GIANT;
    }

    /**
     * Kinds that spawn on the open street points instead of the windows.
     * 2026-12-20 11:1x user feedback: "ghast和giant是固定点位刷 golem，slime
     * 这些的只会刷街道" — giants, ghasts, Iron Golems and every cube mob
     * (Slime/Magma Blob, Mega Blob/Mega Magma) never spawn inside a window.
     */
    public static boolean isStreetSpawnKind(final ZombieKind kind) {
        return isGiantKind(kind) || kind == ZombieKind.IRON_GOLEM || isCubeKind(kind);
    }

    // ---------------------------------------------------------- cube safety

    /** The four cube-mob kinds (all use the Slime/MagmaCube block-footprint checks). */
    public static boolean isCubeKind(final ZombieKind kind) {
        return CubeGroundRules.isCubeKind(kind);
    }

    /** The two gigantic cube kings (12-block body; cannot fit at a window). */
    public static boolean isLargeCube(final ZombieKind kind) {
        return kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA;
    }
}
