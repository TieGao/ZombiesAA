package io.github.zombiesaa.core.content;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * AA power-ups. Durations and effects follow HANDOFF §4.1 / the armor-perk
 * table: Insta Kill 10s, Max Ammo instant, Double Gold 30s, Shopping Spree
 * 20s, Carpenter instant, Bonus Gold instant once per game.
 *
 * <p>Theme colours and the all-caps drop label follow
 * {@code 07_图片资料/原版默认UI/Power-up拾取标题横幅样式.md} §1: Insta Kill
 * red {@code &c}, Max Ammo / Carpenter blue {@code &9}, Double Gold / Bonus
 * Gold gold {@code &6}, Shopping Spree dark purple {@code &5}. Kept as legacy
 * colour codes here (not Adventure colours) so the enum stays pure JDK and the
 * M4 logic self-tests can load it without the Paper API on the classpath.
 *
 * <p>Hover-display item models (2026-12-20 "power-up 掉落物造型还原"): Double Gold =
 * sunflower, Max Ammo = arrow, Bonus Gold = gold block, Shopping Spree = ender
 * chest, Carpenter / Insta Kill = textured player heads. Only the pure-JDK
 * model kind and head metadata (name/hash/base64) live here; PowerUpService
 * maps them to the Bukkit {@code ItemStack} shown by the power-up's
 * {@code ItemDisplay} (and to {@code SkullMeta} for the heads).</p>
 *
 * <p><b>2026-12-20 02:40 head-texture correction:</b> the user's WorldTools
 * captures ({@code out/_user_zips/car_heads_entities.json} and
 * {@code insta_kill_heads_entities.json}) show the real power-up heads. The
 * earlier guesses from {@code out/_web/heads.csv} (Lumberjack
 * {@code f209d141…}, Glowing Skull {@code e18f2127…}) are obsolete; the hashes
 * below are the captured {@code textures} property values. See
 * {@code verify/2026-12-19_powerup_drop_styles.md}.</p>
 */
public enum PowerUpType {
    INSTA_KILL("insta_kill", "Insta Kill", 10_000L, false, 'c',
            DropModel.PLAYER_HEAD, "Insta Kill",
            "b9628d9b3d76827f433c833ea9d951b4b87a5fa78a7b87e5e2bbbe4de3166d3"),
    MAX_AMMO("max_ammo", "Max Ammo", 0L, false, '9', DropModel.ARROW, null, null),
    DOUBLE_GOLD("double_gold", "Double Gold", 30_000L, false, '6', DropModel.SUNFLOWER, null, null),
    SHOPPING_SPREE("shopping_spree", "Shopping Spree", 20_000L, false, '5', DropModel.ENDER_CHEST, null, null),
    CARPENTER("carpenter", "Carpenter", 0L, false, '9', DropModel.PLAYER_HEAD, "Carpenter",
            "862dea35e1d345416e8139777563c3b6b04073bab952531154da6834d7cf5aa"),
    BONUS_GOLD("bonus_gold", "Bonus Gold", 0L, true, '6', DropModel.GOLD_BLOCK, null, null);

    /** Item model of the ground drop; PowerUpService maps each value to one Bukkit Material. */
    public enum DropModel {
        SUNFLOWER, ARROW, GOLD_BLOCK, ENDER_CHEST, PLAYER_HEAD
    }

    private final String id;
    private final String displayName;
    private final long durationMillis;
    private final boolean oncePerGame;
    /** Legacy {@code &} colour code of the drop title / bold chat accent (§1). */
    private final char themedColorCode;
    private final DropModel dropModel;
    /**
     * Internal label of the head texture (the in-game power-up label from the
     * WorldTools capture: "Insta Kill" / "Carpenter"); null for non-head models.
     * Not shown to players — the drop title comes from {@link #allCapsTitle()}.
     */
    private final String headName;
    /** textures.minecraft.net hash of the head texture; null for non-head models. */
    private final String headHash;
    /** Base64 {@code textures} profile property derived from {@link #headHash}; null for non-heads. */
    private final String headTextureBase64;

    PowerUpType(final String id, final String displayName, final long durationMillis,
                final boolean oncePerGame, final char themedColorCode,
                final DropModel dropModel, final String headName, final String headHash) {
        this.id = id;
        this.displayName = displayName;
        this.durationMillis = durationMillis;
        this.oncePerGame = oncePerGame;
        this.themedColorCode = themedColorCode;
        this.dropModel = dropModel;
        this.headName = headName;
        this.headHash = headHash;
        this.headTextureBase64 = headHash == null ? null : headTextureValue(headHash);
    }

    /**
     * Builds the Base64 {@code textures} profile value exactly as documented for
     * local skull profiles (no network lookup):
     * {@code Base64({"textures":{"SKIN":{"url":"http://textures.minecraft.net/texture/<hash>"}}})}.
     */
    private static String headTextureValue(final String hash) {
        final String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/"
                + hash + "\"}}}";
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getDurationMillis() {
        return durationMillis;
    }

    public boolean isTimed() {
        return durationMillis > 0L;
    }

    public boolean isOncePerGame() {
        return oncePerGame;
    }

    /**
     * Legacy colour code (without {@code &}) of this power-up's theme colour:
     * {@code c} red #{@code FF5555}, {@code 9} blue #{@code 5555FF},
     * {@code 6} gold #{@code FFAA00}, {@code 5} dark purple #{@code AA00AA}.
     */
    public char themedColorCode() {
        return themedColorCode;
    }

    /** Original ground-label title: the display name in ALL CAPS, no suffix or punctuation. */
    public String allCapsTitle() {
        return displayName.toUpperCase(Locale.ROOT);
    }

    /** Item model shown by the hovering {@code ItemDisplay} (2026-12-20 model restoration). */
    public DropModel dropModel() {
        return dropModel;
    }

    public boolean usesHeadTexture() {
        return dropModel == DropModel.PLAYER_HEAD;
    }

    /** Source head name from {@code out/_web/heads.csv} (null unless this type is a player head). */
    public String headName() {
        return headName;
    }

    /** Texture hash from {@code out/_web/heads.csv} (null unless this type is a player head). */
    public String headHash() {
        return headHash;
    }

    /** Base64 {@code textures} profile property value (null unless this type is a player head). */
    public String headTextureBase64() {
        return headTextureBase64;
    }

    public static PowerUpType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final PowerUpType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
