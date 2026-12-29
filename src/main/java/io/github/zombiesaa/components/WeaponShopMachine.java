package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.WeaponShopRules;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.WeaponSlotRules;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Park Entrance weapon shop ({@code weapon_shop}, configured with
 * {@code weapon: rifle} or {@code weapon: shotgun}). Two branches, decided
 * only from the clicking player's own inventory (purchases are never shared
 * between players):
 *
 * <ul>
 *   <li><b>Family not owned by this player</b> — buys the family's gun for the
 *       configured price (500 G by default / in {@code maps/aa.yml}); when the
 *       player previously upgraded this family, the remembered highest form is
 *       restored (Ultimate-tier retention):
 *       checks for a free gun hotbar slot first (same predicate as
 *       {@code DebugCommands.debugGiveWeapon}), charges through
 *       {@link GameSession#tryBuyWeapon}, places the tagged item and creates
 *       the {@code GamePlayer} weapon state (full magazine/reserve).</li>
 *   <li><b>Family already owned by this player</b> — 2026-12-19 latest
 *       feedback ("霰弹枪/步枪购买后在对应位置 refill 的 cost 为 400"): the
 *       player must be holding a form of this shop's family; only that held
 *       weapon is refilled (magazine + reserve) for the fixed
 *       {@link AmmoRefillRules#WEAPON_SHOP_REFILL_COST} (400 G), never the
 *       round-dependent generic Ammo Refill price. An empty hand or another
 *       family is told to hold the gun and is not charged; an already-full
 *       held weapon costs nothing.</li>
 * </ul>
 *
 * <p>Insufficient gold, no free gun slot and already-full weapons are reported
 * clearly and never charge or overwrite anything. Everything here touches only
 * the clicking player's own gold, inventory and weapon states.</p>
 */
public final class WeaponShopMachine implements MachineHandler {
    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        final WeaponType base = WeaponType.byId(definition.weaponId());
        if (!WeaponShopRules.isShopWeapon(base)) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "This weapon shop is misconfigured.",
                    "这家武器商店配置有误。"), NamedTextColor.RED));
            return;
        }
        // Ownership is read from the actual inventory items of the clicking
        // player only: owning any form of the shop's family (base, Ultimate or
        // another upgraded tier) counts, and another player's purchase can
        // never affect this decision.
        final List<WeaponType> ownInventoryTypes = new ArrayList<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = host.weaponItems.weaponOf(item);
            if (type != null) {
                ownInventoryTypes.add(type);
            }
        }
        if (!WeaponShopRules.ownsFamily(base, ownInventoryTypes)) {
            buyBase(host, player, gp, session, definition, base);
            return;
        }
        // The player owns the family: only the form held in the main hand is
        // refilled. Empty hand / other family → ask to hold it, charge nothing.
        final WeaponType heldType = host.weaponItems.weaponOf(
                player.getInventory().getItemInMainHand());
        final WeaponType held = WeaponShopRules.heldFamilyForm(base, heldType);
        if (held == null) {
            M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "Hold your {0} to refill it here.",
                    "请手持你的{0}以在此补充弹药。",
                    TextNames.weaponFamily(base.getFamily(), lang)), NamedTextColor.YELLOW));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        refillHeld(host, player, gp, held);
    }

    private void buyBase(final M4Runtime host, final Player player, final GamePlayer gp,
                         final GameSession session, final ComponentDefinition definition,
                         final WeaponType base) {
        final int slot = findFreeGunSlot(host, player, gp);
        if (slot < 0) {
            M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "No free gun slot for {0} — free one of gun slots 2–4 first.",
                    "没有空的枪械栏位可放{0}——请先腾出枪械栏 2–4 中的一个。",
                    TextNames.weapon(base, lang)), NamedTextColor.YELLOW));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        final long cost = definition.cost();
        final GameSession.WeaponPurchaseResult result = session.tryBuyWeapon(gp.getUuid(), base, cost);
        switch (result.outcome()) {
            case PURCHASED -> {
                final String lang = LocalizedText.lang(player);
                final WeaponType granted = result.granted() == null ? base : result.granted();
                player.getInventory().setItem(slot, host.weaponItems.create(granted, lang));
                M4Runtime.message(player, l -> Component.text(GameFeedbackText.weaponPurchaseLine(
                        TextNames.weapon(granted, l), l), NamedTextColor.GREEN));
                M4Runtime.playPurchaseSound(player);
                host.game.refreshHud();
            }
            case INSUFFICIENT_GOLD -> {
                // 2026-12-20 screenshot ④: generic insufficient-gold line.
                M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                        NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            }
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot buy that weapon now.",
                    "你现在无法购买那把武器。"), NamedTextColor.RED));
        }
    }

    /**
     * Refills only {@code heldType} — the family form in the player's main
     * hand — for the fixed {@link AmmoRefillRules#WEAPON_SHOP_REFILL_COST}
     * (400 G). Other owned forms of the same family are left untouched.
     */
    private void refillHeld(final M4Runtime host, final Player player, final GamePlayer gp,
                            final WeaponType heldType) {
        final WeaponState state = gp.getWeapon(heldType);
        if (!AmmoRefillRules.needsRefill(state)) {
            M4Runtime.message(player, lang -> Component.text(TextLang.fmt(lang,
                    "Your {0} is already fully loaded.",
                    "你的{0}已经装满弹药了。", TextNames.weapon(heldType, lang)),
                    NamedTextColor.YELLOW));
            return;
        }
        final long cost = AmmoRefillRules.WEAPON_SHOP_REFILL_COST;
        if (!gp.spendGold(cost)) {
            // 2026-12-20 screenshot ④: generic insufficient-gold line.
            M4Runtime.message(player, lang -> Component.text(GameFeedbackText.notEnoughGold(lang),
                    NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }
        state.refill();
        M4Runtime.message(player, l -> Component.text(GameFeedbackText.ammoRefillLine(
                TextNames.weapon(heldType, l), l), NamedTextColor.GREEN));
        M4Runtime.playPurchaseSound(player);
        host.game.refreshHud();
    }

    /**
     * First gun hotbar slot (2–4) with no firearm in it, following the
     * {@code DebugCommands.debugGiveWeapon} free-slot rule, or {@code -1} when
     * all three gun slots already hold firearms.
     */
    private static int findFreeGunSlot(final M4Runtime host, final Player player, final GamePlayer gp) {
        // R2-04: the active map's HotbarPolicy bounds the gun slots (AA 3
        // unchanged; Standard30 2 until the Extra Weapon perk is owned, then
        // 3 — P7 R7-02).
        final MapRules mapRules = host.game.currentMapRules();
        final boolean hasExtraWeapon = gp != null && gp.hasPerk(
                io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON);
        final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);
        final List<WeaponType> gunSlots = new ArrayList<>(gunSlotCount);
        for (int slot = HotbarLayout.FIRST_GUN_SLOT;
             slot < HotbarLayout.FIRST_GUN_SLOT + gunSlotCount; slot++) {
            final WeaponType existing = host.weaponItems.weaponOf(player.getInventory().getItem(slot));
            gunSlots.add(existing != null && existing.isFirearm() ? existing : null);
        }
        return WeaponSlotRules.chooseGunSlot(gunSlots,
                player.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);
    }
}
