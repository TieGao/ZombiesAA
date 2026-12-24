package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.PerkType;

import io.github.zombiesaa.core.session.GameSession;
import org.bukkit.Material;

/**
 * Tiny public test bridge for reading the vending machine's displayed icon
 * without constructing a Bukkit server/world.
 */
public final class PerksVendingDisplayProbe {
    private PerksVendingDisplayProbe() {
    }

    public static Material materialFor(final PerkType perk, final GameSession session) {
        return PerkVendingMachine.displayedMaterial(perk, session);
    }
}
