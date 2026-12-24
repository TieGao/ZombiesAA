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
        final ZombieAppearance spaceBlaster = ZombieAppearance.byId("space_blaster");
        check(spaceBlaster != null && !spaceBlaster.baby()
                        && spaceBlaster.helmetMaterial() == null
                        && spaceBlaster.chestplate() == Material.LEATHER_CHESTPLATE
                        && spaceBlaster.leggings() == Material.LEATHER_LEGGINGS
                        && spaceBlaster.boots() == Material.LEATHER_BOOTS
                        && spaceBlaster.leatherColor() == 0xF2F2F2,
                "regular Space Blaster wears the 3/4 white leather set (not Mini's iron set)");
        final ZombieAppearance daBomb = ZombieAppearance.byId("da_bomb");
        check(daBomb != null && daBomb.baby()
                        && daBomb.chestplate() == Material.LEATHER_CHESTPLATE
                        && daBomb.leggings() == Material.LEATHER_LEGGINGS
                        && daBomb.boots() == Material.LEATHER_BOOTS
                        && daBomb.leatherColor() == 0x000000
                        && !daBomb.rainbowArmor(),
                "Da Bomb wears a 3/4 jet-black leather armour set");
        final ZombieAppearance fireLord = ZombieAppearance.byId("fire_lord");
        check(fireLord != null
                        && fireLord.chestplate() == Material.LEATHER_CHESTPLATE
                        && fireLord.leggings() == Material.LEATHER_LEGGINGS
                        && fireLord.boots() == Material.LEATHER_BOOTS
                        && fireLord.leatherColor() == 0xFF8C00
                        && fireLord.enchantedGear(),
                "Fire Lord wears 3/4 orange leather armour and uses the enchantment glint override");
        // 2026-12-22 user: Rainbow Giant also needs a color-changing hat
        // (rainbow leather helmet, dyed with the same DYE_AURORA tick).
        final ZombieAppearance rainbowGiant = ZombieAppearance.byId("rainbow_giant");
        check(rainbowGiant != null && rainbowGiant.rainbowArmor()
                        && rainbowGiant.helmetMaterial() == Material.LEATHER_HELMET
                        && rainbowGiant.chestplate() == Material.LEATHER_CHESTPLATE
                        && rainbowGiant.leggings() == Material.LEATHER_LEGGINGS
                        && rainbowGiant.boots() == Material.LEATHER_BOOTS,
                "Rainbow Giant wears the full 4-piece rainbow leather set including a leather hat");

        // 2026-12-24 baby zombie clothing regression: pin EVERY baby kind's
        // outfit from the table, so "baby zombie without clothes" cannot come
        // back through a dropped/renamed appearance entry. AA's four baby kinds
        // are Da Bomb, The Old One, Mini Space Blaster and Earthworm; P7 R7-02
        // adds DE's Li'l Bombie (baby zombie with TNT helmet + 3/4 dark leather
        // body armour, spawned on DE via the da_bomb slot's zombie-skins).
        final java.util.List<String> babyIds = new java.util.ArrayList<>();
        for (final ZombieAppearance a : ZombieAppearance.all().values()) {
            if (a.baby()) {
                babyIds.add(a.id());
            }
        }
        java.util.Collections.sort(babyIds);
        check(babyIds.equals(java.util.Arrays.asList("da_bomb", "de_lil_bombie", "earthworm", "mini_space_blaster", "the_old_one")),
                "the four AA baby kinds plus P7 DE Li'l Bombie exist: " + babyIds);
        final ZombieAppearance lilBombie = ZombieAppearance.byId("de_lil_bombie");
        check(lilBombie != null && lilBombie.baby() && lilBombie.head() == null
                        && lilBombie.helmetMaterial() == Material.TNT
                        && lilBombie.chestplate() == Material.LEATHER_CHESTPLATE
                        && lilBombie.leggings() == Material.LEATHER_LEGGINGS
                        && lilBombie.boots() == Material.LEATHER_BOOTS
                        && lilBombie.leatherColor() == 0x1A1A1A,
                "DE Li'l Bombie is a baby zombie with TNT helmet + complete 3/4 dark leather armour");
        // P7 R7-02: all 14 DE profile appearances are registered and complete.
        for (final String deId : io.github.zombiesaa.zombie.DeadEndMobRules.profileIds()) {
            final ZombieAppearance a = ZombieAppearance.byId(deId);
            check(a != null && a.id().equals(deId), "DE profile appearance registered: " + deId);
            if (a.chestplate() != null) {
                check(a.leggings() != null && a.boots() != null,
                        "DE profile with chestplate has full 3/4 body set: " + deId);
            }
        }
        final ZombieAppearance earthworm = ZombieAppearance.byId("earthworm");
        check(earthworm != null && earthworm.baby() && earthworm.head() == ZombieHead.SANDWORM
                        && earthworm.helmetMaterial() == null
                        && earthworm.chestplate() == Material.LEATHER_CHESTPLATE
                        && earthworm.leggings() == Material.LEATHER_LEGGINGS
                        && earthworm.boots() == Material.LEATHER_BOOTS
                        && earthworm.leatherColor() == 0x8C3F58
                        && earthworm.leatherLeggingsColor() == 0x8C3F58
                        && earthworm.leatherBootsColor() == 0x8C3F58
                        && earthworm.mainHand() == null,
                "Earthworm is a baby zombie with the Sandworm head + Worm Zombie's 3/4 dark-pink leather armour");
        check(daBomb != null && daBomb.baby() && daBomb.head() == ZombieHead.BOB_OMB
                        && daBomb.helmetMaterial() == null
                        && daBomb.chestplate() == Material.LEATHER_CHESTPLATE
                        && daBomb.leggings() == Material.LEATHER_LEGGINGS
                        && daBomb.boots() == Material.LEATHER_BOOTS,
                "Da Bomb is a baby zombie with the Bob-Omb head + full 3/4 leather armour");
        check(oldOne != null && oldOne.baby() && oldOne.head() == ZombieHead.SHELDON_J_PLANKTON
                        && oldOne.chestplate() == Material.LEATHER_CHESTPLATE
                        && oldOne.leggings() == Material.LEATHER_LEGGINGS
                        && oldOne.boots() == Material.LEATHER_BOOTS
                        && oldOne.mainHand() == Material.DIAMOND_SWORD,
                "The Old One is a baby zombie with the Plankton head + full 3/4 green leather + diamond sword");
        check(mini != null && mini.baby() && mini.head() == ZombieHead.SPACE_CORE
                        && mini.mainHand() == Material.IRON_HORSE_ARMOR
                        && mini.chestplate() == Material.IRON_CHESTPLATE
                        && mini.leggings() == Material.IRON_LEGGINGS
                        && mini.boots() == Material.IRON_BOOTS,
                "Mini Space Blaster is a baby zombie with the Space Core head + full 3/4 iron + iron horse armour");
        // Adult forms must not regress: every adult kind that wears a chestplate
        // wears a complete 3/4 set (no half-dressed adult from a table edit).
        boolean adultsArmoredOk = true;
        for (final ZombieAppearance a : ZombieAppearance.all().values()) {
            if (a.baby()) {
                continue;
            }
            if (a.chestplate() != null && (a.leggings() == null || a.boots() == null)) {
                adultsArmoredOk = false;
            }
        }
        check(adultsArmoredOk, "every armoured adult kind keeps a complete chest+legs+boots set");

        System.out.println("ZOMBIE_APPEARANCE_SELFTEST_PASS=" + passed);
    }
}
