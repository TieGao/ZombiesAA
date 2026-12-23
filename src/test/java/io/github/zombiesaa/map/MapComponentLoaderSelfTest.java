package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.AmmoRefillRules;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.LuckyChestClaimRules;
import io.github.zombiesaa.components.LuckyReward;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpPickupFeedback;
import io.github.zombiesaa.components.PowerUpScheduleRules;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.components.TeamService;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.ComponentDisplayRules;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.VendingInteractionRules;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.i18n.TextLang;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M4ComponentSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class MapComponentLoaderSelfTest {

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

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.0001) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static UUID id(final int n) {
        return new UUID(0L, 10_000L + n);
    }

    @SuppressWarnings("unchecked")
    private static void testMapLoaderComponents() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for map test: " + aa.toAbsolutePath());
        final MapDefinition map;
        try (var in = Files.newInputStream(aa)) {
            map = MapLoader.load(in);
        }
        eq(10L, map.components().size(),
                "bundled map has 10 components (3 provisional demos + 7 confirmed real)");
        eq(3L, map.components().stream().filter(c -> !c.confirmed()).count(),
                "all remaining bundled M3/M4 fixtures are explicitly provisional");
        eq(7L, map.components().stream().filter(ComponentDefinition::confirmed).count(),
                "seven confirmed real AA components");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.POWER_SWITCH).count(),
                "no power switch: AA has no Power Station");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ARMOR_SHOP).count(),
                "demo + real armor shop");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.LUCKY_CHEST).count(),
                "demo + real lucky chest");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.TEAM_MACHINE).count(),
                "no team machine in AA");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ULTIMATE_MACHINE).count(),
                "demo + real Ultimate Machine");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_MACHINE).count(),
                "no standalone perk machines: AA uses one vending machine");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_VENDING).count(),
                "one real perk vending machine");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.AMMO_REFILL).count(),
                "one real generic Ammo Refill point");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.WEAPON_SHOP).count(),
                "two real weapon shops (Rifle + Shotgun)");
        // 2026-12-20 10:53 user feedback: "Lucky Chest 不应该包含已经正常售卖的武器
        // 比如普通步枪 霰弹枪" — the base Rifle/Shotgun have 500 G shops, so the
        // pool dropped from 10 to 8 rewards.
        eq(8L, map.luckyChestPool().size(), "eight Lucky Chest rewards (no normally sold weapons)");
        check(map.luckyChestPool().contains("skill:heal")
                && map.luckyChestPool().contains("skill:lightning_rod")
                && !map.luckyChestPool().contains("weapon:rifle")
                && !map.luckyChestPool().contains("weapon:shotgun")
                && map.luckyChestPool().contains("weapon:flamethrower")
                && map.luckyChestPool().contains("weapon:gold_digger")
                && map.luckyChestPool().contains("weapon:puncher")
                && map.luckyChestPool().contains("weapon:zapper")
                && map.luckyChestPool().contains("weapon:rainbow_rifle")
                && map.luckyChestPool().contains("weapon:double_barrel_shotgun"),
                "Lucky Chest pool = both skills + the six non-shop weapons; rifle/shotgun removed");
        int extraTriggers = 0;
        for (final ComponentDefinition component : map.components()) {
            check(map.componentAt(component.trigger()).isPresent(), "trigger lookup " + component.id());
            eq(component, map.component(component.id()).orElse(null), "id lookup " + component.id());
            for (final BlockPos extra : component.extraTriggers()) {
                extraTriggers++;
                eq(component, map.componentAt(extra).orElse(null),
                        "extra trigger lookup " + component.id() + " " + extra);
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                check(WeaponShopRules.isShopWeapon(WeaponType.byId(component.weaponId())),
                        "valid base weapon on " + component.id());
                eq(500L, component.cost(), "weapon shop base price 500 G on " + component.id());
            }
        }
        eq(29L, (long) extraTriggers,
                "29 extra triggers in the bundled map: 28 vending body blocks + lucky chest right half");
        for (final String removed : List.of("m4_demo_power_switch", "m4_demo_team_machine",
                "m4_demo_perk_speed", "m4_demo_perk_frozen_bullets", "m4_demo_perk_quick_fire",
                "m4_demo_perk_quick_revive", "m4_demo_perk_extra_health")) {
            check(map.component(removed).isEmpty(), "removed demo component is gone: " + removed);
        }
        check(map.componentAt(new BlockPos(10, 71, 28)).isEmpty(),
                "removed demo power switch trigger (10,71,28) is gone");
        check(map.componentAt(new BlockPos(13, 71, 22)).isEmpty(),
                "removed demo Extra Health trigger (13,71,22) is gone");

        // ---- Real AA components: exact triggers, area radius, extra triggers.
        final ComponentDefinition vending = map.component("real_perk_vending_bumper").orElseThrow();
        eq(ComponentType.PERK_VENDING, vending.type(), "real perk vending type");
        eq(new BlockPos(14, 72, -7), vending.trigger(),
                "real perk vending trigger is the oak_button at (14,72,-7)");
        // 2026-12-20 15:4x: the player marked the whole machine (“贩卖机整体”,
        // 29 blocks). All 29 are exact triggers and the area radius is gone
        // (radius 0, like the Ultimate Machine / Lucky Chest) so adjacent
        // unmarked blocks never open the vending menu.
        eq(0.0, vending.radius(),
                "real perk vending is exact-trigger-only (radius 0; touch rule)");
        check(!vending.requiresPower(), "real perk vending does not require power in the bundled config");
        check(vending.confirmed(), "real perk vending is confirmed");
        check(vending.perkId().isEmpty(), "perk_vending has no single perk");
        final List<BlockPos> expectedVendingBody = List.of(
                new BlockPos(14, 72, -7),
                new BlockPos(16, 71, -8), new BlockPos(16, 71, -9),
                new BlockPos(16, 72, -9), new BlockPos(16, 72, -8),
                new BlockPos(15, 71, -8), new BlockPos(14, 71, -8),
                new BlockPos(14, 71, -9), new BlockPos(14, 72, -9),
                new BlockPos(14, 72, -8), new BlockPos(15, 72, -8),
                new BlockPos(15, 73, -8), new BlockPos(16, 73, -8),
                new BlockPos(15, 74, -8), new BlockPos(14, 73, -8),
                new BlockPos(14, 74, -7), new BlockPos(14, 75, -8),
                new BlockPos(16, 75, -8), new BlockPos(16, 74, -8),
                new BlockPos(15, 75, -8), new BlockPos(13, 74, -8),
                new BlockPos(14, 74, -9), new BlockPos(14, 73, -9),
                new BlockPos(16, 73, -9), new BlockPos(16, 74, -9),
                new BlockPos(16, 75, -9), new BlockPos(16, 76, -8),
                new BlockPos(15, 76, -8), new BlockPos(14, 76, -8));
        eq(28L, (long) vending.extraTriggers().size(),
                "vending has the other 28 marked body blocks as extra triggers");
        eq(expectedVendingBody, vending.allTriggers(),
                "vending allTriggers = main button + 28 marked body blocks (29 unique)");
        eq(29L, (long) new java.util.HashSet<>(vending.allTriggers()).size(),
                "vending trigger list has no duplicates");
        for (final BlockPos trigger : expectedVendingBody) {
            eq(vending, map.componentAt(trigger).orElse(null),
                    "vending marked block is clickable: " + trigger);
        }
        check(map.componentAt(new BlockPos(14, 72, -6)).isEmpty(),
                "a block next to the vending button is not an exact trigger");
        check(map.componentAt(new BlockPos(15, 72, -7)).isEmpty(),
                "an unmarked block in front of the vending machine is not an exact trigger");
        check(map.componentNear(new BlockPos(14, 72, -6)).isEmpty(),
                "componentNear no longer falls back to the block in front of the vending button");
        check(map.componentNear(new BlockPos(15, 72, -6)).isEmpty(),
                "componentNear no longer falls back to the diagonal block at 1.41");
        check(map.componentNear(new BlockPos(15, 72, -7)).isEmpty(),
                "componentNear no longer falls back to the unmarked block beside the button");
        check(map.componentNear(new BlockPos(14, 72, -7)).isEmpty(),
                "componentNear never returns the radius-0 vending component");
        // 2026-12-21 task-25 “贩卖机现在点不动了”: the interaction range is the
        // UNION of the legacy 15:4x front body-box (front = pz - (maxZ+0.5) in
        // (-0.25, 1.5], px in [13, 17], |py-72| <= 1.0; constants restored
        // verbatim from a1f0308) and the 17:2x touch test (player hitbox
        // [px±0.3] × [py, py+1.8] × [pz±0.3] within 0.25 of any of the 29
        // marked blocks on every axis). Either rule passing allows the click,
        // so old front-band positions AND side/back/corner/top contact work;
        // positions outside both are rejected.
        eq(1.5, VendingInteractionRules.VENDING_INTERACTION_RANGE,
                "legacy front range 1.5 restored (a1f0308)");
        eq(0.25, VendingInteractionRules.VENDING_FRONT_MARGIN,
                "legacy front margin 0.25 restored (a1f0308)");
        eq(1.0, VendingInteractionRules.VENDING_VERTICAL_TOLERANCE,
                "legacy vertical tolerance 1.0 restored (a1f0308)");
        eq(0.3, VendingInteractionRules.PLAYER_HITBOX_HALF_WIDTH,
                "vending hitbox half-width is 0.3");
        eq(1.8, VendingInteractionRules.PLAYER_HITBOX_HEIGHT,
                "vending hitbox height is 1.8");
        eq(0.25, VendingInteractionRules.VENDING_TOUCH_TOLERANCE,
                "vending touch tolerance is 0.25");
        // Legacy front body-box positions (touch rule alone rejects them: gap
        // 0.3..0.7 to the front face) are accepted again through the union.
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.4),
                "vending union: legacy front 1.1 (z=-5.4) passes via the old box");
        check(!VendingInteractionRules.isTouching(vending, 14.5, 72.0, -5.4),
                "vending union: touch rule alone rejects z=-5.4 (gap 0.3)");
        check(VendingInteractionRules.isInFrontBox(vending, 14.5, 72.0, -5.4),
                "vending union: legacy box alone accepts z=-5.4");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.0),
                "vending union: legacy front 1.5 inclusive (z=-5.0) passes");
        check(VendingInteractionRules.isInFront(vending, 13.0, 72.0, -5.0),
                "vending union: legacy x footprint left edge x=13 passes");
        check(VendingInteractionRules.isInFront(vending, 17.0, 72.0, -5.0),
                "vending union: legacy x footprint right edge x=17 passes");
        check(VendingInteractionRules.isInFront(vending, 16.5, 72.0, -5.5),
                "vending union: right half at legacy front 1.0 passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 71.0, -5.2),
                "vending union: legacy py 71 (vertical tolerance) passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 73.0, -5.0),
                "vending union: legacy py 73 (vertical tolerance) passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -6.4),
                "vending union: inside the legacy front margin (z=-6.4) passes");
        // Side/back positions: the legacy box alone rejects them, the touch
        // rule accepts them, and the union keeps them (task-46 preserved).
        check(!VendingInteractionRules.isInFrontBox(vending, 17.5, 72.0, -7.5),
                "vending union: legacy box rejects the side x=17.5");
        check(VendingInteractionRules.isTouching(vending, 17.5, 72.0, -7.5),
                "vending union: touch rule accepts the side x=17.5");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -7.5),
                "vending union: union accepts the side x=17.5");
        // front: hugging the oak_button face / standing on the adjacent block
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.5),
                "vending touch: front adjacent block centre (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.7),
                "vending touch: hugging the oak_button face (gap 0)");
        check(VendingInteractionRules.isInFront(vending, 16.5, 72.0, -6.5),
                "vending touch: right half in the z=-7 recess (gap 0.2)");
        // sides
        check(VendingInteractionRules.isInFront(vending, 13.5, 72.0, -7.5),
                "vending touch: left side (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -7.5),
                "vending touch: right side (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 12.5, 74.0, -7.5),
                "vending touch: left protrusion block (13,74,-8) from the side one floor up");
        // back and corners
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -9.5),
                "vending touch: directly behind (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -9.5),
                "vending touch: back-right corner (0.2 on X and Z)");
        check(VendingInteractionRules.isInFront(vending, 13.5, 72.0, -9.5),
                "vending touch: back-left corner (0.2 on X and Z)");
        // vertical: the 1.8-block hitbox spans several marked layers
        check(VendingInteractionRules.isInFront(vending, 14.5, 74.5, -5.5),
                "vending touch: in front of the upper (14,74,-7) block");
        check(VendingInteractionRules.isInFront(vending, 15.5, 77.0, -7.5),
                "vending touch: standing on the top marked blocks (y=76)");
        check(VendingInteractionRules.isInFront(vending, 15.5, 77.2, -7.5),
                "vending touch: hovering 0.2 above the roof, within tolerance");
        // clearly too far outside BOTH rules
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -4.9),
                "vending union: front 1.6 (> 1.5) and touch gap 0.8 rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -4.5),
                "vending union: front 2.0 and touch gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 17.6, 72.0, -7.5),
                "vending union: side gap 0.3 (outside both) rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.0, 72.0, -7.5),
                "vending union: right, one block away (gap 0.7) rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.5, 72.0, -7.5),
                "vending union: right, gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -10.0),
                "vending touch: back, one block away (gap 0.7) rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -10.5),
                "vending touch: back, gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 15.5, 77.6, -7.5),
                "vending touch: 0.6 above the roof rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.5, 72.0, -9.5),
                "vending touch: far diagonal corner rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 76.4, -5.5),
                "vending touch: too high in front rejected");
        // invalid input
        check(!VendingInteractionRules.isInFront((ComponentDefinition) null, 14.5, 72.0, -5.5),
                "vending touch: null component rejected");
        check(!VendingInteractionRules.isInFront((List<BlockPos>) null, 14.5, 72.0, -5.5),
                "vending touch: null trigger list rejected");
        check(!VendingInteractionRules.isInFront(List.of(), 14.5, 72.0, -5.5),
                "vending touch: empty trigger list rejected");
        check(!VendingInteractionRules.isInFront(java.util.Arrays.asList((BlockPos) null, null),
                        14.5, 72.0, -5.5),
                "vending touch: list of only null blocks rejected");
        check(!VendingInteractionRules.isInFront(vending, Double.NaN, 72.0, -5.5),
                "vending touch: NaN x rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, Double.NaN, -5.5),
                "vending touch: NaN y rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, Double.NaN),
                "vending touch: NaN z rejected");
        check(!VendingInteractionRules.isInFront(vending, Double.POSITIVE_INFINITY, 72.0, -5.5),
                "vending touch: +Infinity x rejected");
        // single-block overload: same union; the one block at (14,72,-7) makes
        // the legacy box pz in (-6.75, -5.0], px in [14, 15], |py-72| <= 1.0.
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -5.5),
                "vending single block: front (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -6.7),
                "vending single block: hugging the panel");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -5.0),
                "vending single block: legacy front 1.5 inclusive (z=-5.0)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.0, 72.0, -5.0),
                "vending single block: legacy x footprint left edge x=14");
        check(VendingInteractionRules.isInFront(14, 72, -7, 15.0, 72.0, -5.0),
                "vending single block: legacy x footprint right edge x=15");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 71.0, -5.2),
                "vending single block: legacy py 71 within tolerance");
        check(VendingInteractionRules.isInFront(14, 72, -7, 15.5, 72.0, -6.5),
                "vending single block: right side (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 13.5, 72.0, -6.5),
                "vending single block: left side (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -7.5),
                "vending single block: behind (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 73.0, -6.5),
                "vending single block: standing on top");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 16.0, 72.0, -6.5),
                "vending single block: right gap 0.7 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -4.5),
                "vending single block: front gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -8.0),
                "vending single block: back gap 0.7 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 73.6, -6.5),
                "vending single block: 0.6 above rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -4.9),
                "vending single block: legacy front 1.6 and touch gap 0.8 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 15.1, 72.0, -5.0),
                "vending single block: 0.1 outside legacy x footprint rejected");
        check(!VendingInteractionRules.isInFront((BlockPos) null, 14.5, 72.0, -5.5),
                "vending single block: null trigger rejected");
        // Every one of the 29 marked blocks must be touchable from each
        // horizontal face (0.2 gap) and from the top — the old front-only box
        // rejected side/back/corner contact.
        boolean allMarkedTouchable = true;
        int touchProbes = 0;
        for (final BlockPos b : vending.allTriggers()) {
            final double cx = b.x() + 0.5;
            final double cz = b.z() + 0.5;
            final double py = b.y();
            if (!VendingInteractionRules.isInFront(vending, b.x() + 1.5, py, cz)
                    || !VendingInteractionRules.isInFront(vending, b.x() - 0.5, py, cz)
                    || !VendingInteractionRules.isInFront(vending, cx, py, b.z() + 1.5)
                    || !VendingInteractionRules.isInFront(vending, cx, py, b.z() - 0.5)
                    || !VendingInteractionRules.isInFront(vending, cx, py + 1.0, cz)) {
                allMarkedTouchable = false;
                break;
            }
            touchProbes += 5;
        }
        check(allMarkedTouchable && touchProbes == 29 * 5,
                "vending touch: all 29 marked blocks reachable from ±X, ±Z and top ("
                        + touchProbes + " probes)");
        // Component overload: main + extra trigger are both touchable, and the
        // same "too far" positions stay rejected.
        final ComponentDefinition twoBlockVending = new ComponentDefinition(
                "synthetic_vending", ComponentType.PERK_VENDING, "Perk Vending Machine",
                new BlockPos(14, 72, -7), "", "", 0L, 0, 0.0,
                List.of(new BlockPos(16, 72, -8)), false, true, "");
        check(VendingInteractionRules.isInFront(twoBlockVending, 17.5, 72.0, -7.5),
                "vending component overload: extra-trigger right side passes");
        check(VendingInteractionRules.isInFront(twoBlockVending, 16.5, 72.0, -6.5),
                "vending component overload: extra-trigger front passes");
        check(VendingInteractionRules.isInFront(twoBlockVending, 14.5, 72.0, -5.5),
                "vending component overload: main-trigger front passes");
        check(!VendingInteractionRules.isInFront(twoBlockVending, 17.5, 72.0, -5.5),
                "vending component overload: far diagonal rejected");
        check(!VendingInteractionRules.isInFront(twoBlockVending, 18.5, 72.0, -7.5),
                "vending component overload: far right rejected");

        // 2026-12-21 22:24 user: “售货机打不开” + “售货机的完整方块我都标记了 让这些
        // 方块都可以被右键交互并打开贩卖机窗口”. The click gate no longer depends
        // on where the player stands: any of the 29 marked blocks opens the
        // 5-perk menu whenever the client can reach it. Only the actionbar
        // prompt keeps a 6-block proximity radius.
        check(VendingInteractionRules.isClickable(vending),
                "vending click gate accepts the real Bumper Cars machine");
        check(VendingInteractionRules.isClickable(twoBlockVending),
                "vending click gate accepts a synthetic vending machine");
        check(!VendingInteractionRules.isClickable(null),
                "vending click gate rejects null");
        check(!VendingInteractionRules.isClickable(
                        map.component("real_ultimate_ferris").orElseThrow()),
                "vending click gate does not apply to other component types");
        // 2026-12-21 23:3x regression: the shared click gate must let EVERY
        // non-vending component through (rifle / shotgun weapon shops, Ultimate
        // Machine, Lucky Chest, ammo refill, armor shop, ...). Batch 6 returned
        // isClickable(component) directly, which is false for non-vending types,
        // so right-clicking the rifle / shotgun shops silently did nothing.
        check(VendingInteractionRules.allowsComponentClick(vending),
                "shared click gate allows the vending machine");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_rifle_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Rifle weapon shop");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_shotgun_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Shotgun weapon shop");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_ultimate_ferris").orElseThrow()),
                "shared click gate allows the Ultimate Machine");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_lucky_chest_coaster").orElseThrow()),
                "shared click gate allows the Lucky Chest");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_ammo_refill_parkentrance").orElseThrow()),
                "shared click gate allows the Ammo Refill");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_armor_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Armor Shop");
        check(!VendingInteractionRules.allowsComponentClick(null),
                "shared click gate rejects null");
        check(!VendingInteractionRules.isInFront(vending, 16.5, 64.0, -5.5),
                "old position rule rejects standing far below the machine (y=64)");
        check(VendingInteractionRules.isClickable(vending),
                "new click gate ignores the standing position (same far-below case)");
        eq(6.0, VendingInteractionRules.VENDING_HINT_RANGE,
                "vending prompt proximity radius (remake, prompt only)");
        check(VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 72.0, -5.5, 6.0),
                "vending prompt: front of the right half within 6 blocks");
        check(VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 67.0, -7.5, 6.0),
                "vending prompt: 5 blocks below the machine within 6 blocks");
        check(!VendingInteractionRules.isNearAnyTrigger(vending, 0.5, 72.0, 12.5, 6.0),
                "vending prompt: across the arena is out of range");
        check(!VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 72.0, -5.5, 0.0),
                "vending prompt: zero range never matches");
        check(!VendingInteractionRules.isNearAnyTrigger(null, 16.5, 72.0, -5.5, 6.0),
                "vending prompt: null component never matches");

        final ComponentDefinition ultimate = map.component("real_ultimate_ferris").orElseThrow();
        eq(new BlockPos(21, 72, 31), ultimate.trigger(),
                "Ultimate Machine trigger unchanged at (21,72,31)");
        eq(0.0, ultimate.radius(), "Ultimate Machine stays exact-button-only (radius 0)");
        check(map.componentNear(new BlockPos(21, 72, 30)).isEmpty(),
                "block next to the Ultimate Machine button does not trigger it");
        check(map.componentNear(new BlockPos(21, 72, 31)).isEmpty(),
                "componentNear never returns a radius-0 component");
        eq(ultimate, map.componentAt(new BlockPos(21, 72, 31)).orElse(null),
                "Ultimate Machine exact button still matches");

        final ComponentDefinition armor = map.component("real_armor_shop_parkentrance").orElseThrow();
        eq(new BlockPos(6, 72, 27), armor.trigger(),
                "armor shop trigger stays at the marked point (6,72,27)");
        // 2026-12-23 user: the only purchasable space is the two vertically
        // stacked air cells directly above the quartz stair (y72 and y73).
        eq(0.0, armor.radius(), "armor shop no longer has a platform-wide radius");
        eq(List.of(new BlockPos(6, 72, 27), new BlockPos(6, 73, 27)),
                armor.interactionCells(), "armor shop has exactly the two quartz-stair cells");
        eq(armor, map.componentAt(new BlockPos(6, 72, 27)).orElse(null),
                "armor shop exact trigger still matches");
        check(map.componentNear(new BlockPos(6, 72, 27)).isEmpty(),
                "armor shop is no longer an area/radius trigger");
        check(map.componentNear(new BlockPos(6, 72, 28)).isEmpty(),
                "block beside the armor shop does not match");
        check(map.componentAt(new BlockPos(6, 73, 28)).isEmpty(),
                "old armor shop trigger (6,73,28) is no longer mapped");

        final ComponentDefinition lucky = map.component("real_lucky_chest_coaster").orElseThrow();
        eq(new BlockPos(-24, 71, 32), lucky.trigger(),
                "lucky chest main trigger is the left half (-24,71,32)");
        eq(List.of(new BlockPos(-23, 71, 32)), lucky.extraTriggers(),
                "lucky chest right half is an extra trigger (-23,71,32)");
        eq(List.of(new BlockPos(-24, 71, 32), new BlockPos(-23, 71, 32)), lucky.allTriggers(),
                "lucky chest all triggers are both chest halves");
        eq(lucky, map.componentAt(new BlockPos(-24, 71, 32)).orElse(null),
                "lucky chest left half is clickable");
        eq(lucky, map.componentAt(new BlockPos(-23, 71, 32)).orElse(null),
                "lucky chest right half is clickable");
        eq(0, lucky.uses(), "real lucky chest uses 0 = unlimited draws");
        eq(1_000L, lucky.cost(), "real lucky chest costs 1000 G");
        eq(0.0, lucky.radius(), "lucky chest is exact-half only (radius 0)");
        check(map.componentNear(new BlockPos(-24, 72, 32)).isEmpty(),
                "lucky chest is not an area trigger");

        final ComponentDefinition ammo = map.component("real_ammo_refill_parkentrance").orElseThrow();
        eq(ComponentType.AMMO_REFILL, ammo.type(), "ammo refill type");
        eq(new BlockPos(-6, 72, 27), ammo.trigger(), "ammo refill trigger at (-6,72,27)");
        eq(0.0, ammo.radius(), "ammo refill no longer has a platform-wide radius");
        eq(List.of(new BlockPos(-6, 72, 27), new BlockPos(-6, 73, 27)),
                ammo.interactionCells(), "ammo refill has exactly the two quartz-stair cells");
        eq(0L, ammo.cost(), "ammo refill has no fixed cost (round-based)");
        check(ammo.extraTriggers().isEmpty(), "ammo refill has no extra triggers");
        check(map.componentNear(new BlockPos(-6, 72, 28)).isEmpty(),
                "block beside the ammo refill point is no longer purchasable");
        check(map.componentNear(new BlockPos(-6, 72, 27)).isEmpty(),
                "ammo refill is no longer an area/radius trigger");
        check(map.componentNear(new BlockPos(-6, 72, 31)).isEmpty(),
                "block 4 away does not match the retired ammo refill radius");

        final ComponentDefinition rifle = map.component("real_rifle_shop_parkentrance").orElseThrow();
        eq(ComponentType.WEAPON_SHOP, rifle.type(), "rifle shop type");
        eq("rifle", rifle.weaponId(), "rifle shop sells the base rifle");
        eq(new BlockPos(-14, 72, 12), rifle.trigger(), "rifle shop trigger at (-14,72,12)");
        eq(0.0, rifle.radius(), "rifle shop no longer has a platform-wide radius");
        eq(List.of(new BlockPos(-14, 72, 12), new BlockPos(-14, 73, 12)),
                rifle.interactionCells(), "rifle shop has exactly the two quartz-stair cells");
        eq(500L, rifle.cost(), "rifle shop base price 500 G");
        check(rifle.confirmed(), "rifle shop is confirmed");
        check(!rifle.requiresPower(), "rifle shop does not require power");
        check(map.componentNear(new BlockPos(-14, 72, 13)).isEmpty(),
                "block beside the rifle shop no longer matches by radius");

        final ComponentDefinition shotgun = map.component("real_shotgun_shop_parkentrance").orElseThrow();
        eq(ComponentType.WEAPON_SHOP, shotgun.type(), "shotgun shop type");
        eq("shotgun", shotgun.weaponId(), "shotgun shop sells the base shotgun");
        eq(new BlockPos(6, 72, -3), shotgun.trigger(), "shotgun shop trigger at (6,72,-3)");
        eq(0.0, shotgun.radius(), "shotgun shop no longer has a platform-wide radius");
        eq(List.of(new BlockPos(6, 72, -3), new BlockPos(6, 73, -3)),
                shotgun.interactionCells(), "shotgun shop has exactly the two quartz-stair cells");
        eq(500L, shotgun.cost(), "shotgun shop base price 500 G");
        check(shotgun.confirmed(), "shotgun shop is confirmed");
        check(map.componentNear(new BlockPos(4, 72, -3)).isEmpty(),
                "a block two cells from the shotgun shop no longer matches by radius");

        final Map<String, Object> minimal = new LinkedHashMap<>();
        minimal.put("id", "test");
        minimal.put("kind", "de");
        minimal.put("rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))));
        minimal.put("world", "TestWorld");
        minimal.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final Map<String, Object> badComponent = new LinkedHashMap<>();
        badComponent.put("id", "bad");
        badComponent.put("type", "perk_machine");
        badComponent.put("perk", "nope");
        badComponent.put("trigger", Map.of("x", 1, "y", 64, "z", 1));
        minimal.put("components", List.of(badComponent));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(minimal),
                "map loader rejects unknown perk on a perk machine");

        final Map<String, Object> duplicate = new LinkedHashMap<>();
        duplicate.put("id", "test");
        duplicate.put("kind", "de");
        duplicate.put("rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))));
        duplicate.put("world", "TestWorld");
        duplicate.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", "same");
        c.put("type", "power_switch");
        c.put("trigger", Map.of("x", 1, "y", 64, "z", 1));
        duplicate.put("components", List.of(c, new LinkedHashMap<>(c)));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(duplicate),
                "map loader rejects duplicate component ids/triggers");

        final Map<String, Object> badPool = new LinkedHashMap<>();
        badPool.put("id", "test");
        badPool.put("kind", "de");
        badPool.put("rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))));
        badPool.put("world", "TestWorld");
        badPool.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        badPool.put("lucky-chest-pool", List.of("weapon:no_such_gun"));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(badPool),
                "map loader rejects unknown Lucky Chest reward");

        final Map<String, Object> defaultPool = new LinkedHashMap<>();
        defaultPool.put("id", "test");
        defaultPool.put("kind", "de");
        defaultPool.put("rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))));
        defaultPool.put("world", "TestWorld");
        defaultPool.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final MapDefinition loaded = MapLoader.fromRoot(defaultPool);
        check(loaded.components().isEmpty(), "no components section means no components");
        eq(List.of(), loaded.luckyChestPool(), "missing lucky-chest-pool loads an empty pool (no AA silent default)");

        // ---- New schema validation: weapon_shop / perk_vending / ammo_refill.
        final Map<String, Object> base = new LinkedHashMap<>();
        base.put("id", "test");
        base.put("kind", "de");
        base.put("rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))));
        base.put("world", "TestWorld");
        base.put("spawn", Map.of("x", 0, "y", 64, "z", 0));

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop without weapon is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "nope",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop with unknown weapon is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "rifle_ultimate",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop rejects upgraded weapon ids");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "knife",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop rejects melee weapon ids");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "switch", "type", "power_switch", "weapon", "rifle",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon is only valid for weapon_shop");
        final ComponentDefinition syntheticShop = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "shop", "type", "weapon_shop", "weapon", "Rifle",
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("shop").orElseThrow();
        eq("rifle", syntheticShop.weaponId(), "weapon id is normalised to lowercase");
        eq(500L, syntheticShop.cost(), "weapon_shop default cost is 500 G");
        eq(0.0, syntheticShop.radius(), "radius defaults to 0");
        check(syntheticShop.extraTriggers().isEmpty(), "extra-triggers default to empty");
        check(!syntheticShop.requiresPower(), "weapon_shop does not require power by default");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "perk", "speed",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "perk is not valid on perk_vending");
        final ComponentDefinition syntheticVending = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "v", "type", "perk_vending", "radius", 4,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("v").orElseThrow();
        check(syntheticVending.requiresPower(), "perk_vending requires power by default like perk_machine");
        eq(4.0, syntheticVending.radius(), "numeric radius is loaded");
        eq(0L, syntheticVending.cost(), "perk_vending default cost is 0");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "a", "type", "ammo_refill", "cost", 100,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "ammo_refill rejects a fixed cost (round-based pricing)");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "a", "type", "ammo_refill", "perk", "speed",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "perk is not valid on ammo_refill");
        final ComponentDefinition syntheticAmmo = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "a", "type", "ammo_refill", "radius", 3.5,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("a").orElseThrow();
        eq(3.5, syntheticAmmo.radius(), "ammo_refill radius loaded");
        check(!syntheticAmmo.requiresPower(), "ammo_refill does not require power by default");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "radius", -1,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "negative radius is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "radius", "wide",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "non-numeric radius is rejected");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest", "uses", -1,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "negative uses is rejected");
        final ComponentDefinition unlimitedChest = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("c").orElseThrow();
        eq(0, unlimitedChest.uses(), "uses 0 loads as unlimited");
        eq(1_000L, unlimitedChest.cost(), "lucky_chest default cost is 1000 G");

        // extra-triggers: list form, map form, and duplicate rejection.
        final MapDefinition chestMap = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1),
                "extra-triggers", List.of(List.of(2, 64, 1)))));
        final ComponentDefinition chest = chestMap.component("c").orElseThrow();
        eq(List.of(new BlockPos(2, 64, 1)), chest.extraTriggers(), "extra-triggers list form parsed");
        eq(chest, chestMap.componentAt(new BlockPos(1, 64, 1)).orElse(null),
                "synthetic chest main trigger lookup");
        eq(chest, chestMap.componentAt(new BlockPos(2, 64, 1)).orElse(null),
                "synthetic chest extra trigger lookup");
        final MapDefinition chestMapForm = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1),
                "extra-triggers", List.of(Map.of("x", 2, "y", 64, "z", 1)))));
        eq(chest, chestMapForm.component("c").orElseThrow(), "extra-triggers map form parsed identically");

        final List<Object> collide = new ArrayList<>();
        collide.add(Map.of("id", "a", "type", "power_switch", "trigger", Map.of("x", 1, "y", 64, "z", 1)));
        collide.add(Map.of("id", "b", "type", "lucky_chest", "trigger", Map.of("x", 2, "y", 64, "z", 2),
                "extra-triggers", List.of(List.of(1, 64, 1))));
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, collide)),
                "extra trigger colliding with another component's trigger is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1),
                        "extra-triggers", List.of(List.of(1, 64, 1))))),
                "extra trigger duplicating its own main trigger is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1),
                        "extra-triggers", List.of(List.of(2, 64, 1), List.of(2, 64, 1))))),
                "duplicate extra triggers on one component are rejected");

        // radius lookup: nearest wins; ties keep YAML order; exact lookup is separate.
        // (The bundled AA vending machine is radius 0 / exact-only; a synthetic
        // perk_vending with an explicit radius still follows the generic radius
        // contract, so this fixture keeps exercising it.)
        final List<Object> twoRadii = new ArrayList<>();
        twoRadii.add(Map.of("id", "first", "type", "perk_vending", "radius", 4,
                "trigger", Map.of("x", 0, "y", 64, "z", 0)));
        twoRadii.add(Map.of("id", "second", "type", "ammo_refill", "radius", 4,
                "trigger", Map.of("x", 4, "y", 64, "z", 0)));
        final MapDefinition radiiMap = MapLoader.fromRoot(withComponents(base, twoRadii));
        eq("first", radiiMap.componentNear(new BlockPos(1, 64, 0)).orElseThrow().id(),
                "nearer radius component wins (1 block from first)");
        eq("second", radiiMap.componentNear(new BlockPos(3, 64, 0)).orElseThrow().id(),
                "nearer radius component wins (1 block from second)");
        eq("first", radiiMap.componentNear(new BlockPos(2, 64, 0)).orElseThrow().id(),
                "equidistant radius components keep the first YAML order");
        check(radiiMap.componentNear(new BlockPos(20, 64, 0)).isEmpty(),
                "far from all radius components returns empty");
        eq("second", radiiMap.componentAt(new BlockPos(4, 64, 0)).orElseThrow().id(),
                "exact trigger still resolves through componentAt");
        check(radiiMap.componentAt(new BlockPos(3, 64, 0)).isEmpty(),
                "componentAt is exact-only (radius is resolved by componentNear)");
    }

    private static Map<String, Object> withComponents(final Map<String, Object> base,
                                                      final Object components) {
        final Map<String, Object> result = new LinkedHashMap<>(base);
        result.put("components", components instanceof List<?> ? components : List.of(components));
        return result;
    }

    public static void main(final String[] args) throws Exception {
        testMapLoaderComponents();
        System.out.println("MAP_COMPONENT_LOADER_SELFTEST_PASS=" + passed);
    }
}
