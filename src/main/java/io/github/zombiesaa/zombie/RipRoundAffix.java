package io.github.zombiesaa.zombie;

import io.github.zombiesaa.i18n.TextLang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Per-round global affixes active in RIP Extended Alien Arcadium (R106-R135):
 * <ul>
 *   <li>R106-R115: 1 random affix per round (no immediate repeat).</li>
 *   <li>R116-R135: 2 distinct affixes per round.</li>
 * </ul>
 */
public enum RipRoundAffix {
    SWIFT("swift", "Swift", "疾风", "+15% mob speed", "怪物移速 +15%"),
    ARMORED("armored", "Armored", "重甲", "+4 bonus mob armor", "怪物额外 +4 护甲"),
    FRENZY("frenzy", "Frenzy", "狂暴", "+20% mob damage", "怪物伤害 +20%"),
    FORTIFIED("fortified", "Fortified", "坚韧", "+15% mob max HP", "怪物最大血量 +15%");

    private final String id;
    private final String enName;
    private final String zhName;
    private final String enDesc;
    private final String zhDesc;

    RipRoundAffix(final String id, final String enName, final String zhName,
                  final String enDesc, final String zhDesc) {
        this.id = id;
        this.enName = enName;
        this.zhName = zhName;
        this.enDesc = enDesc;
        this.zhDesc = zhDesc;
    }

    public String id() {
        return id;
    }

    public String displayName(final String lang) {
        return TextLang.pick(lang, enName, zhName);
    }

    public String description(final String lang) {
        return TextLang.pick(lang, enDesc, zhDesc);
    }

    public static List<RipRoundAffix> rollForRound(final int round,
                                                   final List<RipRoundAffix> previous,
                                                   final RandomGenerator rng) {
        if (round < 106 || rng == null) {
            return List.of();
        }
        final int count = round >= 116 ? 2 : 1;
        final List<RipRoundAffix> pool = new ArrayList<>(List.of(values()));
        if (count == 1 && previous != null && !previous.isEmpty()) {
            pool.removeAll(previous);
            if (pool.isEmpty()) {
                pool.addAll(List.of(values()));
            }
        }
        final List<RipRoundAffix> chosen = new ArrayList<>(count);
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            final int idx = rng.nextInt(pool.size());
            chosen.add(pool.remove(idx));
        }
        return Collections.unmodifiableList(chosen);
    }

    public static String formatList(final List<RipRoundAffix> affixes, final String lang) {
        if (affixes == null || affixes.isEmpty()) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < affixes.size(); i++) {
            if (i > 0) {
                sb.append(" + ");
            }
            final RipRoundAffix a = affixes.get(i);
            sb.append(a.displayName(lang)).append(" (").append(a.description(lang)).append(")");
        }
        return sb.toString();
    }
}
