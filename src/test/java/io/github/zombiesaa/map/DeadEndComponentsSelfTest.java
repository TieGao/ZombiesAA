package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponShopRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.runtime.RuntimeSupport;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * P7 R7-02 Slice 5 gate: the three Dead End components that were still
 * missing after Slice 2 — the Sniper weapon shop ({@code weapon_shop_01}),
 * the Flame Bullets machine ({@code perk_machine_04}) and the Extra Weapon
 * machine ({@code perk_machine_05}) — are now executable.
 *
 * <p>Verifies the map data wiring, the hologram text, the Sniper catalog row
 * (Wiki main table), the two map-only perks' purchase / slot / death rules
 * and the Extra Weapon hotbar policy. Bukkit-side hitscan piercing and the
 * flame-bullet burn are covered by the runtime self-test / live probes, not
 * here (pure logic only, no server).</p>
 */
public final class DeadEndComponentsSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static ComponentDefinition component(final MapDefinition de, final String id) {
        return de.component(id).orElseThrow(() -> new AssertionError("FAIL: missing component " + id));
    }

    private static MapDefinition loadDeadEnd() throws Exception {
        final List<String> warnings = new ArrayList<>();
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("maps/deadend.yml")) {
            if (in == null) {
                throw new AssertionError("FAIL: bundled deadend.yml resource missing");
            }
            final MapDefinition de = MapLoader.load(in, warnings::add);
            eq(0, warnings.size(), "deadend.yml loads with zero schema warnings");
            return de;
        }
    }

    private static void testComponentsAndHolograms() throws Exception {
        final MapDefinition de = loadDeadEnd();
        eq(22, de.components().size(), "all 22 surveyed DE components are imported");
        final ComponentDefinition sniper = component(de, "weapon_shop_01");
        final ComponentDefinition flame = component(de, "perk_machine_04");
        final ComponentDefinition extra = component(de, "perk_machine_05");
        eq(ComponentType.WEAPON_SHOP, sniper.type(), "weapon_shop_01 is a weapon shop");
        eq(ComponentType.PERK_MACHINE, flame.type(), "perk_machine_04 is a perk machine");
        eq(ComponentType.PERK_MACHINE, extra.type(), "perk_machine_05 is a perk machine");

        // Holograms use the real catalog names and configured DE prices.
        final ComponentHologramText.Hologram sniperEn = ComponentHologramText.hologram(sniper, null, 0, 1, false, "en");
        eq("Sniper", sniperEn.name(), "Sniper shop hologram name (en)");
        eq("750 Gold", sniperEn.price(), "Sniper shop hologram price (en)");
        final ComponentHologramText.Hologram sniperZh = ComponentHologramText.hologram(sniper, null, 0, 1, false, "zh");
        eq("狙击枪", sniperZh.name(), "Sniper shop hologram name (zh)");
        eq("750 金币", sniperZh.price(), "Sniper shop hologram price (zh)");

        final ComponentHologramText.Hologram flameEn = ComponentHologramText.hologram(flame, null, 0, 1, false, "en");
        eq("Flame Bullets", flameEn.name(), "Flame Bullets machine hologram name (en)");
        eq("500 Gold", flameEn.price(), "Flame Bullets machine hologram price (en)");
        final ComponentHologramText.Hologram flameZh = ComponentHologramText.hologram(flame, null, 0, 1, false, "zh");
        eq("火焰子弹", flameZh.name(), "Flame Bullets machine hologram name (zh)");
        eq("500 金币", flameZh.price(), "Flame Bullets machine hologram price (zh)");

        final ComponentHologramText.Hologram extraEn = ComponentHologramText.hologram(extra, null, 0, 1, false, "en");
        eq("Extra Weapon", extraEn.name(), "Extra Weapon machine hologram name (en)");
        eq("500 Gold", extraEn.price(), "Extra Weapon machine hologram price (en)");
        final ComponentHologramText.Hologram extraZh = ComponentHologramText.hologram(extra, null, 0, 1, false, "zh");
        eq("额外武器", extraZh.name(), "Extra Weapon machine hologram name (zh)");
        eq("500 金币", extraZh.price(), "Extra Weapon machine hologram price (zh)");

        // Every component hologram stays within the short-line guard.
        for (final ComponentDefinition def : List.of(sniper, flame, extra)) {
            final String text = ComponentHologramText.text(def, null, 0, 1);
            check(text.length() <= ComponentHologramText.MAX_LENGTH,
                    "hologram stays short for " + def.id() + ": " + text);
        }
    }

    private static void testSniperCatalog() {
        // Published Wiki main-table rows (02_数值表/武器数值表.md): Sniper
        // 20 dmg / 40 ammo / 4 mag / 1.5 s fire / 2.0 s reload / 30 gold;
        // Ultimate Sniper 30 dmg / 60 ammo / 5 mag / 1.5 s / 1.0 s / 30 gold.
        eq(20.0, WeaponType.SNIPER.getDamage(), "Sniper damage 20");
        eq(4, WeaponType.SNIPER.getMagazineSize(), "Sniper magazine 4");
        eq(40, WeaponType.SNIPER.getReserveAmmo(), "Sniper reserve 40");
        eq(1500L, WeaponType.SNIPER.getFireIntervalMillis(), "Sniper fire interval 1500 ms");
        eq(2000L, WeaponType.SNIPER.getReloadMillis(), "Sniper reload 2000 ms");
        eq(30L, WeaponType.SNIPER.getHitGold(), "Sniper hit gold 30");
        eq(30.0, WeaponType.SNIPER_ULTIMATE.getDamage(), "Ultimate Sniper damage 30");
        eq(5, WeaponType.SNIPER_ULTIMATE.getMagazineSize(), "Ultimate Sniper magazine 5");
        eq(60, WeaponType.SNIPER_ULTIMATE.getReserveAmmo(), "Ultimate Sniper reserve 60");
        eq(1000L, WeaponType.SNIPER_ULTIMATE.getReloadMillis(), "Ultimate Sniper reload 1000 ms");
        eq(WeaponFamily.SNIPER, WeaponType.SNIPER.getFamily(), "Sniper family");
        eq(WeaponType.SNIPER_ULTIMATE, WeaponType.SNIPER.nextUpgrade(), "Sniper upgrades to Ultimate Sniper");
        eq(1500L, WeaponType.SNIPER.getUpgradeCost(), "Sniper upgrade costs 1500 G");
        check(!WeaponType.SNIPER.isAlienArcadium() && !WeaponType.SNIPER_ULTIMATE.isAlienArcadium(),
                "Sniper forms are map-only (not AA catalog)");
        check(!WeaponType.aaEntries().contains(WeaponType.SNIPER)
                        && !WeaponType.aaEntries().contains(WeaponType.SNIPER_ULTIMATE),
                "AA catalog view excludes the Sniper forms");
        check(!WeaponFamily.aaFamilies().contains(WeaponFamily.SNIPER),
                "AA family view excludes the Sniper family");
        eq(2, RuntimeSupport.SNIPER_PIERCE_TARGETS, "Sniper pierces to 2 targets total");

        // Shop rules: the Sniper is a base firearm, sold and refilled per family.
        check(WeaponShopRules.isShopWeapon(WeaponType.SNIPER), "Sniper is a shop weapon");
        check(WeaponShopRules.ownsFamily(WeaponType.SNIPER, List.of(WeaponType.SNIPER_ULTIMATE)),
                "owning Ultimate Sniper counts as owning the Sniper family");
        eq(WeaponType.SNIPER_ULTIMATE, WeaponShopRules.heldFamilyForm(WeaponType.SNIPER,
                WeaponType.SNIPER_ULTIMATE), "holding Ultimate Sniper is a valid refill target");
        check(io.github.zombiesaa.components.AmmoRefillRules.isEligible(WeaponType.SNIPER),
                "Sniper is eligible for ammo refill");

        // WeaponState consumes the Sniper row like any other hitscan form.
        final WeaponState sniper = new WeaponState(WeaponType.SNIPER);
        eq(4, sniper.getAmmoInMagazine(), "Sniper state starts 4/40");
        eq(40, sniper.getReserveAmmo(), "Sniper state starts 40 reserve");
        eq(WeaponState.FireResult.FIRED, sniper.tryFire(1000L), "Sniper fires");
        eq(3, sniper.getAmmoInMagazine(), "Sniper consumes one round");
        eq(2500L, sniper.getNextFireAtMillis(), "Sniper 1500 ms cooldown");
        check(sniper.beginReload(2500L), "Sniper reload starts");
        eq(2000L, sniper.getReloadRemainingMillis(2500L), "Sniper reload is 2000 ms");
        check(sniper.tick(4500L), "Sniper reload settles at 4500");
        eq(4, sniper.getAmmoInMagazine(), "Sniper reload fills to 4");
        eq(39, sniper.getReserveAmmo(), "Sniper reload moves one round");
        final WeaponState ultimate = new WeaponState(WeaponType.SNIPER_ULTIMATE);
        eq(5, ultimate.getAmmoInMagazine(), "Ultimate Sniper starts 5/60");
        eq(60, ultimate.getReserveAmmo(), "Ultimate Sniper starts 60 reserve");
        eq(WeaponState.FireResult.FIRED, ultimate.tryFire(0L), "Ultimate Sniper fires");
        check(ultimate.beginReload(1500L), "Ultimate Sniper reload starts");
        eq(1000L, ultimate.getReloadRemainingMillis(1500L), "Ultimate Sniper reload is 1000 ms");
    }

    private static void testPerkNamesAndCatalog() {
        eq("Flame Bullets", TextNames.perk(PerkType.FLAME_BULLETS, "en"), "Flame Bullets name (en)");
        eq("火焰子弹", TextNames.perk(PerkType.FLAME_BULLETS, "zh"), "Flame Bullets name (zh)");
        eq("Extra Weapon", TextNames.perk(PerkType.EXTRA_WEAPON, "en"), "Extra Weapon name (en)");
        eq("额外武器", TextNames.perk(PerkType.EXTRA_WEAPON, "zh"), "Extra Weapon name (zh)");
        check(!TextNames.perkDescription(PerkType.FLAME_BULLETS, "en").isBlank()
                        && !TextNames.perkDescription(PerkType.FLAME_BULLETS, "zh").isBlank(),
                "Flame Bullets has EN/ZH descriptions");
        check(!TextNames.perkDescription(PerkType.EXTRA_WEAPON, "en").isBlank()
                        && !TextNames.perkDescription(PerkType.EXTRA_WEAPON, "zh").isBlank(),
                "Extra Weapon has EN/ZH descriptions");
        eq("狙击枪", TextNames.weapon(WeaponType.SNIPER, "zh"), "Sniper name (zh)");
        eq("终极狙击枪", TextNames.weapon(WeaponType.SNIPER_ULTIMATE, "zh"), "Ultimate Sniper name (zh)");
        eq("狙击枪", TextNames.weaponFamily(WeaponFamily.SNIPER, "zh"), "Sniper family name (zh)");
        check(!PerkType.aaValues().contains(PerkType.FLAME_BULLETS)
                        && !PerkType.aaValues().contains(PerkType.EXTRA_WEAPON),
                "AA perk view excludes the map-only perks");
        eq(6, PerkType.aaValues().size(), "AA perk view still has the 6 AA perks");
    }

    private static void testPerkPurchaseAndSlots(final MapDefinition de) {
        final GamePlayer pam = new GamePlayer(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000a1"), "Pam");
        final GameSession s = new GameSession("deadend", List.of(pam));
        s.markRunning();
        pam.addGold(10_000L);

        final GameSession.PerkPurchaseResult flame = s.tryBuyPerk(pam.getUuid(), PerkType.FLAME_BULLETS);
        eq(GameSession.PurchaseOutcome.PURCHASED, flame.outcome(), "Flame Bullets purchase succeeds");
        eq(500L, flame.cost(), "Flame Bullets costs 500 G");
        eq(9_500L, flame.remainingGold(), "Flame Bullets deducts 500 G");
        check(pam.hasPerk(PerkType.FLAME_BULLETS), "player owns Flame Bullets");
        eq(GameSession.PurchaseOutcome.ALREADY_OWNED,
                s.tryBuyPerk(pam.getUuid(), PerkType.FLAME_BULLETS).outcome(),
                "buying Flame Bullets twice is ALREADY_OWNED");

        final GameSession.PerkPurchaseResult extra = s.tryBuyPerk(pam.getUuid(), PerkType.EXTRA_WEAPON);
        eq(GameSession.PurchaseOutcome.PURCHASED, extra.outcome(), "Extra Weapon purchase succeeds");
        eq(500L, extra.cost(), "Extra Weapon costs 500 G");
        check(pam.hasPerk(PerkType.EXTRA_WEAPON), "player owns Extra Weapon");
        eq(3, HotbarPolicy.standard30().gunSlotCount(pam.hasPerk(PerkType.EXTRA_WEAPON)),
                "Extra Weapon raises the Standard30 gun slot count from 2 to 3");
        eq(3, io.github.zombiesaa.core.session.HotbarLayout.gunSlotCount(
                        MapRuleResolver.forMap(de),
                        pam.hasPerk(PerkType.EXTRA_WEAPON)),
                "Standard30 map rules + Extra Weapon give three gun slots");

        // The shared 3-perk cap counts AA and map-only perks together.
        eq(GameSession.PurchaseOutcome.PURCHASED,
                s.tryBuyPerk(pam.getUuid(), PerkType.SPEED).outcome(), "third perk (AA Speed) fits");
        eq(GameSession.PurchaseOutcome.SLOTS_FULL,
                s.tryBuyPerk(pam.getUuid(), PerkType.FROZEN_BULLETS).outcome(),
                "a 4th distinct perk (mixed AA + map-only) is SLOTS_FULL");
        eq(GameSession.PurchaseOutcome.PURCHASED,
                s.tryBuyPerkReplacing(pam.getUuid(), PerkType.FROZEN_BULLETS, PerkType.SPEED).outcome(),
                "replacing an AA perk with a map-only perk works");
        check(pam.hasPerk(PerkType.FROZEN_BULLETS) && !pam.hasPerk(PerkType.SPEED)
                        && pam.hasPerk(PerkType.FLAME_BULLETS) && pam.hasPerk(PerkType.EXTRA_WEAPON),
                "after replacement the player owns Frozen Bullets + Flame Bullets + Extra Weapon");
        eq(3, pam.getPerks().size(), "perk slots cap at 3 across AA and map-only perks");

        // Bleed-out clears map-only perks too (the ULTIMATE perk still survives).
        final GamePlayer dead = new GamePlayer(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000a2"), "Dee");
        check(dead.grantPerk(PerkType.ULTIMATE), "grant ULTIMATE for the death probe");
        check(dead.grantPerk(PerkType.FLAME_BULLETS), "grant Flame Bullets for the death probe");
        check(dead.grantPerk(PerkType.EXTRA_WEAPON), "grant Extra Weapon for the death probe");
        dead.markDowned();
        check(dead.markDead(), "downed -> DEAD transition");
        check(!dead.hasPerk(PerkType.FLAME_BULLETS) && !dead.hasPerk(PerkType.EXTRA_WEAPON),
                "bleed-out clears Flame Bullets and Extra Weapon");
        check(dead.hasPerk(PerkType.ULTIMATE), "ULTIMATE perk survives bleed-out as before");
        eq(2, HotbarPolicy.standard30().gunSlotCount(dead.hasPerk(PerkType.EXTRA_WEAPON)),
                "losing Extra Weapon drops the Standard30 gun slot count back to 2");

        // A dead player's fresh grant is possible again after the wipe.
        check(dead.grantPerk(PerkType.EXTRA_WEAPON), "Extra Weapon can be bought again after death");
    }

    public static void main(final String[] args) throws Exception {
        testComponentsAndHolograms();
        final MapDefinition de = loadDeadEnd();
        testSniperCatalog();
        testPerkNamesAndCatalog();
        testPerkPurchaseAndSlots(de);
        System.out.println("DEAD_END_COMPONENTS_SELFTEST_PASS=" + passed);
    }
}
