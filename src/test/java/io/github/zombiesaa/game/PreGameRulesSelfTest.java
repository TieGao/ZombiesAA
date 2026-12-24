package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.PreGameRules;
import io.github.zombiesaa.core.session.MapDifficultyRules;
import io.github.zombiesaa.core.session.InventorySlotRules;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GameDifficulty;

import io.github.zombiesaa.hud.GuideBook;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.List;
import java.util.UUID;

/**
 * Pure tests for the separate COUNTDOWN loadout and inventory slot guard:
 * usable Pistol 10/999, GuideBook pages, bed delay, gun-only slot swapping,
 * no movement for melee/Skill/Perk/Guide/Settings/Bed, and participant removal
 * only during preparation.
 */
public final class PreGameRulesSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static GamePlayer player(final long id, final String name) {
        return new GamePlayer(new UUID(0L, id), name);
    }

    private static long clickCount(final Component component) {
        long count = component.clickEvent() == null ? 0L : 1L;
        for (final Component child : component.children()) {
            count += clickCount(child);
        }
        return count;
    }

    private static void testPreGamePistolAndBed() {
        eq(10, PreGameRules.PISTOL_MAGAZINE, "pre-game magazine is 10");
        eq(999, PreGameRules.PISTOL_RESERVE, "pre-game reserve is 999");
        eq(60L, PreGameRules.RETURN_TO_LOBBY_DELAY_TICKS, "bed waits 3 seconds (60 ticks)");
        for (final WeaponType type : WeaponType.values()) {
            eq(type == WeaponType.PISTOL, PreGameRules.isCountdownUsable(type),
                    "only Pistol is usable during COUNTDOWN: " + type.getId());
        }
        eq(4, HotbarLayout.CENTER_SLOT, "settings/skill centre is hotbar slot 5 (index 4)");
        eq(8, HotbarLayout.LAST_PERK_SLOT, "return bed occupies the last hotbar slot");

        final GamePlayer p = player(501L, "PreGame");
        p.prepareForCountdown();
        final WeaponState state = p.getPistol();
        eq(10, state.getAmmoInMagazine(), "pre-game pistol magazine starts 10");
        eq(999, state.getReserveAmmo(), "pre-game pistol reserve starts 999");
        eq(Long.MIN_VALUE, state.getNextFireAtMillis(), "pre-game pistol starts with no cooldown");
        for (int i = 0; i < 10; i++) {
            eq(WeaponState.FireResult.FIRED, state.tryFire(1_000L + i * 1_000L),
                    "pre-game Pistol shot " + (i + 1) + " fires");
        }
        eq(0, state.getAmmoInMagazine(), "10 shots empty the pre-game magazine");
        eq(999, state.getReserveAmmo(), "10 shots do not consume the 999 reserve");
        eq(WeaponState.FireResult.EMPTY, state.tryFire(20_000L), "an empty pre-game magazine reports EMPTY");
        check(state.beginReload(20_000L), "pre-game pistol can reload");
        check(state.tick(21_500L), "1.5 s reload settles");
        eq(10, state.getAmmoInMagazine(), "reload refills to the 10-round magazine");
        eq(989, state.getReserveAmmo(), "reload moves 10 of the 999 reserve rounds");
        p.resetPistolForGameStart();
        eq(10, state.getAmmoInMagazine(), "game start resets magazine to normal 10");
        eq(300, state.getReserveAmmo(), "game start resets reserve to normal 300");
        eq(Long.MIN_VALUE, state.getNextFireAtMillis(), "game start clears pre-game shot cooldown");
    }

    private static void testGuideContent() {
        final List<Component> pages = GuideBook.pages();
        eq(2, pages.size(), "guide has two captured pages");
        final String page1 = PlainTextComponentSerializer.plainText().serialize(pages.get(0));
        final String page2 = PlainTextComponentSerializer.plainText().serialize(pages.get(1));
        for (final String expected : List.of("Hypixel僵尸末日", "射击僵尸获取金钱",
                "使用金钱打开大门来探索整张地图", "隐藏", "控制")) {
            check(page1.contains(expected), "guide page 1 contains " + expected);
        }
        for (final String expected : List.of("控制", "右键点击以射击", "左键点击以装填",
                "按住SHIFT来修复窗户和救援队友", "右键点击使用机器和武器商店", "隐藏", "返回")) {
            check(page2.contains(expected), "guide page 2 contains " + expected);
        }
        eq(2L, clickCount(pages.get(0)), "page 1 has hide + page-2 links");
        eq(2L, clickCount(pages.get(1)), "page 2 has hide + back links");
    }

    private static void testInventorySlotRules() {
        final InventorySlotRules.ItemKind gun = InventorySlotRules.ItemKind.GUN;
        for (final GamePhase phase : GamePhase.values()) {
            check(InventorySlotRules.allowedAt(gun, 1, phase), "gun slot 2 allowed " + phase);
            check(InventorySlotRules.allowedAt(gun, 2, phase), "gun slot 3 allowed " + phase);
            check(InventorySlotRules.allowedAt(gun, 3, phase), "gun slot 4 allowed " + phase);
            check(!InventorySlotRules.allowedAt(gun, 0, phase), "gun not movable to slot 1 " + phase);
            check(!InventorySlotRules.allowedAt(gun, 4, phase), "gun not movable to centre " + phase);
            check(!InventorySlotRules.allowedAt(gun, 5, phase), "gun not movable to slot 6 " + phase);
            check(!InventorySlotRules.allowedAt(gun, InventorySlotRules.NOT_HOTBAR, phase),
                    "gun not movable to backpack/armor/offhand " + phase);
        }
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUIDE, 0, GamePhase.COUNTDOWN),
                "Guide at slot 1 only during COUNTDOWN");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUIDE, 0, GamePhase.RUNNING),
                "Guide disappears in RUNNING layout");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.MELEE, 0, GamePhase.RUNNING),
                "Knife/Puncher at slot 1 in RUNNING");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.MELEE, 0, GamePhase.COUNTDOWN),
                "no melee item in COUNTDOWN layout");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.SKILL, 4, GamePhase.RUNNING),
                "Skill at centre during RUNNING");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.SETTINGS, 4, GamePhase.COUNTDOWN),
                "Settings at centre during COUNTDOWN");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.SETTINGS, 4, GamePhase.RUNNING),
                "Settings cannot stay at centre after RUNNING starts");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.BED, 8, GamePhase.COUNTDOWN),
                "Return bed at last slot during COUNTDOWN");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.BED, 8, GamePhase.RUNNING),
                "Return bed disappears after RUNNING starts");
        for (int slot = 6; slot <= 8; slot++) {
            check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.PERK, slot, GamePhase.RUNNING),
                    "Perk display slot " + (slot + 1) + " allowed");
            check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.PERK, slot, GamePhase.COUNTDOWN),
                    "no Perk display placeholder in COUNTDOWN at " + (slot + 1));
        }
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.OTHER, InventorySlotRules.NOT_HOTBAR,
                GamePhase.RUNNING), "normal items allowed in backpack/armor/offhand");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.OTHER, 2, GamePhase.RUNNING),
                "normal items cannot occupy reserved gun slots");
        check(InventorySlotRules.isMovable(gun), "guns/gun placeholders are rearrangeable");
        for (final InventorySlotRules.ItemKind locked : List.of(
                InventorySlotRules.ItemKind.MELEE, InventorySlotRules.ItemKind.SKILL,
                InventorySlotRules.ItemKind.PERK, InventorySlotRules.ItemKind.GUIDE,
                InventorySlotRules.ItemKind.SETTINGS, InventorySlotRules.ItemKind.BED)) {
            check(!InventorySlotRules.isMovable(locked), "locked loadout item " + locked);
            check(InventorySlotRules.isProtected(locked), "protected loadout item " + locked);
        }
        check(InventorySlotRules.isMovable(InventorySlotRules.ItemKind.OTHER),
                "ordinary non-loadout items stay movable in normal container slots");
        check(!InventorySlotRules.isProtected(InventorySlotRules.ItemKind.OTHER),
                "ordinary items are not protected loadout items");

        final InventorySlotRules.ItemKind placeholder = InventorySlotRules.ItemKind.GUN_PLACEHOLDER;
        for (final GamePhase phase : GamePhase.values()) {
            for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= HotbarLayout.LAST_GUN_SLOT; slot++) {
                check(InventorySlotRules.allowedAt(placeholder, slot, phase),
                        "gun placeholder allowed in gun slot " + slot + " " + phase);
            }
            check(!InventorySlotRules.allowedAt(placeholder, 0, phase),
                    "gun placeholder not allowed in the melee slot " + phase);
            check(!InventorySlotRules.allowedAt(placeholder, InventorySlotRules.NOT_HOTBAR, phase),
                    "gun placeholder not allowed in backpack/armor/offhand " + phase);
        }
        check(InventorySlotRules.isMovable(placeholder), "gun placeholder may swap between gun slots");
        check(InventorySlotRules.isProtected(placeholder), "gun placeholder is protected from drops");
    }

    /**
     * User feedback 2026-12-23: clicking a slot with a gun on the cursor must
     * never leave the swapped-out placeholder dye on the cursor (it could not
     * be dropped). The gun goes into the slot and the cursor becomes air; a gun
     * clicked anywhere it may not live goes back into a gun slot and the cursor
     * is cleared. A placeholder is never picked up with an empty cursor.
     */
    private static void testInventoryClickRules() {
        final InventorySlotRules.ItemKind empty = InventorySlotRules.ItemKind.EMPTY;
        final InventorySlotRules.ItemKind gun = InventorySlotRules.ItemKind.GUN;
        final InventorySlotRules.ItemKind placeholder = InventorySlotRules.ItemKind.GUN_PLACEHOLDER;
        final InventorySlotRules.ItemKind other = InventorySlotRules.ItemKind.OTHER;
        final int gunSlot = HotbarLayout.FIRST_GUN_SLOT;
        final int backpack = InventorySlotRules.NOT_HOTBAR;

        eq(InventorySlotRules.ClickAction.DENY,
                InventorySlotRules.decideClick(empty, placeholder, gunSlot, GamePhase.RUNNING),
                "empty cursor never picks up a placeholder dye");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(empty, gun, gunSlot, GamePhase.RUNNING),
                "empty cursor can still pick up a real gun");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(empty, other, backpack, GamePhase.RUNNING),
                "empty cursor can still pick up an ordinary item");

        eq(InventorySlotRules.ClickAction.PLACE_GUN_CLEAR_CURSOR,
                InventorySlotRules.decideClick(gun, placeholder, gunSlot, GamePhase.RUNNING),
                "gun into a placeholder gun slot: gun goes in, cursor becomes air");
        eq(InventorySlotRules.ClickAction.PLACE_GUN_CLEAR_CURSOR,
                InventorySlotRules.decideClick(gun, placeholder, HotbarLayout.LAST_GUN_SLOT, GamePhase.COUNTDOWN),
                "placeholder swap rule holds in COUNTDOWN too");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(gun, empty, gunSlot, GamePhase.RUNNING),
                "gun into an empty gun slot is a normal placement");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(gun, gun, gunSlot, GamePhase.RUNNING),
                "gun-for-gun swap between gun slots stays allowed");

        for (final int slot : List.of(0, 4, 5, 6, 7, 8, backpack)) {
            eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                    InventorySlotRules.decideClick(gun, empty, slot, GamePhase.RUNNING),
                    "gun clicked onto an empty non-gun slot " + slot + " returns to a gun slot");
            eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                    InventorySlotRules.decideClick(gun, other, slot, GamePhase.RUNNING),
                    "gun clicked onto an ordinary item at " + slot + " returns to a gun slot");
        }
        eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                InventorySlotRules.decideClick(gun, InventorySlotRules.ItemKind.MELEE, 0, GamePhase.RUNNING),
                "gun clicked onto the melee slot returns to a gun slot");
        eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                InventorySlotRules.decideClick(gun, placeholder, backpack, GamePhase.RUNNING),
                "stray placeholder in the backpack is never swapped onto the cursor");

        eq(InventorySlotRules.ClickAction.CLEAR_CURSOR,
                InventorySlotRules.decideClick(placeholder, gun, gunSlot, GamePhase.RUNNING),
                "a placeholder already on the cursor is discarded, not swapped with a gun");
        eq(InventorySlotRules.ClickAction.CLEAR_CURSOR,
                InventorySlotRules.decideClick(placeholder, empty, backpack, GamePhase.RUNNING),
                "a placeholder already on the cursor is discarded on any click");

        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(other, empty, backpack, GamePhase.RUNNING),
                "ordinary item into an empty backpack slot is unchanged");
        eq(InventorySlotRules.ClickAction.DENY,
                InventorySlotRules.decideClick(other, placeholder, gunSlot, GamePhase.RUNNING),
                "ordinary item cannot displace a placeholder in a gun slot");
        eq(InventorySlotRules.ClickAction.DENY,
                InventorySlotRules.decideClick(other, empty, gunSlot, GamePhase.RUNNING),
                "ordinary item cannot enter a reserved gun slot");
        eq(InventorySlotRules.ClickAction.DENY,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.MELEE, empty, backpack, GamePhase.RUNNING),
                "locked melee item still cannot leave its role slot");
        eq(InventorySlotRules.ClickAction.DENY,
                InventorySlotRules.decideClick(empty, InventorySlotRules.ItemKind.MELEE, 0, GamePhase.RUNNING),
                "locked melee item still cannot be picked up");

        // Blocked Q/F must trigger the normal reload flow: time + reserve only,
        // never refill() (which instantly restores the reserve to full).
        final WeaponState state = new WeaponState(WeaponType.PISTOL);
        state.consumeAmmo(4);
        final int reserveBefore = state.getReserveAmmo();
        final long now = 10_000L;
        check(state.beginReload(now), "blocked drop/offhand triggers the normal reload");
        eq(6, state.getAmmoInMagazine(), "reload does not instantly fill the magazine");
        check(!state.tick(now + WeaponType.PISTOL.getReloadMillis() - 1L),
                "reload is not instant: it waits for the reload time");
        check(state.tick(now + WeaponType.PISTOL.getReloadMillis()), "reload settles when due");
        eq(WeaponType.PISTOL.getMagazineSize(), state.getAmmoInMagazine(), "reload fills the magazine");
        eq(reserveBefore - 4, state.getReserveAmmo(),
                "reload only moves reserve rounds; the reserve is not refilled to full");
    }

    private static void testPreparationRemoval() {
        final GamePlayer a = player(601L, "A");
        final GamePlayer b = player(602L, "B");
        final GameSession session = new GameSession("aa", List.of(a, b));
        eq(2, session.getPlayers().size(), "two preparation participants");
        eq(a, session.removePlayer(a.getUuid()), "COUNTDOWN participant can leave to lobby");
        eq(null, session.getPlayer(a.getUuid()), "removed participant no longer in session");
        eq(1, session.getPlayers().size(), "one participant remains");
        check(session.markRunning(), "remaining participant starts round");
        eq(null, session.removePlayer(b.getUuid()), "RUNNING participant cannot be removed via pre-game leave");
        eq(1, session.getPlayers().size(), "RUNNING participant remains in session");
        eq("EZ 模式", HudManager.difficultyLabel(GameDifficulty.EZ, true), "EZ sidebar label");
        eq("普通模式", HudManager.difficultyLabel(GameDifficulty.NORMAL, true), "Normal sidebar label");
        eq("RIP", HudManager.difficultyLabel(GameDifficulty.RIP, true), "RIP sidebar label");
        eq("EZ", HudManager.difficultyLabel(null, false), "null difficulty label falls back to EZ");
    }

    private static void testMapDifficultyAllocation() {
        eq(MapDifficultyRules.MapKind.ALIEN_ARCARDIUM, MapDifficultyRules.kindOf("aa"),
                "AA map kind");
        eq(MapDifficultyRules.MapKind.DEAD_END, MapDifficultyRules.kindOf("dead_end"),
                "Dead End alias");
        eq(MapDifficultyRules.MapKind.BAD_BLOOD, MapDifficultyRules.kindOf("BB"),
                "Bad Blood alias");
        eq(MapDifficultyRules.MapKind.PRISON, MapDifficultyRules.kindOf("prison"),
                "Prison map kind");
        for (final String map : List.of("aa", "deadend", "badblood", "prison")) {
            check(MapDifficultyRules.supportsDifficultySelection(map),
                    "map has difficulty selection: " + map);
            check(MapDifficultyRules.requiresThreePlayerParty(map, GameDifficulty.NORMAL),
                    "Normal (old Hard) needs 3+ party on " + map);
            check(MapDifficultyRules.requiresThreePlayerParty(map, GameDifficulty.RIP),
                    "RIP needs 3+ party on " + map);
            check(!MapDifficultyRules.requiresThreePlayerParty(map, GameDifficulty.EZ),
                    "EZ needs no party size on " + map);
        }
        check(!MapDifficultyRules.supportsDifficultySelection("some_future_map"),
                "unknown maps fail closed (no selector)");

        final GamePlayer aa1 = player(701L, "AA1");
        final GameSession aa = new GameSession("aa", List.of(aa1));
        eq(GameDifficulty.NORMAL, aa.getDifficulty(), "AA starts on the default Normal tier");
        check(aa.setDifficulty(GameDifficulty.RIP), "AA session accepts RIP after the 2026-12-23 rule change");
        eq(GameDifficulty.RIP, aa.getDifficulty(), "AA RIP selected");
        check(aa.setDifficulty(GameDifficulty.EZ), "AA can return to EZ during COUNTDOWN");
        check(!aa.isDifficultyLocked(), "AA is not locked while the simulated party size is unchanged");

        final GamePlayer lead = player(711L, "Leader");
        final GamePlayer m2 = player(712L, "Member2");
        final GamePlayer m3 = player(713L, "Member3");
        final java.util.UUID leaderId = lead.getUuid();
        check(MapDifficultyRules.canSelect("deadend", GameDifficulty.EZ, leaderId, leaderId,
                3, 3, GameDifficulty.NORMAL, false),
                "leader can switch back from Normal to EZ with 3 players");
        check(!MapDifficultyRules.canSelect("deadend", GameDifficulty.NORMAL, m2.getUuid(), leaderId,
                3, 3, GameDifficulty.EZ, false),
                "non-leader cannot change difficulty");
        check(MapDifficultyRules.canSelect("deadend", GameDifficulty.NORMAL, leaderId, leaderId,
                3, 3, GameDifficulty.EZ, false), "leader + 3 players unlocks Normal (old Hard)");
        check(!MapDifficultyRules.canSelect("deadend", GameDifficulty.NORMAL, leaderId, leaderId,
                2, 2, GameDifficulty.EZ, false), "duo cannot unlock Normal (old Hard)");
        check(!MapDifficultyRules.canSelect("deadend", GameDifficulty.RIP, leaderId, leaderId,
                3, 2, GameDifficulty.EZ, false), "party below 3 cannot pick RIP");
        check(MapDifficultyRules.canSelect("deadend", GameDifficulty.EZ, leaderId, leaderId,
                2, 2, GameDifficulty.RIP, false), "EZ stays available to every party size");
        check(MapDifficultyRules.canSelect("aa", GameDifficulty.RIP, leaderId, leaderId,
                4, 4, GameDifficulty.EZ, false), "AA can select RIP with a 4-player party");
        check(MapDifficultyRules.canSelect("aa", GameDifficulty.RIP, m2.getUuid(), null,
                4, 4, GameDifficulty.EZ, false),
                "console/RCON-started game with no recorded host lets a participant choose a tier");
        check(!MapDifficultyRules.canSelect("prison", GameDifficulty.RIP, leaderId, leaderId,
                3, 3, GameDifficulty.RIP, false), "selecting the already active tier is a no-op");

        final GameSession de = new GameSession("deadend", List.of(lead, m2, m3));
        check(de.setDifficulty(GameDifficulty.RIP), "leader/3-player session accepts RIP");
        eq(GameDifficulty.RIP, de.getDifficulty(), "RIP selected");
        eq(m3, de.removePlayer(m3.getUuid()), "one member leaves preparation");
        eq(GameDifficulty.RIP, de.getDifficulty(), "difficulty is retained after party shrinks");
        check(de.isDifficultyLocked(), "Normal/RIP selection locks after party drops below 3");
        check(!de.setDifficulty(GameDifficulty.EZ),
                "locked difficulty cannot be changed back to EZ");
        check(!MapDifficultyRules.canSelect("deadend", GameDifficulty.EZ, leaderId, leaderId,
                3, 2, GameDifficulty.RIP, true), "canSelect also respects the party-shrink lock");
    }

    public static void main(final String[] args) {
        testPreGamePistolAndBed();
        testGuideContent();
        testInventorySlotRules();
        testInventoryClickRules();
        testPreparationRemoval();
        testMapDifficultyAllocation();
        System.out.println("PREGAME_RULES_SELFTEST_PASS=" + passed);
    }
}
