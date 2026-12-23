package io.github.zombiesaa.zombie;

/**
 * Pure checks for the vanilla-spawn-variant guard's modifier key set. The
 * Bukkit-facing spawn/sanitize path is compiled and exercised by the runtime
 * self-test; this dependency-free suite pins the exact Minecraft keys the
 * sanitizer removes and confirms intentional appearance modifiers (the baby
 * speed modifier) are not treated as vanilla spawn randomness.
 */
public final class VanillaMobVariantsSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        testVanillaSpawnModifierKeys();
        System.out.println("VANILLA_VARIANTS_SELFTEST_PASS=" + passed);
    }

    private static void testVanillaSpawnModifierKeys() {
        eq(5, VanillaMobVariants.VANILLA_SPAWN_MODIFIER_KEYS.size(),
                "exactly the five vanilla zombie spawn modifier keys are known");
        for (final String key : new String[] {
                "minecraft:random_spawn_bonus",
                "minecraft:zombie_random_spawn_bonus",
                "minecraft:leader_zombie_bonus",
                "minecraft:reinforcement_caller_charge",
                "minecraft:reinforcement_callee_charge"
        }) {
            check(VanillaMobVariants.isVanillaSpawnModifier(key),
                    "vanilla spawn modifier key is removed: " + key);
        }
        check(!VanillaMobVariants.isVanillaSpawnModifier(null),
                "null modifier key is not a vanilla spawn modifier");
        check(!VanillaMobVariants.isVanillaSpawnModifier(""),
                "empty modifier key is not a vanilla spawn modifier");
        check(!VanillaMobVariants.isVanillaSpawnModifier("other:leader_zombie_bonus"),
                "another namespace's modifier is left alone");
        check(!VanillaMobVariants.isVanillaSpawnModifier("minecraft:leader_zombie_bonus_extra"),
                "modifier matching is exact, not a prefix");
        check(!VanillaMobVariants.isVanillaSpawnModifier("minecraft:baby"),
                "the intentional baby speed modifier is not removed");
        check(!VanillaMobVariants.isVanillaSpawnModifier("minecraft:movement_speed"),
                "unrelated vanilla attributes are not removed");
    }
}
