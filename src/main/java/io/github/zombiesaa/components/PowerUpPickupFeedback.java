package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.PowerUpType;

import io.github.zombiesaa.core.session.TextNames;

/**
 * Pure-JDK pickup-feedback table for a power-up (2026-12-21 20:3x user ruling:
 * "捡东西应当有一个子标题 展示你捡到了啥", plus the follow-up per-type pickup
 * sound list; 2026-12-23 user ruling: the pickup title is visible to everyone
 * and is just the power-up's name in its theme colour; same-day follow-up: show
 * it in the subtitle slot and keep it on screen for 4 s).
 *
 * <p>This is the single source of truth for the two pieces of presentation
 * shown on the shared pickup path
 * ({@code PowerUpService.applyPowerUp}): the per-type pickup <b>sound</b> (for
 * the picker) and the bilingual pickup <b>title</b> (for every online session
 * player). It deliberately references no Bukkit
 * or Adventure types, so it is asserted by the dependency-free
 * {@code M4ComponentSelfTest} (run via {@code scripts/test-m4.ps1}) without the
 * Paper API on the classpath; {@code PowerUpService} maps the pure
 * {@code soundKey}/{@code category} strings to the real Bukkit
 * {@code Sound}/{@code SoundCategory} constants.</p>
 *
 * <p>Sound values (volume is always 1.0; the user only varied pitch/category):</p>
 * <ul>
 *   <li><b>Insta Kill</b>: {@code ENTITY_ZOMBIE_HORSE_DEATH}, HOSTILE, pitch {@value #INSTA_KILL_PITCH}
 *       (Bukkit clamps a {@code playSound} pitch to [0.5, 2.0], so the stored
 *       {@code 0.0f} constant is played as ~0.5 by the server — kept as 0.0 to
 *       mirror the user's exact command);</li>
 *   <li><b>Max Ammo</b>: {@code ENTITY_WOLF_SHAKE}, NEUTRAL, pitch 1.7;</li>
 *   <li><b>Double Gold</b>: {@code ENTITY_HORSE_ARMOR}, NEUTRAL, pitch 0.5;</li>
 *   <li><b>Carpenter</b>: {@code BLOCK_ANVIL_USE}, NEUTRAL, pitch 0.5;</li>
 *   <li><b>Shopping Spree</b>: {@code ENTITY_HORSE_ARMOR}, NEUTRAL, pitch 0.5;</li>
 *   <li><b>Bonus Gold</b>: not in the user's pickup-sound list — the existing
 *       {@code ENTITY_PLAYER_LEVELUP} PLAYERS 1.0/1.0 chime is kept.</li>
 * </ul>
 */
public final class PowerUpPickupFeedback {
    /** User-specified Insta Kill pickup pitch; Bukkit clamps the effective pitch to 0.5. */
    public static final float INSTA_KILL_PITCH = 0.0f;
    /** Pickup title fade-in (ms) — task-41 spec. */
    public static final long TITLE_FADE_IN_MILLIS = 250L;
    /** Pickup title stay (ms) — 2026-12-23 user ruling: 持续 4s. */
    public static final long TITLE_STAY_MILLIS = 4_000L;
    /** Pickup title fade-out (ms) — task-41 spec. */
    public static final long TITLE_FADE_OUT_MILLIS = 250L;

    /**
     * Pure description of one power-up's pickup cue. {@code soundKey} is the
     * exact Bukkit {@code Sound} enum constant name and {@code category} the
     * exact {@code SoundCategory} name, so {@code PowerUpService} can resolve
     * them without duplicating the numbers here.
     */
    public record Feedback(String soundKey, String category, float volume, float pitch) {
    }

    private PowerUpPickupFeedback() {
    }

    /**
     * Pickup sound for {@code type}, or {@code null} when {@code type} is null.
     * Every defined power-up has a cue (Bonus Gold keeps the historical
     * level-up chime because the user's follow-up list named only five).
     */
    public static Feedback soundFor(final PowerUpType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case INSTA_KILL -> new Feedback("ENTITY_ZOMBIE_HORSE_DEATH", "HOSTILE", 1.0f, INSTA_KILL_PITCH);
            case MAX_AMMO -> new Feedback("ENTITY_WOLF_SHAKE", "NEUTRAL", 1.0f, 1.7f);
            case DOUBLE_GOLD -> new Feedback("ENTITY_HORSE_ARMOR", "NEUTRAL", 1.0f, 0.5f);
            case CARPENTER -> new Feedback("BLOCK_ANVIL_USE", "NEUTRAL", 1.0f, 0.5f);
            case SHOPPING_SPREE -> new Feedback("ENTITY_HORSE_ARMOR", "NEUTRAL", 1.0f, 0.5f);
            case BONUS_GOLD -> new Feedback("ENTITY_PLAYER_LEVELUP", "PLAYERS", 1.0f, 1.0f);
        };
    }

    /**
     * Pickup banner text in {@code lang}: the power-up's localised name itself
     * (no {@code "Picked up "} / {@code "捡到了 "} prefix), as ruled by the user
     * on 2026-12-23. The caller colours it with the power-up's theme colour and
     * renders it in the subtitle slot.
     */
    public static String title(final PowerUpType type, final String lang) {
        if (type == null) {
            return "";
        }
        return TextNames.powerUp(type, lang);
    }
}
