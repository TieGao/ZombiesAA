package io.github.zombiesaa.zombie;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The thirteen player-head textures confirmed in
 * {@code docs/AA僵尸实体与头颅方案表.md} (2026-12-19, updated 15:04). Hypixel Zombies has no
 * server resource pack: a zombie's "skin" is a vanilla mob body plus a vanilla
 * player head whose profile carries one of these textures.
 *
 * <p>Each entry stores the exact base64 {@code textures} property value (the
 * decoded JSON points at {@code textures.minecraft.net/texture/<hash>}) and,
 * where the source gave one, the head owner's UUID. The head item is a
 * {@link Material#PLAYER_HEAD} whose Paper {@link PlayerProfile} has the
 * {@code textures} property set directly, so no network lookup is needed.</p>
 */
public enum ZombieHead {
    EYE_OF_ENDER("Eye of Ender",
            "36122cdc-6c97-4b97-990a-ef4df57db922",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGFhOGZjOGRlNjQxN2I0OGQ0OGM4MGI0NDNjZjUzMjZlM2Q5ZGE0ZGJlOWIyNWZjZDQ5NTQ5ZDk2MTY4ZmMwIn19fQ=="),
    EYE("Eye",
            "681e626c-f0e3-4a48-a675-912d9bc95eda",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTdkYjE5MjNkMDNjNGVmNGU5ZjZlODcyYzVhNmFkMjU3OGIxYWZmMmIyODFmYmMzZmZhNzQ2NmM4MjVmYjkifX19"),
    GREEN_ALIEN_PLUSHIE("Green Alien Plushie",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzQ5NWFmM2U4ZDliYjRhOTI3Mjg4M2MzOWFkYjgxODllODE2NjQ1Yzg1ZGIzZDVkOGFkZGM3YjU2OTUzYmEzNyJ9fX0="),
    SANDWORM("Sandworm",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjIzMjM4M2Q0NmE1NWIzZmEzOGEzMjE0YmVhOWU5NmI2Mzc3ZjM5ZWYwNjYxM2IwZDgxYWIzYTg2YzUwYzg2OSJ9fX0="),
    ASTRONAUT_HELMET("Astronaut Helmet",
            "7c066556-e0bd-4006-a424-707d7436ebeb",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTVlYzY1NzU0ODRiMzQ5Yjc0MjgzMWVlNTVkNTNiNzVkYjJhMTNhZjY0MjVjOGQ1NWYyNmY4YWFlZDg3ZTQifX19"),
    SPACE_CORE("Space Core",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzkyOWRkOGFhMzkzNjVhMzVhNjgyM2JiN2M3NzY2Mzc0ZGI2YjgwNzUyYTY4MTkxMTY4NjU2NDhiZDFmNGYifX19"),
    SCARY_CLOWN("Scary Clown",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODZkYmMxZGViYzU3NDM4YTVkZTRiYTkxNTE1MTM4MmFiYzNkOGYxMzE4ZTJhMzVlNzhkZmIzMGYwNGJjNDY3In19fQ=="),
    GUARDIAN("Guardian",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjIxMDI1NDM0MDQ1YmRhNzAyNWIzZTUxNGIzMTZhNGI3NzBjNmZhYTRiYTlhZGI0YmUzODA5NTI2ZGI3N2Y5ZCJ9fX0="),
    BOB_OMB("Bob-Omb",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZjU3Y2JmYTg2NTVhYzlhYzBlNzM4NDliYjk3ZDhhZWMwZWYzM2M0ZGRkNDMyOWMwNTg3Mzg1ZTRiNGJhMTBmOCJ9fX0="),
    FIRE_GOLEM("Fire Golem",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOGJjYjFkZGZjOGRhODUyZDNmMjU4ZmNiODg1ZjJjYjVlNGIyNmE3ZWJjZmJkMGIzM2VjMTM3N2EyMzVmM2E0NSJ9fX0="),
    SHELDON_J_PLANKTON("Sheldon J. Plankton",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODgzMTYyZWQxNTI2YjJmNjIzNDdlZmI0Mzc0OGRkNGQ4NmRlYzhiYWE2ZWZhOTg2ODc4ZTg3ZDJlMmM2In19fQ=="),
    SURTUR("Surtur",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzZiZWQwZWU0MTI3N2NhZjFjNDQyOGQ3MDM5N2M3M2JhZGI1MmNjYjIyMzUyMWVjY2FmM2E5OWM1OTllOWQ5In19fQ=="),
    /*** Sentinel head from the 2026-12-19 16:0x tofix list: texture hash
     * e17a55825b285aed25a653edf25b0ad5d6c5816f0ae16bf4aafd3c1a71ccb9 ("待反查").
     * Invisible zombie body + this head = only the head is visible (Bad Blood
     * invisible-zombie look). */
    SENTINEL("Sentinel",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTE3YTU1ODI1YjI4NWFlZDI1YTY1M2VkZjI1YjBhZDVkNmM1ODE2ZjBhZTE2YmY0YWFmZDNjMWE3MWNjYjkifX19"),
    /** Bad Blood Herobrine head (minecraft-heads #319). */
    HEROBRINE("Herobrine",
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOThiN2NhM2M3ZDMxNGE2MWFiZWQ4ZmMxOGQ3OTdmYzMwYjZlZmM4NDQ1NDI1YzRlMjUwOTk3ZTUyZTZjYiJ9fX0=");

    private final String displayName;
    private final UUID ownerId;
    private final String textureValue;

    ZombieHead(final String displayName, final String ownerId, final String textureValue) {
        this.displayName = displayName;
        this.ownerId = ownerId == null ? null : UUID.fromString(ownerId);
        this.textureValue = textureValue;
    }

    public String displayName() {
        return displayName;
    }

    /** The raw base64 {@code textures} profile property value from the table. */
    public String textureValue() {
        return textureValue;
    }

    /** Owner UUID from the source, or a stable synthetic UUID for the minecraft-heads entries. */
    public UUID ownerId() {
        return ownerId != null ? ownerId : UUID.nameUUIDFromBytes(("zombiesaa:head:" + name()).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Builds one tagged player-head item carrying this texture. The profile is
     * built locally (no network lookup): {@code textures} is set as a profile
     * property exactly as the {@code /setblock} commands in
     * {@code heads/aa_zombie_heads.mcfunction} do.
     */
    public ItemStack createItem() {
        final ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        final SkullMeta meta = (SkullMeta) item.getItemMeta();
        if (meta != null) {
            final PlayerProfile profile = Bukkit.createProfile(ownerId(), "zombiesaa_head");
            profile.setProperty(new ProfileProperty("textures", textureValue));
            meta.setPlayerProfile(profile);
            meta.displayName(Component.text(displayName, NamedTextColor.YELLOW));
            item.setItemMeta(meta);
        }
        return item;
    }
}
