package io.github.zombiesaa.runtime.map;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.WeaponShopRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDisplayRules;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.platform.SpecialHead;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.runtime.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.runtime.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.map.FloatingShopInteractionRules;
import static io.github.zombiesaa.map.MapRuntime.componentDisplayIcon;

/**
 * Component display service (R4-02b): floating machine/shop displays, armor
 * preview stands, hologram label visibility and the shared hologram helpers
 * (line spawning, participant language, armor set application). Owns the four
 * component-label/display registries in the shared {@link MapServiceState};
 * door hologram text refresh is delegated to {@link DoorService}.
 */
public final class ComponentDisplayService {

    private static final String LABEL_TAG_KEY = "component_label";

    /** One spawned per-player two-line label pair (owner = one session player). */
    private static final class ViewerLabel {
        private final int componentIndex;
        private final UUID nameStandId;
        private final UUID priceStandId;
        private String cacheKey;

        private ViewerLabel(final int componentIndex, final UUID nameStandId,
                            final UUID priceStandId, final String cacheKey) {
            this.componentIndex = componentIndex;
            this.nameStandId = nameStandId;
            this.priceStandId = priceStandId;
            this.cacheKey = cacheKey;
        }
    }

    /** Static text anchor for one component; labels themselves are per-player. */
    private record LabelAnchor(int componentIndex, Location priceLocation, Location nameLocation) {
    }

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final MapHost host;
    /** The single shared owner of the 10 former MapRuntime instance fields. */
    private final MapServiceState state;
    /** Explicit inter-service collaborator (same package, no state copy). */
    private final DoorService doorService;
    /**
     * task-49 follow-up: one label pair per viewer, not one shared pair per
     * component. Paper has no per-viewer custom-name packet for a single
     * entity, so duplicate invisible marker stands are the stable API-only
     * equivalent. {@link Player#showEntity(org.bukkit.plugin.Plugin, Entity)}
     * and {@link Player#hideEntity(org.bukkit.plugin.Plugin, Entity)} select
     * which copy each client can see.
     */
    private final Map<Integer, LabelAnchor> componentLabelAnchors = new HashMap<>();
    private final Map<UUID, ViewerLabel> viewerLabels = new HashMap<>();

    public ComponentDisplayService(final MapHost host, final MapServiceState state, final DoorService doorService) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        if (state == null) {
            throw new NullPointerException("state");
        }
        if (doorService == null) {
            throw new NullPointerException("doorService");
        }
        this.host = host;
        this.state = state;
        this.doorService = doorService;
    }

    /**
     * Facing of the armor-shop set-preview stand: 180 degrees from the raw spawn
     * yaw (2026-12-19 feedback "把盔甲架调转180度"), so the sold set looks at
     * the player standing in front of the machine instead of at the wall.
     */
    private static final float ARMOR_DISPLAY_YAW = 180.0f;
    /**
     * Extra Y lift for the Armor Shop's hologram marker. After the Armor Shop's
     * drop Item was removed (2026-12-19 latest feedback "把盔甲店的物品删了")
     * the marker shared triggerY with the small gear armor stand at
     * (6.5, 72, 27.5) and its text was hidden by the stand model. A small armor
     * stand is ~0.99 block tall, so lifting the marker (and with it the name
     * tag rendered above it) by 1.6 keeps the label clearly above its head.
     */
    private static final double ARMOR_LABEL_LIFT = 1.6;
    /**
     * Extra Y lift for the Lucky Chest's hologram text only. 2026-12-20 15:34
     * user feedback ("Lucky Chest全息字给y提升1就完美了(默认和抽奖状态都提)"):
     * the whole text stack (static name/price and the roll/claim lines derived
     * from them in {@link io.github.zombiesaa.components.LuckyChestDisplayRules})
     * moves up 1.0, while the floating reward item stays at triggerY+0.9
     * (y 71.9 for the bundled y=71 double chest).
     */
    private static final double LUCKY_LABEL_LIFT = 1.0;

    /**
     * Floating icon + name/price above every purchasable machine/shop
     * (perk machine, perk vending machine, ultimate, lucky chest, team machine,
     * power switch, ammo refill point, weapon shops), mirroring the original
     * "floating item + hologram" style. The float position is the centroid of
     * the component's main and extra triggers, so a double-chest display
     * (Lucky Chest) floats midway between its two halves.
     *
     * <p>The Armor Shop (2026-12-19 “把盔甲店的物品删了”), the Lucky Chest
     * (14:4x: its own double chest is the machine body) and — since 2026-12-20
     * 17:2x feedback “删终极机器悬浮铁砧” — the Ultimate Machine deliberately
     * get no floating drop Item: only their name/price hologram remains (plus
     * the Armor Shop's small armor-stand gear preview). See
     * {@link #componentDisplayIcon}.</p>
     */
    public void spawnComponentDisplays() {
        clearComponentDisplays();
        if (host.activeWorld() == null || host.activeMap() == null) {
            return;
        }
        int index = 0;
        for (final ComponentDefinition component : host.activeMap().components()) {
            // Provisional practice-hall fixtures are hidden from the arena HUD:
            // they cluster around the spawn and their long labels piled up on
            // top of the real Armor Shop. Real machines keep their holograms.
            if (!component.confirmed()) {
                index++;
                continue;
            }
            // Displays float over the average of every trigger block (main +
            // extra-triggers), so the double Lucky Chest's label is centered
            // between its two halves; single-trigger components are unchanged.
            final List<BlockPos> triggers = component.allTriggers();
            double sx = 0.0;
            double sy = 0.0;
            double sz = 0.0;
            for (final BlockPos p : triggers) {
                sx += p.centerX();
                sy += p.y();
                sz += p.centerZ();
            }
            final double count = triggers.size();
            final Location loc = new Location(host.activeWorld(), sx / count, sy / count, sz / count);
            // 2026-12-19 (rework after feedback "纠正 y 轴怎么把 x 搞乱了"): keep
            // the X/Z exactly at the trigger centroid — only the Y offset was
            // wrong. Do NOT re-anchor horizontally.
            final Location displayBase = loc.clone();
            // 2026-12-20 14:5x user feedback: `/setblock 15 76 -8` — the Bumper
            // Cars vending machine's hologram must sit exactly at block
            // (15,76,-8), i.e. display center (15.5, 76.0, -7.5), instead of
            // following the oak_button trigger at (14,72,-7).
            final boolean vendingHologram = component.type() == ComponentType.PERK_VENDING;
            if (vendingHologram) {
                displayBase.setX(15.5);
                displayBase.setY(76.0);
                displayBase.setZ(-7.5);
            }
            // 2026-12-20 15:4x user feedback: `/setblock 20 75 32` — the Ultimate
            // Machine's hologram TEXT (name + price) must sit at block (20,75,32),
            // i.e. label center (20.5, 75.0, 32.5): price line y=75.0, name line
            // y=75.25. Only the description moves; the Ultimate Machine's
            // floating ANVIL drop icon is removed entirely (2026-12-20 17:2x
            // feedback “删终极机器悬浮铁砧”), so it spawns no drop Item at all.
            final boolean ultimateHologram = component.type() == ComponentType.ULTIMATE_MACHINE;
            final Location labelBase = displayBase.clone();
            if (ultimateHologram) {
                labelBase.setX(20.5);
                labelBase.setY(75.0);
                labelBase.setZ(32.5);
            }
            final boolean armorShop = component.type() == ComponentType.ARMOR_SHOP;
            // Floating drop-item icon for this component type; null = no drop
            // Item at all (Armor Shop, Lucky Chest, Ultimate Machine). The
            // type -> icon table lives in the pure ComponentDisplayRules. The
            // Ammo Refill entry is PLAYER_HEAD here and the textured "Refill
            // Ammo" head below (2026-12-24; the Max Ammo power-up keeps its
            // own arrow drop).
            final Material icon = componentDisplayIcon(component.type(), component.weaponId());
            // Text is rendered per viewer in updateComponentLabelVisibility():
            // the Ammo Refill price follows the current round, while the armor
            // ladder / weapon ownership and client language follow that viewer,
            // never the nearest teammate.
            // 2026-12-19 20:0x user feedback ("悬浮物品仍然高一格"): put the
            // dropped item in the air block the trigger sits in (directly above
            // the machine's top face) instead of one block higher. When the
            // trigger block itself is solid, hover one block above it so the item
            // never spawns inside the machine.
            final Block baseBlock = host.activeWorld().getBlockAt(displayBase.getBlockX(),
                    displayBase.getBlockY(), displayBase.getBlockZ());
            final double standOffset = 0.0;
            // 2026-12-19 newest feedback: every machine display is standardised
            // to the Park Entrance quartz-stair look — the dropped item floats
            // at triggerY+1 (=y 73 for the y72 machines) and the hologram text
            // sits on the quartz stair at triggerY (=y 72). A solid machine body
            // under the display (a full opaque block, or a chest — see
            // isSolidTriggerBlock) keeps item at triggerY+2 and label at
            // triggerY+1 so neither is buried inside the block.
            //
            // 2026-12-19 audit fix: the old test was just Material.isOccluding().
            // Paper 26.2 derives that from BlockState.isRedstoneConductor on the
            // default block state; a chest is not a full collision cube (14/16
            // high), so isOccluding() is false even though the chest is clearly a
            // solid machine body. The Lucky Chest's double-chest centroid
            // (-23, 71, 32) therefore dropped its item at y72 and label at y71,
            // buried inside the chest. isSolidTriggerBlock() lists chests
            // explicitly; stairs/buttons/air triggers stay item y+1 / label y.
            final boolean solidTrigger = isSolidTriggerBlock(baseBlock.getType());
            final double itemOffset = solidTrigger ? 2.0 : 1.0;
            // The Armor Shop has no drop Item any more (icon == null below), so
            // its marker would sit exactly on the gear stand at triggerY and be
            // swallowed by the model; ARMOR_LABEL_LIFT raises it above the head.
            // The vending hologram has an exact user-specified block, so keep
            // its price line at y76.0 / name line at y76.25 regardless of the
            // block under it; every other machine keeps the existing offset.
            final boolean luckyChest = component.type() == ComponentType.LUCKY_CHEST;
            // 2026-12-20 15:34 feedback: Lucky Chest hologram text (static and
            // roll/claim states) goes one block higher; the floating reward item
            // offset (itemOffset) is untouched. Other machines keep their offset.
            // 2026-12-20 15:4x: the Ultimate Machine's text is pinned to its own
            // fixed labelBase (20.5, 75.0, 32.5), so it takes no extra offset.
            final double labelOffset = vendingHologram ? 0.0
                    : ultimateHologram ? 0.0
                            : (solidTrigger ? 1.0 : 0.0)
                                    + (armorShop ? ARMOR_LABEL_LIFT : 0.0)
                                    + (luckyChest ? LUCKY_LABEL_LIFT : 0.0);
            try {
                // Store the two static text slots. The actual marker-stand pair
                // is spawned lazily per viewer in updateComponentLabelVisibility()
                // so two clients can see different language / progression text.
                final Location priceLocation = labelBase.clone().add(0.0, labelOffset, 0.0);
                final Location nameLocation = priceLocation.clone().add(0.0, 0.25, 0.0);
                componentLabelAnchors.put(index,
                        new LabelAnchor(index, priceLocation, nameLocation));
                purgeStaleComponentLabels(priceLocation);
                purgeStaleComponentLabels(nameLocation);
                // 2026-12-19 19:2x 用户反馈：悬浮图标应该是"掉落的物品"实体停在
                // 石英倒台阶上方，而不是一个顶着物品的隐形盔甲架。物品实体用
                // 无重力/不可拾取/不老化，全息字仍由上面的 marker 盔甲架显示。
                // 2026-12-20: 两行文字分别由上面的两个 marker 盔甲架显示。
                // Components without a floating drop Item (icon == null: Armor
                // Shop, Lucky Chest, Ultimate Machine) skip this drop Item
                // entirely, so nothing is dropped or registered; every other
                // machine still gets one.
                if (icon != null) {
                    // 2026-12-24 user: replace the Ammo Refill arrow with the
                    // supplied "Refill Ammo" player head. A Material cannot
                    // carry a skull profile, so the drop stack is built here
                    // from SpecialHead; every other icon stays a plain item.
                    final ItemStack displayItem =
                            ComponentDisplayRules.iconKind(component.type())
                                    == ComponentDisplayRules.IconKind.REFILL_AMMO_HEAD
                                    ? SpecialHead.REFILL_AMMO.createItem()
                                    : new ItemStack(icon);
                    final org.bukkit.entity.Item drop = host.activeWorld().dropItem(
                            displayBase.clone().add(0.0, itemOffset, 0.0), displayItem);
                    drop.setGravity(false);
                    drop.setVelocity(new org.bukkit.util.Vector(0.0, 0.0, 0.0));
                    drop.setPickupDelay(Integer.MAX_VALUE);
                    drop.setCanPlayerPickup(false);
                    drop.setCanMobPickup(false);
                    drop.setUnlimitedLifetime(true);
                    drop.setWillAge(false);
                    drop.setInvulnerable(true);
                    drop.setPersistent(true);
                    drop.setSilent(true);
                    host.componentDisplays().add(drop.getUniqueId());
                    if (FloatingShopInteractionRules.usesAimCells(component)) {
                        state.floatingShopDisplayComponents.put(drop.getUniqueId(), component.id());
                    }
                }
                if (armorShop) {
                    // The original armor shop shows a small armor stand wearing
                    // the set that is currently for sale.
                    final Location gearPos = displayBase.clone().add(0.0, standOffset, 0.0);
                    gearPos.setYaw(ARMOR_DISPLAY_YAW);
                    final org.bukkit.entity.ArmorStand gear = host.activeWorld().spawn(
                            gearPos,
                            org.bukkit.entity.ArmorStand.class, s -> {
                                s.setInvisible(false);
                                s.setMarker(false);
                                s.setSmall(true);
                                s.setGravity(false);
                                s.setInvulnerable(true);
                                s.setBasePlate(false);
                                s.setArms(true);
                                applyArmorSet(s, ArmorTier.LEATHER_SET);
                            });
                    host.componentDisplays().add(gear.getUniqueId());
                    host.armorDisplays().add(new ArmorDisplay(loc.clone(), gear.getUniqueId(), component.id()));
                }
            } catch (final RuntimeException ex) {
                host.plugin().getLogger().log(Level.WARNING, "Could not spawn display for " + component.id(), ex);
            }
            index++;
        }
    }

    /**
     * Whether a trigger block counts as a solid machine body for the display
     * offset rule (item at triggerY+2, label at triggerY+1). Plain
     * {@link Material#isOccluding()} is not enough: Paper 26.2 implements it as
     * {@code BlockState.isRedstoneConductor} on the default block state, which
     * requires a motion-blocking <em>full</em> collision cube. A chest is only
     * 14/16 blocks tall, so it reports {@code false} and must be listed here
     * explicitly (CHEST/TRAPPED_CHEST/ENDER_CHEST). Stairs, buttons and air
     * triggers deliberately stay non-solid so the Park Entrance machines keep
     * the item y+1 / label y look.
     */
    private static boolean isSolidTriggerBlock(final Material type) {
        if (type == null) {
            return false;
        }
        if (type.isOccluding()) {
            return true;
        }
        return switch (type) {
            case CHEST, TRAPPED_CHEST, ENDER_CHEST -> true;
            default -> false;
        };
    }

    /**
     * Two-line hologram for one confirmed component. Only the nearest player's
     * armor/perk tiers and weapon-shop ownership are player-specific; the
     * generic Ammo Refill label follows the current round. {@code gp} may be
     * null (initial spawn), in which case the first armor tier and a not-yet-
     * owned weapon shop are shown until the first HUD tick refreshes it.
     */
    private static ComponentHologramText.Hologram componentHologram(final ComponentDefinition component,
                                                                     final GamePlayer gp, final int round,
                                                                     final boolean ownsWeapon,
                                                                     final String lang) {
        final ArmorTier armorTier = gp == null ? null : gp.getArmorTier();
        final int extraHealthTier = gp == null ? 0 : gp.getExtraHealthTier();
        return ComponentHologramText.hologram(component, armorTier, extraHealthTier, round, ownsWeapon,
                lang);
    }

    /** task-49: cache key for one shared label: normalised language + rendered text. */
    private static String componentLabelCacheKey(final String lang,
                                                 final ComponentHologramText.Hologram hologram) {
        return TextLang.normalize(lang) + "\n" + hologram.plainText();
    }

    /**
     * Spawns one plain floating-text line exactly like
     * {@code LuckyChestClaimService.spawnTextLine}: invisible marker ArmorStand,
     * no background, default name-tag font size. The caller spawns two of these
     * per machine/door (name above price) and toggles visibility by distance.
     */
    static org.bukkit.entity.ArmorStand spawnHologramLine(final MapHost host, final Location location,
                                                            final Component name,
                                                            final boolean visible) {
        return spawnHologramLine(host, location, name, visible, true);
    }

    /** Variant used by per-player labels: {@code false} keeps the entity hidden from every tracker. */
    static org.bukkit.entity.ArmorStand spawnHologramLine(final MapHost host, final Location location,
                                                            final Component name,
                                                            final boolean visible,
                                                            final boolean visibleByDefault) {
        return host.activeWorld().spawn(location, org.bukkit.entity.ArmorStand.class, s -> {
            s.setInvisible(true);
            s.setMarker(true);
            s.setSmall(true);
            s.setGravity(false);
            s.setInvulnerable(true);
            s.setSilent(true);
            s.setBasePlate(false);
            s.setCanTick(false);
            s.setPersistent(false);
            s.setCustomNameVisible(visible);
            s.setRemoveWhenFarAway(false);
            s.setVisibleByDefault(visibleByDefault);
            s.customName(name);
        });
    }

    /** Name-line colour: dark purple for Vending / Lucky / Carpenter-class machines, green otherwise. */
    private static NamedTextColor nameColor(final ComponentHologramText.Hologram hologram) {
        return hologram.purpleName() ? NamedTextColor.DARK_PURPLE : NamedTextColor.GREEN;
    }

    public void clearComponentDisplays() {
        clearViewerLabels();
        componentLabelAnchors.clear();
        for (final UUID id : host.componentDisplays()) {
            final org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        host.componentDisplays().clear();
        host.componentLabels().clear();
        state.componentLabelTexts.clear();
        state.componentLabelPriceComponents.clear();
        state.componentLabelPriceStands.clear();
        state.floatingShopDisplayComponents.clear();
        host.armorDisplays().clear();
    }

    /**
     * True when {@code entityId} belongs to one of the decorative machine/shop
     * displays. Used to cancel armor-stand manipulation: 2026-12-19 19:2x
     * user feedback — the armor-shop mini stand's armour must not be removable.
     */
    public boolean isComponentDisplayEntity(final java.util.UUID entityId) {
        return entityId != null && host.componentDisplays().contains(entityId);
    }

    /**
     * The armor-shop {@link ComponentDefinition} whose visible preview mini
     * armor stand is {@code entityId}, or {@code null} when the entity is not
     * an armor-shop display. Used to turn a right-click on the mini stand into
     * a purchase (2026-12-20 user feedback: buy by clicking the mini armor
     * stand instead of the old hidden trigger block/area).
     */
    public ComponentDefinition armorShopForEntity(final java.util.UUID entityId) {
        if (entityId == null || host.activeMap() == null) {
            return null;
        }
        for (final ArmorDisplay display : host.armorDisplays()) {
            if (entityId.equals(display.standId())) {
                for (final ComponentDefinition component : host.activeMap().components()) {
                    if (component.id().equals(display.componentId())) {
                        return component;
                    }
                }
                return null;
            }
        }
        return null;
    }

    /**
     * The floating-shop component (Ammo Refill / Rifle / Shotgun) owning a
     * visible dropped-icon entity, or null. Armor's visible mini stand keeps
     * using {@link #armorShopForEntity(UUID)}.
     */
    public ComponentDefinition floatingShopForEntity(final java.util.UUID entityId) {
        if (entityId == null || host.activeMap() == null) {
            return null;
        }
        final String componentId = state.floatingShopDisplayComponents.get(entityId);
        if (componentId == null) {
            return null;
        }
        return host.activeMap().component(componentId)
                .filter(FloatingShopInteractionRules::usesAimCells)
                .orElse(null);
    }

    /** Equips the four armor pieces of {@code tier} onto a (mini) armor stand. */
    public static void applyArmorSet(final org.bukkit.entity.ArmorStand stand, final ArmorTier tier) {
        if (stand == null || tier == null) {
            return;
        }
        final EntityEquipment eq = stand.getEquipment();
        if (eq == null) {
            return;
        }
        final int order = tier.getOrder();
        eq.setHelmet(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_HELMET;
            case 2 -> Material.GOLDEN_HELMET;
            case 3, 4 -> Material.IRON_HELMET;
            default -> Material.DIAMOND_HELMET;
        }));
        eq.setChestplate(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_CHESTPLATE;
            case 2 -> Material.GOLDEN_CHESTPLATE;
            case 3, 4, 5, 6 -> Material.IRON_CHESTPLATE;
            default -> Material.DIAMOND_CHESTPLATE;
        }));
        eq.setLeggings(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_LEGGINGS;
            case 2 -> Material.GOLDEN_LEGGINGS;
            case 3, 4, 5 -> Material.IRON_LEGGINGS;
            default -> Material.DIAMOND_LEGGINGS;
        }));
        eq.setBoots(new ItemStack(switch (order) {
            case 1 -> Material.LEATHER_BOOTS;
            case 2 -> Material.GOLDEN_BOOTS;
            case 3 -> Material.IRON_BOOTS;
            default -> Material.DIAMOND_BOOTS;
        }));
    }

    // ------------------------------------------------- task-49 language helpers

    /** Stable tie-break key for equidistant/near-equidistant participants. */
    private static String nearestTieKey(final Player player) {
        return player == null ? "" : player.getUniqueId().toString();
    }

    /**
     * True when {@code candidate} should replace {@code current} as the
     * nearest participant: strictly nearer, or within 1e-6 of a tie and
     * lexicographically smaller by UUID (deterministic, so two co-located
     * players never flap the shared label's language from tick to tick).
     */
    private static boolean isPreferredNearest(final Player candidate, final double candidateDistSq,
                                              final Player current, final double currentDistSq) {
        if (current == null) {
            return true;
        }
        if (candidateDistSq < currentDistSq - 1.0e-6) {
            return true;
        }
        if (Math.abs(candidateDistSq - currentDistSq) <= 1.0e-6) {
            return nearestTieKey(candidate).compareTo(nearestTieKey(current)) < 0;
        }
        return false;
    }

    /**
     * task-49: language of the nearest online session participant to {@code at};
     * English when there is no session/player or no one is in the same world.
     * Used for shared world displays (door/component holograms) whose single
     * entity cannot be rendered per-player.
     */
    static String nearestParticipantLanguage(final MapHost host, final Location at) {
        if (host.session() == null || at == null || at.getWorld() == null) {
            return TextLang.EN;
        }
        Player nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (final GamePlayer gp : host.session().getPlayers()) {
            final Player candidate = Bukkit.getPlayer(gp.getUuid());
            if (candidate == null || !candidate.isOnline()
                    || candidate.getWorld() != at.getWorld()) {
                continue;
            }
            final double distSq;
            try {
                distSq = candidate.getLocation().distanceSquared(at);
            } catch (final RuntimeException ignored) {
                continue;
            }
            if (isPreferredNearest(candidate, distSq, nearest, bestDistSq)) {
                nearest = candidate;
                bestDistSq = distSq;
            }
        }
        return nearest == null ? TextLang.EN : LocalizedText.lang(nearest);
    }

    /** Keeps each armor-shop display showing the set the nearest player would buy. */
    public void updateArmorDisplays() {
        if (host.armorDisplays().isEmpty() || host.session() == null) {
            return;
        }
        for (final ArmorDisplay display : host.armorDisplays()) {
            final Entity entity = Bukkit.getEntity(display.standId());
            if (!(entity instanceof org.bukkit.entity.ArmorStand stand)) {
                continue;
            }
            Player nearest = null;
            double bestDist = Double.MAX_VALUE;
            for (final GamePlayer gp : host.session().getPlayers()) {
                final Player p = Bukkit.getPlayer(gp.getUuid());
                if (p == null || !p.isOnline()) {
                    continue;
                }
                // 2026-12-21 21:26 incident: same cross-world guard as
                // updateComponentLabelVisibility — a participant still in the
                // lobby/overworld must not make distance() throw.
                if (display.pos().getWorld() != p.getWorld()) {
                    continue;
                }
                final double d = p.getLocation().distanceSquared(display.pos());
                if (d < bestDist) {
                    bestDist = d;
                    nearest = p;
                }
            }
            ArmorTier tier = ArmorTier.LEATHER_SET;
            if (nearest != null) {
                final GamePlayer gp = host.session().getPlayer(nearest.getUniqueId());
                final ArmorTier next = ArmorTier.next(gp == null ? null : gp.getArmorTier());
                tier = next != null ? next : ArmorTier.DIAMOND_CHESTPLATE;
            }
            applyArmorSet(stand, tier);
        }
    }

    /**
     * Shows each player only the nearest machine's own two-line label, rendered
     * in that player's language and from that player's armor/perk/weapon
     * progression. Every viewer gets a private marker-stand pair; Paper has no
     * per-viewer custom-name packet for one shared entity.
     *
     * <p>Pairs are lazy (spawned only while the viewer is within 6 blocks) and
     * torn down when the viewer moves away, so entity count is at most two per
     * player, not two per component per player. Names are only re-applied when
     * the rendered text actually changes.</p>
     */
    public void updateComponentLabelVisibility() {
        // task-49: refresh door holograms in the same HUD pass (doors exist
        // independently of the component-label list).
        doorService.updateDoorHologramTexts();
        if (componentLabelAnchors.isEmpty() || host.session() == null || host.activeMap() == null) {
            clearViewerLabels();
            return;
        }
        final List<ComponentDefinition> components = host.activeMap().components();
        final int round = host.session().getRound();
        final Set<UUID> activeViewers = new HashSet<>();
        for (final GamePlayer gp : host.session().getPlayers()) {
            final Player viewer = Bukkit.getPlayer(gp.getUuid());
            if (viewer == null || !viewer.isOnline()) {
                continue;
            }
            LabelAnchor best = null;
            double bestDist = 6.0 * 6.0;
            for (final LabelAnchor anchor : componentLabelAnchors.values()) {
                if (anchor.priceLocation().getWorld() != viewer.getWorld()) {
                    continue;
                }
                final double distance = anchor.priceLocation()
                        .distanceSquared(viewer.getLocation());
                if (distance < bestDist) {
                    bestDist = distance;
                    best = anchor;
                }
            }
            if (best == null || best.componentIndex() < 0
                    || best.componentIndex() >= components.size()) {
                removeViewerLabel(viewer.getUniqueId());
                continue;
            }
            final ComponentDefinition component = components.get(best.componentIndex());
            if (component.type() == ComponentType.LUCKY_CHEST
                    && hasActiveLuckyRollAt(best.priceLocation())) {
                removeViewerLabel(viewer.getUniqueId());
                continue;
            }
            final String lang = LocalizedText.lang(viewer);
            final boolean ownsWeapon = ownsShopWeapon(viewer, component);
            final ComponentHologramText.Hologram hologram = componentHologram(component,
                    gp, round, ownsWeapon, lang);
            final String cacheKey = componentLabelCacheKey(lang, hologram);
            ViewerLabel active = viewerLabels.get(viewer.getUniqueId());
            if (active == null || active.componentIndex != best.componentIndex()) {
                removeViewerLabel(viewer.getUniqueId());
                active = spawnViewerLabel(viewer, best, hologram, cacheKey);
                if (active == null) {
                    continue;
                }
            }
            final Entity nameEntity = Bukkit.getEntity(active.nameStandId);
            final Entity priceEntity = Bukkit.getEntity(active.priceStandId);
            if (!(nameEntity instanceof org.bukkit.entity.ArmorStand nameStand)
                    || !(priceEntity instanceof org.bukkit.entity.ArmorStand priceStand)
                    || !nameStand.isValid() || !priceStand.isValid()) {
                removeViewerLabel(viewer.getUniqueId());
                continue;
            }
            if (!cacheKey.equals(active.cacheKey)) {
                // LuckyChestClaimService may temporarily rewrite every static
                // price line to "<opener> is rolling...". Leave a line that no
                // longer matches our owned Component alone; the service restores
                // it after the roll and the next HUD tick converges.
                final Component expectedPrice =
                        state.componentLabelPriceComponents.get(active.nameStandId);
                if (expectedPrice == null
                        || Objects.equals(priceStand.customName(), expectedPrice)) {
                    nameStand.customName(Component.text(hologram.name(), nameColor(hologram)));
                    final Component priceComponent =
                            Component.text(hologram.price(), NamedTextColor.GOLD);
                    priceStand.customName(priceComponent);
                    state.componentLabelPriceComponents.put(active.nameStandId, priceComponent);
                    active.cacheKey = cacheKey;
                }
            }
            if (!nameStand.isCustomNameVisible()) {
                nameStand.setCustomNameVisible(true);
            }
            if (!priceStand.isCustomNameVisible()) {
                priceStand.setCustomNameVisible(true);
            }
            activeViewers.add(viewer.getUniqueId());
        }
        for (final UUID viewerId : List.copyOf(viewerLabels.keySet())) {
            if (!activeViewers.contains(viewerId)) {
                removeViewerLabel(viewerId);
            }
        }
    }

    /** Spawns one viewer-owned pair at the shared anchor and shows it only to that player. */
    private ViewerLabel spawnViewerLabel(final Player viewer, final LabelAnchor anchor,
                                         final ComponentHologramText.Hologram hologram,
                                         final String cacheKey) {
        if (viewer == null || anchor == null || host.activeMap() == null
                || anchor.componentIndex() < 0
                || anchor.componentIndex() >= host.activeMap().components().size()) {
            return null;
        }
        try {
            final org.bukkit.entity.ArmorStand priceStand = spawnHologramLine(host,
                    anchor.priceLocation(), Component.text(hologram.price(), NamedTextColor.GOLD),
                    true, false);
            final org.bukkit.entity.ArmorStand nameStand = spawnHologramLine(host,
                    anchor.nameLocation(), Component.text(hologram.name(), nameColor(hologram)),
                    true, false);
            host.componentDisplays().add(nameStand.getUniqueId());
            host.componentDisplays().add(priceStand.getUniqueId());
            tagComponentLabel(nameStand);
            tagComponentLabel(priceStand);
            // setVisibleByDefault(false) prevents future joiners from receiving
            // the entity; hideEntity is an extra guard for already-online peers.
            for (final Player online : Bukkit.getOnlinePlayers()) {
                if (!online.getUniqueId().equals(viewer.getUniqueId())) {
                    online.hideEntity(host.plugin(), nameStand);
                    online.hideEntity(host.plugin(), priceStand);
                }
            }
            viewer.showEntity(host.plugin(), nameStand);
            viewer.showEntity(host.plugin(), priceStand);
            state.componentLabelPriceStands.put(nameStand.getUniqueId(), priceStand.getUniqueId());
            state.componentLabelTexts.put(nameStand.getUniqueId(), cacheKey);
            final ViewerLabel created = new ViewerLabel(anchor.componentIndex(), nameStand.getUniqueId(),
                    priceStand.getUniqueId(), cacheKey);
            // Must be registered immediately: otherwise the next HUD tick sees
            // no owner for this pair and spawns another one every tick.
            viewerLabels.put(viewer.getUniqueId(), created);
            return created;
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING,
                    "Could not spawn per-player component label for " + viewer.getName(), ex);
            return null;
        }
    }

    private void removeViewerLabel(final UUID viewerId) {
        final ViewerLabel label = viewerLabels.remove(viewerId);
        if (label == null) {
            return;
        }
        removeLabelEntity(label.nameStandId);
        removeLabelEntity(label.priceStandId);
        state.componentLabelPriceStands.remove(label.nameStandId);
        state.componentLabelPriceComponents.remove(label.nameStandId);
        state.componentLabelTexts.remove(label.nameStandId);
    }

    private void removeLabelEntity(final UUID id) {
        if (id == null) {
            return;
        }
        host.componentDisplays().remove(id);
        final Entity entity = Bukkit.getEntity(id);
        if (entity != null) {
            entity.remove();
        }
    }

    private void clearViewerLabels() {
        for (final UUID viewerId : List.copyOf(viewerLabels.keySet())) {
            removeViewerLabel(viewerId);
        }
    }

    private boolean hasActiveLuckyRollAt(final Location anchor) {
        if (anchor == null || anchor.getWorld() == null) {
            return false;
        }
        final NamespacedKey luckyDisplayKey = new NamespacedKey(host.plugin(), "m4_lucky_reward");
        for (final Entity entity : anchor.getWorld().getNearbyEntities(anchor, 2.2, 2.5, 2.2)) {
            if (entity instanceof org.bukkit.entity.ArmorStand stand && stand.isMarker()
                    && stand.getPersistentDataContainer().has(luckyDisplayKey, PersistentDataType.BYTE)) {
                return true;
            }
        }
        return false;
    }

    private void tagComponentLabel(final org.bukkit.entity.ArmorStand stand) {
        stand.getPersistentDataContainer().set(new NamespacedKey(host.plugin(), LABEL_TAG_KEY),
                PersistentDataType.BYTE, (byte) 1);
    }

    /**
     * Old releases left shared marker stands in the world. Before a new label
     * pair is created, remove unmarked marker stands at the same static slot;
     * newly created per-player labels carry {@link #LABEL_TAG_KEY} and survive.
     */
    private void purgeStaleComponentLabels(final Location at) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        final NamespacedKey key = new NamespacedKey(host.plugin(), LABEL_TAG_KEY);
        for (final Entity entity : at.getWorld().getNearbyEntities(at, 0.5, 0.5, 0.5)) {
            if (entity instanceof org.bukkit.entity.ArmorStand stand
                    && stand.isMarker()
                    && !stand.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                stand.remove();
            }
        }
    }

    /**
     * Whether {@code player} already owns any form of the weapon-shop family
     * configured on {@code component}; used only to render the nearest
     * player's {@code Unlocked} hologram status (purchases are per player).
     */
    private boolean ownsShopWeapon(final Player player, final ComponentDefinition component) {
        if (player == null || component == null || component.type() != ComponentType.WEAPON_SHOP) {
            return false;
        }
        final WeaponType base = WeaponType.byId(component.weaponId());
        if (!WeaponShopRules.isShopWeapon(base)) {
            return false;
        }
        final List<WeaponType> inventoryTypes = new ArrayList<>();
        for (final ItemStack item : player.getInventory().getContents()) {
            final WeaponType type = host.weaponItems().weaponOf(item);
            if (type != null) {
                inventoryTypes.add(type);
            }
        }
        return WeaponShopRules.ownsFamily(base, inventoryTypes);
    }
}
