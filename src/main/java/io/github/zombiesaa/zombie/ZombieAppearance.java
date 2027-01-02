package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.platform.SpecialHead;

import org.bukkit.Color;
import org.bukkit.Material;
import io.github.zombiesaa.compat.CubeMobCompat;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Appearance ("skin") of one Alien Arcadium zombie kind, transcribed from
 * {@code docs/AA僵尸实体与头颅方案表.md} (2026-12-19): vanilla entity body +
 * optional player-head texture ({@link ZombieHead}) + armor / hand items, as
 * the original game does it (no resource pack).
 *
 * <p>Rounds 1-105 spawn every round {@link ZombieKind} (all except the
 * EARTHWORM death-summon; see {@code 02_数值表/AA全回合刷怪表.json} +
 * zombiesutils 2.7.1 wave data), and every {@code ZombieKind.id()} resolves
 * through {@link #of(ZombieKind)} to a non-null entry registered here (by
 * direct id or alias): the 18 R1-R30 kinds, the R31-R60 additions
 * {@code the_old_one} (aliases old_one / o1), {@code mega_magma},
 * {@code mini_space_blaster}, {@code charged_creeper}, the R61-R105 additions
 * {@code zombie_wolf}, {@code blaze}, {@code fire_lord}, {@code molten_zombie},
 * {@code rainbow_giant}, {@code da_bomb}, {@code guardian_zombie},
 * {@code world_ender}, plus the {@code earthworm} summon. The wider entries
 * that were reserved for future rounds ({@code rainbow_giant}, {@code blaze},
 * {@code world_ender}, ...) are now enabled as dedicated kinds. Unknown ids
 * fall back to a plain zombie body.</p>
 *
 * <p>2026-12-19 15:04 head update: all 13 named zombie-type monsters now have
 * a player head from the table's §2 (12 head textures; The Old One and Rainbow
 * Zombie share Sheldon J. Plankton). Da Bomb wears Bob-Omb (no TNT fallback),
 * Molten Zombie Fire Golem, Fire Lord Surtur (still holding its blaze rod),
 * Rainbow Zombie Plankton (still holding its golden shovel) and The Old One
 * Plankton (still holding its diamond sword).</p>
 *
 * <p>2026-12-20 16:0x appearance completion (xAlign feedback): The Old One
 * wears green-dyed leather chest/legs/boots (Plankton head stays in the helmet
 * slot, so no helmet); Clown wears fixed leather armour in the Scary Clown
 * skin's own outfit colours (teal chest, purple leggings, dark-grey boots, no
 * helmet); Mini Space Blaster wears iron chest/legs/boots (Space Core head,
 * baby body and IRON_HORSE_ARMOR gun unchanged).</p>
 *
 * <p>2026-12-24 user: the Clown holds the supplied "Coffee TNT" player head
 * ({@link SpecialHead#COFFEE_TNT}) in its main hand; the same head is the item
 * its juggling throw spawns (see {@code ZombieRangedService.throwClownBall}).</p>
 */
public final class ZombieAppearance {
    private static final Map<String, ZombieAppearance> BY_ID = new LinkedHashMap<>();
    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    private final String id;
    private final String displayName;
    private final EntityType entityType;
    private final boolean baby;
    private final ZombieHead head;
    private final Material helmet;
    private final Material chestplate;
    private final Material leggings;
    private final Material boots;
    private final Material mainHand;
    /** Special textured head held in the main hand (Clown → Coffee TNT), or null. */
    private final SpecialHead mainHandHead;
    private final Material offHand;
    private final boolean charged;
    private final boolean angry;
    private final boolean invisible;
    private final boolean enchantedGear;
    /** DYE_AURORA animation flag (rainbow leather armour: recoloured every 2 ticks). */
    private final boolean rainbowArmor;
    /** Static leather dye RGB (-1 = untinted). Ignored when rainbowArmor is true. */
    private final int leatherColor;
    /** Optional per-slot leather dye overrides (-1 = inherit {@link #leatherColor}). */
    private final int leatherLeggingsColor;
    private final int leatherBootsColor;
    private final int slimeSize;
    private final String note;

    private ZombieAppearance(final Builder b) {
        this.id = b.id;
        this.displayName = b.displayName;
        this.entityType = b.entityType;
        this.baby = b.baby;
        this.head = b.head;
        this.helmet = b.helmet;
        this.chestplate = b.chestplate;
        this.leggings = b.leggings;
        this.boots = b.boots;
        this.mainHand = b.mainHand;
        this.mainHandHead = b.mainHandHead;
        this.offHand = b.offHand;
        this.charged = b.charged;
        this.angry = b.angry;
        this.invisible = b.invisible;
        this.enchantedGear = b.enchantedGear;
        this.rainbowArmor = b.rainbowArmor;
        this.leatherColor = b.leatherColor;
        this.leatherLeggingsColor = b.leatherLeggingsColor;
        this.leatherBootsColor = b.leatherBootsColor;
        this.slimeSize = b.slimeSize;
        this.note = b.note;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public EntityType entityType() {
        return entityType;
    }

    public boolean baby() {
        return baby;
    }

    /** Slime / Magma Cube body size for the cube kinds (0 for non-cube kinds / no override). */
    public int slimeSize() {
        return slimeSize;
    }

    /** True when the leather armour pieces cycle the DYE_AURORA rainbow colours (every 2 ticks). */
    public boolean rainbowArmor() {
        return rainbowArmor;
    }

    /** True when the gear uses the custom enchantment glint override. */
    public boolean enchantedGear() {
        return enchantedGear;
    }

    /** Static leather dye RGB (-1 when none); ignored for rainbowArmor kinds. */
    public int leatherColor() {
        return leatherColor;
    }

    /** Effective leather leggings dye RGB (-1 when none): per-slot override, else {@link #leatherColor}. */
    public int leatherLeggingsColor() {
        return leatherLeggingsColor >= 0 ? leatherLeggingsColor : leatherColor;
    }

    /** Effective leather boots dye RGB (-1 when none): per-slot override, else {@link #leatherColor}. */
    public int leatherBootsColor() {
        return leatherBootsColor >= 0 ? leatherBootsColor : leatherColor;
    }

    /** Player-head texture worn in the helmet slot, or null. */
    public ZombieHead head() {
        return head;
    }

    /** Plain helmet material (null when the kind uses a player head or no helmet). */
    public Material helmetMaterial() {
        return helmet;
    }

    /** Configured chestplate material, or null. */
    public Material chestplate() {
        return chestplate;
    }

    /** Configured leggings material, or null. */
    public Material leggings() {
        return leggings;
    }

    /** Configured boots material, or null. */
    public Material boots() {
        return boots;
    }

    /** Main-hand item material (PLAYER_HEAD when {@link #mainHandHead()} is set), or null. */
    public Material mainHand() {
        if (mainHandHead != null) {
            return Material.PLAYER_HEAD;
        }
        return mainHand;
    }

    /** Special textured head held in the main hand (Clown → Coffee TNT), or null. */
    public SpecialHead mainHandHead() {
        return mainHandHead;
    }

    public boolean charged() {
        return charged;
    }

    public boolean angry() {
        return angry;
    }

    public String note() {
        return note;
    }

    // ------------------------------------------------------------------
    // Registry
    // ------------------------------------------------------------------

    private static ZombieAppearance register(final ZombieAppearance a, final String... aliases) {
        BY_ID.put(a.id, a);
        for (final String alias : aliases) {
            ALIASES.put(alias, a.id);
        }
        return a;
    }

    static {
        // --- head-skin zombies (table §2) ---
        register(new Builder("alien", "Alien", EntityType.ZOMBIE)
                .head(ZombieHead.GREEN_ALIEN_PLUSHIE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x4FA33A)
                .mainHand(Material.WOODEN_AXE)
                .note("§2 Green Alien Plushie head + 3/4 green leather armour (tofix3); weapon by round: wood axe → R8 stone axe → R9 iron axe (ZombieRoundStats)").build(),
                "zombie", "zombie_alien", "normal_zombie");
        register(new Builder("eye_hunter", "Eye Hunter", EntityType.SKELETON)
                .head(ZombieHead.EYE_OF_ENDER)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x161616)
                .mainHand(Material.BOW)
                .note("§2 Eye of Ender head + 3/4 pure-black leather armour + bow (tofix3)").build(),
                "eye_hunter_zombie");
        register(new Builder("pig_zombie", "Pig Zombie", EntityType.ZOMBIFIED_PIGLIN)
                .head(ZombieHead.EYE)
                .chestplate(Material.GOLDEN_CHESTPLATE).leggings(Material.GOLDEN_LEGGINGS)
                .boots(Material.GOLDEN_BOOTS).mainHand(Material.GOLDEN_SWORD)
                .note("§2/§tofix3 Pig Zombie = Zombified Piglin base (NOT a Zombie) + Eye head + 3/4 gold armour + golden sword").build());
        register(new Builder("worm_zombie", "Worm Zombie", EntityType.ZOMBIE)
                .head(ZombieHead.SANDWORM)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x8C3F58)
                .note("§2 Sandworm head + 3/4 dark-pink leather armour (tofix3); death → Earthworm").build(),
                "worm", "earthworm_zombie");
        register(new Builder("earthworm", "Earthworm", EntityType.ZOMBIE)
                .baby(true).head(ZombieHead.SANDWORM)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x8C3F58)
                .note("§4 summoned earthworm = baby zombie with Sandworm head + Worm Zombie's 3/4 dark-pink leather armour (0x8C3F58); 2026-12-24 user: earthworm naked is a bug").build(),
                "earthworm_summon");
        register(new Builder("space_grunt", "Space Grunt", EntityType.ZOMBIE)
                .head(ZombieHead.ASTRONAUT_HELMET)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xF2F2F2)
                .mainHand(Material.STONE_SWORD)
                .note("§2 Astronaut Helmet head + 3/4 white leather armour; sword by round: stone → R18 iron → R29 diamond (ZombieRoundStats)").build(),
                "space_crew");
        register(new Builder("space_blaster", "Space Blaster", EntityType.ZOMBIE)
                .head(ZombieHead.SPACE_CORE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xF2F2F2)
                .mainHand(Material.IRON_HORSE_ARMOR)
                .note("§2/§4 Space Core head + 3/4 white leather armour (2026-12-23 combined feedback); "
                        + "holds IRON_HORSE_ARMOR as gun. Do not confuse with Mini Space Blaster's 3/4 iron set.")
                .build());
        register(new Builder("mini_space_blaster", "Mini Space Blaster", EntityType.ZOMBIE)
                .baby(true).head(ZombieHead.SPACE_CORE).mainHand(Material.IRON_HORSE_ARMOR)
                .chestplate(Material.IRON_CHESTPLATE).leggings(Material.IRON_LEGGINGS)
                .boots(Material.IRON_BOOTS)
                .note("§4 baby Space Blaster: Space Core head + iron chest/legs/boots (no helmet) + IRON_HORSE_ARMOR gun").build(),
                "mini_space_blaster_zombie");
        register(new Builder("clown", "Clown", EntityType.ZOMBIE)
                .head(ZombieHead.SCARY_CLOWN)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS)
                // Fixed outfit colours taken from the Scary Clown skin texture
                // (heads/clown_scary_clown.png): torso/sleeves teal #00AFAF,
                // trousers purple #463AA5, shoes dark grey #3F3F3F.
                // [remake] exact original dye colours pending xAlign confirmation.
                .leatherColors(0x00AFAF, 0x463AA5, 0x3F3F3F)
                // 2026-12-24 user: Clown holds the supplied "Coffee TNT" player
                // head; its juggling throw uses the same head item.
                .mainHandHead(SpecialHead.COFFEE_TNT)
                .note("§2 Clown = Scary Clown head + fixed dyed leather armour matching the Scary Clown skin's outfit: teal (#00AFAF) chest, purple (#463AA5) leggings, dark-grey (#3F3F3F) boots, no helmet [remake colours pending confirmation]; holds the Coffee TNT player head (same head as the thrown item, 2026-12-24 user)").build());
        register(new Builder("guardian_zombie", "Guardian Zombie", EntityType.ZOMBIE)
                .head(ZombieHead.GUARDIAN)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x00AFAF)
                .note("§4 Guardian head + 3/4 teal leather armour (#00AFAF, matching Clown chestplate); laser attack stays").build(),
                "guardian");

        // --- vanilla mobs (table §3) ---
        register(new Builder("chagluglu", "Chagluglu", EntityType.SQUID)
                .note("§3 squid floating at ~2m").build(), "chgluglu");
        register(new Builder("ghast", "Ghast", EntityType.GHAST)
                .note("§3 ghast: vanilla Dinnerbone name-tag flip (hidden name), fixed pose, no AI").build());
        register(new Builder("iron_golem", "Iron Golem", EntityType.IRON_GOLEM)
                .note("§3 vanilla iron golem").build());
        register(new Builder("charged_creeper", "Charged Creeper", EntityType.CREEPER)
                .charged(true)
                .note("§3 creeper, powered/charged").build());
        register(new Builder("zombie_wolf", "Zombie Wolf", EntityType.WOLF)
                .angry(true)
                .note("§3 wolf, angry").build());
        register(new Builder("blaze", "Blaze", EntityType.BLAZE)
                .note("§3 vanilla blaze").build());
        register(new Builder("world_ender", "World Ender", EntityType.WITHER_SKELETON)
                .enchantedGear(true)
                .helmet(Material.DIAMOND_HELMET).chestplate(Material.DIAMOND_CHESTPLATE)
                .leggings(Material.DIAMOND_LEGGINGS).boots(Material.DIAMOND_BOOTS)
                .mainHand(Material.DIAMOND_SWORD)
                .note("§3 wither skeleton + enchanted diamond armor + diamond sword (R101 boss)").build());
        register(new Builder("herobrine", "Herobrine", EntityType.ZOMBIE)
                .head(ZombieHead.HEROBRINE)
                .enchantedGear(true)
                .chestplate(Material.DIAMOND_CHESTPLATE)
                .leggings(Material.DIAMOND_LEGGINGS)
                .boots(Material.DIAMOND_BOOTS)
                .mainHand(Material.DIAMOND_SWORD)
                .note("RIP R135 Final Boss: Herobrine head (#319) + enchanted diamond armor + diamond sword").build());
        register(new Builder("herobrine_minion", "Herobrine's Minion", EntityType.ZOMBIE)
                .head(ZombieHead.HEROBRINE)
                .chestplate(Material.LEATHER_CHESTPLATE)
                .leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS)
                .leatherColor(0x1B1B2F)
                .enchantedGear(true)
                .mainHand(Material.DIAMOND_SWORD)
                .note("Herobrine's fast diamond-sword minion").build());
        register(new Builder("invisible_zombie", "Invisible Zombie", EntityType.ZOMBIE)
                .invisible(true)
                .mainHand(Material.IRON_SWORD)
                .note("Invisible zombie summoned by Herobrine (iron sword visible cue)").build());
        register(new Builder("blob", "Slime Blob", EntityType.SLIME)
                .slimeSize(9).note("§3 slime (normal blob) — full NBT Size 9 per 2026-12-20 capture (Slime size itself [remake])").build(), "slime_blob", "slime");
        register(new Builder("mega_blob", "Mega Blob", EntityType.SLIME)
                .slimeSize(23).note("§3 very large slime — 7-stage split stage 1 (NBT Size 23, 12.24 blocks)").build(), "mega_slime");
        register(new Builder("magma_blob", "Magma Blob", EntityType.MAGMA_CUBE)
                .slimeSize(9).note("§3 magma cube — captured NBT Size 9, max_health 206.0/140.0, movement_speed 0.30 (2026-12-20 00:54:42)").build());
        register(new Builder("mega_magma", "Mega Magma", EntityType.MAGMA_CUBE)
                .slimeSize(23).note("§3 very large magma cube — 7-stage split stage 1 (NBT Size 23, 90 armour)").build());

        // --- vanilla zombie + helmet/hand items (table §4) ---
        register(new Builder("da_bomb", "Da Bomb", EntityType.ZOMBIE)
                .baby(true).head(ZombieHead.BOB_OMB)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x000000)
                .note("§2/§4 baby zombie wearing the Bob-Omb head + 3/4 jet-black leather armour (2026-12-22 user)").build(),
                "boom", "dabomb", "da_bomb_zombie");
        register(new Builder("fire_lord", "Fire Lord", EntityType.ZOMBIE)
                .head(ZombieHead.SURTUR)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xFF8C00)
                .enchantedGear(true)
                .mainHand(Material.BLAZE_ROD)
                .note("§2/§4 Surtur head + 3/4 orange enchanted leather armour + enchanted blaze rod (enchantment_glint_override=true via enchantedGear; 2026-12-22 user)").build());
        register(new Builder("rainbow_zombie", "Rainbow Zombie", EntityType.ZOMBIE)
                .head(ZombieHead.SHELDON_J_PLANKTON)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).rainbowArmor(true)
                .mainHand(Material.GOLDEN_SHOVEL)
                .note("§2/§4 Sheldon J. Plankton head + 3/4 rainbow leather armour (DYE_AURORA, 2 ticks/frame) + GOLDEN_SHOVEL (rainbow rifle)").build());
        register(new Builder("giant", "Giant", EntityType.GIANT)
                .chestplate(Material.GOLDEN_CHESTPLATE).leggings(Material.GOLDEN_LEGGINGS)
                .boots(Material.GOLDEN_BOOTS)
                .note("§4 giant: gold armour stage (rounds 15/20) — chest+legs+boots, NO helmet, empty-handed; HP 105 / defence 9 (ZombieRoundStats)").build(),
                "giant_gold", "giant_zombie");
        register(new Builder("giant_iron", "Giant (Iron)", EntityType.GIANT)
                .helmet(Material.IRON_HELMET)
                .chestplate(Material.IRON_CHESTPLATE).leggings(Material.IRON_LEGGINGS)
                .boots(Material.IRON_BOOTS)
                .note("§4 iron-armour giant stage (rounds 22/24): FULL iron set (helmet+chest+legs+boots), empty-handed; HP 130 / defence 15 (ZombieRoundStats)").build());
        register(new Builder("giant_diamond", "Giant (Diamond)", EntityType.GIANT)
                .helmet(Material.DIAMOND_HELMET)
                .chestplate(Material.DIAMOND_CHESTPLATE).leggings(Material.DIAMOND_LEGGINGS)
                .boots(Material.DIAMOND_BOOTS)
                .note("§4 diamond-armour giant stage (rounds 30–53): FULL diamond set (helmet+chest+legs+boots), empty-handed; HP per round 170/210/260/400/420 / defence 20 (ZombieRoundStats)").build());
        register(new Builder("rainbow_giant", "Rainbow Giant", EntityType.GIANT)
                .helmet(Material.LEATHER_HELMET)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).rainbowArmor(true)
                .mainHand(Material.GOLDEN_SWORD)
                .note("§tofix3 Rainbow Giant (R54–100): full 4-piece rainbow leather armour incl. color-changing leather hat (DYE_AURORA, 2 ticks/frame) + golden sword default; diamond sword by round+wave at spawn (R85 last, R95 last two, all R90/R100 — ZombieRoundStats); HP 650/700/750, defence 7").build());
        register(new Builder("molten_zombie", "Molten Zombie", EntityType.ZOMBIE)
                .head(ZombieHead.FIRE_GOLEM)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).mainHand(Material.GOLDEN_SWORD)
                .note("§2/§4 Fire Golem head + leather armor + golden sword (like DE magma zombies)").build());
        register(new Builder("the_old_one", "The Old One", EntityType.ZOMBIE)
                .baby(true).head(ZombieHead.SHELDON_J_PLANKTON)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x3F7F3F)
                .mainHand(Material.DIAMOND_SWORD)
                .note("§2/§4 baby zombie with Sheldon J. Plankton head + green-dyed leather chest/legs/boots (#3F7F3F, no helmet) + diamond sword (default form for rounds other than R102-105); R102-105 paper Old One override: 900 HP, attack 1.0, main hand PAPER — applied at spawn by ZombieManager via EndgameRules, head/armour stay the same)").build(),
                "old_one", "o1");
        register(new Builder("sentinel", "Sentinel", EntityType.ZOMBIE)
                .invisible(true).head(ZombieHead.SENTINEL)
                .note("§2/§六 invisible zombie body + Sentinel head (tofix 16:0x hash e17a5582...) — only the head is visible").build());

        // --- P7 R7-02: Dead End profile appearances (string ids, mapped from
        // existing ZombieKind slots via maps/deadend.yml zombie-skins; they do
        // NOT add ZombieKind or ZombieHead enum constants). Every armoured
        // adult has a complete chest+legs+boots set; the one baby profile
        // (de_lil_bombie) wears TNT helmet + 3/4 dark leather body armour.
        register(new Builder("de_zombie", "Zombie (DE)", EntityType.ZOMBIE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).mainHand(Material.WOODEN_AXE)
                .note("DE Zombie (Fandom Dead End §1.1): no helmet; base leather body set [remake simplification of the round-boots->chain->iron progression] + wood axe (wood->stone R8->iron R9 via ZombieOverridePolicy.profileMainHand). HP/speed/attack come from deadend.yml zombie-stats ([remake] regular-mob numbers)").build());
        register(new Builder("de_pig_zombie", "Pig Zombie (DE)", EntityType.ZOMBIFIED_PIGLIN)
                .chestplate(Material.GOLDEN_CHESTPLATE).leggings(Material.GOLDEN_LEGGINGS)
                .boots(Material.GOLDEN_BOOTS).mainHand(Material.GOLDEN_SWORD)
                .note("DE Pig Zombie (Fandom): Zombified Piglin body, full gold chest/legs/boots WITHOUT helmet (AA pig_zombie's Eye head omitted), golden sword; fire-immune & angry via the pig_zombie slot").build());
        register(new Builder("de_zombie_wolf", "Zombie Wolf (DE)", EntityType.WOLF)
                .angry(true)
                .note("DE Zombie Wolf (Fandom): angry wolf body; higher HP than vanilla but weaker than others ([remake] stats via deadend.yml zombie-stats)").build());
        register(new Builder("de_lil_bombie", "Li'l Bombie (DE)", EntityType.ZOMBIE)
                .baby(true).helmet(Material.TNT)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x1A1A1A)
                .note("DE Li'l Bombie (Fandom): baby zombie with a TNT block on its head + 3/4 dark leather body armour (dressed per 2026-12-24 baby-outfit rule); explodes on death via DeadEndMobService").build(),
                "de_lilbombie");
        register(new Builder("de_empowered_zombie", "Empowered Zombie (DE)", EntityType.ZOMBIE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xD92B4A)
                .mainHand(Material.DIAMOND_AXE)
                .note("DE Empowered Zombie (Fandom): red-pink leather armour (#D92B4A, no helmet so head smoke particles are visible), diamond axe -> diamond sword at R20 [remake round switch] via profileMainHand; smoke emitted by DeadEndMobService").build());
        register(new Builder("de_fire_zombie", "Fire Zombie (DE)", EntityType.ZOMBIE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xFF8C00).enchantedGear(true)
                .mainHand(Material.BLAZE_ROD)
                .note("DE Fire Zombie (Fandom/DE_BB_PR): orange leather 3/4 armour, enchanted blaze rod (sourced); melee ignites for ~4 s = 80 ticks (sourced). NO Fire Lord aura (slot is space_grunt)").build());
        register(new Builder("de_magma_zombie", "Magma Zombie (DE)", EntityType.ZOMBIE)
                .helmet(Material.MAGMA_BLOCK)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColors(0xE69A1B, 0xD88B14, 0xC77A10)
                .mainHand(Material.GOLDEN_SWORD)
                .note("DE Magma Cube Zombie (Fandom): magma block on head + orange-yellow leather 3/4 + golden sword; death spawns 3 magma cubes HP<6 unless killed within window zone (DeadEndMobService)").build());
        register(new Builder("de_blaze", "Blaze (DE)", EntityType.BLAZE)
                .note("DE Blaze (Fandom/DE_BB_PR): vanilla Blaze body, stationary via zombie-stats speed=0 (sourced '不移动'), HP 40/48/55 per EZ/NORMAL/RIP via difficulty-scoped zombie-stats (sourced)").build());
        register(new Builder("de_guardian_zombie", "Guardian Zombie (DE)", EntityType.ZOMBIE)
                .head(ZombieHead.GUARDIAN)
                .note("DE Guardian Zombie (Fandom): Guardian head zombie firing Guardian-like laser beams (Driven by DeadEndMobService for DE profile tag)").build());
        register(new Builder("de_ender_zombie", "Ender Zombie (DE)", EntityType.ZOMBIE)
                .helmet(Material.ENDER_EYE)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColors(0x2A1642, 0x1E1030, 0x160B24)
                .mainHand(Material.ENDER_PEARL)
                .note("DE Ender Zombie (Fandom): purple-black leather 3/4 + End-of-Eye item placeholder (no Enderman head in ZombieHead); faster than sprinting players via zombie-stats speed override, knockback immune (slot + KNOCKBACK_RESISTANCE=1), death spawns endermites").build());
        register(new Builder("de_skelefish", "Skelefish (DE)", EntityType.SKELETON)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColors(0xE8E8E8, 0xBFBFBF, 0x9E9E9E)
                .mainHand(Material.BOW)
                .note("DE Skelefish/Skeleton bow archer (Fandom): skeleton body holding a bow with gray-white 3/4 leather armour; vanilla skeleton head placeholder (source says Vex-like head, no Vex head asset)").build());
        register(new Builder("de_bombie", "Bombie (DE Boss)", EntityType.ZOMBIE)
                .helmet(Material.TNT)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0x3A0A0A)
                .note("DE Boss Bombie (Fandom/DE_BB_PR): TNT block head + dark-red 3/4 body armour; HP 240/550/750 (sourced) via difficulty-scoped zombie-stats; periodic blast + 5 s Lil' Bombie summon + knockback immune via DeadEndMobService").build());
        register(new Builder("de_inferno", "Inferno (DE Boss)", EntityType.ZOMBIE)
                .head(ZombieHead.FIRE_GOLEM)
                .chestplate(Material.LEATHER_CHESTPLATE).leggings(Material.LEATHER_LEGGINGS)
                .boots(Material.LEATHER_BOOTS).leatherColor(0xFF6A00).enchantedGear(true)
                .mainHand(Material.BLAZE_ROD)
                .note("DE Boss Inferno (Fandom/DE_BB_PR): fire-monster head (Fire Golem head used as closest available placeholder for Blaze-head zombie) + orange enchanted 3/4 leather + blaze rod; HP 330/550/750 (sourced); up to 5 fireballs + fire trail + knockback immune via DeadEndMobService").build());
        register(new Builder("de_broodmother", "Broodmother (DE Boss)", EntityType.ZOMBIE)
                .helmet(Material.GOLDEN_HELMET)
                .chestplate(Material.GOLDEN_CHESTPLATE).leggings(Material.GOLDEN_LEGGINGS)
                .boots(Material.GOLDEN_BOOTS)
                .note("DE Boss Broodmother (DE_BB_PR §1.5): full gold armour in all difficulties ('全难度穿金甲') — golden helmet as placeholder head (Broodmother head is still '待选' in docs/Hypixel_NPC头颅清单_跨地图.md); HP 520/550/750 (sourced); simultaneous Guardian-style lasers via DeadEndMobService").build());
    }

    /** Normalises an id: lower-case, spaces/dashes to underscores. */
    public static String normalise(final String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
    }

    /** Appearance by id or alias, or null when unknown. */
    public static ZombieAppearance byId(final String raw) {
        final String id = normalise(raw);
        if (id == null) {
            return null;
        }
        final ZombieAppearance direct = BY_ID.get(id);
        if (direct != null) {
            return direct;
        }
        final String canonical = ALIASES.get(id);
        return canonical == null ? null : BY_ID.get(canonical);
    }

    /** Appearance for a spawnable kind (all 18 kinds are configured), or null when unconfigured. */
    public static ZombieAppearance of(final ZombieKind kind) {
        return kind == null ? null : byId(kind.id());
    }

    public static Map<String, ZombieAppearance> all() {
        return Collections.unmodifiableMap(BY_ID);
    }

    // ------------------------------------------------------------------
    // Applying the appearance to a freshly spawned entity
    // ------------------------------------------------------------------

    /**
     * Applies body-shape traits (baby/charged/angry/invisible/slime size).
     * Entity type itself is chosen before spawning via {@link #entityType()}.
     */
    public void applyBody(final LivingEntity living) {
        if (living instanceof Zombie zombie) {
            if (baby) {
                zombie.setBaby();
            } else {
                zombie.setAdult();
            }
            zombie.setShouldBurnInDay(false);
        }
        if (living instanceof org.bukkit.entity.AbstractSkeleton skeleton) {
            skeleton.setShouldBurnInDay(false);
        }
        if (living instanceof Creeper creeper && charged) {
            creeper.setPowered(true);
        }
        if (living instanceof Wolf wolf && angry) {
            wolf.setAngry(true);
        }
        // Paper 26.2+: Slime and MagmaCube are siblings (both extend
        // AbstractCubeMob); MagmaCube is NOT a Slime. 26.1.x only has the
        // Slime -> MagmaCube hierarchy. CubeMobCompat covers both so
        // magma_blob really gets its full Size 9 (and split children their
        // explicit override size from CubeSplitRules).
        if (CubeMobCompat.isCube(living) && slimeSize > 0) {
            // Appearance entries keep the captured NBT Size. The cube setSize
            // expects the internal size (NBT Size + 1, minimum 1), so NBT 23
            // (mega) is API 24.
            CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(slimeSize));
        }
        if (invisible) {
            living.setInvisible(true);
        }
    }

    /**
     * Applies the complete spawn-time appearance: body shape, the vanilla-spawn
     * sanitizer and the cleared + rewritten equipment loadout, in that order.
     *
     * <p>Must be called from Paper's spawn callback, i.e. <b>before</b> the
     * entity is added to the world/tracking - see
     * {@link VanillaMobVariants#spawnUnrandomized(org.bukkit.World, org.bukkit.Location, org.bukkit.entity.EntityType, java.util.function.Consumer)}.
     * Paper 26.2 runs that callback before {@code addEntityToWorld}, so the
     * entity's initial pairing bundle (add entity + non-default synched data
     * incl. the baby flag + attributes + equipment) is built from this state:
     * a baby kind is tracked as baby + dressed from the very first packet
     * instead of entering tracking as an adult with empty hands and being
     * "fixed up" by later sync rounds (the baby flag travels via
     * {@code ServerEntity.sendDirtyEntityData()}, equipment only through
     * {@code LivingEntity.tick() -> detectEquipmentUpdates()} on a later tick,
     * because slot writes do not broadcast by themselves).</p>
     */
    public void applySpawnState(final LivingEntity living) {
        if (living == null) {
            return;
        }
        // Deliberate order: age first (baby kinds), then the vanilla-spawn
        // sanitizer, then the equipment loadout (body pieces, head last).
        applyBody(living);
        VanillaMobVariants.sanitize(living);
        final EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return;
        }
        equipment.clear();
        for (final EquipmentSlot slot : EquipmentSlot.values()) {
            equipment.setDropChance(slot, 0.0f);
        }
        applyEquipment(equipment);
    }

    /**
     * Fills the equipment slots with the table's loadout. The caller has
     * already cleared every slot and zeroed all drop chances.
     */
    public void applyEquipment(final EntityEquipment equipment) {
        if (equipment == null) {
            return;
        }
        // 2026-12-21 task-27 defensive fix: apply the three body pieces first
        // and the head / helmet slot LAST. The spawn path already clears and
        // rewrites every slot, but writing the head last also forces a final
        // equipment refresh on clients that cache the humanoid armour layer
        // by the head slot (the reported R102 symptom: Plankton head visible,
        // green leather body pieces missing). Silent overloads avoid an
        // equip-sound burst.
        if (chestplate != null) {
            equipment.setChestplate(armorItem(chestplate, enchantedGear, leatherColor), true);
        }
        if (leggings != null) {
            equipment.setLeggings(armorItem(leggings, enchantedGear, leatherLeggingsColor()), true);
        }
        if (boots != null) {
            equipment.setBoots(armorItem(boots, enchantedGear, leatherBootsColor()), true);
        }
        if (head != null) {
            equipment.setHelmet(head.createItem(), true);
        } else if (helmet != null) {
            equipment.setHelmet(armorItem(helmet, enchantedGear, leatherColor), true);
        }
        if (mainHandHead != null) {
            // 2026-12-24 user: the Clown's main-hand "weapon" is the Coffee TNT
            // player head (profile + non-italic custom_name "dummy").
            equipment.setItemInMainHand(mainHandHead.createItem(), true);
        } else if (mainHand != null) {
            equipment.setItemInMainHand(item(mainHand, enchantedGear), true);
        }
        if (offHand != null) {
            equipment.setItemInOffHand(item(offHand, enchantedGear), true);
        }
        // The caller clears every slot and zeroes drop chances before this
        // method. Re-zero afterwards as well: a Paper 26.2 slot write must not
        // leave the configured armour with a default drop chance.
        for (final EquipmentSlot slot : EquipmentSlot.values()) {
            equipment.setDropChance(slot, 0.0f);
        }
    }

    /**
     * Armour-piece item: a leather piece gets the kind's static leather dye
     * ({@link #leatherColor}, or the per-slot leggings/boots override for
     * two-tone outfits) when set and not animated. Rainbow-armour kinds
     * ({@link #rainbowArmor}) are left untinted here — the runtime's
     * DYE_AURORA tick recolours them every 2 ticks.
     */
    private ItemStack armorItem(final Material material, final boolean glint, final int dyeRgb) {
        final ItemStack stack = item(material, glint);
        if (!rainbowArmor && dyeRgb >= 0 && stack.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(dyeRgb));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack item(final Material material, final boolean glint) {
        final ItemStack stack = new ItemStack(material);
        if (glint && stack.getItemMeta() != null) {
            final ItemMeta meta = stack.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static final class Builder {
        private final String id;
        private final String displayName;
        private final EntityType entityType;
        private boolean baby;
        private ZombieHead head;
        private Material helmet;
        private Material chestplate;
        private Material leggings;
        private Material boots;
        private Material mainHand;
        private SpecialHead mainHandHead;
        private Material offHand;
        private boolean charged;
        private boolean angry;
        private boolean invisible;
        private boolean enchantedGear;
        private boolean rainbowArmor;
        private int leatherColor = -1;
        private int leatherLeggingsColor = -1;
        private int leatherBootsColor = -1;
        private int slimeSize;
        private String note = "";

        private Builder(final String id, final String displayName, final EntityType entityType) {
            this.id = id;
            this.displayName = displayName;
            this.entityType = entityType;
        }

        private Builder baby(final boolean v) { this.baby = v; return this; }
        private Builder head(final ZombieHead v) { this.head = v; return this; }
        private Builder helmet(final Material v) { this.helmet = v; return this; }
        private Builder chestplate(final Material v) { this.chestplate = v; return this; }
        private Builder leggings(final Material v) { this.leggings = v; return this; }
        private Builder boots(final Material v) { this.boots = v; return this; }
        private Builder mainHand(final Material v) { this.mainHand = v; return this; }
        private Builder mainHandHead(final SpecialHead v) { this.mainHandHead = v; return this; }
        private Builder offHand(final Material v) { this.offHand = v; return this; }
        private Builder charged(final boolean v) { this.charged = v; return this; }
        private Builder angry(final boolean v) { this.angry = v; return this; }
        private Builder invisible(final boolean v) { this.invisible = v; return this; }
        private Builder enchantedGear(final boolean v) { this.enchantedGear = v; return this; }
        private Builder rainbowArmor(final boolean v) { this.rainbowArmor = v; return this; }
        private Builder leatherColor(final int rgb) { this.leatherColor = rgb; return this; }
        /** Fixed two-tone outfit: chest / leggings / boots each get their own static leather dye. */
        private Builder leatherColors(final int chestRgb, final int leggingsRgb, final int bootsRgb) {
            this.leatherColor = chestRgb;
            this.leatherLeggingsColor = leggingsRgb;
            this.leatherBootsColor = bootsRgb;
            return this;
        }
        private Builder slimeSize(final int v) { this.slimeSize = v; return this; }
        private Builder note(final String v) { this.note = v; return this; }

        private ZombieAppearance build() {
            return new ZombieAppearance(this);
        }
    }
}
