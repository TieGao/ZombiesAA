package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.i18n.TextLang;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Objects;

/**
 * In-game flavor description (item tooltip lore) for every weapon family.
 * Pure: no Bukkit types, so the catalog can be unit-tested without a server.
 *
 * <p>Text provenance is the A-level 2026-12-20 client capture
 * ({@code 06_资料来源/2026-12-20_三份抓包数据整理归类.md} §1.2): every
 * captured gun row is verbatim. Knife and Puncher have no capture and keep
 * their previous descriptions (the captured Practice Gun is not part of this
 * 27-form catalog). Ultimate-only wording (Pistol "2 bullets at once") applies
 * to the ultimate form; the other upgraded tiers keep their family
 * description.</p>
 */
public final class WeaponDescriptions {
    private WeaponDescriptions() {
    }

    /** Flavor line(s) for {@code type}; never empty. */
    public static List<String> forType(final WeaponType type) {
        return forType(type, TextLang.EN);
    }

    /**
     * Localised flavor line(s) for {@code type}; EN returns the original
     * capture text unchanged, ZH is the task-49 [remake] translation.
     */
    public static List<String> forType(final WeaponType type, final String lang) {
        Objects.requireNonNull(type, "type");
        if (TextLang.isChinese(lang)) {
            return switch (type.getFamily()) {
                case KNIFE -> List.of(
                        "这是你的默认近战武器。不建议在一般战斗中使用。");
                case PISTOL -> type == WeaponType.PISTOL_ULTIMATE
                        ? List.of("这是你的初始手枪。一次发射 2 发子弹。")
                        : List.of("这是你的初始手枪。你迟早会想升级它。");
                case RIFLE -> List.of("射速很高。");
                case SHOTGUN -> List.of("一次喷射大量弹丸，适合近距离战斗。");
                case FLAMETHROWER -> List.of("向敌人喷射火焰。对火焰僵尸效果较差。");
                case GOLD_DIGGER -> List.of("这把枪渴望金币，可以多次升级！");
                case PUNCHER -> List.of(
                        "不在冷却时，对小幅范围内的敌人造成伤害并将其击退。");
                case ZAPPER -> List.of("当你射击一名敌人时，附近的敌人也会被电击。");
                case RAINBOW_RIFLE -> List.of("发射一道彩色弹幕。");
                case DOUBLE_BARREL_SHOTGUN -> List.of(
                        "快速连续喷射两次，近距离造成高额伤害。");
                case SNIPER -> type == WeaponType.SNIPER_ULTIMATE
                        ? List.of("高单发伤害的狙击枪，可击穿一名敌人。")
                        : List.of("高单发伤害的狙击枪。");
                case ROCKET_LAUNCHER -> List.of("发射火箭，命中时爆炸。");
                case ELDER_GUN -> List.of("发射一道长光束，可穿透多个敌人并使其眩晕。");
                case ZOMBIE_SOAKER -> List.of("对火焰僵尸造成额外伤害！");
                case BLOW_DART -> List.of("射出毒镖，使命中的敌人中毒并减速！");
                case NAIL_GUN -> List.of("一把射程极短、伤害很低的钉枪。");
                case RAIL_GUN -> List.of("它发射多枚极具破坏力的子弹，几乎像 QuakeCraft！");
                case BLACK_HOLE_GUN -> List.of("僵尸们似乎还没意识到事情的严重性。");
                case BOWLER -> List.of("伤害不高，但命中后能短暂定身并显著减速敌人。");
            };
        }
        return switch (type.getFamily()) {
            case KNIFE -> List.of(
                    "This is your default melee weapon. It is not recommended for general use.");
            case PISTOL -> type == WeaponType.PISTOL_ULTIMATE
                    ? List.of("This is your starter gun. Fires 2 bullets at once.")
                    : List.of("This is your starter gun. You're gonna want to upgrade this at some point.");
            case RIFLE -> List.of("Shoots with a high rate of fire.");
            case SHOTGUN -> List.of("Shoots a barrage of bullets. Good for close range combat.");
            case FLAMETHROWER -> List.of("Sprays fire on enemies. Less effective on fire zombies.");
            case GOLD_DIGGER -> List.of("This gun craves Gold. Can be upgraded many times!");
            case PUNCHER -> List.of(
                    "Deals damage to enemies in a small radius and knocks them back when not on cooldown.");
            case ZAPPER -> List.of("When you shoot an enemy, nearby enemies are electrified.");
            case RAINBOW_RIFLE -> List.of("Shoots a burst of color.");
            case DOUBLE_BARREL_SHOTGUN -> List.of(
                    "Shoots two blasts in quick succession, dealing heavy damage close range.");
            case SNIPER -> type == WeaponType.SNIPER_ULTIMATE
                    ? List.of("A high-damage sniper rifle that can pierce through one enemy.")
                    : List.of("A high-damage sniper rifle.");
            case ROCKET_LAUNCHER -> List.of("Launches fire rockets that explode in impact.");
            case ELDER_GUN -> List.of("Shoots a long beam that can penetrate multiple enemies, stunning them.");
            case ZOMBIE_SOAKER -> List.of("Deals bonus damage to fire zombies!");
            case BLOW_DART -> List.of("Shoots poisonous darts, briefly poisoning enemies and slowing any hit enemies!");
            case NAIL_GUN -> List.of("A short range nail that deals very low damage.");
            case RAIL_GUN -> List.of("It fires several very destructive bullets. It's almost like QuakeCraft!");
            case BLACK_HOLE_GUN -> List.of("It seems like the zombies don't realize the severity of the situation.");
            case BOWLER -> List.of("Deals low damage, but briefly roots and slows the enemy on hit.");
        };
    }

    /**
     * Tooltip stat block, matching the 2026-12-20 client capture format
     * ({@code ▪ Damage: 6.0 HP / ▪ Ammo / ▪ Clip Ammo / ▪ Fire Rate / ▪ Reload},
     * plus {@code ▪ Bullets Per Burst} for the Rainbow Rifle).
     * Melee (Knife/Puncher) has unlimited ammo, so it only shows damage and
     * swing rate. Values come from {@link WeaponType}; shotguns show the
     * per-pellet damage, like the original.
     */
    public static List<String> statLines(final WeaponType type) {
        return statLines(type, TextLang.EN);
    }

    /** Localised stat block; numbers/decimals stay identical in both languages. */
    public static List<String> statLines(final WeaponType type, final String lang) {
        Objects.requireNonNull(type, "type");
        if (TextLang.isChinese(lang)) {
            final List<String> lines = new ArrayList<>(6);
            lines.add("▪ 伤害：" + String.format(Locale.ROOT, "%.1f", displayedBaseDamage(type)) + " HP");
            if (!type.isInfiniteAmmo()) {
                lines.add("▪ 弹药：" + type.getReserveAmmo());
                lines.add("▪ 弹匣容量：" + type.getMagazineSize());
            }
            lines.add("▪ 射速：" + seconds(type.getFireIntervalMillis(), true) + " 秒");
            if (type.getReloadMillis() > 0L) {
                lines.add("▪ 装填：" + seconds(type.getReloadMillis(), false) + " 秒");
            }
            if (type.getFamily() == WeaponFamily.RAINBOW_RIFLE) {
                lines.add("▪ 每轮射弹数：" + type.getPellets());
            }
            return List.copyOf(lines);
        }
        final List<String> lines = new ArrayList<>(6);
        lines.add("▪ Damage: " + String.format(Locale.ROOT, "%.1f", displayedBaseDamage(type)) + " HP");
        if (!type.isInfiniteAmmo()) {
            lines.add("▪ Ammo: " + type.getReserveAmmo());
            lines.add("▪ Clip Ammo: " + type.getMagazineSize());
        }
        lines.add("▪ Fire Rate: " + seconds(type.getFireIntervalMillis(), true) + "s");
        if (type.getReloadMillis() > 0L) {
            lines.add("▪ Reload: " + seconds(type.getReloadMillis(), false) + "s");
        }
        // 2026-12-20 Rainbow tooltip: a sixth line after Reload. The base form
        // is 3; upgraded forms report their real 4-pellet burst.
        if (type.getFamily() == WeaponFamily.RAINBOW_RIFLE) {
            lines.add("▪ Bullets Per Burst: " + type.getPellets());
        }
        return List.copyOf(lines);
    }

    /**
     * The static item tooltip shows the published base hit. Dynamic gameplay
     * switches (critical damage, ULTIMATE PERK) are session-dependent and are
     * intentionally not baked into weapon items.
     */
    private static double displayedBaseDamage(final WeaponType type) {
        return type.getDamage();
    }

    /** Control hints below the stat block (left reload / right shoot, left attack for melee). */
    public static List<String> controlLines(final WeaponType type) {
        return controlLines(type, TextLang.EN);
    }

    /** Localised control hints below the stat block. */
    public static List<String> controlLines(final WeaponType type, final String lang) {
        Objects.requireNonNull(type, "type");
        if (TextLang.isChinese(lang)) {
            return type.isMelee()
                    ? List.of("左键攻击。")
                    : List.of("左键装填。", "右键射击。");
        }
        return type.isMelee()
                ? List.of("LEFT-CLICK to attack.")
                : List.of("LEFT-CLICK to reload.", "RIGHT-CLICK to shoot.");
    }

    /**
     * Formats milliseconds as seconds. Fire rate always keeps two decimals
     * ({@code 0.50s}, {@code 0.20s}, {@code 1.40s}) to match the original 26.2
     * client capture and the user's 2026-12-20 Rifle/Shotgun screenshots, where
     * every Fire Rate value has two decimals even above one second; reload
     * keeps one decimal ({@code 1.5s}).
     */
    private static String seconds(final long millis, final boolean twoDecimals) {
        final double value = millis / 1000.0;
        return String.format(Locale.ROOT, twoDecimals ? "%.2f" : "%.1f", value);
    }
}
