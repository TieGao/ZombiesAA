package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;

/**
 * Pure-JDK bilingual display names for catalog entries (task-49).
 *
 * <p>The enum data classes keep their historical {@code getDisplayName()} /
 * {@code id()} values unchanged: those strings are internal identities,
 * test contracts and PDC/id sources. UI call sites resolve what the player
 * actually sees through this class instead, so switching a player's language
 * never changes ids, tier labels or stored data. Unknown ids fall back to the
 * canonical English display name (forward compatible with newly added
 * catalog entries).</p>
 *
 * <p>Chinese names not already confirmed by an A-level client capture
 * (e.g. {@code 僵尸末日}/{@code 外星游乐园}/{@code 第N回合}/{@code 游戏结束})
 * are [remake] translations and are listed in the task-49 audit document for
 * user confirmation.</p>
 */
public final class TextNames {
    private TextNames() {
    }

    // ---------------------------------------------------------------- weapons

    /** Player-visible weapon form name, e.g. {@code Gold Digger III} / {@code 黄金矿枪 III}. */
    public static String weapon(final WeaponType type, final String lang) {
        if (type == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return type.getDisplayName();
        }
        return switch (type.getId()) {
            case "knife" -> "小刀";
            case "pistol" -> "手枪";
            case "rifle" -> "步枪";
            case "shotgun" -> "霰弹枪";
            case "pistol_ultimate" -> "终极手枪";
            case "rifle_ultimate" -> "终极步枪";
            case "shotgun_ultimate" -> "终极霰弹枪";
            case "flamethrower" -> "火焰喷射器";
            case "flamethrower_ultimate" -> "终极火焰喷射器";
            case "gold_digger" -> "黄金矿枪";
            case "gold_digger_i" -> "黄金矿枪 I";
            case "gold_digger_ii" -> "黄金矿枪 II";
            case "gold_digger_iii" -> "黄金矿枪 III";
            case "gold_digger_iv" -> "黄金矿枪 IV";
            case "gold_digger_v" -> "黄金矿枪 V";
            case "puncher" -> "重拳";
            case "puncher_upgraded" -> "强化重拳";
            case "zapper" -> "僵尸电击枪";
            case "zapper_ultimate" -> "终极僵尸电击枪";
            case "rainbow_rifle" -> "彩虹步枪";
            case "rainbow_rifle_i" -> "彩虹步枪 I";
            case "rainbow_rifle_ii" -> "彩虹步枪 II";
            case "rainbow_rifle_iii" -> "彩虹步枪 III";
            case "double_barrel_shotgun" -> "双管霰弹枪";
            case "double_barrel_shotgun_i" -> "双管霰弹枪 I";
            case "double_barrel_shotgun_ii" -> "双管霰弹枪 II";
            case "double_barrel_shotgun_iii" -> "双管霰弹枪 III";
            // P7 R7-02 map-only Standard30 weapons (Dead End / Bad Blood / Prison).
            case "sniper" -> "狙击枪";
            case "sniper_ultimate" -> "终极狙击枪";
            case "rocket_launcher" -> "火箭筒";
            case "rocket_launcher_ultimate" -> "终极火箭筒";
            case "elder_gun" -> "长者之枪";
            case "elder_gun_ultimate" -> "终极长者之枪";
            case "zombie_soaker" -> "灭僵水枪";
            case "zombie_soaker_ultimate" -> "终极灭僵水枪";
            case "blow_dart" -> "吹箭";
            case "blow_dart_ultimate" -> "终极吹箭";
            case "nail_gun" -> "钉枪";
            case "nail_gun_i" -> "钉枪 I";
            case "nail_gun_ii" -> "钉枪 II";
            case "nail_gun_iii" -> "钉枪 III";
            case "rail_gun" -> "轨道炮";
            case "rail_gun_i" -> "轨道炮 I";
            case "rail_gun_ii" -> "轨道炮 II";
            case "rail_gun_iii" -> "轨道炮 III";
            case "black_hole_gun" -> "黑洞枪";
            case "bowler" -> "投球手";
            case "baller" -> "强化投球手";
            default -> type.getDisplayName();
        };
    }

    /** Player-visible weapon family name, e.g. {@code Rifle} / {@code 步枪}. */
    public static String weaponFamily(final WeaponFamily family, final String lang) {
        if (family == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return family.getDisplayName();
        }
        return switch (family.getId()) {
            case "knife" -> "小刀";
            case "pistol" -> "手枪";
            case "rifle" -> "步枪";
            case "shotgun" -> "霰弹枪";
            case "flamethrower" -> "火焰喷射器";
            case "gold_digger" -> "黄金矿枪";
            case "puncher" -> "重拳";
            case "zapper" -> "僵尸电击枪";
            case "rainbow_rifle" -> "彩虹步枪";
            case "double_barrel_shotgun" -> "双管霰弹枪";
            case "sniper" -> "狙击枪";
            case "rocket_launcher" -> "火箭筒";
            case "elder_gun" -> "长者之枪";
            case "zombie_soaker" -> "灭僵水枪";
            case "blow_dart" -> "吹箭";
            case "nail_gun" -> "钉枪";
            case "rail_gun" -> "轨道炮";
            case "black_hole_gun" -> "黑洞枪";
            case "bowler" -> "投球手";
            default -> family.getDisplayName();
        };
    }

    /**
     * Localised display for an internal upgrade tier label. The internal
     * labels ({@code Base}, roman numerals, {@code Ultimate}, {@code Upgraded})
     * stay untouched in {@link WeaponType}; only their rendered form changes.
     */
    public static String upgradeTierLabel(final String label, final String lang) {
        if (label == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return label;
        }
        return switch (label) {
            case "Base" -> "基础";
            case "Ultimate" -> "终极";
            case "Upgraded" -> "强化";
            default -> label;
        };
    }

    // ------------------------------------------------------------------ perks

    /** Player-visible perk name. */
    public static String perk(final PerkType perk, final String lang) {
        if (perk == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return perk.getDisplayName();
        }
        return switch (perk.getId()) {
            case "speed" -> "速度";
            case "frozen_bullets" -> "冰冻子弹";
            case "quick_fire" -> "快速射击";
            case "quick_revive" -> "快速复活";
            case "extra_health" -> "额外生命";
            case "ultimate" -> "终极";
            // P7 R7-02 map-only Standard30 perks (Dead End / Bad Blood / Prison).
            case "flame_bullets" -> "火焰子弹";
            case "extra_weapon" -> "额外武器";
            case "convergent_arms" -> "汇流为兵";
            default -> perk.getDisplayName();
        };
    }

    /** One-line perk effect description shared by menus and tooltips. */
    public static String perkDescription(final PerkType perk, final String lang) {
        if (perk == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return switch (perk) {
                case SPEED -> "Move faster for the rest of the session.";
                case FROZEN_BULLETS -> "Your bullets slow the zombies they hit.";
                case QUICK_FIRE -> "Fire 25% faster with every firearm.";
                case QUICK_REVIVE -> "Revive in 0.3 s instead of 1.5 s.";
                case EXTRA_HEALTH -> "+4 max HP (2 hearts) per tier (10 tiers).";
                case ULTIMATE -> "Upgrade for a team-size-scaled global damage bonus. Requires full 4/4 diamond armour; survives death.";
                case FLAME_BULLETS -> "Your bullets set the zombies they hit on fire.";
                case EXTRA_WEAPON -> "Unlocks a third gun slot.";
                case CONVERGENT_ARMS -> "After every skill cast, halve the remaining skill cooldown (never below the 1 s cast guard).";
            };
        }
        return switch (perk) {
            case SPEED -> "移动速度提升，持续整局。";
            case FROZEN_BULLETS -> "你的子弹会减速命中的僵尸。";
            case QUICK_FIRE -> "所有枪械射速提升 25%。";
            case QUICK_REVIVE -> "复活时间从 1.5 秒缩短至 0.3 秒。";
            case EXTRA_HEALTH -> "每阶最大生命 +4（2 颗心），共 10 阶。";
            case ULTIMATE -> "升级获得随当前玩家人数缩放的全局伤害加成；需集齐 4/4 钻石套解锁，死亡后保留。";
            case FLAME_BULLETS -> "你的子弹会点燃命中的僵尸。";
            case EXTRA_WEAPON -> "解锁第三个枪械栏位。";
            case CONVERGENT_ARMS -> "每次施放技能后，剩余冷却立刻减半（不低于 1 秒施放保护）。";
        };
    }

    // ----------------------------------------------------------------- skills

    /** Player-visible skill name. */
    /** Localised Lightning Rod skill name (used by weapon feedback without importing the components enum). */
    public static String lightningRodSkill(final String lang) {
        return TextLang.isChinese(lang) ? "电击棒" : "Lightning Rod";
    }

    public static String skill(final SkillType skill, final String lang) {
        if (skill == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return skill.getDisplayName();
        }
        return switch (skill.getId()) {
            case "heal" -> "治疗术";
            case "lightning_rod" -> "电击棒";
            case "ice_bind" -> "冰封";
            case "magic_armor" -> "魔铠";
            case "meteor" -> "陨星";
            case "crushing_leap" -> "倾注一击";
            case "arrow_barrage" -> "万箭齐发";
            case "myriad_beam" -> "万妙之法";
            case "twin_hunt" -> "断生双狩";
            case "lingering_echo" -> "余音绕梁";
            case "primordial_sword_surge" -> "原初剑流破";
            case "ruinous_blade" -> "破灭刃击";
            default -> skill.getDisplayName();
        };
    }

    // ------------------------------------------------------------------ armor

    /** General armor tier label ({@code Leather Set} / {@code 皮革套装}). */
    public static String armor(final ArmorTier tier, final String lang) {
        if (tier == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return tier.getDisplayName();
        }
        return switch (tier.getId()) {
            case "leather_set" -> "皮革套装";
            case "gold_set" -> "黄金套装";
            case "iron_set" -> "铁套装";
            case "diamond_boots" -> "钻石靴子";
            case "diamond_helmet" -> "钻石头盔";
            case "diamond_leggings" -> "钻石护腿";
            case "diamond_chestplate" -> "钻石胸甲";
            default -> tier.getDisplayName();
        };
    }

    /**
     * Armor name used by purchase chat and holograms: EN keeps
     * {@code Leather Armor}/{@code Gold Armor}/{@code Iron Armor} and the
     * diamond piece names; ZH uses the corresponding armor/piece name.
     */
    public static String armorPurchase(final ArmorTier tier, final String lang) {
        if (tier == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return tier.purchaseDisplayName();
        }
        return switch (tier.getId()) {
            case "leather_set" -> "皮革护甲";
            case "gold_set" -> "黄金护甲";
            case "iron_set" -> "铁护甲";
            default -> armor(tier, lang);
        };
    }

    // --------------------------------------------------------------- power-ups

    /** Player-visible power-up name. */
    public static String powerUp(final PowerUpType type, final String lang) {
        if (type == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return type.getDisplayName();
        }
        return switch (type.getId()) {
            case "insta_kill" -> "瞬间击杀";
            case "max_ammo" -> "弹药满载";
            case "double_gold" -> "双倍金钱";
            case "shopping_spree" -> "购物狂潮";
            case "carpenter" -> "木匠";
            case "bonus_gold" -> "额外金钱";
            default -> type.getDisplayName();
        };
    }

    // ---------------------------------------------------------- team services

    /** Player-visible Team Machine service name. */
    public static String teamService(final TeamService service, final String lang) {
        if (service == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return service.getDisplayName();
        }
        return switch (service.getId()) {
            case "ammo_supply" -> "弹药补给";
            case "full_revive" -> "全体复活";
            case "dragons_wrath" -> "龙之怒";
            default -> service.getDisplayName();
        };
    }

    // ---------------------------------------------------------------- zombies

    /**
     * Player-visible zombie kind name. Keyed by stable id so newly added kinds
     * (other tasks are still extending {@link ZombieKind}) safely fall back to
     * the canonical English display name.
     */
    public static String zombie(final ZombieKind kind, final String lang) {
        if (kind == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return kind.displayName();
        }
        return switch (kind.id()) {
            // 2026-12-21 21:0x user translation table ("这是翻译对照表").
            case "alien" -> "普通僵尸";
            case "eye_hunter" -> "眼球猎手";
            case "pig_zombie" -> "僵尸猪人";
            case "space_grunt" -> "太空步兵";
            case "worm_zombie" -> "蠕虫僵尸";
            case "earthworm" -> "小蠕虫（召唤物）";
            case "space_blaster" -> "太空射手";
            case "mini_space_blaster" -> "迷你太空射手";
            case "rainbow_zombie" -> "彩虹僵尸";
            case "blob" -> "史莱姆团";
            case "magma_blob" -> "岩浆史莱姆团";
            case "sentinel" -> "哨兵";
            case "clown" -> "小丑";
            case "ghast" -> "恶魂";
            case "chagluglu" -> "鱿鱼";
            case "iron_golem" -> "铁傀儡";
            case "giant" -> "金甲巨人";
            case "giant_iron" -> "铁甲巨人";
            case "giant_diamond" -> "钻甲巨人";
            case "mega_blob" -> "超级史莱姆";
            case "the_old_one" -> "长者";
            case "mega_magma" -> "超级岩浆怪";
            case "charged_creeper" -> "高压苦力怕";
            case "zombie_wolf" -> "僵尸狼";
            case "blaze" -> "烈焰人";
            case "fire_lord" -> "火焰领主";
            case "molten_zombie" -> "熔融僵尸";
            case "rainbow_giant" -> "彩虹巨人";
            case "da_bomb" -> "炸弹僵尸";
            case "guardian_zombie" -> "守卫者僵尸";
            case "world_ender" -> "灭世者";
            case "herobrine" -> "Herobrine";
            case "herobrine_minion" -> "Herobrine 的仆从";
            case "invisible_zombie" -> "隐身僵尸";
            default -> kind.displayName();
        };
    }

    // ------------------------------------------------------------------ areas

    /** Player-visible area/room name ({@code Park Entrance} / {@code 公园入口}). */
    public static String area(final String area, final String lang) {
        if (area == null) {
            return "";
        }
        if (!TextLang.isChinese(lang)) {
            return area;
        }
        return switch (area) {
            case "Park Entrance" -> "公园入口";
            case "Bumper Cars" -> "碰碰车";
            case "Ferris Wheel" -> "摩天轮";
            case "Roller Coaster" -> "过山车";
            case "Unknown" -> "未知";
            default -> area;
        };
    }
}
