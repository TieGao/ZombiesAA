package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.SkillAccessRules;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lucky Chest: 1000 G per roll (100 G under Shopping Spree), one reward from
 * the map's lucky-chest pool: a skill or a weapon (Puncher family or a
 * firearm). Supports admin forced next-roll override, global &amp; per-player
 * Luck weighting, pre-rolled next-item inspection, and Enhanced RNG Correction.
 */
public final class LuckyChestMachine implements MachineHandler {
    private static final Set<WeaponFamily> CORE_FOUR_KIT = EnumSet.of(
            WeaponFamily.ZAPPER,
            WeaponFamily.RAINBOW_RIFLE,
            WeaponFamily.GOLD_DIGGER,
            WeaponFamily.DOUBLE_BARREL_SHOTGUN);

    private static final Set<WeaponFamily> JUNK_FAMILIES = EnumSet.of(
            WeaponFamily.PUNCHER,
            WeaponFamily.FLAMETHROWER);

    @Override
    public void handle(final M4Runtime host, final Player player, final GamePlayer gp,
                       final GameSession session, final ComponentDefinition definition) {
        // While a reward waits for pickup, right-clicking the chest again is a
        // fallback claim rather than a second paid roll.
        if (host.luckyClaims.hasPending(player.getUniqueId())) {
            host.luckyClaims.claimFromChest(player, gp);
            return;
        }
        if (host.luckyClaims.isChestBusy(definition.id())) {
            M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "Someone else is already opening this Lucky Chest.",
                    "这个幸运箱正在被其他玩家开启。"), NamedTextColor.YELLOW));
            return;
        }
        final long now = System.currentTimeMillis();
        final long cost = session.getLuckyChestCost(definition.cost(), now);
        final GameSession.LuckyChestResult result = session.tryOpenLuckyChest(definition.id(), cost,
                definition.uses(), gp.getUuid(), now);
        switch (result.outcome()) {
            case OPENED -> {
                final MapDefinition map = host.game.currentMap();
                final List<String> pool = SkillAccessRules.augmentLuckyPool(
                        session.getGameplayOptions(), session.getMapId(),
                        map == null ? List.of() : map.luckyChestPool());
                final LuckyReward reward = rollForPlayer(host, player, gp, session, pool);
                if (reward == null) {
                    M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                            "The Lucky Chest has no available reward.",
                            "幸运箱没有可用奖励。"), NamedTextColor.RED));
                    host.game.refreshHud();
                    return;
                }
                host.luckyClaims.begin(player, gp, session, definition, reward, result);
            }
            case EMPTY -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "This Lucky Chest is empty.", "这个幸运箱已经空了。"), NamedTextColor.YELLOW));
            // 2026-12-20 screenshot ④: generic insufficient-gold line.
            case INSUFFICIENT_GOLD -> M4Runtime.message(player,
                    lang -> Component.text(GameFeedbackText.notEnoughGold(lang), NamedTextColor.RED));
            default -> M4Runtime.message(player, lang -> Component.text(TextLang.pick(lang,
                    "You cannot open that Lucky Chest now.",
                    "你现在无法打开这个幸运箱。"), NamedTextColor.RED));
        }
    }

    /**
     * Parses all valid rewards in {@code pool}.
     */
    public static List<LuckyReward> parsePool(final List<String> pool) {
        if (pool == null || pool.isEmpty()) {
            return List.of();
        }
        final List<LuckyReward> parsed = new ArrayList<>(pool.size());
        for (final String token : pool) {
            try {
                parsed.add(LuckyReward.parse(token));
            } catch (final IllegalArgumentException ignored) {
                // Skip invalid tokens.
            }
        }
        return parsed;
    }

    /**
     * Peeks the next Lucky Chest reward for {@code /zb debug} and {@code /zbgui}:
     * returns the admin-forced reward if set, otherwise ensures a natural queued
     * reward is pre-rolled and returns it.
     */
    public static LuckyReward peekNextReward(final GameSession session, final List<String> pool) {
        if (session == null) {
            return null;
        }
        if (session.getForcedNextLuckyReward() != null) {
            return session.getForcedNextLuckyReward();
        }
        final List<LuckyReward> candidates = parsePool(pool);
        if (candidates.isEmpty()) {
            return null;
        }
        LuckyReward queued = session.getQueuedNextLuckyReward();
        if (queued == null || !candidates.contains(queued)) {
            queued = rollUniform(candidates);
            session.setQueuedNextLuckyReward(queued);
        }
        return queued;
    }

    private LuckyReward rollForPlayer(final M4Runtime host, final Player player, final GamePlayer gp,
                                      final GameSession session, final List<String> pool) {
        final List<LuckyReward> candidates = parsePool(pool);
        if (candidates.isEmpty()) {
            return null;
        }
        // 1. Admin forced override (global, consumes once)
        final LuckyReward forced = session.getForcedNextLuckyReward();
        if (forced != null) {
            session.setForcedNextLuckyReward(null);
            return forced;
        }

        final Set<WeaponFamily> ownedFamilies = ownedWeaponFamilies(host, player, gp);
        final SkillType ownedSkill = gp.getSkill();
        final int effectiveLuck = Math.max(-100, Math.min(100,
                session.getGlobalLuckyChestLuck() + gp.getLuckyChestLuck()));

        final LuckyReward chosen;
        if (effectiveLuck == 0) {
            final LuckyReward queued = session.getQueuedNextLuckyReward();
            if (queued != null && candidates.contains(queued)) {
                chosen = queued;
            } else {
                chosen = rollUniform(candidates);
            }
        } else {
            chosen = rollWeighted(candidates, ownedFamilies, ownedSkill, effectiveLuck);
        }
        // Pre-roll the next natural item so /zb debug always has a concrete preview.
        session.setQueuedNextLuckyReward(rollUniform(candidates));

        // 2. Enhanced RNG Correction (per-player Luck adjustment)
        if (session.getGameplayOptions().luckyChestRngCorrection() && chosen != null) {
            applyRngCorrection(gp, chosen, ownedFamilies, ownedSkill);
        }
        return chosen;
    }

    private static Set<WeaponFamily> ownedWeaponFamilies(final M4Runtime host, final Player player,
                                                         final GamePlayer gp) {
        final Set<WeaponFamily> owned = EnumSet.noneOf(WeaponFamily.class);
        if (player != null) {
            for (int slot = HotbarLayout.MELEE_SLOT; slot <= HotbarLayout.LAST_GUN_SLOT; slot++) {
                final WeaponType wt = host.weaponItems.weaponOf(player.getInventory().getItem(slot));
                if (wt != null) {
                    owned.add(wt.getFamily());
                }
            }
        }
        return owned;
    }

    private static boolean isJunk(final LuckyReward reward) {
        if (reward == null || reward.kind() != LuckyReward.Kind.WEAPON) {
            return false;
        }
        final WeaponType wt = WeaponType.byId(reward.id());
        return wt != null && JUNK_FAMILIES.contains(wt.getFamily());
    }

    private static boolean isCoreFourKit(final LuckyReward reward) {
        if (reward == null || reward.kind() != LuckyReward.Kind.WEAPON) {
            return false;
        }
        final WeaponType wt = WeaponType.byId(reward.id());
        return wt != null && CORE_FOUR_KIT.contains(wt.getFamily());
    }

    private static boolean isDuplicate(final LuckyReward reward, final Set<WeaponFamily> ownedFamilies,
                                       final SkillType ownedSkill) {
        if (reward == null) {
            return false;
        }
        if (reward.kind() == LuckyReward.Kind.WEAPON) {
            final WeaponType wt = WeaponType.byId(reward.id());
            return wt != null && ownedFamilies.contains(wt.getFamily());
        }
        final SkillType st = SkillType.byId(reward.id());
        return st != null && st == ownedSkill;
    }

    private static LuckyReward rollWeighted(final List<LuckyReward> candidates,
                                            final Set<WeaponFamily> ownedFamilies,
                                            final SkillType ownedSkill,
                                            final int effectiveLuck) {
        final double[] weights = new double[candidates.size()];
        double totalWeight = 0.0;
        for (int i = 0; i < candidates.size(); i++) {
            final LuckyReward c = candidates.get(i);
            final boolean junk = isJunk(c);
            final boolean dup = isDuplicate(c, ownedFamilies, ownedSkill);
            final boolean core = isCoreFourKit(c);
            double w = 100.0;
            if (effectiveLuck > 0) {
                final double t = effectiveLuck / 100.0;
                if (junk && dup) {
                    w = Math.max(1.0, 100.0 * (1.0 - 0.98 * t));
                } else if (junk || dup) {
                    w = Math.max(2.0, 100.0 * (1.0 - 0.95 * t));
                } else if (core) {
                    // Strongly help complete the 4-piece meta kit
                    w = 100.0 * (1.0 + 6.5 * t);
                } else if (c.kind() == LuckyReward.Kind.SKILL && ownedSkill == null) {
                    w = 100.0 * (1.0 + 2.5 * t);
                } else {
                    w = 100.0 * (1.0 + 1.5 * t);
                }
            } else {
                final double t = -effectiveLuck / 100.0;
                if (junk && dup) {
                    w = 100.0 * (1.0 + 7.0 * t);
                } else if (junk) {
                    w = 100.0 * (1.0 + 5.0 * t);
                } else if (dup) {
                    w = 100.0 * (1.0 + 4.0 * t);
                } else if (core) {
                    w = Math.max(4.0, 100.0 * (1.0 - 0.92 * t));
                } else {
                    w = Math.max(15.0, 100.0 * (1.0 - 0.65 * t));
                }
            }
            weights[i] = w;
            totalWeight += w;
        }
        if (totalWeight <= 0.0) {
            return rollUniform(candidates);
        }
        double pick = ThreadLocalRandom.current().nextDouble(totalWeight);
        for (int i = 0; i < candidates.size(); i++) {
            pick -= weights[i];
            if (pick <= 0.0) {
                return candidates.get(i);
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    private static void applyRngCorrection(final GamePlayer gp, final LuckyReward rolled,
                                           final Set<WeaponFamily> ownedFamilies,
                                           final SkillType ownedSkill) {
        final boolean junk = isJunk(rolled);
        final boolean dup = isDuplicate(rolled, ownedFamilies, ownedSkill);
        final boolean core = isCoreFourKit(rolled);
        if (junk || dup) {
            // Bad roll (junk or duplicate): significantly increase personal Luck
            gp.addLuckyChestLuck(junk && dup ? 25 : 18);
        } else if (core) {
            // Rolled an unowned 4-piece meta weapon: lower personal Luck
            gp.addLuckyChestLuck(-20);
        } else {
            // Rolled an unowned non-junk item (e.g. skill): slightly lower Luck
            gp.addLuckyChestLuck(-10);
        }
    }

    private static LuckyReward rollUniform(final List<LuckyReward> candidates) {
        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }
}
