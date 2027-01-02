package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.compat.SoundCompat;
import io.github.zombiesaa.platform.ItemLore;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BlocksAttacks;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseEffects;
import io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction;
import io.papermc.paper.datacomponent.item.blocksattacks.ItemDamageFunction;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.tag.TagKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.damage.DamageType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.ArrayList;
import java.util.Objects;

/**
 * Creates the tagged weapon item stacks used by the runtime. Every form of a
 * family shares one vanilla stand-in material, so no resource pack or custom
 * model is required. The PDC key stays {@code weapon} and stores
 * {@link WeaponType#getId()} as a string.
 *
 * <h2>Material provenance</h2>
 * <p>The existing four stand-ins are preserved exactly: Knife = iron sword,
 * Pistol = wooden hoe, Rifle = stone hoe, Shotgun = iron hoe.
 * {@code 07_图片资料/原版默认UI/图片清单.md} (key UI evidence #3) records the
 * original default-UI stand-ins: Pistol = wooden hoe, Shotgun = iron hoe,
 * Rifle = stone hoe, Zapper = diamond pickaxe, Puncher = diamond axe. Those
 * two AA forms therefore use {@link Material#DIAMOND_PICKAXE} and
 * {@link Material#DIAMOND_AXE}.</p>
 *
 * <p>Four stand-ins follow the user's original-game memory recorded in
 * {@code 02_数值表/武器资料与机制全解.md} §3.5 (2026-12-18 correction):
 * Flamethrower = golden hoe, Rainbow Rifle = golden shovel, Double Barrel
 * Shotgun = flint and steel. Gold Digger = golden pickaxe, corrected by the
 * user on 2026-12-18 23:41 (it was previously a placeholder golden hoe).
 * They are item visuals only and do not change the weapon's mechanics.</p>
 *
 * <p>Weapon items are intentionally NOT {@code Unbreakable}: their vanilla
 * durability bar is reserved for the reload completion animation (damage is
 * driven by the runtime's reload-bar tick), and their item stack count
 * carries the current magazine ammo. Player item damage from normal melee
 * swings is cancelled by the runtime so only the reload bar writes damage.</p>
 *
 * <p><b>Hold-to-fire input (2026-12-18):</b> each firearm also carries a
 * silent, no-animation {@code consumable} data component with a 24-hour use
 * duration and neutral {@code use_effects} (speed multiplier 1.0, sprint
 * allowed). This does not change combat stats or the visuals; it lets the
 * vanilla client keep the right-mouse "using item" state while the button is
 * held, so the server can distinguish press/release reliably. The runtime
 * fires from {@link org.bukkit.entity.LivingEntity#isHandRaised()} on a
 * 1-tick task at the weapon's normal interval instead of relying on the
 * slower repeat rate of interaction packets. The item is never actually
 * consumed because its use duration far exceeds a game and the server-side
 * consumption is not reached; {@code PlayerItemConsumeEvent} additionally
 * cancels any tagged weapon consumption as a safety net.</p>
 *
 * <p><b>No {@code minecraft:use_cooldown} (2026-12-22 rewrite):</b> firearm
 * items deliberately do not carry the vanilla item-use cooldown component.
 * Its client/server gate blocks {@code useItem} and {@code useItemOn} while
 * cooling, which killed both hold-right-click auto fire and all right-click
 * machine/door interactions. The gun's own {@link WeaponState} interval stays
 * authoritative; the cooldown is drawn by the XP bar and the hotbar durability
 * bar through {@link WeaponCooldownRules} instead.</p>
 */
public final class WeaponItemFactory {
    private final NamespacedKey weaponKey;
    private final NamespacedKey overclockKey;

    public WeaponItemFactory(final Plugin plugin) {
        this.weaponKey = new NamespacedKey(plugin, "weapon");
        this.overclockKey = new NamespacedKey(plugin, "overclock");
    }

    public NamespacedKey weaponKey() {
        return weaponKey;
    }

    /** Returns the item's PDC Overclock tier (0..3), or 0 when absent. */
    public int overclockOf(final ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 0;
        }
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return 0;
        }
        final Integer val = meta.getPersistentDataContainer().get(overclockKey, PersistentDataType.INTEGER);
        return val == null ? 0 : Math.max(0, Math.min(3, val));
    }

    /**
     * Vanilla stand-in material for a weapon form; delegates to the form's
     * family.
     *
     * @throws NullPointerException if {@code type} is null
     */
    public static Material materialFor(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        return materialFor(type.getFamily());
    }

    /**
     * Vanilla stand-in material for a weapon family. All upgrade tiers of a
     * family use the same material; see the class Javadoc for provenance.
     *
     * @throws NullPointerException if {@code family} is null
     */
    public static Material materialFor(final WeaponFamily family) {
        Objects.requireNonNull(family, "family");
        return switch (family) {
            case KNIFE -> Material.IRON_SWORD;
            case PISTOL -> Material.WOODEN_HOE;
            case RIFLE -> Material.STONE_HOE;
            case SHOTGUN -> Material.IRON_HOE;
            case FLAMETHROWER -> Material.GOLDEN_HOE;
            case GOLD_DIGGER -> Material.GOLDEN_PICKAXE;
            case PUNCHER -> Material.DIAMOND_AXE;
            case ZAPPER -> Material.DIAMOND_PICKAXE;
            case RAINBOW_RIFLE -> Material.GOLDEN_SHOVEL;
            case DOUBLE_BARREL_SHOTGUN -> Material.FLINT_AND_STEEL;
            // P7 R7-02: map-only Standard30 sniper rifle. No original-item
            // screenshot evidence exists for the Sniper's vanilla stand-in, so
            // the crossbow is a documented [remake] visual choice.
            case SNIPER -> Material.CROSSBOW;
            // Weapon-first phase: A-level recorded material for the map-only
            // Rocket Launcher is a stone shovel.
            case ROCKET_LAUNCHER -> Material.STONE_SHOVEL;
            // Weapon-first phase: A-level recorded material for Elder Gun is shears.
            case ELDER_GUN -> Material.SHEARS;
            // Weapon-first phase: CPS/C-grade recorded material for Zombie Soaker.
            case ZOMBIE_SOAKER -> Material.DIAMOND_HOE;
            // 2026-12-24 material table (C-level, matches A-level gun capture system): Blow Dart = IRON_SHOVEL.
            case BLOW_DART -> Material.IRON_SHOVEL;
            // Weapon-first phase: no source material for Nail Gun; iron shovel
            // is a documented [remake] damageable stand-in (reload bar needs it).
            case NAIL_GUN -> Material.IRON_SHOVEL;
            // NamuWiki B: Rail Gun looks the same as Zombie Soaker = DIAMOND_HOE.
            case RAIL_GUN -> Material.DIAMOND_HOE;
            // Weapon-first phase: no source material for Black Hole Gun;
            // netherite shovel is a documented [remake] damageable stand-in.
            case BLACK_HOLE_GUN -> Material.NETHERITE_SHOVEL;
            // Prison Bowler/Baller is a melee weapon; no source material, so
            // a damageable wooden shovel is the documented [remake] stand-in.
            case BOWLER -> Material.WOODEN_SHOVEL;
        };
    }

    /**
     * Creates a weapon item tagged with its {@link WeaponType#getId()} in the
     * {@code weapon} PDC key. The display name is the form's display name
     * (gold); lore ends with an upgrade-tier line, e.g.
     * {@code "Upgrade tier: III"} or {@code "Upgrade tier: V (MAX)"}.
     */
    public ItemStack create(final WeaponType type) {
        return create(type, TextLang.EN);
    }

    private static String overclockSpecialLore(final WeaponType type, final int oc, final boolean zh) {
        if (type == WeaponType.ZAPPER_ULTIMATE) {
            return switch (oc) {
                case 1 -> zh ? "特性：攻速提升 (0.44s)" : "Perk: Faster fire rate (0.44s)";
                case 2 -> zh ? "特性：攻速再升 (0.38s) + 击中墙面/地板小范围电弧溅射"
                        : "Perk: Faster fire (0.38s) + wall/floor arc splash";
                default -> zh ? "特性：全属性强化 (0.34s/6链) + 双发电击连射"
                        : "Perk: Enhanced stats (0.34s/6 chains) + 2-round burst";
            };
        }
        if (type == WeaponType.GOLD_DIGGER_V) {
            return switch (oc) {
                case 1 -> zh ? "特性：攻速提升 (0.215s) + 50% 概率免费追加第 2 发"
                        : "Perk: Faster fire (0.215s) + 50% free 2nd shot";
                case 2 -> zh ? "特性：攻速再升 (0.185s) + 必定二连发 + 50% 免费第 3 发"
                        : "Perk: Faster fire (0.185s) + 2-burst + 50% free 3rd";
                default -> zh ? "特性：全属性强化 (0.16s) + 基础三连发 + 50% 免费第 4 发"
                        : "Perk: Enhanced (0.16s) + 3-burst + 50% free 4th";
            };
        }
        if (type == WeaponType.RAINBOW_RIFLE_III) {
            return switch (oc) {
                case 1 -> zh ? "特性：伤害小幅强化（保持 4 连发）" : "Perk: Boosted damage (4-round burst)";
                case 2 -> zh ? "特性：3 发对称扇形多重射击 (-2.5°/0°/+2.5°，耗 2 弹)"
                        : "Perk: 3-way fan multishot (-2.5°/0°/+2.5°, 2 ammo)";
                default -> zh ? "特性：加特林 1-tick 连续扫射 · 5 发扇形 (-5°~+5°，耗 3 弹)"
                        : "Perk: 1-tick Gatling · 5-way fan (-5°..+5°, 3 ammo)";
            };
        }
        return null;
    }

    /**
     * task-49: per-player localised weapon item. The PDC id, materials,
     * max stack size, glint, durability-bar contract and consumable data are
     * identical to {@link #create(WeaponType)}; only display name and lore
     * text follow {@code lang}. Callers pass the receiving player's language
     * because weapon stacks belong to one player's hotbar.
     */
    public ItemStack create(final WeaponType type, final String lang) {
        return create(type, lang, 0);
    }

    /** Creates a weapon item stack with optional RIP R106+ Overclock tier (0..3). */
    public ItemStack create(final WeaponType type, final String lang, final int overclockLevel) {
        final ItemStack item = new ItemStack(materialFor(type));
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        final int clampedOc = Math.max(0, Math.min(3, overclockLevel));
        // 2026-12-22 user: all gun item display names are upright, bold, gold;
        // the two melee forms (Knife / Puncher) are upright, bold, green.
        final NamedTextColor nameColor = type.isMelee() ? NamedTextColor.GREEN : NamedTextColor.GOLD;
        final Component baseName = Component.text(TextNames.weapon(type, lang), nameColor)
                .decoration(TextDecoration.BOLD, true)
                .decoration(TextDecoration.ITALIC, false);
        if (clampedOc > 0) {
            final String roman = switch (clampedOc) {
                case 1 -> "I";
                case 2 -> "II";
                default -> "III";
            };
            final String suffix = TextLang.isChinese(lang)
                    ? " [超限 " + roman + "]"
                    : " [OC " + roman + "]";
            meta.displayName(baseName.append(Component.text(suffix, NamedTextColor.LIGHT_PURPLE)
                    .decoration(TextDecoration.BOLD, true)
                    .decoration(TextDecoration.ITALIC, false)));
        } else {
            meta.displayName(baseName);
        }
        final List<Component> lines = new ArrayList<>(lore(type, lang));
        if (clampedOc > 0) {
            final int dmgPct = clampedOc * 15;
            final int ammoPct = clampedOc * 20;
            final boolean zh = TextLang.isChinese(lang);
            lines.add(Component.text(
                    zh
                            ? "超限强化 " + clampedOc + "/3：伤害 +" + dmgPct + "%，弹匣与备弹 +" + ammoPct + "%"
                            : "Overclock " + clampedOc + "/3: +" + dmgPct + "% DMG, +" + ammoPct + "% Mag & Reserve",
                    NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
            final String perkLine = overclockSpecialLore(type, clampedOc, zh);
            if (perkLine != null) {
                lines.add(Component.text(perkLine, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            }
        }
        meta.lore(lines);
        // Magazine ammo is rendered as the item stack count on the hotbar
        // (supports up to 99 via modern max_stack_size component for Overclock III).
        meta.setMaxStackSize(99);
        // Do NOT set Unbreakable: that hides the durability bar which M3 uses
        // for the reload fill animation. Actual item damage is cancelled in
        // GameManager#handlePlayerItemDamage.
        meta.setUnbreakable(false);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        // 2026-12-19 feedback ("终极进化的武器应当有附魔光效"): every upgraded
        // form produced by the Ultimate Machine glints, base forms stay plain.
        // Use the vanilla glint override instead of adding a real enchantment,
        // so the tooltip gains no fake enchant line and nothing else about the
        // item (durability bar, ammo count, hold-to-fire data) changes.
        if (type.getUpgradeLevel() > 0) {
            meta.setEnchantmentGlintOverride(Boolean.TRUE);
        }
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, type.getId());
        if (clampedOc > 0) {
            meta.getPersistentDataContainer().set(overclockKey, PersistentDataType.INTEGER, clampedOc);
        } else {
            meta.getPersistentDataContainer().remove(overclockKey);
        }
        item.setItemMeta(meta);
        if (type.isFirearm()) {
            // Silent "using item" state for hold-to-fire. Data is set after
            // setItemMeta so the ItemMeta round-trip cannot drop it.
            final Consumable.Builder consumable = Consumable.consumable()
                    .consumeSeconds(HOLD_USE_SECONDS)
                    .animation(ItemUseAnimation.NONE)
                    .hasConsumeParticles(false);
            // 26.1.x–26.3 take an Adventure Key, 26.4+ take org.bukkit.Sound.
            SoundCompat.applySilentConsumeSound(consumable);
            item.setData(DataComponentTypes.CONSUMABLE, consumable.build());
            item.setData(DataComponentTypes.USE_EFFECTS,
                    UseEffects.useEffects()
                            .speedMultiplier(1.0f)
                            .canSprint(true)
                            .interactVibrations(false)
                            .build());
        }
        if (type.getFamily() == WeaponFamily.KNIFE) {
            // 2026-12-21 19:4x user: "给剑加一个可以格挡的数据组件，抵挡50%伤害
            // (盾牌的components)". Shield-style blocks_attacks on the sword.
            item.setData(DataComponentTypes.BLOCKS_ATTACKS, swordBlockComponent());
        }
        return item;
    }

    /**
     * Shield-style {@code minecraft:blocks_attacks} component for the Knife
     * (the iron-sword melee weapon): hold right-click to block. The component
     * itself always contributes a 50% blocking modifier. How that combines with
     * the plugin's armor layer is selected per session in {@code GameManager}:
     * Official applies armor to the post-block remainder (true 50% block),
     * while Enhanced intentionally keeps the previous full-pre-block armor
     * calculation (stacking to effective immunity at high armor).
     *
     * <p>The single damage reduction uses the shield's 90-degree horizontal
     * blocking angle with {@code base = 0.0} and {@code factor = 0.5}. Vanilla
     * ({@code BlocksAttacks.DamageReduction.resolve}) computes
     * {@code clamp(base + factor * damage, 0, damage)} = the blocked share, so
     * exactly half of an incoming hit is blocked and half still lands. The
     * other values mirror a vanilla shield: block delay 0 s, disable cooldown
     * scale 1.0, shield block / disable sounds, item-damage threshold 3 /
     * base 1 / factor 1 (session weapon durability damage is already cancelled
     * by {@code WeaponCombat#handlePlayerItemDamage}), and
     * {@code bypassed_by: #minecraft:bypasses_shield}. The type-less damage
     * reduction applies to every incoming damage type.</p>
     */
    public static BlocksAttacks swordBlockComponent() {
        final BlocksAttacks.Builder builder = BlocksAttacks.blocksAttacks()
                .blockDelaySeconds(0.0f)
                // 2026-12-23 combined feedback: an axe must disable the Knife's
                // block for 1.5 s in every mode, not the vanilla shield's 5 s.
                // BlocksAttacks applies the scale to the damage type's 5 s
                // disable duration (1.5 / 5 = 0.3).
                .disableCooldownScale(KNIFE_AXE_DISABLE_COOLDOWN_SCALE)
                .addDamageReduction(DamageReduction.damageReduction()
                        .horizontalBlockingAngle(90.0f)
                        .base(0.0f)
                        .factor(0.5f)
                        .build())
                .itemDamage(ItemDamageFunction.itemDamageFunction()
                        .threshold(3.0f)
                        .base(1.0f)
                        .factor(1.0f)
                        .build());
        // 26.1.x–26.3 take Adventure Keys, 26.4+ take org.bukkit.Sound values.
        SoundCompat.applyShieldSounds(builder);
        final TagKey<DamageType> bypassedTag =
                TagKey.create(RegistryKey.DAMAGE_TYPE, "minecraft:bypasses_shield");
        if (Registry.DAMAGE_TYPE.hasTag(bypassedTag)) {
            builder.bypassedBy(Registry.DAMAGE_TYPE.getTag(bypassedTag));
        }
        return builder.build();
    }

    /** Long enough that vanilla never reaches consumption during a session. */
    public static final float HOLD_USE_SECONDS = 86_400.0f;

    /** Vanilla shield axe-disable duration in seconds. */
    public static final float SHIELD_AXE_DISABLE_SECONDS = 5.0f;
    /** Combined feedback: Knife block is disabled for 1.5 s in every mode. */
    public static final float KNIFE_AXE_DISABLE_SECONDS = 1.5f;
    /** {@code blocks_attacks.disable_cooldown_scale} = 1.5 / 5.0 = 0.3. */
    public static final float KNIFE_AXE_DISABLE_COOLDOWN_SCALE =
            KNIFE_AXE_DISABLE_SECONDS / SHIELD_AXE_DISABLE_SECONDS;

    /** Returns the tagged weapon type of an item, or {@code null} for non-weapons. */
    public WeaponType weaponOf(final ItemStack item) {
        if (item == null || item.getType().isAir() || item.getItemMeta() == null) {
            return null;
        }
        final ItemMeta meta = item.getItemMeta();
        final String id = meta.getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return WeaponType.byId(id);
    }

    /**
     * Tooltip lore: the weapon's in-game flavor description (white), the stat
     * block, control hints and the upgrade tier. There is deliberately no
     * map-name label. Upgraded forms get a {@code (MAX)} suffix when no
     * further tier exists.
     */
    private static List<Component> lore(final WeaponType type, final String lang) {
        final boolean zh = TextLang.isChinese(lang);
        final String tierName = TextNames.upgradeTierLabel(type.getUpgradeTierLabel(), lang);
        final String tier = zh
                ? "升级阶数：" + tierName + (type.isMaxUpgrade() ? "（满级）" : "")
                : "Upgrade tier: " + tierName + (type.isMaxUpgrade() ? " (MAX)" : "");
        final NamedTextColor tierColor = type.getUpgradeLevel() == 0
                ? NamedTextColor.GRAY : NamedTextColor.YELLOW;
        final List<Component> lines = new ArrayList<>(14);
        for (final String line : WeaponDescriptions.forType(type, lang)) {
            lines.add(Component.text(line, NamedTextColor.WHITE));
        }
        lines.add(Component.empty());
        for (final String line : WeaponDescriptions.statLines(type, lang)) {
            lines.add(Component.text(line, NamedTextColor.GRAY));
        }
        lines.add(Component.empty());
        for (final String line : WeaponDescriptions.controlLines(type, lang)) {
            lines.add(Component.text(line, NamedTextColor.YELLOW));
        }
        lines.add(Component.empty());
        lines.add(Component.text(tier, tierColor));
        // 2026-12-20 feedback ("把lore的斜体属性都删了 换成正常的"): vanilla
        // renders lore italic by default, so every tooltip line is marked
        // non-italic explicitly.
        return ItemLore.plain(lines);
    }

}
