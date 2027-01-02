package io.github.zombiesaa.core.content;

import java.util.Locale;

/**
 * Every enemy kind spawned across rounds 1-105 of Alien Arcadium (18 kinds
 * from R1-R30, 4 added for R31-R60 and 8 added for R61-R105 = 30 round kinds),
 * plus {@link #EARTHWORM}, the small variant a Worm Zombie turns into on death
 * (summoned, not listed in the round tables).
 *
 * <p>The kind names (and which rounds use them) come from the archived wave
 * table {@code 02_数值表/AA全回合刷怪表.json} and the zombiesutils-core 2.7.1
 * wave data ({@code tools/moddata/wavedata_aa.json}). HP / Attack Power /
 * speed now come from the user's <b>2026-12-20 xAlign authoritative
 * late-game (R40+) table</b>: the {@code maxHealth} field here is only the
 * no-round-context default (usually a kind's first anchor or a
 * low round-1 baseline), while {@link ZombieRoundStats#maxHealth(ZombieKind, int)}
 * is the per-round table actually used at spawn. {@link #attackDamage()} is
 * the constant Attack Power from that table; Giants additionally carry the
 * Weakness 8 status effect, applied as an effective-melee reduction in
 * {@link ZombieRoundStats#effectiveAttackDamage(ZombieKind)}. Likewise,
 * {@link #movementSpeed()} is the no-context / fallback default (the late
 * xAlign anchor for tabulated kinds), while spawns use the held staircase in
 * {@link ZombieRoundStats#movementSpeed(ZombieKind, int, int, int)}.</p>
 *
 * <p>R61-R105 additions (2026-12-20): {@link #ZOMBIE_WOLF}, {@link #BLAZE},
 * {@link #FIRE_LORD}, {@link #MOLTEN_ZOMBIE}, {@link #RAINBOW_GIANT},
 * {@link #DA_BOMB}, {@link #GUARDIAN_ZOMBIE} and {@link #WORLD_ENDER}. All
 * eight already had a registered {@code ZombieAppearance} entry; their
 * HP/attack/speed values are now taken from the 2026-12-20 xAlign table (the
 * older {@code [remake]} placeholders are gone). Their special AI/mechanics
 * are partially modelled — see {@code verify/2026-12-20_rounds_61_105.md}.</p>
 *
 * <p>{@link #ranged()} marks a ranged / special-threat kind; not all of those
 * are wired to a custom ranged attack yet. Keep this enum free of Bukkit
 * types so pure-JDK tests and {@code MapLoader} can use it.</p>
 */
public enum ZombieKind {
    ALIEN("alien", "Alien", 20.0, 3.0, 0.38, false),
    EYE_HUNTER("eye_hunter", "Eye Hunter", 20.0, 2.0, 0.37, true),
    // 2026-12-23 CSV: late speed anchor 0.36 (R32+); per-round table in ZombieRoundStats.
    PIG_ZOMBIE("pig_zombie", "Pig Zombie", 20.0, 5.0, 0.36, false),
    SPACE_GRUNT("space_grunt", "Space Grunt", 25.0, 4.0, 0.25, false),
    WORM_ZOMBIE("worm_zombie", "Worm Zombie", 20.0, 3.0, 0.36, false),
    SPACE_BLASTER("space_blaster", "Space Blaster", 28.0, 3.0, 0.22, true),
    RAINBOW_ZOMBIE("rainbow_zombie", "Rainbow Zombie", 30.0, 3.0, 0.25, true),
    /**
     * Slime Blob (WINDOW/SLIME spawn class, R10-96). Task-37 growth authority:
     * spawns at NBT Size 0 and grows one size per stage to its own cap Size 8
     * within ~25 s (Magma Blob caps at 9; see {@link CubeSplitRules}). Each
     * stage raises HP, speed, melee and knockback via
     * {@link CubeSplitRules#growthHealth}/{@link CubeSplitRules#growthSpeed}/
     * {@link CubeSplitRules#growthAttackDamage}/{@link CubeSplitRules#growthKnockback};
     * defense is 0 at every stage. Full Size 8 max health is 150 (xAlign R47
     * anchor; replaces the old capture 140); base Size 0 is 25 [remake].
     * Attack Power is 0.0 in xAlign; manual melee is 0.5→2.0 [remake]. Grown
     * blobs never split on death.
     */
    BLOB("blob", "Slime Blob", 150.0, 0.0, 0.30, false),
    SENTINEL("sentinel", "Sentinel", 28.0, 3.0, 0.28, false),
    CLOWN("clown", "Clown", 28.0, 3.0, 0.36, true),
    GHAST("ghast", "Ghast", 24.0, 0.0, 0.70, true),
    CHAGLUGLU("chagluglu", "Chagluglu", 16.0, 3.0, 0.39, false),
    IRON_GOLEM("iron_golem", "Iron Golem", 100.0, 0.0, 0.37, false),
    /**
     * Giant (gold armour: chest + leggings + boots, no helmet; R15/R20).
     * 2026-12-20 15:2x authoritative Giant spec: base health 105, defence
     * points 9 (flat 1.8 rule → 36%), empty-handed. The value here is the
     * gold-Giant default; {@link ZombieRoundStats#maxHealth(ZombieKind, int)}
     * is the per-round entry actually used at spawn. Movement speed: the
     * runtime uses the Giant's own vanilla base 0.5 (2026-12-22: Giants do not
     * inherit ZombieRoundStats.movementSpeed / the zombie staircase).
     */
    GIANT("giant", "Giant", 105.0, 50.0, 0.5, false),
    /**
     * Giant (full iron armour; R22/R24). Base health 130, defence points 15
     * (flat 1.8 rule → 60%), empty-handed.
     */
    GIANT_IRON("giant_iron", "Giant (Iron)", 130.0, 50.0, 0.5, false),
    /**
     * Giant (full diamond armour; R30–53). Base health is per-round
     * (R30 170 / R36 210 / R38 260 / R42 400 / R47 420, see
     * {@link ZombieRoundStats#maxHealth(ZombieKind, int)}; 170 is the R30
     * default), defence points 20 (flat 1.8 rule → 80%), empty-handed.
     */
    GIANT_DIAMOND("giant_diamond", "Giant (Diamond)", 170.0, 50.0, 0.5, false),
    /**
     * Magma Blob (WINDOW/SLIME spawn class, R26-97). Task-37 growth authority:
     * spawns at NBT Size 0 and grows through Size 9 within ~25 s; base HP 50
     * (R26+) and full HP 250 (xAlign R47 anchor; replaces old capture 206).
     * Defense grows 3→30 ({@code 3 + 3×Size}) and is applied through ARMOR;
     * movement speed, melee damage and hit knockback rise per stage [remake
     * intermediate curves]. Attack Power stays 0.0 in xAlign; full manual
     * melee is 3.0. Grown blobs never split on death. Fixed small Magma Cubes
     * summoned by Molten use the same kind flag in {@code ZombieManager} but
     * do not follow this growth table (60 HP / defense 6 / no growth).
     */
    MAGMA_BLOB("magma_blob", "Magma Blob", 250.0, 0.0, 0.30, false),
    /**
     * Mega Blob (BOSS, R25/R56). Stage 1 of the user's 7-stage split chain
     * ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 / 12.24 blocks /
     * 900 HP. Splits 23→15→11→7→3→1→0 (see {@link CubeSplitRules}). Attack
     * Power 0.0 per the xAlign table (the split children carry the damage).
     * Speed 0.70 is the task-51 xAlign anchor (enum default / late step); the
     * arena-centre king is stationary in {@code ZombieManager} (task-51), so
     * the speed attribute does not make it walk. Threshold/step details live in
     * {@link ZombieRoundStats#movementSpeed(ZombieKind, int, int, int)}.
     */
    MEGA_BLOB("mega_blob", "Mega Blob", 900.0, 0.0, 0.70, false),
    /**
     * The Old One ("o1", OLD_ONE spawn class, R40+). HP 250 is the archived
     * xAlign table: R40 250, R64 650, R102 900 (paper variant); the table's
     * attack 3.0 was too low in play, so the user's 2026-12-22 balance rule
     * triples it to 9.0 for normal rounds. The paper variant is 1.0 x 3 = 3.0.
     * Baby zombie + Plankton head + diamond sword.
     *
     * <p>2026-12-20 endgame G-01: in <b>R102-R105</b> the Old One is the
     * "paper-holding o1" variant — 900 HP (archived), low attack
     * ({@link EndgameRules#PAPER_OLD_ONE_ATTACK} 3.0 after the 2026-12-22 x3)
     * and
     * {@code Material.PAPER} in its main hand instead of the diamond sword
     * ({@link EndgameRules#isPaperOldOneRound(int)}; applied at spawn in
     * {@code ZombieManager.spawnZombieAt}). Every other round keeps this
     * 250 HP / 9.0 attack normal kind. Movement speed is the constant
     * task-51 xAlign value 0.495.</p>
     */
    THE_OLD_ONE("the_old_one", "The Old One", 250.0, 9.0, 0.495, false),
    /**
     * Mega Magma (BOSS of R35/R57, magma-cube king). Stage 1 of the archived
     * 7-stage split table ({@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size 23 /
     * 900 HP / 90 armour. Splits 23→15→11→7→3→1→0 with the documented
     * {@code (Size+1)×3} armour on the smaller stages. Attack Power 0.0 per
     * the xAlign table; movement speed is the constant task-51 xAlign value
     * 0.42 ({@link ZombieRoundStats#movementSpeed(ZombieKind, int, int, int)}).
     */
    MEGA_MAGMA("mega_magma", "Mega Magma", 900.0, 0.0, 0.42, false),
    /**
     * Mini Space Blaster (baby Space Blaster, WINDOW spawn class, R60+). HP
     * 250 is the xAlign R60 anchor; attack 3.0 per the same table.
     */
    MINI_SPACE_BLASTER("mini_space_blaster", "Mini Space Blaster", 250.0, 3.0, 0.30, true),
    /**
     * Charged Creeper (WINDOW spawn class, R48). xAlign: R48 90 / R83 110 /
     * R93 120 HP, Attack Power 2.0 (its blast is the real damage).
     * 2026-12-20 gap G-04: the vanilla explosion is taken over
     * by the plugin ({@link FireballRules#CREEPER_EXPLOSION_RADIUS} /
     * {@link FireballRules#creeperExplosionDamage}: [remake] radius and player
     * damage, no blocks, no fire, no damage to other session zombies; see
     * {@code ZombieManager.handleExplosionPrime}). Speed [remake]. The
     * charged/powered visual comes from the appearance entry.
     */
    CHARGED_CREEPER("charged_creeper", "Charged Creeper", 90.0, 2.0, 0.25, false),
    /**
     * Zombie Wolf (WINDOW spawn class, R61-93). Wiki: faster than normal
     * zombies and can enter through windows without breaking as many
     * barricades; the R61+ variant is "even more dangerous than the wolves in
     * RIP Dead End". xAlign: R61 200 / R71 230 / R81 240 / R91 250, attack 4.0.
     * Appearance zombie_wolf = angry vanilla wolf.
     */
    ZOMBIE_WOLF("zombie_wolf", "Zombie Wolf", 200.0, 4.0, 0.35, false),
    /**
     * Blaze (BLAZE spawn class, R64-95; 20+6 per cycle round). Task-21
     * authoritative (user 2026-12-21): behaves like a VANILLA Blaze — AI,
     * movement and hover are enabled, and a window spawn walks itself out;
     * HP 80, Attack Power 6.0, fixed Strength 250, defence 0. Speed is the
     * vanilla Blaze MOVEMENT_SPEED 0.23 (2026-12-22 correction: 0.70 was over
     * 3x vanilla and made it rush players immediately after leaving a window).
     * Fireball: 18.0 direct hit, 3-shot volley 0.3 s apart, 5.0 s volley CD,
     * ±12° spread, 24-block range, 4.0 s ground fire. The kind is NOT in
     * {@code ZombieRoundStats.isStationaryKind}.
     */
    BLAZE("blaze", "Blaze", 80.0, 6.0, 0.23, true),
    /**
     * Fire Lord (WINDOW spawn class, R65/75/85/95). Wiki: a fire zombie that
     * can melt players, deals high damage and produces magma cubes when it
     * attacks; appearance fire_lord = Surtur head + blaze rod. xAlign:
     * R65 120 / R85 150 / R95 160 HP, attack 3.0; speed 0.25 is [remake].
     * The melt/burn aura is modelled in {@code SpecialMobRules}.
     */
    FIRE_LORD("fire_lord", "Fire Lord", 120.0, 3.0, 0.25, false),
    /**
     * Molten Zombie (WINDOW spawn class, R65-97). Wiki: can melt players and
     * deal high damage; appearance molten_zombie = Fire Golem head + leather
     * armour + golden sword. xAlign: R65 120 / R75 140 / R85 150 / R95 160 HP,
     * attack 3.0; speed 0.25 is [remake]. Death split modelled in
     * {@code SpecialMobRules}.
     */
    MOLTEN_ZOMBIE("molten_zombie", "Molten Zombie", 120.0, 3.0, 0.25, false),
    /**
     * Rainbow Giant (GIANT spawn class, R54–100; dedicated kind from R54 in
     * aa.yml after the 2026-12-20 spec fix: R54/R55/R58 were wrongly
     * {@code giant_diamond}). Rainbow-dyed leather armour (3/4 set: chest +
     * leggings + boots, recoloured every 2 ticks) + sword. Base health is
     * per-round (R54 650; R65–80 700; R85–90 750; R95 700; R100 750, see
     * {@link ZombieRoundStats#maxHealth(ZombieKind, int)}; 650 is the R54
     * default), defence points 7 (flat 1.8 rule → 28%). Attack Power 50.0 with
     * Weakness 8 (effective melee 18.0, see
     * {@link ZombieRoundStats#effectiveAttackDamage(ZombieKind)}).
     *
     * <p>Weapon (2026-12-20 spec, applied at spawn by
     * {@link ZombieRoundStats#mainHandForRound(ZombieKind, int, int, int)}):
     * golden sword by default; diamond sword for R85's last Giant (30 s),
     * R95's last two Giants (26 s, 30 s) and every R90 / R100 Rainbow Giant.
     * Movement speed (2026-12-22): the runtime uses the Giant's own vanilla
     * base 0.5 (the enum default) and does NOT inherit the zombie staircase
     * ({@link ZombieRoundStats#movementSpeed} rows for Giants are legacy table
     * values only and are not applied at spawn). Included in
     * {@code ZombieManager.isGiantKind} so it uses the Giant street points and
     * the 9 s Giant warning.</p>
     */
    RAINBOW_GIANT("rainbow_giant", "Rainbow Giant", 650.0, 50.0, 0.5, false),
    /**
     * Da Bomb / Boom (WINDOW spawn class, R66-98). Wiki: a baby zombie with a
     * black bomb on its head that explodes on death; appearance da_bomb =
     * baby zombie + Bob-Omb player head. xAlign: R66 50 / R86 75 / R96 100 HP,
     * attack 3.0; 2026-12-22 user: its movement speed is Earthworm's slower
     * base speed (with the same baby-zombie modifier), replacing the old
     * 0.45/0.495 values. The death explosion is
     * modelled in {@code SpecialMobRules}.
     */
    DA_BOMB("da_bomb", "Da Bomb", 50.0, 3.0, 0.31, false),
    /**
     * Guardian Zombie (WINDOW spawn class, R89/99; replaces Eye Hunter in the
     * X9b variant). Wiki: the second most dangerous zombie, periodically fires
     * laser beams; R89+ is "even more dangerous" than Dead End's. Appearance
     * guardian_zombie = Guardian player head on a zombie. xAlign: R89 100 /
     * R99 120 HP, attack 3.0; speed 0.25 is [remake]. The laser attack is
     * modelled in {@code SpecialMobRules}.
     */
    GUARDIAN_ZOMBIE("guardian_zombie", "Guardian Zombie", 100.0, 3.0, 0.25, true),
    /**
     * World Ender (BOSS spawn class, R101 only: 1 at 5 s). NamuWiki
     * cross-check: 500 HP, 20 armour, spawns on the midfield red carpet and
     * wipes the whole team with lightning after 5 seconds unless killed.
     * Appearance world_ender = wither skeleton + enchanted diamond armour +
     * diamond sword. HP 500 is archived; xAlign attack 2.0; task-51 movement
     * speed is 0.25 (the enum default and table value). Task-51 also makes the
     * boss stationary: AI, awareness, target, navigation, window breaking and
     * knockback are disabled/handled in {@code ZombieManager}, while hit-taking,
     * armour, HP and the 5 s wipe / R102 transition are unchanged.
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
    WORLD_ENDER("world_ender", "World Ender", 1000.0, 2.0, 0.25, true),
    /**
     * Summoned small variant of Worm Zombie (not in the round tables): when a
     * {@link #WORM_ZOMBIE} dies it turns into this baby zombie with the
     * Sandworm head (appearance id "earthworm"). xAlign: R64 25 / R84 35 /
     * R94 50 HP, attack 3.0.
     *
     * <p><b>Movement speed (user 2026-12-21 exact speed table + CSV).</b> The
     * live spawn speed is the per-round <b>Baby Worm base speed</b> from
     * {@link ZombieRoundStats#movementSpeed(ZombieKind, int, int, int)}:
     * 0.28 (R5-37) / 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+). The body is a
     * baby Zombie, so the vanilla +50% baby modifier applies and the final
     * attribute is 0.42 / 0.435 / 0.45 / 0.465 (CSV Final_Movement_Speed). The
     * {@code 0.465} field value
     * below is now only the no-round-context fallback default; real spawns go
     * through {@link ZombieRoundStats#movementSpeed(ZombieKind, int, int, int)}.</p>
     */
    EARTHWORM("earthworm", "Earthworm", 8.0, 3.0, 0.465, false),
    /**
     * Bad Blood Herobrine reimagined as the RIP R135 Abyssal Final Boss (non-stationary,
     * active pursuit, escalating speed, shadow teleport, minion summons, 75%/50%/25% lightning,
     * P2 shadow anchors, and P3 shadow clone).
     */
    HEROBRINE("herobrine", "Herobrine", 1800.0, 22.0, 0.30, true),
    /** Fast diamond-sword minion summoned by Herobrine (and R104 vanguard). */
    HEROBRINE_MINION("herobrine_minion", "Herobrine's Minion", 140.0, 14.0, 0.37, false),
    /** Invisible zombie summoned by Herobrine (and R104 vanguard). */
    INVISIBLE_ZOMBIE("invisible_zombie", "Invisible Zombie", 90.0, 11.0, 0.36, false);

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
