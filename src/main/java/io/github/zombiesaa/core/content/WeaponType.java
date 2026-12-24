package io.github.zombiesaa.core.content;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Static catalog of all 27 Alien Arcadium weapon forms across 10 families.
 * Pure enum: no Bukkit/Paper types, no mutable state and no clock.
 *
 * <h2>Data provenance</h2>
 * <p>Numbers are transcribed from {@code 02_数值表/武器数值表.md} (Hypixel
 * Wiki main tables, with the NamuWiki detail table as a cross-check) and
 * {@code 02_数值表/武器资料与机制全解.md} (sections 2.4, 2.5 and 3). The
 * upgrade fee (1500 G per step) comes from section 2.5 of the latter and the
 * task's AA catalog contract. The first four constants and all their getter
 * values are preserved exactly from the earlier four-form catalog.</p>
 *
 * <p>Published data represented here:</p>
 * <ul>
 *   <li>Knife: 6 damage, 1 hit, 10 gold, infinite ammo, 0.5 s interval,
 *       melee; unchanged.</li>
 *   <li>Pistol: base unchanged; Ultimate 6 damage x 2 projectiles, 10 gold,
 *       14/450 ammo, 0.4 s fire, 1.0 s reload.</li>
 *   <li>Rifle: base unchanged; Ultimate 8 damage, 7 gold, 35/320 ammo,
 *       0.2 s fire, 1.0 s reload.</li>
 *   <li>Shotgun: base unchanged; Ultimate 4.5 damage x 10 pellets, 8 gold
 *       per pellet, 5/80 ammo, 1.0 s fire, 1.0 s reload.</li>
 *   <li>Flamethrower: 2 damage, 1 hit, 4 gold, 50/350 ammo, 0.1 s fire,
 *       3.0 s reload; Ultimate keeps damage/gold/magazine, has 50/500 ammo,
 *       0.1 s fire and 1.8 s reload.</li>
 *   <li>Gold Digger: base 6 damage, 10 gold, 7/70 ammo, 0.5 s fire, 1.5 s
 *       reload; tiers I-V have 8/10/12/15/20 damage, 10 gold, and published
 *       endpoints I = 10/100 ammo, 0.45 s fire, 1.4 s reload and V =
 *       25/250 ammo, 0.25 s fire, 1.0 s reload.</li>
 *   <li>The Puncher: 6 damage, 1 hit, 10 gold, infinite ammo, 0.5 s
 *       interval, melee; base hits 3 targets with a 5 s special cooldown,
 *       Upgraded hits 5 targets with a 3 s cooldown.</li>
 *   <li>Zombie Zapper: 12 damage, 15 gold, 10/100 ammo, 0.5 s fire, 2.0 s
 *       reload, 4 total chain targets; Ultimate 18 damage, 15 gold, 10/120
 *       ammo, 0.5 s fire, 1.5 s reload, 5 total chain targets.</li>
 *   <li>Rainbow Rifle: the unawakened base fires a three-projectile burst
 *       (5 damage, 5 gold each, 30/240 ammo, 1.5 s reload); every upgraded
 *       form I/II/III fires four projectiles (6/6.5/7 damage per projectile,
 *       5 gold, 36/39/42 magazine, 288/312/336 reserve, 1.0 s reload). This
 *       corrects an earlier misreading: the local Wiki table says base = 3
 *       shots and upgraded = 4 shots at every tier, not a progressive
 *       1/2/3/4 count. Fire interval is tuned to 0.25 s base / 0.20 s upgraded
 *       after client feedback (the published 0.4/0.3 s cadence felt too
 *       slow). Each trigger launches its rounds one per server tick (50 ms; a
 *       [remake] interval, sources publish no per-projectile gap) with a
 *       visible 2.5 deg half-angle fan and consumes one magazine round per
 *       projectile (base 3, upgraded 4).</li>
 *   <li>Double Barrel Shotgun: base 7 damage x 9 pellets, 8 gold per pellet,
 *       2/20 ammo, 0.3 s fire, 3.0 s reload; tiers I/II/III are 7/8/8
 *       damage x 9 pellets, 2/30, 2/36 and 2/42 ammo, 0.3 s fire and
 *       2.5/2.3/2.0 s reload.</li>
 * </ul>
 *
 * <h2>How table columns are modelled</h2>
 * <ul>
 *   <li>{@link #getPellets()} is the number of projectiles/rays per trigger
 *       pull: Ultimate Pistol has 2 ("一次两发"), Rainbow Rifle has 3 base
 *       or 4 upgraded, DBSG has 9 pellets and Shotgun has 10.
 *       {@link #getAmmoPerTrigger()} is the number of magazine rounds a
 *       complete trigger pull spends for multi-shot hitscan bursts (Ultimate
 *       Pistol 2, Rainbow Rifle 3 base and 4 upgraded). Since 2026-12-19 each
 *       burst projectile consumes exactly one round at the moment it fires
 *       (the magazine visibly ticks down one by one), not the whole burst up
 *       front; Shotgun/DBSG still consume one shell for all their pellets.</li>
 *   <li>{@link #getHitGold()} is the base gold per projectile hit at 100%
 *       multiplier; critical-hit gold multipliers are outside this data
 *       layer.</li>
 *   <li>{@link #getSpreadDegrees()} is a half-angle in degrees: it is the
 *       Shotgun/DBSG per-pellet spread half-angle, the Rainbow Rifle multi-shot
 *       half-angle, or the Flamethrower aim-assist half-angle. It is 0 for
 *       precise single-ray weapons.</li>
 *   <li>{@link #isMelee()} is true for Knife and both Puncher forms. Those
 *       same forms are the infinite-ammo weapons and carry 0 magazine,
 *       reserve and reload time.</li>
 *   <li>{@link #getSpecialTargets()} is 0 when a form has no special target
 *       count. For Puncher it is the total number of targets hit (3 base /
 *       5 upgraded); for Zapper it is the total chain targets including the
 *       primary hit (4 base / 5 ultimate, per the Wiki main table).</li>
 *   <li>{@link #getSpecialCooldownMillis()} is the Puncher knockback
 *       cooldown (5000 ms base / 3000 ms upgraded) and 0 elsewhere.</li>
 *   <li>{@link #getUpgradeCost()} returns {@link #UPGRADE_COST} (1500 G) for
 *       every form with a next tier and 0 for a maxed or non-upgradable
 *       form; callers should check {@link #isUpgradable()} first. Gold
 *       Digger's five steps total 7500 G, matching the documented "满级约
 *       7500 G" figure.</li>
 * </ul>
 *
 * <h2>[remake] assumptions (not published by the source tables)</h2>
 * <ul>
 *   <li>Gold Digger II-IV magazine/reserve/fire/reload values are linearly
 *       interpolated between the published I and V anchors, rounded half-up
 *       to whole rounds for magazine/reserve: magazine 10/14/18/21/25;
 *       reserve 100/138/175/213/250; fire interval 450/400/350/300/250 ms;
 *       reload 1400/1300/1200/1100/1000 ms. Damage 8/10/12/15/20 is
 *       published exactly. The summary row's fire endpoint of 0.2 s
 *       conflicts with the detailed NamuWiki table and the task's V = 0.25 s
 *       value; 0.25 s is used.</li>
 *   <li>Rainbow Rifle multi-shot half-angle is 2.5 degrees for base and all
 *       tiers. The source only says "一次 3/4 发" (base 3, upgraded 4) and
 *       does not publish a spread; 0.5 degrees was too tight to read as
 *       multi-shot, so 2.5
 *       degrees is a documented {@code [remake]} gameplay-visibility choice.</li>
 *   <li>Double Barrel Shotgun pellet-spread half-angle is 8 degrees for base and
 *       all tiers (matching the Shotgun after the per-pellet remake); the
 *       source publishes no spread. {@code [remake]}.</li>
 *   <li>Flamethrower is a single-target short-range jet, NOT a multi-target
 *       cone (the earlier cone behaved like the Double Barrel Shotgun and was
 *       reported as confused with it). Its 12 degree value is only a narrow
 *       aim-assist half-angle for picking the one nearest target; flame range
 *       is 8.0 blocks for both forms. The source publishes neither.
 *       {@code [remake]}. The range is exposed separately as
 *       {@link #getFlameRange()} because it is not a spread value.</li>
 *   <li>Zapper chain radius is 6.0 blocks for both forms; the source only
 *       publishes the target count (4 total / 5 total), not the radius.
 *       {@code [remake]}.</li>
 *   <li>DBSG uses the Wiki main table's 7x9 / 8x9 pellet counts (9 pellets
 *       for every tier). The NamuWiki detail row's 8x10 for tier III is
 *       deliberately not used, per the primary-source rule in the task.</li>
 *   <li>New lowercase ids, display names with tier suffixes ("Gold Digger
 *       II", "Rainbow Rifle III", etc.) and tier labels are catalog
 *       conventions chosen for this remake, not official strings. The first
 *       four ids are frozen for PDC compatibility.</li>
 * </ul>
 */
public enum WeaponType {
    /** Starting melee weapon; unchanged from the original four-form catalog. */
    KNIFE("knife", "Knife", WeaponFamily.KNIFE, 0, "Base",
            6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
            ShotBehavior.MELEE, 0, 0L, 0.0, false, 0.0),
    /** Starting pistol; unchanged from the original four-form catalog. */
    PISTOL("pistol", "Pistol", WeaponFamily.PISTOL, 0, "Base",
            6.0, 1, 10L, 10, 300, 500L, 1500L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Base rifle; unchanged from the original four-form catalog. */
    RIFLE("rifle", "Rifle", WeaponFamily.RIFLE, 0, "Base",
            6.0, 1, 7L, 32, 288, 200L, 1500L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Base shotgun; per-pellet firing with an 18 degree spread half-angle ([remake] AOE blast). */
    SHOTGUN("shotgun", "Shotgun", WeaponFamily.SHOTGUN, 0, "Base",
            4.5, 10, 8L, 5, 65, 1400L, 1500L, false, false, 18.0,
            ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /** Ultimate Pistol: 6 damage x 2 projectiles ("一次两发"), 10 gold. */
    PISTOL_ULTIMATE("pistol_ultimate", "Ultimate Pistol", WeaponFamily.PISTOL, 1, "Ultimate",
            6.0, 2, 10L, 14, 450, 400L, 1000L, false, false, 0.0,
            ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Ultimate Rifle: 8 damage, 7 gold, 35/320 ammo. */
    RIFLE_ULTIMATE("rifle_ultimate", "Ultimate Rifle", WeaponFamily.RIFLE, 1, "Ultimate",
            8.0, 1, 7L, 35, 320, 200L, 1000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Ultimate Shotgun: 4.5 damage x 10 pellets, 8 gold per pellet, 5/80 ammo; 18 degree spread ([remake] AOE). */
    SHOTGUN_ULTIMATE("shotgun_ultimate", "Ultimate Shotgun", WeaponFamily.SHOTGUN, 1, "Ultimate",
            4.5, 10, 8L, 5, 80, 1000L, 1000L, false, false, 18.0,
            ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /** Flamethrower base: single-target jet; [remake] 12 degree aim-assist fan and 8 block range. */
    FLAMETHROWER("flamethrower", "Flamethrower", WeaponFamily.FLAMETHROWER, 0, "Base",
            2.0, 1, 4L, 50, 350, 100L, 3000L, false, false, 12.0,
            ShotBehavior.FLAME_STREAM, 0, 0L, 0.0, true, 8.0),
    /** Ultimate Flamethrower: 50/500 ammo and 1.8 s reload; [remake] cone/range as base. */
    FLAMETHROWER_ULTIMATE("flamethrower_ultimate", "Ultimate Flamethrower", WeaponFamily.FLAMETHROWER, 1,
            "Ultimate", 2.0, 1, 4L, 50, 500, 100L, 1800L, false, false, 12.0,
            ShotBehavior.FLAME_STREAM, 0, 0L, 0.0, true, 8.0),
    /** Gold Digger base: 6 damage, 10 gold, 7/70 ammo. */
    GOLD_DIGGER("gold_digger", "Gold Digger", WeaponFamily.GOLD_DIGGER, 0, "Base",
            6.0, 1, 10L, 7, 70, 500L, 1500L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Gold Digger I: published damage/ammo anchors; intermediate tiers are [remake] interpolations. */
    GOLD_DIGGER_I("gold_digger_i", "Gold Digger I", WeaponFamily.GOLD_DIGGER, 1, "I",
            8.0, 1, 10L, 10, 100, 450L, 1400L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Gold Digger II: damage 10 published; 14/138/400 ms/1300 ms are [remake] interpolations. */
    GOLD_DIGGER_II("gold_digger_ii", "Gold Digger II", WeaponFamily.GOLD_DIGGER, 2, "II",
            10.0, 1, 10L, 14, 138, 400L, 1300L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Gold Digger III: damage 12 published; 18/175/350 ms/1200 ms are [remake] interpolations. */
    GOLD_DIGGER_III("gold_digger_iii", "Gold Digger III", WeaponFamily.GOLD_DIGGER, 3, "III",
            12.0, 1, 10L, 18, 175, 350L, 1200L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Gold Digger IV: damage 15 published; 21/213/300 ms/1100 ms are [remake] interpolations. */
    GOLD_DIGGER_IV("gold_digger_iv", "Gold Digger IV", WeaponFamily.GOLD_DIGGER, 4, "IV",
            15.0, 1, 10L, 21, 213, 300L, 1100L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Gold Digger V: published 20 damage, 10 gold, 25/250 ammo, 0.25 s fire, 1.0 s reload. */
    GOLD_DIGGER_V("gold_digger_v", "Gold Digger V", WeaponFamily.GOLD_DIGGER, 5, "V",
            20.0, 1, 10L, 25, 250, 250L, 1000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** The Puncher base: infinite melee-area weapon, 3 targets per hit, 5 s special cooldown. */
    PUNCHER("puncher", "The Puncher", WeaponFamily.PUNCHER, 0, "Base",
            6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
            ShotBehavior.PUNCHER, 3, 5000L, 0.0, false, 0.0),
    /** Upgraded Puncher: 5 targets per hit, 3 s special cooldown; otherwise as base. */
    PUNCHER_UPGRADED("puncher_upgraded", "Upgraded Puncher", WeaponFamily.PUNCHER, 1, "Upgraded",
            6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
            ShotBehavior.PUNCHER, 5, 3000L, 0.0, false, 0.0),
    /** Zombie Zapper base: 12 damage, 15 gold, 10/100 ammo, 2.0 s reload, 4 total chain targets. */
    ZAPPER("zapper", "Zombie Zapper", WeaponFamily.ZAPPER, 0, "Base",
            12.0, 1, 15L, 10, 100, 500L, 2000L, false, false, 0.0,
            ShotBehavior.CHAIN_LIGHTNING, 4, 0L, 6.0, false, 0.0),
    /** Ultimate Zombie Zapper: 18 damage, 15 gold, 10/120 ammo, 1.5 s reload, 5 total chain targets. */
    ZAPPER_ULTIMATE("zapper_ultimate", "Ultimate Zombie Zapper", WeaponFamily.ZAPPER, 1, "Ultimate",
            18.0, 1, 15L, 10, 120, 500L, 1500L, false, false, 0.0,
            ShotBehavior.CHAIN_LIGHTNING, 5, 0L, 6.0, false, 0.0),
    /** Rainbow Rifle base: unawakened 3-shot burst, 5 damage each, 5 gold, 30/240 ammo; 0.25 s cadence is feedback-tuned [remake]. */
    RAINBOW_RIFLE("rainbow_rifle", "Rainbow Rifle", WeaponFamily.RAINBOW_RIFLE, 0, "Base",
            5.0, 3, 5L, 30, 240, 250L, 1500L, false, false, 2.5,
            ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rainbow Rifle I: 6 damage x 4-shot burst, 5 gold, 36/288 ammo; 0.20 s cadence is feedback-tuned [remake]. */
    RAINBOW_RIFLE_I("rainbow_rifle_i", "Rainbow Rifle I", WeaponFamily.RAINBOW_RIFLE, 1, "I",
            6.0, 4, 5L, 36, 288, 200L, 1000L, false, false, 2.5,
            ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rainbow Rifle II: 6.5 damage x 4-shot burst, 5 gold, 39/312 ammo; 0.20 s cadence is feedback-tuned [remake]. */
    RAINBOW_RIFLE_II("rainbow_rifle_ii", "Rainbow Rifle II", WeaponFamily.RAINBOW_RIFLE, 2, "II",
            6.5, 4, 5L, 39, 312, 200L, 1000L, false, false, 2.5,
            ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rainbow Rifle III: 7 damage x 4-shot burst, 5 gold, 42/336 ammo; 0.20 s cadence is feedback-tuned [remake]. */
    RAINBOW_RIFLE_III("rainbow_rifle_iii", "Rainbow Rifle III", WeaponFamily.RAINBOW_RIFLE, 3, "III",
            7.0, 4, 5L, 42, 336, 200L, 1000L, false, false, 2.5,
            ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Double Barrel Shotgun base: 7 damage x 9 pellets, 8 gold, 2/20 ammo, 3.0 s reload; [remake] 14 degree spread. */
    DOUBLE_BARREL_SHOTGUN("double_barrel_shotgun", "Double Barrel Shotgun", WeaponFamily.DOUBLE_BARREL_SHOTGUN,
            0, "Base", 7.0, 9, 8L, 2, 20, 300L, 3000L, false, false, 14.0,
            ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /** DBSG I: 7 damage x 9 pellets, 8 gold, 2/30 ammo, 2.5 s reload; [remake] 14 degree spread. */
    DOUBLE_BARREL_SHOTGUN_I("double_barrel_shotgun_i", "Double Barrel Shotgun I",
            WeaponFamily.DOUBLE_BARREL_SHOTGUN, 1, "I", 7.0, 9, 8L, 2, 30, 300L, 2500L,
            false, false, 14.0, ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /** DBSG II: 8 damage x 9 pellets, 8 gold, 2/36 ammo, 2.3 s reload; [remake] 14 degree spread. */
    DOUBLE_BARREL_SHOTGUN_II("double_barrel_shotgun_ii", "Double Barrel Shotgun II",
            WeaponFamily.DOUBLE_BARREL_SHOTGUN, 2, "II", 8.0, 9, 8L, 2, 36, 300L, 2300L,
            false, false, 14.0, ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /** DBSG III: 8 damage x 9 pellets, 8 gold, 2/42 ammo, 2.0 s reload; [remake] 14 degree spread. */
    DOUBLE_BARREL_SHOTGUN_III("double_barrel_shotgun_iii", "Double Barrel Shotgun III",
            WeaponFamily.DOUBLE_BARREL_SHOTGUN, 3, "III", 8.0, 9, 8L, 2, 42, 300L, 2000L,
            false, false, 14.0, ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0),
    /**
     * Sniper (P7 R7-02, map-only Standard30 shop weapon — Dead End / Bad Blood
     * / Prison; AA never sells it). Published Wiki main-table row: 20 damage,
     * 40 reserve / 4 magazine, 1.5 s fire interval, 2.0 s reload, 30 hit gold
     * (45 on a critical). Appended after the 27 AA forms so AA ordinals are
     * unchanged; {@link #isAlienArcadium()} returns false.
     */
    SNIPER("sniper", "Sniper", WeaponFamily.SNIPER, 0, "Base",
            20.0, 1, 30L, 4, 40, 1500L, 2000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Ultimate Sniper (Ultimate Machine upgrade of {@link #SNIPER}): 30
     * damage, 60 reserve / 5 magazine, 1.5 s fire interval, 1.0 s reload,
     * 30 hit gold. Published Wiki main-table row.
     */
    SNIPER_ULTIMATE("sniper_ultimate", "Ultimate Sniper", WeaponFamily.SNIPER, 1, "Ultimate",
            30.0, 1, 30L, 5, 60, 1500L, 1000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Rocket Launcher (map-only Standard30 family, sold by Dead End / Prison).
     * Published Wiki main table: 15 damage, 20 reserve / 4 magazine, 2.0 s
     * fire interval, 3.0 s reload, 20 hit gold. Its rocket explodes at the
     * impact point; the direct target takes double damage and a critical is
     * impossible. Blast radius and splash falloff are documented [remake]
     * values in {@code RocketLauncherRules}.
     */
    ROCKET_LAUNCHER("rocket_launcher", "Rocket Launcher", WeaponFamily.ROCKET_LAUNCHER, 0, "Base",
            15.0, 1, 20L, 4, 20, 2000L, 3000L, false, false, 0.0,
            ShotBehavior.EXPLOSIVE, 0, 0L, 0.0, false, 0.0),
    /**
     * Ultimate Rocket Launcher: published 20 damage, 32 reserve / 4 magazine,
     * 1.5 s fire interval, 2.0 s reload, 20 hit gold; same [remake] blast
     * radius/falloff as the base form.
     */
    ROCKET_LAUNCHER_ULTIMATE("rocket_launcher_ultimate", "Ultimate Rocket Launcher",
            WeaponFamily.ROCKET_LAUNCHER, 1, "Ultimate",
            20.0, 1, 20L, 4, 32, 1500L, 2000L, false, false, 0.0,
            ShotBehavior.EXPLOSIVE, 0, 0L, 0.0, false, 0.0),
    /**
     * Elder Gun (map-only Standard30 Lucky Chest weapon, Dead End / Bad
     * Blood). Published Wiki main table: 15 damage, 60 reserve / 4 magazine,
     * 0.9 s fire interval, 2.0 s reload, 20 hit gold. Fires a long beam with
     * unlimited penetration and stuns surviving targets; see
     * {@code ElderGunRules} for the [remake] stun duration.
     */
    ELDER_GUN("elder_gun", "Elder Gun", WeaponFamily.ELDER_GUN, 0, "Base",
            15.0, 1, 20L, 4, 60, 900L, 2000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Ultimate Elder Gun: published 20 damage, 100 reserve / 4 magazine,
     * 0.8 s fire interval, 2.0 s reload, 20 hit gold; same unlimited
     * penetration / stun as the base form.
     */
    ELDER_GUN_ULTIMATE("elder_gun_ultimate", "Ultimate Elder Gun",
            WeaponFamily.ELDER_GUN, 1, "Ultimate",
            20.0, 1, 20L, 4, 100, 800L, 2000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Zombie Soaker (map-only Standard30 Lucky Chest weapon, Dead End / Bad
     * Blood). Published Wiki main table: 5 damage, 256 reserve / 32 magazine,
     * 0.2 s fire interval, 1.5 s reload, 5 hit gold. Deals 3x damage against
     * fire-type enemies; see {@code ZombieSoakerRules}.
     */
    ZOMBIE_SOAKER("zombie_soaker", "Zombie Soaker", WeaponFamily.ZOMBIE_SOAKER, 0, "Base",
            5.0, 1, 5L, 32, 256, 200L, 1500L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Ultimate Zombie Soaker: published 8 damage, 320 reserve / 32 magazine,
     * 0.2 s fire interval, 1.0 s reload, 5 hit gold. 4x damage against
     * fire-type enemies.
     */
    ZOMBIE_SOAKER_ULTIMATE("zombie_soaker_ultimate", "Ultimate Zombie Soaker",
            WeaponFamily.ZOMBIE_SOAKER, 1, "Ultimate",
            8.0, 1, 5L, 32, 320, 200L, 1000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Blow Dart (map-only Standard30 Lucky Chest weapon, Dead End / Bad
     * Blood). Published Wiki main table: 10 damage, 100 reserve / 10
     * magazine, 0.5 s fire interval, 3.0 s reload, 20 hit gold. A hit poisons
     * (1 HP / 0.5 s, [remake] 4 s duration) and slows.
     */
    BLOW_DART("blow_dart", "Blow Dart", WeaponFamily.BLOW_DART, 0, "Base",
            10.0, 1, 20L, 10, 100, 500L, 3000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Ultimate Blow Dart: damage/hit gold unchanged (NamuWiki detail row),
     * reserve 100 -> 150, fire 0.5 s -> 0.3 s, reload 3.0 s -> 1.8 s.
     */
    BLOW_DART_ULTIMATE("blow_dart_ultimate", "Ultimate Blow Dart",
            WeaponFamily.BLOW_DART, 1, "Ultimate",
            10.0, 1, 20L, 10, 150, 300L, 1800L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Nail Gun base (Prison-only, 820 G). NamuWiki B-level per-tier table
     * (2026-12-24 verification): damage 1.5, reserve 350, magazine 16,
     * 0.30 s fire, 2.0 s reload, hit gold 3. Very short range is enforced by
     * {@link NailGunRules#EFFECTIVE_RANGE} ({@code [remake]}, no published
     * numeric range). Other tiers use their exact table rows below.
     */
    NAIL_GUN("nail_gun", "Nail Gun", WeaponFamily.NAIL_GUN, 0, "Base",
            1.5, 1, 3L, 16, 350, 300L, 2000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Nail Gun I (NamuWiki B): damage 2.5, reserve 650, magazine 36, 0.20 s fire, 1.7 s reload, hit gold 3. */
    NAIL_GUN_I("nail_gun_i", "Nail Gun I", WeaponFamily.NAIL_GUN, 1, "I",
            2.5, 1, 3L, 36, 650, 200L, 1700L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Nail Gun II (NamuWiki B): damage 3.5, reserve 900, magazine 42, 0.15 s fire, 1.4 s reload, hit gold 3. */
    NAIL_GUN_II("nail_gun_ii", "Nail Gun II", WeaponFamily.NAIL_GUN, 2, "II",
            3.5, 1, 3L, 42, 900, 150L, 1400L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Nail Gun III (NamuWiki B): damage 5, reserve 1200, magazine 64, 0.10 s fire, 1.1 s reload, hit gold 3. */
    NAIL_GUN_III("nail_gun_iii", "Nail Gun III", WeaponFamily.NAIL_GUN, 3, "III",
            5.0, 1, 3L, 64, 1200, 100L, 1100L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Rail Gun base (Prison-only, 820 G), NamuWiki B-level per-tier table:
     * 5 damage x 10 bullets per shot, reserve 12, magazine 1, 1.0 s fire,
     * 5.0 s reload, hit gold 5. Fully piercing volley.
     */
    RAIL_GUN("rail_gun", "Rail Gun", WeaponFamily.RAIL_GUN, 0, "Base",
            5.0, 10, 5L, 1, 12, 1000L, 5000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rail Gun I (NamuWiki B): 6 x 10, reserve 18, magazine 2, 0.9 s fire, 4.0 s reload, hit gold 5. */
    RAIL_GUN_I("rail_gun_i", "Rail Gun I", WeaponFamily.RAIL_GUN, 1, "I",
            6.0, 10, 5L, 2, 18, 900L, 4000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rail Gun II (NamuWiki B): 7 x 10, reserve 24, magazine 2, 0.8 s fire, 3.2 s reload, hit gold 5. */
    RAIL_GUN_II("rail_gun_ii", "Rail Gun II", WeaponFamily.RAIL_GUN, 2, "II",
            7.0, 10, 5L, 2, 24, 800L, 3200L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /** Rail Gun III (NamuWiki B): 9 x 10, reserve 24, magazine 2, 0.6 s fire, 2.0 s reload, hit gold 5. */
    RAIL_GUN_III("rail_gun_iii", "Rail Gun III", WeaponFamily.RAIL_GUN, 3, "III",
            9.0, 10, 5L, 2, 24, 600L, 2000L, false, false, 0.0,
            ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0),
    /**
     * Black Hole Gun (Prison secret weapon, 2150 G, non-upgradable).
     * NamuWiki B-level table: 20 damage, total ammo 8 (magazine 1 + reserve
     * 7), 2.0 s fire interval, 3.0 s reload, no hit gold (0), roots/pulls
     * enemies ~7 s including bosses. The official 2024-06-26 patch and NamuWiki
     * describe a projectile with initial velocity that explodes once for 20 HP
     * and then pulls/roots enemies; the moving projectile, one-time explosion
     * and sustained seven-second pull are implemented in the runtime. Pull
     * radius/strength and flight speed live in {@link BlackHoleRules}
     * ({@code [remake]}). Hit gold stays 0 officially; the optional Enhanced
     * convenience is {@code GameplayOption.BLACK_HOLE_HIT_GOLD}
     * ({@code [remake only]}).
     */
    BLACK_HOLE_GUN("black_hole_gun", "Black Hole Gun", WeaponFamily.BLACK_HOLE_GUN, 0, "Base",
            20.0, 1, 0L, 1, 7, 2000L, 3000L, false, false, 0.0,
            ShotBehavior.BLACK_HOLE, 0, 0L, 0.0, false, 0.0),
    /**
     * Bowler base (Prison-only melee slot 1, 1200 G). Published: damage 4,
     * hit stun/slow 1.0 s; upgraded Baller deals 6 and slows 1.5 s. It is a
     * melee weapon (infinite ammo). Hit gold 10, stun 1.0 s and single-target
     * behaviour are confirmed by the 2026-12-24 NamuWiki B table. The 0.5 s
     * swing follows the project's Knife/Puncher melee convention (NamuWiki
     * computes DPS using 1.2 s for melee); the high-level Slowness root is a
     * {@code [remake]} implementation detail in {@link BowlerRules}.
     */
    BOWLER("bowler", "Bowler", WeaponFamily.BOWLER, 0, "Base",
            4.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
            ShotBehavior.MELEE, 0, 0L, 0.0, false, 0.0),
    /** Upgraded Bowler ("Baller"): published 6 damage and 1.5 s stun/slow. */
    BALLER("baller", "Baller", WeaponFamily.BOWLER, 1, "Upgraded",
            6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
            ShotBehavior.MELEE, 0, 0L, 0.0, false, 0.0);

    /** Gold cost of one Ultimate Machine upgrade step (1500 G per the AA data). */
    public static final long UPGRADE_COST = 1500L;

    /** Number of AA weapon forms in the frozen R0-04 catalog (27). */
    public static final int AA_FORM_COUNT = 27;

    private static final List<WeaponType> ENTRIES;
    private static final List<WeaponType> AA_ENTRIES;
    private static final List<WeaponType> BASE_TYPES;
    private static final List<WeaponType> AA_BASE_TYPES;
    private static final Map<String, WeaponType> ENTRIES_BY_ID;
    private static final Map<WeaponFamily, WeaponType> BASE_BY_FAMILY;
    private static final Map<WeaponFamily, List<WeaponType>> FORMS_BY_FAMILY;

    static {
        final List<WeaponType> entries = List.of(values());
        final List<WeaponType> aaEntries = new ArrayList<>();
        final List<WeaponType> baseTypes = new ArrayList<>();
        final List<WeaponType> aaBaseTypes = new ArrayList<>();
        final Map<String, WeaponType> byId = new LinkedHashMap<>();
        final Map<WeaponFamily, WeaponType> baseByFamily = new EnumMap<>(WeaponFamily.class);
        final Map<WeaponFamily, List<WeaponType>> formsByFamily = new EnumMap<>(WeaponFamily.class);
        for (final WeaponFamily family : WeaponFamily.values()) {
            formsByFamily.put(family, new ArrayList<>());
        }
        for (final WeaponType type : entries) {
            if (byId.put(type.id, type) != null) {
                throw new IllegalStateException("Duplicate WeaponType id: " + type.id);
            }
            formsByFamily.get(type.family).add(type);
            if (type.upgradeLevel == 0) {
                baseTypes.add(type);
                if (baseByFamily.put(type.family, type) != null) {
                    throw new IllegalStateException("Duplicate base WeaponType for family: " + type.family);
                }
            }
            if (type.isAlienArcadium()) {
                aaEntries.add(type);
                if (type.upgradeLevel == 0) {
                    aaBaseTypes.add(type);
                }
            }
        }
        final Map<WeaponFamily, List<WeaponType>> immutableForms = new EnumMap<>(WeaponFamily.class);
        for (final Map.Entry<WeaponFamily, List<WeaponType>> entry : formsByFamily.entrySet()) {
            immutableForms.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        ENTRIES = entries;
        AA_ENTRIES = List.copyOf(aaEntries);
        BASE_TYPES = List.copyOf(baseTypes);
        AA_BASE_TYPES = List.copyOf(aaBaseTypes);
        ENTRIES_BY_ID = Collections.unmodifiableMap(byId);
        BASE_BY_FAMILY = Collections.unmodifiableMap(baseByFamily);
        FORMS_BY_FAMILY = Collections.unmodifiableMap(immutableForms);
    }

    private final String id;
    private final String displayName;
    private final WeaponFamily family;
    private final int upgradeLevel;
    private final String upgradeTierLabel;
    private final double damage;
    private final int pellets;
    private final long hitGold;
    private final int magazineSize;
    private final int reserveAmmo;
    private final long fireIntervalMillis;
    private final long reloadMillis;
    private final boolean melee;
    private final boolean infiniteAmmo;
    private final double spreadDegrees;
    private final ShotBehavior shotBehavior;
    private final int specialTargets;
    private final long specialCooldownMillis;
    private final double chainRadius;
    private final boolean flame;
    private final double flameRange;

    WeaponType(final String id, final String displayName, final WeaponFamily family,
               final int upgradeLevel, final String upgradeTierLabel,
               final double damage, final int pellets, final long hitGold,
               final int magazineSize, final int reserveAmmo,
               final long fireIntervalMillis, final long reloadMillis,
               final boolean melee, final boolean infiniteAmmo, final double spreadDegrees,
               final ShotBehavior shotBehavior, final int specialTargets,
               final long specialCooldownMillis, final double chainRadius,
               final boolean flame, final double flameRange) {
        this.id = id;
        this.displayName = displayName;
        this.family = family;
        this.upgradeLevel = upgradeLevel;
        this.upgradeTierLabel = upgradeTierLabel;
        this.damage = damage;
        this.pellets = pellets;
        this.hitGold = hitGold;
        this.magazineSize = magazineSize;
        this.reserveAmmo = reserveAmmo;
        this.fireIntervalMillis = fireIntervalMillis;
        this.reloadMillis = reloadMillis;
        this.melee = melee;
        this.infiniteAmmo = infiniteAmmo;
        this.spreadDegrees = spreadDegrees;
        this.shotBehavior = shotBehavior;
        this.specialTargets = specialTargets;
        this.specialCooldownMillis = specialCooldownMillis;
        this.chainRadius = chainRadius;
        this.flame = flame;
        this.flameRange = flameRange;
    }

    /** Stable lowercase id used in item PDC data, e.g. {@code "rifle"} / {@code "shotgun"}. */
    public String getId() {
        return id;
    }

    /** Human-readable name, e.g. {@code "Rifle"} / {@code "Shotgun"} / {@code "Gold Digger V"}. */
    public String getDisplayName() {
        return displayName;
    }

    /** Damage per projectile/pellet hit from the weapon table (Shotgun: per pellet). */
    public double getDamage() {
        return damage;
    }

    /** Projectiles/rays fired per trigger pull; 10 for Shotgun, 2 for Ultimate Pistol, etc. */
    public int getPellets() {
        return pellets;
    }

    /**
     * Magazine rounds a complete trigger pull spends for multi-shot hitscan
     * bursts (Ultimate Pistol 2, Rainbow Rifle 3 base / 4 upgraded). Since
     * 2026-12-19 the burst consumes them <b>one per projectile at fire time</b>
     * (see {@code MultiHitscanBehavior}); the magazine thus decreases one by
     * one during the burst, and a burst interrupted by an empty magazine only
     * pays for the rounds actually fired. Every other firearm consumes one
     * round per trigger (Shotgun/DBSG bundle their pellets into one shell) and
     * returns 1 here.
     */
    public int getAmmoPerTrigger() {
        return shotBehavior == ShotBehavior.MULTI_HITSCAN ? Math.max(1, pellets) : 1;
    }

    /**
     * Base gold for one projectile hit at 100% multiplier, before critical
     * bonuses. Shotgun's 8 G is per pellet. This is the "每发金币" column of
     * the weapon table: gold is earned on hits, not as a separate kill bonus.
     */
    public long getHitGold() {
        return hitGold;
    }

    /** Rounds/shells per full magazine; 0 for unlimited-ammo weapons. */
    public int getMagazineSize() {
        return magazineSize;
    }

    /** Initial (and refill) reserve ammo; 0 for unlimited-ammo weapons. */
    public int getReserveAmmo() {
        return reserveAmmo;
    }

    /** Minimum delay between two trigger pulls, in milliseconds. */
    public long getFireIntervalMillis() {
        return fireIntervalMillis;
    }

    /** Time a reload takes, in milliseconds; 0 when the weapon cannot reload. */
    public long getReloadMillis() {
        return reloadMillis;
    }

    /** Whether this is a melee weapon (Knife and both Puncher forms). */
    public boolean isMelee() {
        return melee;
    }

    /** Whether this weapon is a firearm, i.e. not melee (Knife/Puncher are not). */
    public boolean isFirearm() {
        return !melee;
    }

    /**
     * Whether ammo is unlimited (Knife and both Puncher forms). When true the
     * weapon never consumes ammo, never returns EMPTY and cannot reload.
     */
    public boolean isInfiniteAmmo() {
        return infiniteAmmo;
    }

    /**
     * Half-angle in degrees of the weapon's pellet spread or multi-shot spread.
     * 0 for precise single-ray weapons. Shotgun and Ultimate Shotgun use an
     * 8 degree pellet-spread half-angle; DBSG 8 degrees, Flamethrower 12
     * (aim-assist) and Rainbow Rifle 2.5 are {@code [remake]} values (see the
     * class Javadoc). The runtime uses this as the spread/cone half-angle.
     */
    public double getSpreadDegrees() {
        return spreadDegrees;
    }

    /** The family this form belongs to (base weapon plus its upgrade chain). */
    public WeaponFamily getFamily() {
        return family;
    }

    /** Upgrade depth: 0 for a base form, 1..N for upgraded forms (Gold Digger V = 5). */
    public int getUpgradeLevel() {
        return upgradeLevel;
    }

    /**
     * Short tier label for UI/lore: {@code "Base"}, {@code "Ultimate"},
     * {@code "Upgraded"}, or a Roman numeral {@code "I"}..{@code "V"} for the
     * multi-tier Gold Digger / Rainbow Rifle / DBSG chains.
     */
    public String getUpgradeTierLabel() {
        return upgradeTierLabel;
    }

    /**
     * Returns the next form in this family's upgrade chain, or {@code null}
     * when this form is maxed or non-upgradable (Knife).
     */
    public WeaponType nextUpgrade() {
        for (final WeaponType candidate : values()) {
            if (candidate.family == family && candidate.upgradeLevel == upgradeLevel + 1) {
                return candidate;
            }
        }
        return null;
    }

    /** Whether a next upgrade form exists. */
    public boolean isUpgradable() {
        return nextUpgrade() != null;
    }

    /** Whether this is an upgraded form with no further tier (e.g. Gold Digger V). */
    public boolean isMaxUpgrade() {
        return upgradeLevel > 0 && nextUpgrade() == null;
    }

    /**
     * Gold cost of the next upgrade step: {@link #UPGRADE_COST} (1500 G)
     * when {@link #isUpgradable()}, otherwise 0.
     */
    public long getUpgradeCost() {
        return isUpgradable() ? UPGRADE_COST : 0L;
    }

    /** How this form delivers damage; see {@link ShotBehavior}. */
    public ShotBehavior getShotBehavior() {
        return shotBehavior;
    }

    /**
     * Special target count: Puncher 3 (base) / 5 (upgraded); Zapper 4 (base)
     * / 5 (ultimate, including the primary target). 0 for all other forms.
     */
    public int getSpecialTargets() {
        return specialTargets;
    }

    /**
     * Special-action cooldown in milliseconds: Puncher knockback 5000 (base)
     * / 3000 (upgraded); 0 for all other forms.
     */
    public long getSpecialCooldownMillis() {
        return specialCooldownMillis;
    }

    /**
     * Zapper chain radius in blocks: 6.0 for both Zapper forms, 0 for all
     * other forms. The radius is a {@code [remake]} value; only the target
     * count is published.
     */
    public double getChainRadius() {
        return chainRadius;
    }

    /** Whether hits from this form ignite targets (both Flamethrower forms). */
    public boolean isFlame() {
        return flame;
    }

    /**
     * Flamethrower cone range in blocks: 8.0 for both Flamethrower forms,
     * 0 for all other forms. {@code [remake]} value; the source publishes no
     * range.
     */
    public double getFlameRange() {
        return flameRange;
    }

    /**
     * Whether this form belongs to the original Alien Arcadium 27-form
     * catalog (R0-04 characterisation snapshot). All map-only Standard30
     * forms (Sniper and Rocket Launcher today) return false; every AA form
     * returns true.
     */
    public boolean isAlienArcadium() {
        return family.isAlienArcadium();
    }

    /** Unmodifiable list of all forms in enum order (AA 27 + map-only forms). */
    public static List<WeaponType> entries() {
        return ENTRIES;
    }

    /** Unmodifiable list of the 27 AA forms in enum order (map-only forms excluded). */
    public static List<WeaponType> aaEntries() {
        return AA_ENTRIES;
    }

    /**
     * Unmodifiable insertion-ordered map of all forms keyed by
     * {@link #getId()}. Use this for PDC/id lookups without scanning.
     */
    public static Map<String, WeaponType> entriesById() {
        return ENTRIES_BY_ID;
    }

    /** Unmodifiable list of all base (tier-0) forms, one per family (AA + map-only). */
    public static List<WeaponType> baseTypes() {
        return BASE_TYPES;
    }

    /** Unmodifiable list of the 10 AA base (tier-0) forms, one per AA family. */
    public static List<WeaponType> aaBaseTypes() {
        return AA_BASE_TYPES;
    }

    /**
     * Returns the tier-0 form for {@code family}, or {@code null} for null.
     */
    public static WeaponType baseOf(final WeaponFamily family) {
        return family == null ? null : BASE_BY_FAMILY.get(family);
    }

    /**
     * Returns all forms of {@code family} in upgrade order (base first), or
     * an empty list for null. The returned list is unmodifiable.
     */
    public static List<WeaponType> formsOf(final WeaponFamily family) {
        if (family == null) {
            return List.of();
        }
        return FORMS_BY_FAMILY.getOrDefault(family, List.of());
    }

    /**
     * Looks up a weapon by its PDC id. Matching is exact (case-sensitive).
     *
     * @param id id such as {@code "knife"} or {@code "pistol"}; may be null
     * @return the matching type, or {@code null} for null/unknown ids
     */
    public static WeaponType byId(final String id) {
        if (id == null) {
            return null;
        }
        return ENTRIES_BY_ID.get(id);
    }
}
