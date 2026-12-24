package io.github.zombiesaa.i18n;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.weapon.WeaponDescriptions;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.core.content.ZombieKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * task-49 pure-JDK self-test for the global localisation foundation
 * ({@link TextLang}, {@link TextNames}, bilingual domain text helpers).
 * Runs with only {@code plugin/target/classes} on the classpath; no Paper API,
 * no running server. The historical EN-only APIs are asserted to keep their
 * exact pre-task-49 output.
 */
public final class LocalizationSelfTest {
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

    private static void ne(final Object unexpected, final Object actual, final String name) {
        if (unexpected == null ? actual == null : unexpected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " (unexpected=" + unexpected + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        testLanguageRule();
        testFormatting();
        testDelegatedLanguageChecks();
        testFeedbackText();
        testWeaponDescriptions();
        testNames();
        testMapAndHologramText();
        testEndgameText();
        System.out.println("I18N_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------

    private static void testLanguageRule() {
        eq("zh", TextLang.ZH, "ZH key");
        eq("en", TextLang.EN, "EN key");
        eq("zh", TextLang.languageFor(Locale.SIMPLIFIED_CHINESE), "zh_CN -> zh");
        eq("zh", TextLang.languageFor(Locale.TRADITIONAL_CHINESE), "zh_TW -> zh");
        eq("zh", TextLang.languageFor(new Locale("zh", "HK")), "zh_HK -> zh");
        eq("zh", TextLang.languageFor(new Locale("zh", "")), "bare zh -> zh");
        eq("en", TextLang.languageFor(Locale.US), "en_US -> en");
        eq("en", TextLang.languageFor(Locale.UK), "en_GB -> en");
        eq("en", TextLang.languageFor(Locale.JAPAN), "ja_JP -> en");
        eq("en", TextLang.languageFor(Locale.GERMANY), "de_DE -> en");
        eq("en", TextLang.languageFor(null), "null locale -> en");

        eq("zh", TextLang.normalize("zh"), "normalize zh");
        eq("zh", TextLang.normalize("ZH"), "normalize ZH");
        eq("zh", TextLang.normalize("zh_CN"), "normalize zh_CN");
        eq("zh", TextLang.normalize("zh-TW"), "normalize zh-TW");
        eq("zh", TextLang.normalize("  zh_Hans  "), "normalize trimmed zh_Hans");
        eq("en", TextLang.normalize("en"), "normalize en");
        eq("en", TextLang.normalize("en_US"), "normalize en_US");
        eq("en", TextLang.normalize(""), "normalize empty");
        eq("en", TextLang.normalize("   "), "normalize blank");
        eq("en", TextLang.normalize(null), "normalize null");
        eq("en", TextLang.normalize("ja_JP"), "normalize ja_JP");
        eq("en", TextLang.normalize("zhx"), "normalize zhx is not zh");

        check(TextLang.isChinese("zh") && TextLang.isChinese("ZH") && TextLang.isChinese("zh_CN")
                && TextLang.isChinese("zh-TW"), "isChinese accepts zh variants");
        check(!TextLang.isChinese("en") && !TextLang.isChinese("") && !TextLang.isChinese(null)
                && !TextLang.isChinese("zhx"), "isChinese rejects non-Chinese");

        eq("English", TextLang.pick("en", "English", "中文"), "pick en");
        eq("中文", TextLang.pick("zh_CN", "English", "中文"), "pick zh tag");
        eq("中文", TextLang.pick("ZH", "English", "中文"), "pick ZH uppercase");
        eq("English", TextLang.pick(null, "English", "中文"), "pick null -> en");
        eq("", TextLang.pick("zh", null, null), "pick null zh -> empty");
    }

    private static void testFormatting() {
        eq("Added 5 G to Ice_Axe.", TextLang.fmt("en",
                "Added {0} G to {1}.", "已向 {1} 添加 {0} 金币。", 5, "Ice_Axe"), "fmt en swaps order");
        eq("已向 Ice_Axe 添加 5 金币。", TextLang.fmt("zh",
                "Added {0} G to {1}.", "已向 {1} 添加 {0} 金币。", 5, "Ice_Axe"), "fmt zh swaps order");
        eq("literal {1} stays", TextLang.fmt("en", "literal {1} stays", "x", "only-one"), "missing arg left");
        eq("100% safe %s $1", TextLang.fmt("en", "100% safe %s $1", "x"), "percent/dollar literal");
        eq("a=foo {x} b=", TextLang.fmt("en", "a={0} {x} b={1}", "x", "foo", null), "non-numeric/null arg");
        eq("no args", TextLang.fmt(null, "no args", null), "null pattern args");
        eq("", TextLang.fmt("zh", null, null), "null pattern");
        eq("只有 v 第一", TextLang.fmt("zh", "only {0} first", "只有 {0} 第一", "v"), "zh pattern selected");
        eq("repeat v v", TextLang.fmt("en", "repeat {0} {0}", "重复 {0} {0}", "v"), "repeated placeholder");
        eq("brace {", TextLang.fmt("en", "brace {", "x"), "unclosed brace");
        eq("{0}", TextLang.fmt("en", "{0}", "x"), "placeholder with zero args untouched");
    }

    private static void testDelegatedLanguageChecks() {
        eq("zh", GameIntroText.languageFor(Locale.SIMPLIFIED_CHINESE), "GameIntroText.languageFor zh");
        eq("en", GameIntroText.languageFor(Locale.US), "GameIntroText.languageFor en");
        eq("en", GameIntroText.languageFor(null), "GameIntroText.languageFor null");
        check(GameIntroText.isChinese("zh_CN") && GameIntroText.isChinese("ZH"), "GameIntroText.isChinese tolerant");
        check(!GameIntroText.isChinese("en") && !GameIntroText.isChinese(null), "GameIntroText.isChinese negatives");
        eq("zh", GameIntroText.normalizeLanguage("zh_CN"), "normalizeLanguage zh_CN");
        eq("en", GameIntroText.normalizeLanguage("en_US"), "normalizeLanguage en_US");
        eq("en", GameIntroText.normalizeLanguage(null), "normalizeLanguage null");

        // Previously MapInterfaceText.isChinese only accepted the exact "zh";
        // it now shares TextLang's tolerant rule.
        check(MapInterfaceText.isChinese("zh") && MapInterfaceText.isChinese("ZH")
                        && MapInterfaceText.isChinese("zh_CN") && MapInterfaceText.isChinese("zh_TW"),
                "MapInterfaceText.isChinese tolerant");
        check(!MapInterfaceText.isChinese("en") && !MapInterfaceText.isChinese(null), "MapInterfaceText negatives");
        eq("第5回合", MapInterfaceText.roundTitle(5, "zh"), "roundTitle zh");
        eq("第5回合", MapInterfaceText.roundTitle(5, "zh_CN"), "roundTitle zh_CN tolerant");
        eq("ROUND 5", MapInterfaceText.roundTitle(5, "en_US"), "roundTitle en");
        eq("ROUND 0", MapInterfaceText.roundTitle(-3, "en"), "roundTitle clamps negatives (EN)");
        eq("游戏结束！", MapInterfaceText.gameOverTitle("zh"), "gameOverTitle zh");
        eq("GAME OVER!", MapInterfaceText.gameOverTitle("en"), "gameOverTitle en");
        eq("你坚持到了第6回合！", MapInterfaceText.gameOverSubtitle(6, "zh_CN"), "gameOverSubtitle zh");
        eq("You survived to round 6!", MapInterfaceText.gameOverSubtitle(6, "en"), "gameOverSubtitle en");
    }

    private static void testFeedbackText() {
        eq("You don't have enough Gold!", GameFeedbackText.notEnoughGold("en"), "notEnoughGold en");
        eq("你的金币不足！", GameFeedbackText.notEnoughGold("zh"), "notEnoughGold zh");
        eq("Lightning Rod", GameFeedbackText.lightningRodSource("en"), "lightningRodSource en");
        eq("电击棒", GameFeedbackText.lightningRodSource("zh"), "lightningRodSource zh");

        eq("Worm", GameFeedbackText.lightningRodTargetName(ZombieKind.WORM_ZOMBIE, "x", "en"),
                "Rod target Worm en");
        eq("蠕虫", GameFeedbackText.lightningRodTargetName(ZombieKind.WORM_ZOMBIE, "x", "zh"),
                "Rod target 蠕虫 zh");
        eq("Giant", GameFeedbackText.lightningRodTargetName(ZombieKind.GIANT, "x", "en"),
                "Rod target Giant en");
        eq("金甲巨人", GameFeedbackText.lightningRodTargetName(ZombieKind.GIANT, "x", "zh"),
                "Rod target 金甲巨人 zh (2026-12-21 table)");
        eq("Zombie", GameFeedbackText.lightningRodTargetName(null, null, "en"), "Rod target fallback en");
        eq("僵尸", GameFeedbackText.lightningRodTargetName(null, " ", "zh"), "Rod target fallback zh");
        eq("Custom", GameFeedbackText.lightningRodTargetName(null, "Custom", "zh"), "Rod target entity name kept");

        eq("You struck 3 enemies with your Lightning Rod Skill!",
                GameFeedbackText.lightningRodStrikeLine(3, null, "en"), "Rod strike multi en");
        eq("你用电击棒技能击中了3个敌人！",
                GameFeedbackText.lightningRodStrikeLine(3, null, "zh"), "Rod strike multi zh");
        eq("You struck Zombie with your Lightning Rod Skill!",
                GameFeedbackText.lightningRodStrikeLine(1, null, "en"), "Rod strike single fallback en");
        eq("你用电击棒技能击中了巨人！",
                GameFeedbackText.lightningRodStrikeLine(1, "巨人", "zh"), "Rod strike single zh");
        eq(GameFeedbackText.lightningRodStrikeLine(2, null),
                GameFeedbackText.lightningRodStrikeLine(2, null, "en"), "Rod strike old overload is EN");

        eq("+10 Gold", GameFeedbackText.goldLine(10, false), "gold plain en");
        eq("+30 Gold (Critical Hit)", GameFeedbackText.goldLine(30, true), "gold crit en");
        eq("+50 Gold (Lightning Rod)", GameFeedbackText.goldLine(50, false, "Lightning Rod"), "gold source en");
        eq("+10 金币", GameFeedbackText.goldLine("zh", 10, false), "gold plain zh");
        eq("+30 金币（暴击）", GameFeedbackText.goldLine("zh", 30, true), "gold crit zh");
        eq("+50 金币（电击棒）", GameFeedbackText.goldLine("zh", 50, false, "电击棒"), "gold source zh");
        eq("+0 金币", GameFeedbackText.goldLine("zh", -5, false), "gold clamps negative");

        eq("This weapon is out of ammo! You can refill ammo at the place that you purchased the weapon, with the "
                        + "Max Ammo Power Up, or at the Refill Ammo wall shop.",
                GameFeedbackText.outOfAmmoFull("en"), "outOfAmmoFull en equals legacy constant");
        eq(GameFeedbackText.OUT_OF_AMMO_FULL, GameFeedbackText.outOfAmmoFull("en_US"),
                "outOfAmmoFull en_US equals legacy constant");
        eq("这把武器没有弹药了！你可以在购买该武器的地方，使用弹药满载道具，或在弹药补给墙店。",
                GameFeedbackText.outOfAmmoFull("zh"), "outOfAmmoFull zh");
        eq(GameFeedbackText.OUT_OF_AMMO_PREFIX, GameFeedbackText.outOfAmmoParts("en").prefix(),
                "outOfAmmo parts EN prefix");
        eq(GameFeedbackText.MAX_AMMO_LABEL, GameFeedbackText.outOfAmmoParts("en").maxAmmo(),
                "outOfAmmo parts EN max ammo");
        eq("弹药满载", GameFeedbackText.outOfAmmoParts("zh").maxAmmo(), "outOfAmmo parts ZH max ammo");
        eq("弹药补给墙店", GameFeedbackText.outOfAmmoParts("zh").wallShop(), "outOfAmmo parts ZH wall shop");

        eq("You purchased Rifle!", GameFeedbackText.weaponPurchaseLine("Rifle"), "weaponPurchaseLine en");
        eq("你购买了步枪！", GameFeedbackText.weaponPurchaseLine("步枪", "zh"), "weaponPurchaseLine zh");
        eq("You refilled your Shotgun!", GameFeedbackText.ammoRefillLine("Shotgun"), "ammoRefillLine en");
        eq("你补满了霰弹枪的弹药！", GameFeedbackText.ammoRefillLine("霰弹枪", "zh"), "ammoRefillLine zh");
        eq("You purchased Leather Armor!", GameFeedbackText.armorPurchaseLine("Leather Armor"), "armorPurchaseLine en");
        eq("你购买了皮革护甲！", GameFeedbackText.armorPurchaseLine("皮革护甲", "zh"), "armorPurchaseLine zh");

        eq("Ultimate", GameFeedbackText.ultimateUpgradeTarget(WeaponType.PISTOL_ULTIMATE), "upgrade target en single");
        eq("终极", GameFeedbackText.ultimateUpgradeTarget(WeaponType.PISTOL_ULTIMATE, "zh"), "upgrade target zh single");
        eq("Ultimate II", GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_II),
                "upgrade target en DBSG II");
        eq("终极 II", GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_II, "zh"),
                "upgrade target zh DBSG II");
        eq("Gold Digger III", GameFeedbackText.ultimateUpgradeTarget(WeaponType.GOLD_DIGGER_III),
                "upgrade target en GD III");
        eq("黄金矿枪 III", GameFeedbackText.ultimateUpgradeTarget(WeaponType.GOLD_DIGGER_III, "zh"),
                "upgrade target zh GD III");
        eq("Ultimate", GameFeedbackText.ultimateUpgradeTarget(null), "upgrade target null en");
        eq("终极", GameFeedbackText.ultimateUpgradeTarget(null, "zh"), "upgrade target null zh");
        eq("You have upgraded your Pistol to Ultimate!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.PISTOL, WeaponType.PISTOL_ULTIMATE),
                "upgrade line en");
        eq("你已将你的手枪升级为终极！",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.PISTOL, WeaponType.PISTOL_ULTIMATE, "zh"),
                "upgrade line zh");
        eq("You have upgraded your Double Barrel Shotgun to Ultimate I!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_I), "upgrade line en DBSG -> I");
        eq("你已将你的双管霰弹枪升级为终极 I！",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_I, "zh"), "upgrade line zh DBSG -> I");
    }

    private static void testWeaponDescriptions() {
        for (final WeaponType type : WeaponType.entries()) {
            final List<String> en = WeaponDescriptions.forType(type);
            final List<String> zh = WeaponDescriptions.forType(type, "zh");
            check(!en.isEmpty() && !zh.isEmpty(), "flavor non-empty " + type.getId());
            eq(en, WeaponDescriptions.forType(type, "en"), "flavor default == EN " + type.getId());
            ne(en, zh, "flavor differs EN/ZH " + type.getId());
            for (final String line : zh) {
                check(line.matches(".*[\\u4e00-\\u9fff].*"), "zh flavor has Chinese " + type.getId());
            }

            final List<String> statEn = WeaponDescriptions.statLines(type);
            final List<String> statZh = WeaponDescriptions.statLines(type, "zh");
            eq(statEn, WeaponDescriptions.statLines(type, "en"), "stats default == EN " + type.getId());
            eq(statEn.size(), statZh.size(), "stat line count EN == ZH " + type.getId());
            eq(numbersOf(statEn), numbersOf(statZh), "stat numbers identical EN/ZH " + type.getId());
            check(statEn.get(0).startsWith("▪ Damage: "), "EN damage label " + type.getId());
            check(statZh.get(0).startsWith("▪ 伤害："), "ZH damage label " + type.getId());
            check(statZh.get(0).endsWith(" HP"), "ZH damage keeps HP unit " + type.getId());
            check(!statEn.toString().contains("Reload: 1.5s (2)"), "no legacy (2) suffix " + type.getId());

            final List<String> ctlEn = WeaponDescriptions.controlLines(type);
            final List<String> ctlZh = WeaponDescriptions.controlLines(type, "zh");
            eq(ctlEn, WeaponDescriptions.controlLines(type, "en"), "controls default == EN " + type.getId());
            eq(ctlEn.size(), ctlZh.size(), "control line count EN == ZH " + type.getId());
            if (type.isMelee()) {
                eq(List.of("LEFT-CLICK to attack."), ctlEn, "melee control EN " + type.getId());
                eq(List.of("左键攻击。"), ctlZh, "melee control ZH " + type.getId());
            } else {
                eq(List.of("LEFT-CLICK to reload.", "RIGHT-CLICK to shoot."), ctlEn, "gun control EN " + type.getId());
                eq(List.of("左键装填。", "右键射击。"), ctlZh, "gun control ZH " + type.getId());
            }
        }
        // Spot checks for the documented labels / decimal format.
        final List<String> rifleZh = WeaponDescriptions.statLines(WeaponType.RIFLE, "zh");
        check(rifleZh.get(0).equals("▪ 伤害：6.0 HP"),
                "Rifle ZH damage shows the published base 6.0: " + rifleZh.get(0));
        check(rifleZh.contains("▪ 射速：0.20 秒"), "Rifle ZH fire rate two decimals: " + rifleZh);
        check(rifleZh.contains("▪ 装填：1.5 秒"), "Rifle ZH reload one decimal: " + rifleZh);
        final List<String> rainbowZh = WeaponDescriptions.statLines(WeaponType.RAINBOW_RIFLE, "zh");
        check(rainbowZh.get(rainbowZh.size() - 1).startsWith("▪ 每轮射弹数：3"), "Rainbow ZH sixth stat line: " + rainbowZh);
        eq(List.of("这是你的默认近战武器。不建议在一般战斗中使用。"),
                WeaponDescriptions.forType(WeaponType.KNIFE, "zh"), "Knife ZH flavor");
        eq(List.of("这是你的初始手枪。一次发射 2 发子弹。"),
                WeaponDescriptions.forType(WeaponType.PISTOL_ULTIMATE, "zh"), "Ultimate Pistol ZH flavor");
    }

    private static List<String> numbersOf(final List<String> lines) {
        final List<String> out = new ArrayList<>();
        for (final String line : lines) {
            final StringBuilder digits = new StringBuilder();
            for (int i = 0; i < line.length(); i++) {
                final char c = line.charAt(i);
                if ((c >= '0' && c <= '9') || c == '.') {
                    digits.append(c);
                } else if (digits.length() > 0) {
                    out.add(digits.toString());
                    digits.setLength(0);
                }
            }
            if (digits.length() > 0) {
                out.add(digits.toString());
            }
        }
        return out;
    }

    private static void testNames() {
        eq("Base", TextNames.upgradeTierLabel("Base", "en"), "tier Base en");
        eq("基础", TextNames.upgradeTierLabel("Base", "zh"), "tier Base zh");
        eq("III", TextNames.upgradeTierLabel("III", "zh"), "roman tier unchanged zh");
        eq("Ultimate", TextNames.upgradeTierLabel("Ultimate", "en"), "tier Ultimate en");
        eq("终极", TextNames.upgradeTierLabel("Ultimate", "zh"), "tier Ultimate zh");
        eq("Upgraded", TextNames.upgradeTierLabel("Upgraded", "en"), "tier Upgraded en");
        eq("强化", TextNames.upgradeTierLabel("Upgraded", "zh"), "tier Upgraded zh");
        eq("", TextNames.upgradeTierLabel(null, "zh"), "tier null");

        for (final WeaponFamily family : WeaponFamily.values()) {
            eq(family.getDisplayName(), TextNames.weaponFamily(family, "en"), "family EN " + family.getId());
            final String zh = TextNames.weaponFamily(family, "zh");
            check(!zh.isBlank(), "family zh non-empty " + family.getId());
            ne(family.getDisplayName(), zh, "family zh differs " + family.getId());
        }
        for (final WeaponType type : WeaponType.entries()) {
            eq(type.getDisplayName(), TextNames.weapon(type, "en"), "weapon EN " + type.getId());
            eq(type.getDisplayName(), TextNames.weapon(type, null), "weapon null lang -> EN " + type.getId());
            final String zh = TextNames.weapon(type, "zh_CN");
            check(!zh.isBlank(), "weapon zh non-empty " + type.getId());
            ne(type.getDisplayName(), zh, "weapon zh differs " + type.getId());
        }
        eq("小刀", TextNames.weapon(WeaponType.KNIFE, "zh"), "Knife zh");
        eq("手枪", TextNames.weapon(WeaponType.PISTOL, "zh"), "Pistol zh");
        eq("终极手枪", TextNames.weapon(WeaponType.PISTOL_ULTIMATE, "zh"), "Ultimate Pistol zh");
        eq("黄金矿枪 V", TextNames.weapon(WeaponType.GOLD_DIGGER_V, "zh"), "Gold Digger V zh");
        eq("双管霰弹枪 III", TextNames.weapon(WeaponType.DOUBLE_BARREL_SHOTGUN_III, "zh"), "DBSG III zh");
        eq("", TextNames.weapon(null, "zh"), "weapon null");
        eq("", TextNames.weaponFamily(null, "zh"), "family null");

        eq("Speed", TextNames.perk(PerkType.SPEED, "en"), "perk Speed en");
        eq("速度", TextNames.perk(PerkType.SPEED, "zh"), "perk Speed zh");
        eq("冰冻子弹", TextNames.perk(PerkType.FROZEN_BULLETS, "zh"), "perk Frozen Bullets zh");
        eq("快速射击", TextNames.perk(PerkType.QUICK_FIRE, "zh"), "perk Quick Fire zh");
        eq("快速复活", TextNames.perk(PerkType.QUICK_REVIVE, "zh"), "perk Fast Revive zh");
        eq("额外生命", TextNames.perk(PerkType.EXTRA_HEALTH, "zh"), "perk Extra Health zh");
        for (final PerkType perk : PerkType.values()) {
            eq(perk.getDisplayName(), TextNames.perk(perk, "en"), "perk EN " + perk.getId());
            ne(TextNames.perk(perk, "en"), TextNames.perk(perk, "zh"), "perk zh differs " + perk.getId());
            final String enDesc = TextNames.perkDescription(perk, "en");
            final String zhDesc = TextNames.perkDescription(perk, "zh");
            check(!enDesc.isBlank() && !zhDesc.isBlank() && !enDesc.equals(zhDesc),
                    "perk description EN/ZH " + perk.getId());
        }
        eq("Move faster for the rest of the session.", TextNames.perkDescription(PerkType.SPEED, "en"),
                "perk desc en exact legacy");
        eq("", TextNames.perk(null, "zh"), "perk null");

        eq("Heal", TextNames.skill(SkillType.HEAL, "en"), "skill Heal en");
        eq("治疗术", TextNames.skill(SkillType.HEAL, "zh"), "skill Heal zh");
        eq("Lightning Rod", TextNames.skill(SkillType.LIGHTNING_ROD, "en"), "skill Rod en");
        eq("电击棒", TextNames.skill(SkillType.LIGHTNING_ROD, "zh"), "skill Rod zh");

        for (final ArmorTier tier : ArmorTier.values()) {
            eq(tier.getDisplayName(), TextNames.armor(tier, "en"), "armor EN " + tier.getId());
            eq(tier.purchaseDisplayName(), TextNames.armorPurchase(tier, "en"), "armor purchase EN " + tier.getId());
            final String zh = TextNames.armor(tier, "zh");
            check(!zh.isBlank(), "armor zh non-empty " + tier.getId());
            ne(tier.getDisplayName(), zh, "armor zh differs " + tier.getId());
            if (tier == ArmorTier.LEATHER_SET || tier == ArmorTier.GOLD_SET || tier == ArmorTier.IRON_SET) {
                ne(zh, TextNames.armorPurchase(tier, "zh"), "whole-set purchase form differs " + tier.getId());
            } else {
                eq(zh, TextNames.armorPurchase(tier, "zh"), "diamond purchase zh same as armor zh " + tier.getId());
            }
        }
        eq("皮革护甲", TextNames.armorPurchase(ArmorTier.LEATHER_SET, "zh"), "Leather Armor zh");
        eq("黄金护甲", TextNames.armorPurchase(ArmorTier.GOLD_SET, "zh"), "Gold Armor zh");
        eq("铁护甲", TextNames.armorPurchase(ArmorTier.IRON_SET, "zh"), "Iron Armor zh");
        eq("钻石胸甲", TextNames.armorPurchase(ArmorTier.DIAMOND_CHESTPLATE, "zh"), "Diamond Chestplate zh");

        eq("Insta Kill", TextNames.powerUp(PowerUpType.INSTA_KILL, "en"), "powerup en");
        eq("瞬间击杀", TextNames.powerUp(PowerUpType.INSTA_KILL, "zh"), "powerup Insta Kill zh");
        eq("弹药满载", TextNames.powerUp(PowerUpType.MAX_AMMO, "zh"), "powerup Max Ammo zh");
        eq("双倍金钱", TextNames.powerUp(PowerUpType.DOUBLE_GOLD, "zh"), "powerup Double Gold zh");
        eq("购物狂潮", TextNames.powerUp(PowerUpType.SHOPPING_SPREE, "zh"), "powerup Shopping Spree zh");
        eq("木匠", TextNames.powerUp(PowerUpType.CARPENTER, "zh"), "powerup Carpenter zh");
        eq("额外金钱", TextNames.powerUp(PowerUpType.BONUS_GOLD, "zh"), "powerup Bonus Gold zh");
        for (final PowerUpType type : PowerUpType.values()) {
            eq(type.getDisplayName(), TextNames.powerUp(type, "en"), "powerup EN " + type.getId());
            ne(type.getDisplayName(), TextNames.powerUp(type, "zh"), "powerup zh differs " + type.getId());
        }

        eq("Ammo Supply", TextNames.teamService(TeamService.AMMO_SUPPLY, "en"), "team EN");
        eq("弹药补给", TextNames.teamService(TeamService.AMMO_SUPPLY, "zh"), "team ammo zh");
        eq("全体复活", TextNames.teamService(TeamService.FULL_REVIVE, "zh"), "team revive zh");
        eq("龙之怒", TextNames.teamService(TeamService.DRAGONS_WRATH, "zh"), "team wrath zh");
        for (final TeamService service : TeamService.values()) {
            eq(service.getDisplayName(), TextNames.teamService(service, "en"), "team EN " + service.getId());
            ne(service.getDisplayName(), TextNames.teamService(service, "zh"), "team zh differs " + service.getId());
        }

        eq("Alien", TextNames.zombie(ZombieKind.ALIEN, "en"), "zombie Alien en");
        eq("普通僵尸", TextNames.zombie(ZombieKind.ALIEN, "zh"), "zombie Alien zh (2026-12-21 table)");
        eq("僵尸猪人", TextNames.zombie(ZombieKind.PIG_ZOMBIE, "zh"), "zombie Pig Zombie zh");
        eq("蠕虫僵尸", TextNames.zombie(ZombieKind.WORM_ZOMBIE, "zh"), "zombie Worm Zombie zh");
        eq("小蠕虫（召唤物）", TextNames.zombie(ZombieKind.EARTHWORM, "zh"), "zombie Earthworm zh");
        eq("太空射手", TextNames.zombie(ZombieKind.SPACE_BLASTER, "zh"), "zombie Space Blaster zh");
        eq("迷你太空射手", TextNames.zombie(ZombieKind.MINI_SPACE_BLASTER, "zh"), "zombie Mini Space Blaster zh");
        eq("史莱姆团", TextNames.zombie(ZombieKind.BLOB, "zh"), "zombie Slime Blob zh");
        eq("岩浆史莱姆团", TextNames.zombie(ZombieKind.MAGMA_BLOB, "zh"), "zombie Magma Blob zh");
        eq("鱿鱼", TextNames.zombie(ZombieKind.CHAGLUGLU, "zh"), "zombie Chagluglu zh");
        eq("金甲巨人", TextNames.zombie(ZombieKind.GIANT, "zh"), "zombie Giant zh");
        eq("铁甲巨人", TextNames.zombie(ZombieKind.GIANT_IRON, "zh"), "zombie Iron Giant zh");
        eq("钻甲巨人", TextNames.zombie(ZombieKind.GIANT_DIAMOND, "zh"), "zombie Diamond Giant zh");
        eq("彩虹巨人", TextNames.zombie(ZombieKind.RAINBOW_GIANT, "zh"), "zombie Rainbow Giant zh");
        eq("烈焰人", TextNames.zombie(ZombieKind.BLAZE, "zh"), "zombie Blaze zh");
        eq("熔融僵尸", TextNames.zombie(ZombieKind.MOLTEN_ZOMBIE, "zh"), "zombie Molten Zombie zh");
        eq("火焰领主", TextNames.zombie(ZombieKind.FIRE_LORD, "zh"), "zombie Fire Lord zh");
        eq("炸弹僵尸", TextNames.zombie(ZombieKind.DA_BOMB, "zh"), "zombie Da Bomb zh");
        eq("守卫者僵尸", TextNames.zombie(ZombieKind.GUARDIAN_ZOMBIE, "zh"), "zombie Guardian Zombie zh");
        eq("高压苦力怕", TextNames.zombie(ZombieKind.CHARGED_CREEPER, "zh"), "zombie Charged Creeper zh");
        eq("僵尸狼", TextNames.zombie(ZombieKind.ZOMBIE_WOLF, "zh"), "zombie Zombie Wolf zh");
        eq("长者", TextNames.zombie(ZombieKind.THE_OLD_ONE, "zh"), "zombie The Old One zh (2026-12-21: 长者)");
        eq("眼球猎手", TextNames.zombie(ZombieKind.EYE_HUNTER, "zh"), "zombie Eye Hunter zh");
        eq("太空步兵", TextNames.zombie(ZombieKind.SPACE_GRUNT, "zh"), "zombie Space Grunt zh");
        eq("灭世者", TextNames.zombie(ZombieKind.WORLD_ENDER, "zh"), "zombie World Ender zh");
        eq("超级史莱姆", TextNames.zombie(ZombieKind.MEGA_BLOB, "zh"), "zombie Mega Blob zh");
        eq("超级岩浆怪", TextNames.zombie(ZombieKind.MEGA_MAGMA, "zh"), "zombie Mega Magma zh");
        eq("恶魂", TextNames.zombie(ZombieKind.GHAST, "zh"), "zombie Ghast zh");
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(kind.displayName(), TextNames.zombie(kind, "en"), "zombie EN " + kind.id());
            check(!TextNames.zombie(kind, "zh").isBlank(), "zombie zh non-empty " + kind.id());
        }
        eq("", TextNames.zombie(null, "zh"), "zombie null");

        eq("Park Entrance", TextNames.area("Park Entrance", "en"), "area EN");
        eq("公园入口", TextNames.area("Park Entrance", "zh"), "area Park zh");
        eq("碰碰车", TextNames.area("Bumper Cars", "zh"), "area Bumper zh");
        eq("摩天轮", TextNames.area("Ferris Wheel", "zh"), "area Ferris zh");
        eq("过山车", TextNames.area("Roller Coaster", "zh"), "area Coaster zh");
        eq("未知", TextNames.area("Unknown", "zh"), "area Unknown zh");
        eq("Mystery", TextNames.area("Mystery", "zh"), "area unknown kept");
        eq("", TextNames.area(null, "zh"), "area null");
    }

    private static void testMapAndHologramText() {
        // task-49 阶段 B-1: MapInterfaceText language overloads (MapRuntime wiring in B-2).
        eq("Right-click to purchase.", MapInterfaceText.componentHint(ComponentType.ARMOR_SHOP),
                "componentHint old overload EN");
        eq("Right-click to purchase.", MapInterfaceText.componentHint(ComponentType.ARMOR_SHOP, "en"),
                "componentHint armor EN");
        eq("右键点击购买。", MapInterfaceText.componentHint(ComponentType.ARMOR_SHOP, "zh"),
                "componentHint armor ZH");
        eq("Right-click to open!", MapInterfaceText.componentHint(ComponentType.PERK_VENDING, "en"),
                "componentHint vending EN");
        eq("右键点击打开！", MapInterfaceText.componentHint(ComponentType.PERK_VENDING, "zh_CN"),
                "componentHint vending ZH");
        eq("Right-click to open.", MapInterfaceText.doorPrompt("en"), "doorPrompt EN");
        eq("右键点击打开。", MapInterfaceText.doorPrompt("zh"), "doorPrompt ZH");
        eq("Sneak to repair windows.", MapInterfaceText.windowPrompt("en"), "windowPrompt EN");
        eq("潜行以修复窗户。", MapInterfaceText.windowPrompt("zh"), "windowPrompt ZH");
        eq(MapInterfaceText.REPAIRING, MapInterfaceText.repairing("en"), "repairing EN");
        eq("正在修复窗户。请按住潜行键继续修复。", MapInterfaceText.repairing("zh"), "repairing ZH");
        eq(MapInterfaceText.REPAIR_STOPPED_OUT_OF_RANGE, MapInterfaceText.repairStoppedOutOfRange("en"),
                "repairStoppedOutOfRange EN");
        eq("修复已停止。请留在窗户附近才能继续修复！", MapInterfaceText.repairStoppedOutOfRange("zh"),
                "repairStoppedOutOfRange ZH");
        eq(MapInterfaceText.REPAIR_STOPPED_SNEAK, MapInterfaceText.repairStoppedSneak("en"),
                "repairStoppedSneak EN");
        eq("修复已停止。按住潜行键以继续修复！", MapInterfaceText.repairStoppedSneak("zh"),
                "repairStoppedSneak ZH");
        eq(MapInterfaceText.WINDOW_FULLY_REPAIRED, MapInterfaceText.windowFullyRepaired("en"),
                "windowFullyRepaired EN");
        eq("你已经完整修复了这扇窗户！", MapInterfaceText.windowFullyRepaired("zh"),
                "windowFullyRepaired ZH");
        eq(MapInterfaceText.REPAIR_BLOCKED_BY_ENEMIES, MapInterfaceText.repairBlockedByEnemies("en"),
                "repairBlockedByEnemies EN");
        eq("附近有敌人时无法修复窗户！", MapInterfaceText.repairBlockedByEnemies("zh"),
                "repairBlockedByEnemies ZH");

        // AARegions: English legacy + localised areaAt/names.
        eq("Park Entrance", AARegions.areaAt(0.5, 0.5), "areaAt Park EN");
        eq("公园入口", AARegions.areaAt(0.5, 0.5, "zh"), "areaAt Park ZH");
        eq("碰碰车", AARegions.areaAt(20.5, 0.5, "zh_CN"), "areaAt Bumper ZH");
        eq("摩天轮", AARegions.areaAt(18.5, 25.5, "zh"), "areaAt Ferris ZH");
        eq("过山车", AARegions.areaAt(-20.5, 25.5, "zh"), "areaAt Coaster ZH");
        eq("Bumper Cars", AARegions.areaAt(20.5, 0.5, "en"), "areaAt Bumper EN");
        eq(List.of("Park Entrance", "Bumper Cars", "Ferris Wheel", "Roller Coaster"),
                AARegions.names(), "AARegions.names EN");
        eq(List.of("公园入口", "碰碰车", "摩天轮", "过山车"), AARegions.names("zh"), "AARegions.names ZH");

        // ComponentHologramText: legacy EN overloads are byte-identical; new lang overloads localise.
        final ComponentHologramText.Hologram luckyEn = ComponentHologramText.hologram(
                ComponentType.LUCKY_CHEST, "", "", "", 1_000L, null, 0, 1, false);
        eq("Lucky Chest", luckyEn.name(), "hologram EN lucky name");
        eq("1,000 Gold", luckyEn.price(), "hologram EN lucky price");
        check(luckyEn.purpleName(), "hologram EN lucky purple");
        eq(luckyEn.plainText(), ComponentHologramText.hologram(
                ComponentType.LUCKY_CHEST, "", "", "", 1_000L, null, 0, 1, false, "en").plainText(),
                "hologram EN overload == legacy");
        final ComponentHologramText.Hologram luckyZh = ComponentHologramText.hologram(
                ComponentType.LUCKY_CHEST, "", "", "", 1_000L, null, 0, 1, false, "zh");
        eq("幸运箱", luckyZh.name(), "hologram ZH lucky name");
        eq("1,000 金币", luckyZh.price(), "hologram ZH lucky price");
        check(luckyZh.purpleName(), "hologram ZH lucky purple");

        eq("Leather Armor", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN armor first tier");
        eq("500 Gold", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, null, 0, 1, false).price(),
                "hologram EN armor price");
        eq("皮革护甲", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH armor first tier");
        eq("500 金币", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, null, 0, 1, false, "zh").price(),
                "hologram ZH armor price");
        eq("Diamond Chestplate", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1, false).name(),
                "hologram EN armor maxed");
        eq("Unlocked", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1, false).price(),
                "hologram EN armor maxed price");
        eq("钻石胸甲", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1, false, "zh").name(),
                "hologram ZH armor maxed");
        eq("已解锁", ComponentHologramText.hologram(
                ComponentType.ARMOR_SHOP, "", "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1, false, "zh").price(),
                "hologram ZH armor maxed price");
        eq("Perk Machine", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "no_such_perk", "", 0L, null, 0, 1, false).name(),
                "hologram EN unknown perk fallback");
        eq("增益机器", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "no_such_perk", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH unknown perk fallback");

        eq("Vending Machine", ComponentHologramText.hologram(
                ComponentType.PERK_VENDING, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN vending name");
        eq("Right-click to open!", ComponentHologramText.hologram(
                ComponentType.PERK_VENDING, "", "", "", 0L, null, 0, 1, false).price(),
                "hologram EN vending prompt");
        eq("增益自动售货机", ComponentHologramText.hologram(
                ComponentType.PERK_VENDING, "", "", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH vending name");
        eq("右键点击打开！", ComponentHologramText.hologram(
                ComponentType.PERK_VENDING, "", "", "", 0L, null, 0, 1, false, "zh").price(),
                "hologram ZH vending prompt");

        eq("Speed", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "speed", "", 0L, null, 0, 1, false).name(),
                "hologram EN perk name");
        eq("500 Gold", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "speed", "", 0L, null, 0, 1, false).price(),
                "hologram EN perk price");
        eq("速度", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "speed", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH perk name");
        eq("500 金币", ComponentHologramText.hologram(
                ComponentType.PERK_MACHINE, "", "speed", "", 0L, null, 0, 1, false, "zh").price(),
                "hologram ZH perk price");

        eq("Ultimate Machine", ComponentHologramText.hologram(
                ComponentType.ULTIMATE_MACHINE, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN ultimate name");
        eq("1,500 Gold", ComponentHologramText.hologram(
                ComponentType.ULTIMATE_MACHINE, "", "", "", 0L, null, 0, 1, false).price(),
                "hologram EN ultimate price");
        eq("终极机器", ComponentHologramText.hologram(
                ComponentType.ULTIMATE_MACHINE, "", "", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH ultimate name");
        eq("1,500 金币", ComponentHologramText.hologram(
                ComponentType.ULTIMATE_MACHINE, "", "", "", 0L, null, 0, 1, false, "zh").price(),
                "hologram ZH ultimate price");

        eq("Team Machine", ComponentHologramText.hologram(
                ComponentType.TEAM_MACHINE, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN team name");
        eq("团队机器", ComponentHologramText.hologram(
                ComponentType.TEAM_MACHINE, "", "", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH team name");
        eq("已解锁", ComponentHologramText.hologram(
                ComponentType.TEAM_MACHINE, "", "", "", 0L, null, 0, 1, false, "zh").price(),
                "hologram ZH team price");

        eq("Refill Ammo", ComponentHologramText.hologram(
                ComponentType.AMMO_REFILL, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN ammo name");
        eq("400 Gold", ComponentHologramText.hologram(
                ComponentType.AMMO_REFILL, "", "", "", 0L, null, 0, 1, false).price(),
                "hologram EN ammo price round 1");
        eq("弹药补给", ComponentHologramText.hologram(
                ComponentType.AMMO_REFILL, "", "", "", 0L, null, 0, 25, false, "zh").name(),
                "hologram ZH ammo name");
        eq("500 金币", ComponentHologramText.hologram(
                ComponentType.AMMO_REFILL, "", "", "", 0L, null, 0, 25, false, "zh").price(),
                "hologram ZH ammo price round 25");

        eq("Rifle", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, false).name(),
                "hologram EN weapon shop name");
        eq("500 Gold", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, false).price(),
                "hologram EN weapon shop price");
        eq("步枪", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, false, "zh").name(),
                "hologram ZH weapon shop name");
        eq("500 金币", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, false, "zh").price(),
                "hologram ZH weapon shop price");
        eq("Refill Ammo 400 Gold", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, true).price(),
                "hologram EN weapon shop owned -> ammo refill + price (2026-12-21)");
        eq("补充弹药 400 金币", ComponentHologramText.hologram(
                ComponentType.WEAPON_SHOP, "fallback", "", "rifle", 500L, null, 0, 1, true, "zh").price(),
                "hologram ZH weapon shop owned -> 补充弹药 + 价格 (2026-12-21)");

        eq("Power Switch", ComponentHologramText.hologram(
                ComponentType.POWER_SWITCH, "", "", "", 0L, null, 0, 1, false).name(),
                "hologram EN power switch name");
        eq("电源开关", ComponentHologramText.hologram(
                ComponentType.POWER_SWITCH, "", "", "", 0L, null, 0, 1, false, "zh").name(),
                "hologram ZH power switch name");

        eq("1,500 Gold", ComponentHologramText.gold(1_500L), "gold EN");
        eq("0 Gold", ComponentHologramText.gold(-5L), "gold EN clamps negative");
        eq("1,500 金币", ComponentHologramText.gold(1_500L, "zh"), "gold ZH");
        eq("0 金币", ComponentHologramText.gold(-5L, "zh"), "gold ZH clamps negative");
        eq("", ComponentHologramText.hologram((ComponentType) null, "", "", "", 0L, null, 0, 1, false, "zh").plainText().trim(),
                "hologram null type");
    }

    private static void testEndgameText() {
        // task-49 B-2A: EndgameRules bilingual helpers; 2026-12-21 the victory
        // subtitle wording changed (user 20:1x), so these expectations track
        // the current EndgameRules text.
        eq("World Ender", EndgameRules.WORLD_ENDER_NAME, "World Ender constant EN unchanged");
        eq("You Win!", EndgameRules.VICTORY_TITLE, "victory title constant EN unchanged");
        eq("Ammo refilled!", EndgameRules.AMMO_REFILL_MESSAGE, "ammo refill constant EN unchanged");
        eq("You survived to round 105!", EndgameRules.victorySubtitle(105), "legacy victorySubtitle EN");
        eq("4.2s", EndgameRules.wipeCountdownLabel(4_200L), "legacy wipe label EN");
        eq("0.0s", EndgameRules.wipeCountdownLabel(-5L), "legacy wipe label clamps");

        eq("World Ender", EndgameRules.worldEnderName("en"), "worldEnderName EN");
        eq("灭世者", EndgameRules.worldEnderName("zh"), "worldEnderName ZH");
        eq(EndgameRules.WORLD_ENDER_SPAWN_SUBTITLE, EndgameRules.worldEnderSpawnSubtitle("en"),
                "spawnSubtitle EN");
        eq("在 5 秒内击杀它，否则全队将被团灭！", EndgameRules.worldEnderSpawnSubtitle("zh"),
                "spawnSubtitle ZH");
        eq(EndgameRules.WORLD_ENDER_WIPE_SUBTITLE, EndgameRules.worldEnderWipeSubtitle("en"),
                "wipeSubtitle EN");
        eq("闪电消灭了你的队伍！", EndgameRules.worldEnderWipeSubtitle("zh"), "wipeSubtitle ZH");
        eq(EndgameRules.WORLD_ENDER_WIPE_BROADCAST, EndgameRules.worldEnderWipeBroadcast("en"),
                "wipeBroadcast EN");
        eq("灭世者的闪电消灭了全队！", EndgameRules.worldEnderWipeBroadcast("zh"), "wipeBroadcast ZH");
        eq("Ammo refilled!", EndgameRules.ammoRefillMessage("en"), "ammoRefillMessage EN");
        eq("弹药已补满！", EndgameRules.ammoRefillMessage("zh"), "ammoRefillMessage ZH");
        eq("You Win!", EndgameRules.victoryTitle("en"), "victoryTitle EN");
        eq("你赢了！", EndgameRules.victoryTitle("zh"), "victoryTitle ZH");
        eq("You survived to round 105!", EndgameRules.victorySubtitle(105, "en"), "victorySubtitle EN");
        eq("你坚持到了第105回合！", EndgameRules.victorySubtitle(105, "zh"), "victorySubtitle ZH");
        eq("VICTORY: all 105 rounds cleared! Returning to the lobby.",
                EndgameRules.victoryBroadcast(105, "en"), "victoryBroadcast EN");
        eq("胜利：全部 105 回合已清除！即将返回大厅。",
                EndgameRules.victoryBroadcast(105, "zh_CN"), "victoryBroadcast ZH");
        eq("GAME OVER! You survived to round 6!",
                EndgameRules.gameOverBroadcast(6, "en"), "gameOverBroadcast EN");
        eq("游戏结束！你坚持到了第 6 回合！",
                EndgameRules.gameOverBroadcast(6, "zh"), "gameOverBroadcast ZH");
        eq("Round 5: 2 downed teammate(s) auto-revived at the spawn.",
                EndgameRules.roundAutoRevivedBroadcast(5, 2, "en"), "autoReviveBroadcast EN");
        eq("第 5 回合：2 名倒地队友已在出生点自动复活。",
                EndgameRules.roundAutoRevivedBroadcast(5, 2, "zh"), "autoReviveBroadcast ZH");
        eq("4.2s", EndgameRules.wipeCountdownLabel(4_200L, "en"), "wipe label lang EN");
        eq("4.2秒", EndgameRules.wipeCountdownLabel(4_200L, "zh"), "wipe label lang ZH");
        eq("0.0秒", EndgameRules.wipeCountdownLabel(-5L, "zh"), "wipe label ZH clamps");
        eq("World Ender — 4.2s", EndgameRules.worldEnderCountdownLine(4_200L, "en"),
                "countdown line EN");
        eq("灭世者 — 4.2秒", EndgameRules.worldEnderCountdownLine(4_200L, "zh"),
                "countdown line ZH");
    }
}
