package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.GameFeedbackText;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.i18n.TextNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Static Lightning Rod message factories kept for tests (R4-04).
 * No instance state and not part of the runtime chain: the skill instance logic
 * lives in {@code runtime.weapon.WeaponSkillService}.
 */
public final class WeaponSkills {

    private WeaponSkills() {
    }

    /**
     * Coloured Lightning Rod strike chat line (2026-12-20 in-game screenshots):
     * {@code You struck <N> enemies with your Lightning Rod Skill!} for two or
     * more struck enemies ("You struck " / " enemies with your " / " Skill!"
     * green, the number yellow, "Lightning Rod" bold aqua) or
     * {@code You struck <Name> with your Lightning Rod Skill!} for exactly one
     * (name red). The plain text matches
     * {@link GameFeedbackText#lightningRodStrikeLine(int, String)}.
     */
    public static Component lightningRodStrikeMessage(final int hit, final String singleTargetName) {
        return lightningRodStrikeMessage(hit, singleTargetName, TextLang.EN);
    }

    /** task-49: localised Lightning Rod strike chat line (same colours/segments as EN). */
    public static Component lightningRodStrikeMessage(final int hit, final String singleTargetName,
                                               final String lang) {
        if (TextLang.isChinese(lang)) {
            final String skill = TextNames.skill(SkillType.LIGHTNING_ROD, lang);
            final Component zhMessage = Component.text("你用", NamedTextColor.GREEN)
                    .append(Component.text(skill, NamedTextColor.AQUA, TextDecoration.BOLD))
                    .append(Component.text("技能击中了", NamedTextColor.GREEN));
            if (hit >= 2) {
                return zhMessage
                        .append(Component.text(String.valueOf(hit), NamedTextColor.YELLOW))
                        .append(Component.text("个敌人！", NamedTextColor.GREEN));
            }
            final String name = singleTargetName == null || singleTargetName.isBlank()
                    ? "僵尸" : singleTargetName;
            return zhMessage
                    .append(Component.text(name, NamedTextColor.RED))
                    .append(Component.text("！", NamedTextColor.GREEN));
        }
        final Component message = Component.text("You struck ", NamedTextColor.GREEN);
        if (hit >= 2) {
            return message
                    .append(Component.text(String.valueOf(hit), NamedTextColor.YELLOW))
                    .append(Component.text(" enemies with your ", NamedTextColor.GREEN))
                    .append(Component.text(GameFeedbackText.LIGHTNING_ROD_SOURCE, NamedTextColor.AQUA,
                            TextDecoration.BOLD))
                    .append(Component.text(" Skill!", NamedTextColor.GREEN));
        }
        final String name = singleTargetName == null || singleTargetName.isBlank()
                ? GameFeedbackText.UNKNOWN_TARGET_NAME : singleTargetName;
        return message
                .append(Component.text(name, NamedTextColor.RED))
                .append(Component.text(" with your ", NamedTextColor.GREEN))
                .append(Component.text(GameFeedbackText.LIGHTNING_ROD_SOURCE, NamedTextColor.AQUA,
                        TextDecoration.BOLD))
                .append(Component.text(" Skill!", NamedTextColor.GREEN));
    }
}
