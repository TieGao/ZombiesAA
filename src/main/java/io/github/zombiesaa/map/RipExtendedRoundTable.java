package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ZombieKind;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Dedicated RIP round table for Alien Arcadium:
 * <ul>
 *   <li><b>R1–R60</b>: preserved verbatim from {@code maps/aa.yml}.</li>
 *   <li><b>R61–R100</b>: completely redesigned into 4 distinct 10-round themed acts
 *       (eliminating the official 4x copy-paste loop):
 *       Act I (R61–70) Siege Breakers, Act II (R71–80) Elemental Overdrive,
 *       Act III (R81–90) Apex Predators, Act IV (R91–100) Final Countdown.</li>
 *   <li><b>R101–R105</b>: reworked from throwaway celebration rounds into an escalating
 *       5-round transition (R101 World Ender, R102 Paper Old One + real guards,
 *       R103 Rift Surge, R104 Shadow Vanguard introducing Herobrine's minions,
 *       R105 Abyssal Gate).</li>
 *   <li><b>R106–R135</b>: 30-round Abyssal Overtime culminating in <b>R135 Herobrine</b>
 *       (non-stationary 3-phase final boss).</li>
 * </ul>
 */
public final class RipExtendedRoundTable {
    public static final int RIP_MAX_ROUND = 135;

    private RipExtendedRoundTable() {
    }

    public static List<RoundDefinition> build(final List<RoundDefinition> baseRounds) {
        final List<RoundDefinition> out = new ArrayList<>(RIP_MAX_ROUND);
        if (baseRounds != null) {
            for (final RoundDefinition r : baseRounds) {
                if (r.number() >= 1 && r.number() <= 60) {
                    out.add(r);
                }
            }
        }
        // Act I: R61-R70 Siege Breakers (anti-camp ranged & demolition pressure)
        out.add(round(61, "RIP Act I: Siege Breakers",
                w(10, k(ZombieKind.CHARGED_CREEPER, 4, ZombieKind.CLOWN, 6, ZombieKind.SPACE_BLASTER, 6)),
                w(18, k(ZombieKind.EYE_HUNTER, 8, ZombieKind.MINI_SPACE_BLASTER, 4, ZombieKind.ZOMBIE_WOLF, 6)),
                w(26, k(ZombieKind.THE_OLD_ONE, 3, ZombieKind.CLOWN, 6, ZombieKind.GHAST, 2))));
        out.add(round(62, "RIP Act I: Sky Barrage",
                w(10, k(ZombieKind.GHAST, 4, ZombieKind.SPACE_BLASTER, 8, ZombieKind.EYE_HUNTER, 8)),
                w(19, k(ZombieKind.MINI_SPACE_BLASTER, 6, ZombieKind.CHARGED_CREEPER, 5, ZombieKind.BLAZE, 4)),
                w(28, k(ZombieKind.THE_OLD_ONE, 4, ZombieKind.GHAST, 3, ZombieKind.CLOWN, 6))));
        out.add(round(63, "RIP Act I: Breach Squad",
                w(10, k(ZombieKind.CHARGED_CREEPER, 6, ZombieKind.DA_BOMB, 6, ZombieKind.PIG_ZOMBIE, 8)),
                w(18, k(ZombieKind.IRON_GOLEM, 4, ZombieKind.CLOWN, 6, ZombieKind.SPACE_BLASTER, 6)),
                w(26, k(ZombieKind.THE_OLD_ONE, 5, ZombieKind.MINI_SPACE_BLASTER, 5, ZombieKind.CHARGED_CREEPER, 4))));
        out.add(round(64, "RIP Act I: Crossfire",
                w(10, k(ZombieKind.SPACE_BLASTER, 8, ZombieKind.RAINBOW_ZOMBIE, 8, ZombieKind.EYE_HUNTER, 8)),
                w(18, k(ZombieKind.GHAST, 4, ZombieKind.MINI_SPACE_BLASTER, 6, ZombieKind.CLOWN, 6)),
                w(26, k(ZombieKind.THE_OLD_ONE, 6, ZombieKind.IRON_GOLEM, 4, ZombieKind.DA_BOMB, 6))));
        out.add(round(65, "RIP Act I: Iron Vanguard",
                w(10, k(ZombieKind.IRON_GOLEM, 6, ZombieKind.THE_OLD_ONE, 4, ZombieKind.FIRE_LORD, 4)),
                w(18, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.MOLTEN_ZOMBIE, 6, ZombieKind.CLOWN, 6)),
                w(26, k(ZombieKind.IRON_GOLEM, 6, ZombieKind.THE_OLD_ONE, 6, ZombieKind.CHARGED_CREEPER, 5))));
        out.add(round(66, "RIP Act I: Demolition Derby",
                w(10, k(ZombieKind.DA_BOMB, 10, ZombieKind.CHARGED_CREEPER, 6, ZombieKind.CLOWN, 8)),
                w(18, k(ZombieKind.ZOMBIE_WOLF, 8, ZombieKind.MINI_SPACE_BLASTER, 6, ZombieKind.THE_OLD_ONE, 4)),
                w(26, k(ZombieKind.DA_BOMB, 10, ZombieKind.GHAST, 4, ZombieKind.IRON_GOLEM, 4))));
        out.add(round(67, "RIP Act I: Sniper Alley",
                w(10, k(ZombieKind.EYE_HUNTER, 12, ZombieKind.SPACE_BLASTER, 8, ZombieKind.GUARDIAN_ZOMBIE, 4)),
                w(18, k(ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.GHAST, 4, ZombieKind.CLOWN, 6)),
                w(26, k(ZombieKind.THE_OLD_ONE, 6, ZombieKind.GUARDIAN_ZOMBIE, 4, ZombieKind.CHARGED_CREEPER, 5))));
        out.add(round(68, "RIP Act I: Bullet Hell",
                w(10, k(ZombieKind.SPACE_BLASTER, 10, ZombieKind.EYE_HUNTER, 10, ZombieKind.GHAST, 5)),
                w(17, k(ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.RAINBOW_ZOMBIE, 8, ZombieKind.BLAZE, 6)),
                w(24, k(ZombieKind.GHAST, 5, ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.THE_OLD_ONE, 5))));
        out.add(round(69, "RIP Act I: Gatecrashers",
                w(10, k(ZombieKind.IRON_GOLEM, 6, ZombieKind.CHARGED_CREEPER, 6, ZombieKind.THE_OLD_ONE, 6)),
                w(18, k(ZombieKind.CLOWN, 8, ZombieKind.DA_BOMB, 8, ZombieKind.MINI_SPACE_BLASTER, 6)),
                w(26, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.THE_OLD_ONE, 6, ZombieKind.GHAST, 4))));
        out.add(round(70, "RIP Act I Boss: Molten Titan",
                w(10, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.FIRE_LORD, 6, ZombieKind.THE_OLD_ONE, 4)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.IRON_GOLEM, 5, ZombieKind.MINI_SPACE_BLASTER, 6)),
                w(30, k(ZombieKind.THE_OLD_ONE, 6, ZombieKind.CLOWN, 6, ZombieKind.GHAST, 4))));

        // Act II: R71-R80 Elemental Overdrive (fire, magma, blitz swarms & iron fortresses)
        out.add(round(71, "RIP Act II: Ember Rising",
                w(10, k(ZombieKind.FIRE_LORD, 8, ZombieKind.MOLTEN_ZOMBIE, 8, ZombieKind.BLAZE, 6)),
                w(18, k(ZombieKind.DA_BOMB, 8, ZombieKind.ZOMBIE_WOLF, 8, ZombieKind.THE_OLD_ONE, 5)),
                w(26, k(ZombieKind.FIRE_LORD, 6, ZombieKind.MOLTEN_ZOMBIE, 8, ZombieKind.GHAST, 4))));
        out.add(round(72, "RIP Act II: Cinder Swarm",
                w(10, k(ZombieKind.MOLTEN_ZOMBIE, 10, ZombieKind.BLAZE, 8, ZombieKind.PIG_ZOMBIE, 10)),
                w(18, k(ZombieKind.FIRE_LORD, 8, ZombieKind.CHARGED_CREEPER, 6, ZombieKind.DA_BOMB, 8)),
                w(26, k(ZombieKind.THE_OLD_ONE, 7, ZombieKind.MOLTEN_ZOMBIE, 8, ZombieKind.MINI_SPACE_BLASTER, 6))));
        out.add(round(73, "RIP Act II: Rapid Blitz",
                w(8, k(ZombieKind.ZOMBIE_WOLF, 12, ZombieKind.THE_OLD_ONE, 6, ZombieKind.DA_BOMB, 8)),
                w(14, k(ZombieKind.PIG_ZOMBIE, 12, ZombieKind.THE_OLD_ONE, 6, ZombieKind.CHARGED_CREEPER, 6)),
                w(20, k(ZombieKind.ZOMBIE_WOLF, 10, ZombieKind.THE_OLD_ONE, 8, ZombieKind.MINI_SPACE_BLASTER, 6))));
        out.add(round(74, "RIP Act II: Inferno Ring",
                w(10, k(ZombieKind.FIRE_LORD, 10, ZombieKind.GHAST, 5, ZombieKind.BLAZE, 8)),
                w(18, k(ZombieKind.MOLTEN_ZOMBIE, 10, ZombieKind.CLOWN, 8, ZombieKind.IRON_GOLEM, 5)),
                w(26, k(ZombieKind.FIRE_LORD, 8, ZombieKind.THE_OLD_ONE, 7, ZombieKind.DA_BOMB, 8))));
        out.add(round(75, "RIP Act II: Twin Magma Storm",
                w(10, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.FIRE_LORD, 8, ZombieKind.BLAZE, 6)),
                w(20, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.MOLTEN_ZOMBIE, 10, ZombieKind.THE_OLD_ONE, 6)),
                w(30, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.FIRE_LORD, 6, ZombieKind.GHAST, 4))));
        out.add(round(76, "RIP Act II: Pyro Siege",
                w(10, k(ZombieKind.MOLTEN_ZOMBIE, 12, ZombieKind.CHARGED_CREEPER, 6, ZombieKind.SPACE_BLASTER, 8)),
                w(18, k(ZombieKind.FIRE_LORD, 8, ZombieKind.IRON_GOLEM, 6, ZombieKind.DA_BOMB, 10)),
                w(26, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.BLAZE, 8, ZombieKind.GHAST, 5))));
        out.add(round(77, "RIP Act II: Hyper Blitz",
                w(8, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.ZOMBIE_WOLF, 12, ZombieKind.CHARGED_CREEPER, 6)),
                w(14, k(ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.DA_BOMB, 10, ZombieKind.PIG_ZOMBIE, 12)),
                w(20, k(ZombieKind.THE_OLD_ONE, 10, ZombieKind.FIRE_LORD, 6, ZombieKind.CLOWN, 8))));
        out.add(round(78, "RIP Act II: Scorched Earth",
                w(10, k(ZombieKind.FIRE_LORD, 10, ZombieKind.MOLTEN_ZOMBIE, 10, ZombieKind.GHAST, 5)),
                w(18, k(ZombieKind.IRON_GOLEM, 7, ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.DA_BOMB, 8)),
                w(26, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.THE_OLD_ONE, 8, ZombieKind.BLAZE, 8))));
        out.add(round(79, "RIP Act II: Guardian Furnace",
                w(10, k(ZombieKind.GUARDIAN_ZOMBIE, 8, ZombieKind.FIRE_LORD, 8, ZombieKind.MOLTEN_ZOMBIE, 8)),
                w(18, k(ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.IRON_GOLEM, 6, ZombieKind.CHARGED_CREEPER, 6)),
                w(26, k(ZombieKind.THE_OLD_ONE, 9, ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.GHAST, 5))));
        out.add(round(80, "RIP Act II Boss: Iron Fortress",
                w(10, k(ZombieKind.IRON_GOLEM, 10, ZombieKind.GIANT_DIAMOND, 2, ZombieKind.THE_OLD_ONE, 6)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.IRON_GOLEM, 8, ZombieKind.FIRE_LORD, 6)),
                w(30, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.CHARGED_CREEPER, 6))));

        // Act III: R81-R90 Apex Predators (pure elite synergy squads)
        out.add(round(81, "RIP Act III: Elite Kill Team",
                w(10, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.THE_OLD_ONE, 8, ZombieKind.MINI_SPACE_BLASTER, 8)),
                w(18, k(ZombieKind.IRON_GOLEM, 8, ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.CLOWN, 8)),
                w(26, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.CHARGED_CREEPER, 7, ZombieKind.GHAST, 5))));
        out.add(round(82, "RIP Act III: Flanking Strike",
                w(10, k(ZombieKind.THE_OLD_ONE, 10, ZombieKind.PIG_ZOMBIE, 10, ZombieKind.MINI_SPACE_BLASTER, 8)),
                w(18, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.DA_BOMB, 10, ZombieKind.FIRE_LORD, 8)),
                w(26, k(ZombieKind.THE_OLD_ONE, 10, ZombieKind.IRON_GOLEM, 7, ZombieKind.CHARGED_CREEPER, 6))));
        out.add(round(83, "RIP Act III: Laser Phalanx",
                w(10, k(ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.IRON_GOLEM, 8, ZombieKind.SPACE_BLASTER, 8)),
                w(18, k(ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.GHAST, 6, ZombieKind.EYE_HUNTER, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.THE_OLD_ONE, 9, ZombieKind.GUARDIAN_ZOMBIE, 6))));
        out.add(round(84, "RIP Act III: Silent Assassins",
                w(9, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.PIG_ZOMBIE, 12, ZombieKind.CHARGED_CREEPER, 8)),
                w(17, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.DA_BOMB, 10, ZombieKind.ZOMBIE_WOLF, 10)),
                w(25, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.CHARGED_CREEPER, 6))));
        out.add(round(85, "RIP Act III: Crimson Titans",
                w(10, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.FIRE_LORD, 8, ZombieKind.MOLTEN_ZOMBIE, 8)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.IRON_GOLEM, 8, ZombieKind.THE_OLD_ONE, 8)),
                w(28, k(ZombieKind.THE_OLD_ONE, 10, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.GHAST, 5))));
        out.add(round(86, "RIP Act III: Dual Mega Split",
                w(10, k(ZombieKind.MEGA_BLOB, 1, ZombieKind.THE_OLD_ONE, 6, ZombieKind.MINI_SPACE_BLASTER, 6)),
                w(20, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.IRON_GOLEM, 6, ZombieKind.CLOWN, 8)),
                w(30, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.CHARGED_CREEPER, 6, ZombieKind.FIRE_LORD, 6))));
        out.add(round(87, "RIP Act III: Shock & Awe",
                w(10, k(ZombieKind.CLOWN, 10, ZombieKind.DA_BOMB, 12, ZombieKind.CHARGED_CREEPER, 8)),
                w(18, k(ZombieKind.GHAST, 6, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.GUARDIAN_ZOMBIE, 6)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.IRON_GOLEM, 6))));
        out.add(round(88, "RIP Act III: Triple Rainbow Giants",
                w(10, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.THE_OLD_ONE, 8, ZombieKind.IRON_GOLEM, 6)),
                w(19, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.FIRE_LORD, 8)),
                w(28, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.THE_OLD_ONE, 10, ZombieKind.CHARGED_CREEPER, 7))));
        out.add(round(89, "RIP Act III: Apex Convergence",
                w(10, k(ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.THE_OLD_ONE, 10, ZombieKind.MOLTEN_ZOMBIE, 8)),
                w(18, k(ZombieKind.IRON_GOLEM, 8, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.CLOWN, 8)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.GHAST, 6))));
        out.add(round(90, "RIP Act III Boss: Doomsday Vanguard",
                w(10, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.IRON_GOLEM, 8, ZombieKind.THE_OLD_ONE, 8)),
                w(22, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.FIRE_LORD, 8)),
                w(32, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.GHAST, 6))));

        // Act IV: R91-R100 Final Countdown (unique gimmick rounds + R96/R97 breather)
        out.add(round(91, "RIP Act IV: Steel Tide",
                w(10, k(ZombieKind.IRON_GOLEM, 12, ZombieKind.THE_OLD_ONE, 10, ZombieKind.SPACE_BLASTER, 8)),
                w(18, k(ZombieKind.IRON_GOLEM, 10, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.GUARDIAN_ZOMBIE, 6)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.CLOWN, 8))));
        out.add(round(92, "RIP Act IV: Demolition Frenzy",
                w(10, k(ZombieKind.DA_BOMB, 14, ZombieKind.CHARGED_CREEPER, 10, ZombieKind.CLOWN, 10)),
                w(18, k(ZombieKind.DA_BOMB, 12, ZombieKind.CHARGED_CREEPER, 10, ZombieKind.THE_OLD_ONE, 8)),
                w(26, k(ZombieKind.CLOWN, 10, ZombieKind.GHAST, 6, ZombieKind.IRON_GOLEM, 6))));
        out.add(round(93, "RIP Act IV: Molten Core",
                w(10, k(ZombieKind.FIRE_LORD, 12, ZombieKind.MOLTEN_ZOMBIE, 12, ZombieKind.BLAZE, 10)),
                w(18, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.THE_OLD_ONE, 8, ZombieKind.FIRE_LORD, 8)),
                w(26, k(ZombieKind.MOLTEN_ZOMBIE, 10, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.GHAST, 6))));
        out.add(round(94, "RIP Act IV: Sky Firestorm",
                w(10, k(ZombieKind.GHAST, 8, ZombieKind.SPACE_BLASTER, 10, ZombieKind.FIRE_LORD, 8)),
                w(18, k(ZombieKind.GHAST, 6, ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.BLAZE, 10)),
                w(26, k(ZombieKind.EYE_HUNTER, 12, ZombieKind.GUARDIAN_ZOMBIE, 8, ZombieKind.THE_OLD_ONE, 10))));
        out.add(round(95, "RIP Act IV: Four Titans",
                w(10, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.GIANT_DIAMOND, 2, ZombieKind.IRON_GOLEM, 8)),
                w(20, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.FIRE_LORD, 8, ZombieKind.MINI_SPACE_BLASTER, 8)),
                w(30, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.GHAST, 6))));
        out.add(round(96, "RIP Act IV: Supply Breather I",
                w(10, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.MOLTEN_ZOMBIE, 8, ZombieKind.CLOWN, 6)),
                w(20, k(ZombieKind.IRON_GOLEM, 6, ZombieKind.MINI_SPACE_BLASTER, 6, ZombieKind.DA_BOMB, 8))));
        out.add(round(97, "RIP Act IV: Supply Breather II",
                w(10, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.FIRE_LORD, 8, ZombieKind.SPACE_BLASTER, 8)),
                w(20, k(ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.IRON_GOLEM, 6, ZombieKind.CHARGED_CREEPER, 6))));
        out.add(round(98, "RIP Act IV: All-Star Chaos",
                w(10, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.GUARDIAN_ZOMBIE, 6)),
                w(18, k(ZombieKind.FIRE_LORD, 8, ZombieKind.MOLTEN_ZOMBIE, 8, ZombieKind.MINI_SPACE_BLASTER, 8)),
                w(26, k(ZombieKind.IRON_GOLEM, 8, ZombieKind.CLOWN, 8, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.GHAST, 6))));
        out.add(round(99, "RIP Act IV: Old One Legion",
                w(9, k(ZombieKind.THE_OLD_ONE, 16, ZombieKind.IRON_GOLEM, 8)),
                w(18, k(ZombieKind.THE_OLD_ONE, 16, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.CHARGED_CREEPER, 6)),
                w(27, k(ZombieKind.THE_OLD_ONE, 16, ZombieKind.GUARDIAN_ZOMBIE, 8, ZombieKind.GHAST, 6))));
        out.add(round(100, "RIP Act IV: Dawn Holdout",
                w(10, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.IRON_GOLEM, 10, ZombieKind.THE_OLD_ONE, 12)),
                w(20, k(ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.FIRE_LORD, 10, ZombieKind.CHARGED_CREEPER, 8)),
                w(30, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 14, ZombieKind.GHAST, 6))));

        // R101-R105: Escalating Transition (no longer throwaway celebration rounds!)
        out.add(round(101, "RIP Transition: World Ender",
                w(5, k(ZombieKind.WORLD_ENDER, 1))));
        out.add(round(102, "RIP Transition: Aftershock & Refill",
                w(5, k(ZombieKind.THE_OLD_ONE, 1)),
                w(12, k(ZombieKind.FIRE_LORD, 8, ZombieKind.SPACE_BLASTER, 8, ZombieKind.CLOWN, 6)),
                w(20, k(ZombieKind.IRON_GOLEM, 6, ZombieKind.MINI_SPACE_BLASTER, 6, ZombieKind.MOLTEN_ZOMBIE, 8))));
        out.add(round(103, "RIP Transition: Rift Surge",
                w(10, k(ZombieKind.GIANT_DIAMOND, 2, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.MOLTEN_ZOMBIE, 10)),
                w(18, k(ZombieKind.EYE_HUNTER, 10, ZombieKind.GUARDIAN_ZOMBIE, 6, ZombieKind.THE_OLD_ONE, 8)),
                w(26, k(ZombieKind.IRON_GOLEM, 8, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.GHAST, 5))));
        out.add(round(104, "RIP Transition: Shadow Vanguard",
                w(10, k(ZombieKind.HEROBRINE_MINION, 6, ZombieKind.INVISIBLE_ZOMBIE, 6, ZombieKind.THE_OLD_ONE, 6)),
                w(18, k(ZombieKind.RAINBOW_GIANT, 1, ZombieKind.HEROBRINE_MINION, 6, ZombieKind.GHAST, 6)),
                w(26, k(ZombieKind.INVISIBLE_ZOMBIE, 8, ZombieKind.MINI_SPACE_BLASTER, 8, ZombieKind.CHARGED_CREEPER, 6))));
        out.add(round(105, "RIP Transition: Abyssal Gate",
                w(10, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.HEROBRINE_MINION, 6)),
                w(19, k(ZombieKind.FIRE_LORD, 10, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.INVISIBLE_ZOMBIE, 6)),
                w(28, k(ZombieKind.IRON_GOLEM, 10, ZombieKind.THE_OLD_ONE, 12, ZombieKind.GHAST, 6))));

        // R106-R115: Abyssal Phase I - Void Corruption (1 round affix)
        out.add(round(106, "Abyssal I: Void Breach",
                w(10, k(ZombieKind.HEROBRINE_MINION, 8, ZombieKind.INVISIBLE_ZOMBIE, 8, ZombieKind.THE_OLD_ONE, 10)),
                w(18, k(ZombieKind.IRON_GOLEM, 8, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.CLOWN, 8)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 10, ZombieKind.CHARGED_CREEPER, 8))));
        out.add(round(107, "Abyssal I: Phantom Barrage",
                w(10, k(ZombieKind.GHAST, 8, ZombieKind.GUARDIAN_ZOMBIE, 8, ZombieKind.INVISIBLE_ZOMBIE, 8)),
                w(18, k(ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.SPACE_BLASTER, 10, ZombieKind.HEROBRINE_MINION, 8)),
                w(26, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.FIRE_LORD, 8, ZombieKind.GHAST, 6))));
        out.add(round(108, "Abyssal I: Hellfire Vanguard",
                w(10, k(ZombieKind.FIRE_LORD, 12, ZombieKind.MOLTEN_ZOMBIE, 12, ZombieKind.DA_BOMB, 12)),
                w(18, k(ZombieKind.HEROBRINE_MINION, 8, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.BLAZE, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 12, ZombieKind.IRON_GOLEM, 8))));
        out.add(round(109, "Abyssal I: Dark Phalanx",
                w(10, k(ZombieKind.IRON_GOLEM, 12, ZombieKind.THE_OLD_ONE, 12, ZombieKind.HEROBRINE_MINION, 8)),
                w(18, k(ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.CLOWN, 8)),
                w(26, k(ZombieKind.GIANT_DIAMOND, 3, ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.CHARGED_CREEPER, 8))));
        out.add(round(110, "Abyssal I Boss: Twin Titans",
                w(10, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.IRON_GOLEM, 12, ZombieKind.HEROBRINE_MINION, 8)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.THE_OLD_ONE, 12, ZombieKind.MINI_SPACE_BLASTER, 10)),
                w(30, k(ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.FIRE_LORD, 10, ZombieKind.GHAST, 6))));
        out.add(round(111, "Abyssal I: Shadow Swarm",
                w(9, k(ZombieKind.HEROBRINE_MINION, 12, ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.ZOMBIE_WOLF, 12)),
                w(17, k(ZombieKind.THE_OLD_ONE, 14, ZombieKind.DA_BOMB, 12, ZombieKind.CHARGED_CREEPER, 8)),
                w(25, k(ZombieKind.MINI_SPACE_BLASTER, 10, ZombieKind.IRON_GOLEM, 8, ZombieKind.CLOWN, 10))));
        out.add(round(112, "Abyssal I: Volcanic Collapse",
                w(10, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.FIRE_LORD, 10, ZombieKind.MOLTEN_ZOMBIE, 10)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.HEROBRINE_MINION, 8, ZombieKind.GHAST, 6)),
                w(28, k(ZombieKind.THE_OLD_ONE, 12, ZombieKind.CHARGED_CREEPER, 8, ZombieKind.BLAZE, 10))));
        out.add(round(113, "Abyssal I: Arcane Crossfire",
                w(10, k(ZombieKind.GUARDIAN_ZOMBIE, 12, ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.GHAST, 8)),
                w(18, k(ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.THE_OLD_ONE, 12, ZombieKind.CLOWN, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.IRON_GOLEM, 10, ZombieKind.HEROBRINE_MINION, 8))));
        out.add(round(114, "Abyssal I: Eve of the Herald",
                w(10, k(ZombieKind.THE_OLD_ONE, 14, ZombieKind.HEROBRINE_MINION, 10, ZombieKind.CHARGED_CREEPER, 8)),
                w(18, k(ZombieKind.IRON_GOLEM, 10, ZombieKind.FIRE_LORD, 10, ZombieKind.MINI_SPACE_BLASTER, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.GHAST, 6))));
        out.add(round(115, "Abyssal I Boss: Void Herald",
                w(5, k(ZombieKind.WORLD_ENDER, 1)),
                w(16, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.HEROBRINE_MINION, 8, ZombieKind.INVISIBLE_ZOMBIE, 6)),
                w(26, k(ZombieKind.FIRE_LORD, 8, ZombieKind.IRON_GOLEM, 8, ZombieKind.GHAST, 5))));

        // R116-R125: Abyssal Phase II - Cataclysm Siege (2 round affixes, anti-camp rotations)
        out.add(round(116, "Abyssal II: Booth Breakers",
                w(10, k(ZombieKind.CHARGED_CREEPER, 12, ZombieKind.CLOWN, 12, ZombieKind.MINI_SPACE_BLASTER, 12)),
                w(18, k(ZombieKind.HEROBRINE_MINION, 10, ZombieKind.THE_OLD_ONE, 14, ZombieKind.DA_BOMB, 12)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.GHAST, 8, ZombieKind.IRON_GOLEM, 8))));
        out.add(round(117, "Abyssal II: Crimson Blizzard",
                w(10, k(ZombieKind.FIRE_LORD, 14, ZombieKind.MOLTEN_ZOMBIE, 14, ZombieKind.INVISIBLE_ZOMBIE, 10)),
                w(18, k(ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.THE_OLD_ONE, 14, ZombieKind.BLAZE, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.HEROBRINE_MINION, 10, ZombieKind.CHARGED_CREEPER, 8))));
        out.add(round(118, "Abyssal II: Iron Avalanche",
                w(10, k(ZombieKind.IRON_GOLEM, 14, ZombieKind.GIANT_DIAMOND, 3, ZombieKind.THE_OLD_ONE, 12)),
                w(18, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.CLOWN, 10)),
                w(26, k(ZombieKind.HEROBRINE_MINION, 12, ZombieKind.INVISIBLE_ZOMBIE, 10, ZombieKind.GHAST, 8))));
        out.add(round(119, "Abyssal II: Silent Nightmare",
                w(9, k(ZombieKind.INVISIBLE_ZOMBIE, 14, ZombieKind.HEROBRINE_MINION, 12, ZombieKind.THE_OLD_ONE, 14)),
                w(17, k(ZombieKind.CHARGED_CREEPER, 10, ZombieKind.DA_BOMB, 14, ZombieKind.MINI_SPACE_BLASTER, 10)),
                w(25, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.IRON_GOLEM, 10))));
        out.add(round(120, "Abyssal II Boss: Three Kings",
                w(10, k(ZombieKind.MEGA_BLOB, 1, ZombieKind.MEGA_MAGMA, 1, ZombieKind.THE_OLD_ONE, 10)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.HEROBRINE_MINION, 10, ZombieKind.IRON_GOLEM, 10)),
                w(30, k(ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.CHARGED_CREEPER, 10, ZombieKind.GHAST, 8))));
        out.add(round(121, "Abyssal II: Sky Cataclysm",
                w(10, k(ZombieKind.GHAST, 10, ZombieKind.SPACE_BLASTER, 12, ZombieKind.MINI_SPACE_BLASTER, 12)),
                w(18, k(ZombieKind.GUARDIAN_ZOMBIE, 12, ZombieKind.FIRE_LORD, 12, ZombieKind.CLOWN, 10)),
                w(26, k(ZombieKind.THE_OLD_ONE, 16, ZombieKind.HEROBRINE_MINION, 10, ZombieKind.IRON_GOLEM, 10))));
        out.add(round(122, "Abyssal II: Explosive Rush",
                w(9, k(ZombieKind.DA_BOMB, 16, ZombieKind.CHARGED_CREEPER, 12, ZombieKind.CLOWN, 12)),
                w(17, k(ZombieKind.MOLTEN_ZOMBIE, 14, ZombieKind.INVISIBLE_ZOMBIE, 12, ZombieKind.THE_OLD_ONE, 14)),
                w(25, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.GHAST, 8))));
        out.add(round(123, "Abyssal II: Titan Phalanx",
                w(10, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.IRON_GOLEM, 12, ZombieKind.THE_OLD_ONE, 14)),
                w(19, k(ZombieKind.GIANT_DIAMOND, 3, ZombieKind.HEROBRINE_MINION, 12, ZombieKind.FIRE_LORD, 12)),
                w(28, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.GUARDIAN_ZOMBIE, 10, ZombieKind.CHARGED_CREEPER, 10))));
        out.add(round(124, "Abyssal II: Shadow Siege",
                w(10, k(ZombieKind.HEROBRINE_MINION, 14, ZombieKind.INVISIBLE_ZOMBIE, 14, ZombieKind.THE_OLD_ONE, 14)),
                w(18, k(ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.IRON_GOLEM, 12, ZombieKind.CLOWN, 10)),
                w(26, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.CHARGED_CREEPER, 10, ZombieKind.GHAST, 8))));
        out.add(round(125, "Abyssal II Boss: Twin Enders",
                w(5, k(ZombieKind.WORLD_ENDER, 1)),
                w(18, k(ZombieKind.WORLD_ENDER, 1, ZombieKind.HEROBRINE_MINION, 8, ZombieKind.MOLTEN_ZOMBIE, 8)),
                w(28, k(ZombieKind.RAINBOW_GIANT, 2, ZombieKind.IRON_GOLEM, 10, ZombieKind.GHAST, 6))));

        // R126-R135: Abyssal Phase III - Final Singularity (2 affixes + Four Horsemen + R135 Herobrine!)
        out.add(round(126, "Abyssal III: Singularity I",
                w(9, k(ZombieKind.THE_OLD_ONE, 16, ZombieKind.HEROBRINE_MINION, 12, ZombieKind.MINI_SPACE_BLASTER, 12)),
                w(17, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.IRON_GOLEM, 12, ZombieKind.CHARGED_CREEPER, 10)),
                w(25, k(ZombieKind.INVISIBLE_ZOMBIE, 12, ZombieKind.GUARDIAN_ZOMBIE, 12, ZombieKind.GHAST, 8))));
        out.add(round(127, "Abyssal III: Singularity II",
                w(9, k(ZombieKind.FIRE_LORD, 14, ZombieKind.MOLTEN_ZOMBIE, 14, ZombieKind.DA_BOMB, 14)),
                w(17, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.HEROBRINE_MINION, 12, ZombieKind.THE_OLD_ONE, 14)),
                w(25, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.CLOWN, 12, ZombieKind.GHAST, 8))));
        out.add(round(128, "Abyssal III: Singularity III",
                w(9, k(ZombieKind.IRON_GOLEM, 16, ZombieKind.THE_OLD_ONE, 16, ZombieKind.CHARGED_CREEPER, 10)),
                w(17, k(ZombieKind.RAINBOW_GIANT, 4, ZombieKind.MINI_SPACE_BLASTER, 12, ZombieKind.INVISIBLE_ZOMBIE, 12)),
                w(25, k(ZombieKind.HEROBRINE_MINION, 14, ZombieKind.GUARDIAN_ZOMBIE, 12, ZombieKind.GHAST, 8))));
        out.add(round(129, "Abyssal III: Singularity IV",
                w(9, k(ZombieKind.GHAST, 10, ZombieKind.MINI_SPACE_BLASTER, 14, ZombieKind.GUARDIAN_ZOMBIE, 12)),
                w(17, k(ZombieKind.THE_OLD_ONE, 18, ZombieKind.HEROBRINE_MINION, 14, ZombieKind.CLOWN, 12)),
                w(25, k(ZombieKind.RAINBOW_GIANT, 4, ZombieKind.CHARGED_CREEPER, 12, ZombieKind.IRON_GOLEM, 12))));
        out.add(round(130, "Abyssal III: Pre-Horsemen Trial",
                w(10, k(ZombieKind.MEGA_BLOB, 1, ZombieKind.RAINBOW_GIANT, 3, ZombieKind.THE_OLD_ONE, 14)),
                w(20, k(ZombieKind.MEGA_MAGMA, 1, ZombieKind.HEROBRINE_MINION, 14, ZombieKind.INVISIBLE_ZOMBIE, 12)),
                w(30, k(ZombieKind.IRON_GOLEM, 14, ZombieKind.MINI_SPACE_BLASTER, 14, ZombieKind.GHAST, 8))));

        // R131-R134: Four Horsemen Finale
        out.add(round(131, "Horseman I: Plague & Split",
                w(10, k(ZombieKind.MEGA_BLOB, 2, ZombieKind.THE_OLD_ONE, 16, ZombieKind.INVISIBLE_ZOMBIE, 14)),
                w(20, k(ZombieKind.HEROBRINE_MINION, 14, ZombieKind.THE_OLD_ONE, 16, ZombieKind.CHARGED_CREEPER, 10)),
                w(30, k(ZombieKind.INVISIBLE_ZOMBIE, 14, ZombieKind.GUARDIAN_ZOMBIE, 12, ZombieKind.IRON_GOLEM, 10))));
        out.add(round(132, "Horseman II: Flame & Ruin",
                w(10, k(ZombieKind.MEGA_MAGMA, 2, ZombieKind.FIRE_LORD, 14, ZombieKind.GHAST, 10)),
                w(20, k(ZombieKind.CHARGED_CREEPER, 14, ZombieKind.CLOWN, 14, ZombieKind.DA_BOMB, 16)),
                w(30, k(ZombieKind.MOLTEN_ZOMBIE, 16, ZombieKind.BLAZE, 12, ZombieKind.GHAST, 8))));
        out.add(round(133, "Horseman III: March of Titans",
                w(10, k(ZombieKind.RAINBOW_GIANT, 4, ZombieKind.IRON_GOLEM, 14)),
                w(20, k(ZombieKind.RAINBOW_GIANT, 3, ZombieKind.GIANT_DIAMOND, 4, ZombieKind.IRON_GOLEM, 14)),
                w(30, k(ZombieKind.RAINBOW_GIANT, 4, ZombieKind.THE_OLD_ONE, 14, ZombieKind.MINI_SPACE_BLASTER, 10))));
        out.add(round(134, "Horseman IV: Reaper's Rush",
                w(8, k(ZombieKind.THE_OLD_ONE, 20, ZombieKind.HEROBRINE_MINION, 14, ZombieKind.MINI_SPACE_BLASTER, 12)),
                w(16, k(ZombieKind.THE_OLD_ONE, 20, ZombieKind.INVISIBLE_ZOMBIE, 14, ZombieKind.CHARGED_CREEPER, 10)),
                w(24, k(ZombieKind.THE_OLD_ONE, 20, ZombieKind.HEROBRINE_MINION, 14, ZombieKind.MINI_SPACE_BLASTER, 12))));

        // R135: Final Boss - Herobrine (non-stationary 3-phase boss; full 10s rest, no early wave advance!)
        out.add(round(135, "Final Boss: Herobrine",
                w(10, k(ZombieKind.HEROBRINE, 1)),
                w(20, k(ZombieKind.HEROBRINE_MINION, 6, ZombieKind.INVISIBLE_ZOMBIE, 6)),
                w(34, k(ZombieKind.THE_OLD_ONE, 8, ZombieKind.MINI_SPACE_BLASTER, 6))));

        return List.copyOf(out);
    }

    private static RoundDefinition round(final int number, final String note, final WaveDefinition... waves) {
        return new RoundDefinition(number, List.of(waves), note);
    }

    private static WaveDefinition w(final int atSeconds, final Map<ZombieKind, Integer> counts) {
        return new WaveDefinition(atSeconds, counts);
    }

    private static Map<ZombieKind, Integer> k(final Object... pairs) {
        final EnumMap<ZombieKind, Integer> map = new EnumMap<>(ZombieKind.class);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put((ZombieKind) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }
}
