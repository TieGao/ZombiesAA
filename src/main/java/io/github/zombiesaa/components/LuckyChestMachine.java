package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.SkillAccessRules;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lucky Chest: 1000 G per roll (100 G under Shopping Spree), one reward from
 * the map's lucky-chest pool: a skill or a weapon (Puncher family or a
 * firearm). Enhanced+ switches additionally append their enabled new-skill
 * tokens through {@link SkillAccessRules}; the configured pool is not mutated.
 *
 * <p>Opening a chest only pays for and rolls the reward; the reward is then
 * handed to {@link LuckyChestClaimService}, which floats it over the chest
 * mouth for a 10 s pickup window. Claiming (right-click the floating reward,
 * or the chest again as a fallback) is what actually grants the item — an
 * empty gun slot, a held-gun replacement, an ammo refill for a duplicate, or
 * the skill slot. A duplicate Puncher is refused and left to vanish. Those
 * decisions live in the dependency-free {@link LuckyChestClaimRules}.</p>
 *
 * <p>{@code uses} is the per-session cap configured on the component: a
 * positive value keeps the finite {@code EMPTY} behaviour (demo chest, 5
 * uses), while {@code uses: 0} marks the official AA Lucky Chest as unlimited
 * — draws are never exhausted. Both halves of the double chest route here
 * through the component's extra trigger, and one chest can only be opened by
 * one player at a time (roll + 10 s claim window).</p>
 */
public final class LuckyChestMachine implements MachineHandler {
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
                final LuckyReward reward = rollReward(pool);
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

    private LuckyReward rollReward(final List<String> pool) {
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        final int start = ThreadLocalRandom.current().nextInt(pool.size());
        for (int i = 0; i < pool.size(); i++) {
            try {
                return LuckyReward.parse(pool.get((start + i) % pool.size()));
            } catch (final IllegalArgumentException ignored) {
                // A later M3 catalog change may invalidate a configured token;
                // try the remaining pool rather than charging for nothing.
            }
        }
        return null;
    }
}
