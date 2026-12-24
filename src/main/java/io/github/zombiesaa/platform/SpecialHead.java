package io.github.zombiesaa.platform;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.UUID;

/**
 * The two custom player-head items supplied by the user on 2026-12-24,
 * transcribed verbatim from the two {@code /give} commands:
 *
 * <ul>
 *   <li>{@link #REFILL_AMMO} — the floating icon above every Ammo Refill
 *       ({@code ammo_refill}) component, replacing the vanilla arrow. The Max
 *       Ammo power-up keeps its own arrow drop and is not affected.</li>
 *   <li>{@link #COFFEE_TNT} — the Clown zombie's main-hand item and the item
 *       thrown by its juggling attack, replacing the vanilla TNT item. It
 *       carries the supplied non-italic {@code custom_name} {@code "dummy"}.</li>
 * </ul>
 *
 * <p>Both profiles are built locally: the profile UUID, optional profile name
 * and the exact base64 {@code textures} property from the user's command are
 * set directly on a Paper {@link PlayerProfile}, so no network lookup is
 * needed. The texture URLs decode to
 * {@code textures.minecraft.net/texture/601018c11df6c3de73ca99cd181fcb5ae09a7d0af73cb5c10f9e6831433751e}
 * (Refill Ammo) and
 * {@code textures.minecraft.net/texture/d53c1e87e537f1ab2774ddafb83439b336f4a777b47ad82bcb30d5fcbdf9bc}
 * (Coffee TNT).</p>
 */
public enum SpecialHead {
    /** Ammo Refill wall-shop icon: profile id bb7f9256-9d3f-4d7c-882c-3f0db7eabb41, name bb7f92569d3f4d7c. */
    REFILL_AMMO("Refill Ammo",
            UUID.fromString("bb7f9256-9d3f-4d7c-882c-3f0db7eabb41"),
            "bb7f92569d3f4d7c",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjAxMDE4YzExZGY2YzNkZTczY2E5OWNkMTgxZmNiNWFlMDlhN2QwYWY3M2NiNWMxMGY5ZTY4MzE0MzM3NTFlIn19fQ==",
            null),
    /** Clown's held and thrown item: profile id 58325366-6cb6-410c-b8cc-3a09e0e267dc, no profile name. */
    COFFEE_TNT("Coffee TNT",
            UUID.fromString("58325366-6cb6-410c-b8cc-3a09e0e267dc"),
            null,
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDUzYzFlODdlNTM3ZjFhYjI3NzRkZGFmYjgzNDM5YjMzNmY0YTc3N2I0N2FkODJiY2IzMGQ1ZmNiZGY5YmMifX19",
            "dummy");

    private final String label;
    private final UUID profileId;
    private final String profileName;
    private final String textureValue;
    private final String customName;

    SpecialHead(final String label, final UUID profileId, final String profileName,
                final String textureValue, final String customName) {
        this.label = label;
        this.profileId = profileId;
        this.profileName = profileName;
        this.textureValue = textureValue;
        this.customName = customName;
    }

    /** Human-readable label from the user's message (not shown in game). */
    public String label() {
        return label;
    }

    /** Profile UUID from the {@code id:[I;...]} of the supplied command. */
    public UUID profileId() {
        return profileId;
    }

    /** Profile name from the command, or null when the command omits it. */
    public String profileName() {
        return profileName;
    }

    /** Exact base64 {@code textures} profile property value from the command. */
    public String textureValue() {
        return textureValue;
    }

    /** Custom item name from the command (non-italic), or null when unnamed. */
    public String customName() {
        return customName;
    }

    /**
     * Builds a fresh one-item stack of this head: {@code PLAYER_HEAD} whose
     * Paper {@link PlayerProfile} carries the given UUID, optional name and
     * {@code textures} property, plus the optional {@code custom_name}
     * component ({@code italic:0b}). Every call returns an independent stack
     * so a caller's meta edits (e.g. the Clown ball PDC tag) cannot leak into
     * another item.
     */
    public ItemStack createItem() {
        final ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        final ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof SkullMeta skull)) {
            return item;
        }
        final PlayerProfile profile = profileName == null
                ? Bukkit.createProfile(profileId)
                : Bukkit.createProfile(profileId, profileName);
        profile.setProperty(new ProfileProperty("textures", textureValue));
        skull.setPlayerProfile(profile);
        if (customName != null) {
            skull.displayName(Component.text(customName).decoration(TextDecoration.ITALIC, false));
        }
        item.setItemMeta(skull);
        return item;
    }
}
