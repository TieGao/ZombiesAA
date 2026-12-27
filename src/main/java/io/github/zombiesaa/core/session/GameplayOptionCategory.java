package io.github.zombiesaa.core.session;

/**
 * Categories used by the preparation settings menu. The four tabs are kept in
 * this display order; an option belongs to exactly one category.
 */
public enum GameplayOptionCategory {
    GAMEPLAY("gameplay", "Gameplay", "玩法"),
    WEAPON("weapon", "Weapon", "武器"),
    PERK("perk", "Perk", "Perk"),
    SKILL("skill", "Skill", "技能");

    private final String id;
    private final String englishName;
    private final String chineseName;

    GameplayOptionCategory(final String id, final String englishName, final String chineseName) {
        this.id = id;
        this.englishName = englishName;
        this.chineseName = chineseName;
    }

    public String id() {
        return id;
    }

    public String displayName(final String lang) {
        return io.github.zombiesaa.i18n.TextLang.isChinese(lang) ? chineseName : englishName;
    }
}
