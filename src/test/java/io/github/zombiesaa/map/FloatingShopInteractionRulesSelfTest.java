package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;

import java.util.List;

/**
 * Pure-JDK checks for the two-cell aim volume and display-anchor separation
 * introduced by the 2026-12-23 floating-shop ruling.
 */
public final class FloatingShopInteractionRulesSelfTest {
    private static int passed = 0;

    private FloatingShopInteractionRulesSelfTest() {
    }

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static ComponentDefinition shop(final String id, final List<BlockPos> cells) {
        return new ComponentDefinition(id, ComponentType.ARMOR_SHOP, id,
                new BlockPos(6, 72, 27), "", "", 500L, 0, 0.0, List.of(), cells,
                false, true, "");
    }

    public static void main(final String[] args) {
        final List<BlockPos> cells = List.of(new BlockPos(6, 72, 27), new BlockPos(6, 73, 27));
        final ComponentDefinition armor = shop("armor", cells);
        check(FloatingShopInteractionRules.usesAimCells(armor), "non-empty aim cells are active");
        check(!FloatingShopInteractionRules.usesAimCells(shop("empty", List.of())),
                "component without interaction cells keeps the legacy path");
        check(FloatingShopInteractionRules.isAimCell(armor, new BlockPos(6, 72, 27)), "lower cell matches");
        check(FloatingShopInteractionRules.isAimCell(armor, new BlockPos(6, 73, 27)), "upper cell matches");
        check(!FloatingShopInteractionRules.isAimCell(armor, new BlockPos(6, 71, 27)),
                "quartz stair block below is not in the aim set");
        check(!FloatingShopInteractionRules.isAimCell(armor, new BlockPos(6, 74, 27)),
                "block above the two-cell column is not in the aim set");
        check(!FloatingShopInteractionRules.isAimCell(armor, new BlockPos(5, 72, 27)),
                "neighbouring platform block is not in the aim set");

        // Horizontal look at the lower cell from 2.5 blocks away.
        eq(2.5, FloatingShopInteractionRules.rayHitDistance(armor, 6.5, 72.5, 24.5,
                0.0, 0.0, 1.0, 4.5), "ray hits lower cell at z=27");
        eq(2.5, FloatingShopInteractionRules.rayHitDistance(armor, 6.5, 73.5, 24.5,
                0.0, 0.0, 2.0, 4.5), "ray hits upper cell and direction is normalized");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                6.5, 74.1, 24.5, 0.0, 0.0, 1.0, 4.5)), "ray above upper cell misses");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                5.9, 72.5, 24.5, 0.0, 0.0, 1.0, 4.5)), "ray beside lower cell misses");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                6.5, 71.5, 24.5, 0.0, 0.0, 1.0, 4.5)), "ray at the stair height misses");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                6.5, 72.5, 22.0, 0.0, 0.0, 1.0, 4.5)), "hit beyond 4.5 blocks is rejected");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                6.5, 72.5, 24.5, 0.0, 0.0, 0.0, 4.5)), "zero look direction never hits");
        check(Double.isInfinite(FloatingShopInteractionRules.rayHitDistance(armor,
                Double.NaN, 72.5, 24.5, 0.0, 0.0, 1.0, 4.5)), "NaN origin never hits");
        eq(0.0, FloatingShopInteractionRules.rayHitDistance(armor, 6.5, 72.5, 27.5,
                0.0, 0.0, 1.0, 4.5), "origin inside the cell returns zero");

        final ComponentDefinition farther = shop("farther", List.of(new BlockPos(6, 72, 29)));
        final ComponentDefinition nearest = FloatingShopInteractionRules.firstHit(List.of(farther, armor),
                6.5, 72.5, 24.5, 0.0, 0.0, 1.0, 4.5);
        check(nearest == armor, "firstHit chooses the nearer component");
        check(FloatingShopInteractionRules.firstHit(List.of(shop("none", List.of())),
                6.5, 72.5, 24.5, 0.0, 0.0, 1.0, 4.5) == null,
                "components without interaction cells are ignored by firstHit");

        expectThrows(() -> new ComponentDefinition("bad", ComponentType.ARMOR_SHOP, "bad",
                new BlockPos(6, 72, 27), "", "", 500L, 0, 1.0, List.of(), cells, false, true, ""),
                "radius > 0 together with interaction cells is rejected");
        expectThrows(() -> shop("dupe", List.of(cells.get(0), cells.get(0))),
                "duplicate interaction cells are rejected");
        expectThrows(() -> shop("null", java.util.Arrays.asList(new BlockPos(6, 72, 27), null)),
                "null interaction cell is rejected");

        System.out.println("FLOATING_SHOP_INTERACTION_SELFTEST_PASS=" + passed);
    }

    private static void expectThrows(final Runnable action, final String name) {
        try {
            action.run();
        } catch (final IllegalArgumentException expected) {
            passed++;
            return;
        }
        throw new AssertionError("FAIL: expected IllegalArgumentException: " + name);
    }
}
