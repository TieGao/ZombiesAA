package io.github.zombiesaa.zombie;

import org.bukkit.Material;

/**
 * Dependency-light static self-test for the zombie appearance table (task-27).
 *
 * <p>Only reads the registered definitions; no Bukkit server / ItemStack is
 * created. Compile with the Paper API jar on the classpath (like test-m3):</p>
 * <pre>
 * javac -encoding UTF-8 -cp plugin\target\classes;&lt;paper-api.jar&gt; -d plugin\target\test-classes ...
 * java -cp plugin\target\test-classes;plugin\target\classes;&lt;paper-api.jar&gt; io.github.zombiesaa.zombie.ZombieAppearanceSelfTest
 * </pre>
 */
public final class ZombieAppearanceSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    public static void main(final String[] args) {
        final ZombieAppearance oldOne = ZombieAppearance.byId("the_old_one");
        check(oldOne != null, "the_old_one is registered");
        check(oldOne != null && ZombieAppearance.byId("old_one") == oldOne,
                "aliases resolve to the same entry");
        check(oldOne != null && oldOne.baby(), "The Old One is a baby zombie");
        check(oldOne != null && oldOne.head() == ZombieHead.SHELDON_J_PLANKTON,
                "The Old One wears the Sheldon J. Plankton head");
        check(oldOne != null && oldOne.helmetMaterial() == null,
                "The Old One has no second helmet material (head occupies the helmet slot)");
        check(oldOne != null && oldOne.chestplate() == Material.LEATHER_CHESTPLATE,
                "The Old One chestplate is LEATHER_CHESTPLATE");
        check(oldOne != null && oldOne.leggings() == Material.LEATHER_LEGGINGS,
                "The Old One leggings are LEATHER_LEGGINGS");
        check(oldOne != null && oldOne.boots() == Material.LEATHER_BOOTS,
                "The Old One boots are LEATHER_BOOTS");
        check(oldOne != null && oldOne.leatherColor() == 0x3F7F3F,
                "The Old One leather dye is #3F7F3F");
        check(oldOne != null && oldOne.leatherLeggingsColor() == 0x3F7F3F
                        && oldOne.leatherBootsColor() == 0x3F7F3F,
                "The Old One inherits the same green dye on leggings and boots");
        check(oldOne != null && !oldOne.rainbowArmor(),
                "The Old One uses a static dye, not DYE_AURORA");
        check(oldOne != null && oldOne.mainHand() == Material.DIAMOND_SWORD,
                "The Old One's default main hand is a diamond sword");

        // Regression: the other leather / iron-armoured kinds from the same
        // 16:0x appearance batch must keep their definitions.
        final ZombieAppearance alien = ZombieAppearance.byId("alien");
        check(alien != null && alien.chestplate() == Material.LEATHER_CHESTPLATE
                        && alien.leggings() == Material.LEATHER_LEGGINGS
                        && alien.boots() == Material.LEATHER_BOOTS
                        && alien.leatherColor() == 0x4FA33A,
                "Alien keeps its 3/4 green leather armour");
        final ZombieAppearance clown = ZombieAppearance.byId("clown");
        check(clown != null && clown.chestplate() == Material.LEATHER_CHESTPLATE
                        && clown.leatherColor() == 0x00AFAF
                        && clown.leatherLeggingsColor() == 0x463AA5
                        && clown.leatherBootsColor() == 0x3F3F3F,
                "Clown keeps its fixed three-colour leather outfit");
        final ZombieAppearance mini = ZombieAppearance.byId("mini_space_blaster");
        check(mini != null && mini.baby()
                        && mini.chestplate() == Material.IRON_CHESTPLATE
                        && mini.leggings() == Material.IRON_LEGGINGS
                        && mini.boots() == Material.IRON_BOOTS,
                "Mini Space Blaster keeps its baby body + 3/4 iron armour");

        System.out.println("ZOMBIE_APPEARANCE_SELFTEST_PASS=" + passed);
    }
}
