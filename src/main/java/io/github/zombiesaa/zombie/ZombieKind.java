package io.github.zombiesaa.zombie;

import java.util.Locale;

/**
 * Every enemy kind spawned across rounds 1-105 of Alien Arcadium (18 kinds
 * from R1-R30, 4 added for R31-R60 and 8 added for R61-R105 = 30 round kinds),
 * plus {@link #EARTHWORM}, the small variant a Worm Zombie turns into on death
 * (summoned, not listed in the round tables).
 *
 * <p>The kind names (and which rounds use them) come from the archived wave
 * table {@code 02_数值表/AA全回合刷怪表.json} and the zombiesutils-core 2.7.1
 * wave data ({@code tools/moddata/wavedata_aa.json}). The local archive has
 * <strong>no official HP/damage/speed numbers</strong> for most AA monsters:
 * {@link #ALIEN} and {@link #EYE_HUNTER} keep their original round-1 M2
 * placeholder values, and most of the later kinds are explicit "M5 playable
 * placeholders" that must be replaced when real data is found. A few R31-R60
 * additions do have an archived anchor (see the per-constant javadoc).</p>
 *
 * <p>R61-R105 additions (2026-12-20): {@link #ZOMBIE_WOLF}, {@link #BLAZE},
 * {@link #FIRE_LORD}, {@link #MOLTEN_ZOMBIE}, {@link #RAINBOW_GIANT},
 * {@link #DA_BOMB}, {@link #GUARDIAN_ZOMBIE} and {@link #WORLD_ENDER}. All
 * eight already had a registered {@code ZombieAppearance} entry; their
 * HP/attack/speed values are explicit {@code [remake]} placeholders unless
 * noted (World Ender HP 500 is the archived NamuWiki figure). Their special
 * AI/mechanics are not modelled yet — see
 * {@code verify/2026-12-20_rounds_61_105.md}.</p>
 *
 * <p>{@link #ranged()} marks a ranged / special-threat kind; not all of those
 * are wired to a custom ranged attack yet. Keep this enum free of Bukkit
 * types so pure-JDK tests and {@code MapLoader} can use it.</p>
 */
public enum ZombieKind {
    ALIEN("alien", "Alien", 20.0, 3.0, 0.23, false),
    EYE_HUNTER("eye_hunter", "Eye Hunter", 20.0, 2.0, 0.25, true),
    PIG_ZOMBIE("pig_zombie", "Pig Zombie", 20.0, 3.0, 0.23, false),
    SPACE_GRUNT("space_grunt", "Space Grunt", 25.0, 4.0, 0.25, false),
    WORM_ZOMBIE("worm_zombie", "Worm Zombie", 20.0, 3.0, 0.25, false),
    SPACE_BLASTER("space_blaster", "Space Blaster", 28.0, 4.0, 0.22, true),
    RAINBOW_ZOMBIE("rainbow_zombie", "Rainbow Zombie", 30.0, 4.0, 0.25, true),
    /**
     * Slime Blob (WINDOW/SLIME spawn class, R10-96). Spawns at Size 1 and grows
     * 1→2→4→9 (no death split; see {@link CubeSplitRules}). Full Size 9 and
     * the 140.0 max health are anchored to the user's 2026-12-20 WorldTools
     * capture of two Size-9 cubes (max_health 140.0 / 206.0); assigning the
     * lower 140.0 tier to the slime blob is a documented [remake] because both
     * captured entities were magma cubes. movement_speed 0.30 matches the
     * captured cube speed; attack 2.0 stays the old [remake] placeholder.
     */
    BLOB("blob", "Slime Blob", 140.0, 2.0, 0.30, false),
    SENTINEL("sentinel", "Sentinel", 28.0, 5.0, 0.28, false),
    CLOWN("clown", "Clown", 28.0, 4.0, 0.23, true),
    GHAST("ghast", "Ghast", 24.0, 3.0, 0.10, true),
    CHAGLUGLU("chagluglu", "Chagluglu", 16.0, 2.0, 0.23, false),
    IRON_GOLEM("iron_golem", "Iron Golem", 100.0, 8.0, 0.25, false),
    /**
     * Giant (gold armour: chest + leggings + boots, no helmet; R15/R20).
     * 2026-12-20 15:2x authoritative Giant spec: base health 105, defence
     * points 9 (flat 1.8 rule → 36%), empty-handed. The value here is the
     * gold-Giant default; {@link ZombieRoundStats#maxHealth(ZombieKind, int)}
     * is the per-round entry actually used at spawn.
     */
    GIANT("giant", "Giant", 105.0, 10.0, 0.26, false),
    /**
     * Giant (full iron armour; R22/R24). Base health 130, defence points 15
     * (flat 1.8 rule → 60%), empty-handed.
     */
    GIANT_IRON("giant_iron", "Giant (Iron)", 130.0, 10.0, 0.26, false),
    /**
     * Giant (full diamond armour; R30–53). Base health is per-round
     * (R30 170 / R36 210 / R38 260 / R42 400 / R47 420, see
     * {@link ZombieRoundStats#maxHealth(ZombieKind, int)}; 170 is the R30
     * default), defence points 20 (flat 1.8 rule → 80%), empty-handed.
     */
    GIANT_DIAMOND("giant_diamond", "Giant (Diamond)", 170.0, 12.0, 0.26, false),
    /**
     * Magma Blob (WINDOW/SLIME spawn class, R26-97). Spawns at Size 1 and grows
     * 1→2→4→9 (no death split). The user's 2026-12-20 WorldTools capture shows
     * two {@code minecraft:magma_cube} with NBT Size 9, max_health base 206.0
     * and 140.0, movement_speed 0.30, jump_strength 0.42 (vanilla). The higher
     * 206.0 tier is assigned to Magma Blob (the stronger 3.0-attack family)
     * and the captured Size 9 is its full size; attack 3.0 is the old [remake]
     * placeholder. See {@code CubeSplitRules} and
     * {@code verify/2026-12-20_slime_cube_size.md}.
     */
    MAGMA_BLOB("magma_blob", "Magma Blob", 206.0, 3.0, 0.30, false),
    /**
     * Mega Blob (BOSS, R25/R56). Stage 1 of the user's 7-stage split chain
     * ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 / 12.24 blocks /
     * 900 HP. Splits 23→15→11→7→3→1→0 (see {@link CubeSplitRules}). Attack
     * damage 8.0 and speed 0.20 are [remake] placeholders carried over from the
     * old size-8 boss (no archived figure for the size-23 king).
     */
    MEGA_BLOB("mega_blob", "Mega Blob", 900.0, 8.0, 0.20, false),
    /**
     * The Old One ("o1", OLD_ONE spawn class, R40+). HP 250 is the archived
     * tofix3 figure ("Old One 250HP"); attack/speed are [remake] placeholders
     * (Fandom: "second most dangerous zombie with high speed, attack and
     * health", no exact numbers). Baby zombie + Plankton head + diamond sword.
     *
     * <p>2026-12-20 endgame G-01: in <b>R102-R105</b> the Old One is the
     * "paper-holding o1" variant — 900 HP (archived), almost no attack
     * ({@link EndgameRules#PAPER_OLD_ONE_ATTACK} 1.0 [remake]) and
     * {@code Material.PAPER} in its main hand instead of the diamond sword
     * ({@link EndgameRules#isPaperOldOneRound(int)}; applied at spawn in
     * {@code ZombieManager.spawnZombieAt}). Every other round keeps this
     * 250 HP / 8.0 attack normal kind.</p>
     */
    THE_OLD_ONE("the_old_one", "The Old One", 250.0, 8.0, 0.32, false),
    /**
     * Mega Magma (BOSS of R35/R57, magma-cube king). Stage 1 of the archived
     * 7-stage split table ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 /
     * 900 HP / 90 armour. Splits 23→15→11→7→3→1→0 with the documented
     * {@code (Size+1)×3} armour on the smaller stages. Attack/speed [remake]
     * (same as Mega Blob).
     */
    MEGA_MAGMA("mega_magma", "Mega Magma", 900.0, 8.0, 0.20, false),
    /**
     * Mini Space Blaster (baby Space Blaster, WINDOW spawn class, R60+). HP
     * 250 is the archived Fandom figure ("in round 60 and after, baby variants
     * spawn with 250 HP and increased attack damage"); attack/speed [remake].
     */
    MINI_SPACE_BLASTER("mini_space_blaster", "Mini Space Blaster", 250.0, 6.0, 0.30, true),
    /**
     * Charged Creeper (WINDOW spawn class, R48). Vanilla creeper HP 20; no
     * melee attack. 2026-12-20 gap G-04: the vanilla explosion is taken over
     * by the plugin ({@link FireballRules#CREEPER_EXPLOSION_RADIUS} /
     * {@link FireballRules#creeperExplosionDamage}: [remake] radius and player
     * damage, no blocks, no fire, no damage to other session zombies; see
     * {@code ZombieManager.handleExplosionPrime}). Speed [remake]. The
     * charged/powered visual comes from the appearance entry.
     */
    CHARGED_CREEPER("charged_creeper", "Charged Creeper", 20.0, 0.0, 0.25, false),
    /**
     * Zombie Wolf (WINDOW spawn class, R61-93). Wiki: faster than normal
     * zombies and can enter through windows without breaking as many
     * barricades; the R61+ variant is "even more dangerous than the wolves in
     * RIP Dead End". HP 24 / attack 4.0 / speed 0.35 are [remake] placeholders
     * (no archived exact numbers). Appearance zombie_wolf = angry vanilla wolf.
     */
    ZOMBIE_WOLF("zombie_wolf", "Zombie Wolf", 24.0, 4.0, 0.35, false),
    /**
     * Blaze (BLAZE spawn class, R64-95; 20+6 per cycle round). Wiki: vanilla
     * Blaze that cannot move and deals no melee damage but has the highest
     * health of the non-boss mobs; the AA R64+ variant has more health/damage
     * than Dead End's. HP 40 / attack 0.0 / speed 0.20 are [remake]
     * placeholders; vanilla blaze AI is kept and the stationary/no-melee
     * details are not fully modelled.
     */
    BLAZE("blaze", "Blaze", 40.0, 0.0, 0.20, true),
    /**
     * Fire Lord (WINDOW spawn class, R65/75/85/95). Wiki: a fire zombie that
     * can melt players, deals high damage and produces magma cubes when it
     * attacks; appearance fire_lord = Surtur head + blaze rod. HP 80 /
     * attack 8.0 / speed 0.25 are [remake] placeholders; the melt/burn aura
     * and magma-cube summon are not modelled.
     */
    FIRE_LORD("fire_lord", "Fire Lord", 80.0, 8.0, 0.25, false),
    /**
     * Molten Zombie (WINDOW spawn class, R65-97). Wiki: can melt players and
     * deal high damage; appearance molten_zombie = Fire Golem head + leather
     * armour + golden sword. HP 50 / attack 8.0 / speed 0.25 are [remake]
     * placeholders; melting/burn mechanics are not modelled.
     */
    MOLTEN_ZOMBIE("molten_zombie", "Molten Zombie", 50.0, 8.0, 0.25, false),
    /**
     * Rainbow Giant (GIANT spawn class, R54–100; dedicated kind from R54 in
     * aa.yml after the 2026-12-20 spec fix: R54/R55/R58 were wrongly
     * {@code giant_diamond}). Rainbow-dyed leather armour (3/4 set: chest +
     * leggings + boots, recoloured every 2 ticks) + sword. Base health is
     * per-round (R54 650; R65–80 700; R85–90 750; R95 700; R100 750, see
     * {@link ZombieRoundStats#maxHealth(ZombieKind, int)}; 650 is the R54
     * default), defence points 7 (flat 1.8 rule → 28%).
     *
     * <p>Weapon (2026-12-20 spec, applied at spawn by
     * {@link ZombieRoundStats#mainHandForRound(ZombieKind, int, int, int)}):
     * golden sword by default; diamond sword for R85's last Giant (30 s),
     * R95's last two Giants (26 s, 30 s) and every R90 / R100 Rainbow Giant.
     * Attack 10.0 / speed 0.26 stay as before. Included in
     * {@code ZombieManager.isGiantKind} so it uses the Giant street points and
     * the 9 s Giant warning.</p>
     */
    RAINBOW_GIANT("rainbow_giant", "Rainbow Giant", 650.0, 10.0, 0.26, false),
    /**
     * Da Bomb / Boom (WINDOW spawn class, R66-98). Wiki: a baby zombie with a
     * black bomb on its head that explodes on death; appearance da_bomb =
     * baby zombie + Bob-Omb player head. HP 20 / attack 3.0 / speed 0.28 are
     * [remake] placeholders; the death explosion is not modelled.
     */
    DA_BOMB("da_bomb", "Da Bomb", 20.0, 3.0, 0.28, false),
    /**
     * Guardian Zombie (WINDOW spawn class, R89/99; replaces Eye Hunter in the
     * X9b variant). Wiki: the second most dangerous zombie, periodically fires
     * laser beams; R89+ is "even more dangerous" than Dead End's. Appearance
     * guardian_zombie = Guardian player head on a zombie. HP 40 / attack 6.0 /
     * speed 0.25 are [remake] placeholders; the laser attack is not modelled.
     */
    GUARDIAN_ZOMBIE("guardian_zombie", "Guardian Zombie", 40.0, 6.0, 0.25, true),
    /**
     * World Ender (BOSS spawn class, R101 only: 1 at 5 s). NamuWiki
     * cross-check: 500 HP, 20 armour, spawns on the midfield red carpet and
     * wipes the whole team with lightning after 5 seconds unless killed.
     * Appearance world_ender = wither skeleton + enchanted diamond armour +
     * diamond sword. HP 500 is archived; attack 0.0 / speed 0.20 are [remake]
     * placeholders (it has no modelled melee attack; its vanilla AI walks at
     * that slow speed).
     *
     * <p>2026-12-20 endgame G-01 (implemented in {@code ZombieManager}, numbers
     * in {@link EndgameRules}): spawns only at the fixed midfield point
     * {@code (0.5, 72.0, 12.5)} (plaza centre {@code [remake]} — no red_carpet
     * block exists in the archived midfield, see {@link EndgameRules});
     * {@code Attribute.ARMOR = 20} (archived); one-shot 5.0 s wipe deadline
     * (lightning effect + all players knocked down through the existing
     * all-down -> GAME_OVER flow); killing it within 5.0 s cancels the wipe and
     * clears R101 to the paper Old One of R102.</p>
     */
    WORLD_ENDER("world_ender", "World Ender", 500.0, 0.0, 0.20, true),
    /**
     * Summoned small variant of Worm Zombie (not in the round tables): when a
     * {@link #WORM_ZOMBIE} dies it turns into this baby zombie with the
     * Sandworm head (appearance id "earthworm"). HP/attack/speed are M5
     * playable placeholders like the other new kinds.
     */
    EARTHWORM("earthworm", "Earthworm", 8.0, 2.0, 0.30, false);

    private final String id;
    private final String displayName;
    private final double maxHealth;
    private final double attackDamage;
    private final double movementSpeed;
    private final boolean ranged;

    ZombieKind(final String id, final String displayName, final double maxHealth,
               final double attackDamage, final double movementSpeed, final boolean ranged) {
        this.id = id;
        this.displayName = displayName;
        this.maxHealth = maxHealth;
        this.attackDamage = attackDamage;
        this.movementSpeed = movementSpeed;
        this.ranged = ranged;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double attackDamage() {
        return attackDamage;
    }

    public double movementSpeed() {
        return movementSpeed;
    }

    public boolean ranged() {
        return ranged;
    }

    /** Accepts {@code alien}, {@code eye_hunter}, {@code eye-hunter}, {@code Eye Hunter}, {@code giant-iron}. */
    public static ZombieKind byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(Locale.ROOT)
                .replace(' ', '_').replace('-', '_');
        for (final ZombieKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
