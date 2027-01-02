package io.github.zombiesaa.zombie;
import io.github.zombiesaa.core.content.ZombieKind;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Pure Insta-Kill immunity rules (gap G-06, 2026-12-20).
 *
 * <p>Source: {@code 02_数值表/护甲Perk与怪物Boss表.md} line 66 — Insta-Kill
 * lasts 10 seconds and "一击秒杀普通僵尸；<b>对 Adam/Steve/Lily/Ellie/Clarence/
 * Ghast/Giants/Boss 无效</b>" (one-shots ordinary zombies; has no effect on
 * Adam/Steve/Lily/Ellie/Clarence [player characters, not ZombieKind], Ghast,
 * Giants or Bosses).</p>
 *
 * <p>Immune kinds:</p>
 * <ul>
 *   <li>the Ghast: {@link ZombieKind#GHAST};</li>
 *   <li>every Giant form: {@link ZombieKind#GIANT}, {@link ZombieKind#GIANT_IRON},
 *       {@link ZombieKind#GIANT_DIAMOND}, {@link ZombieKind#RAINBOW_GIANT};</li>
 *   <li>the Boss family: {@link ZombieKind#MEGA_BLOB}, {@link ZombieKind#MEGA_MAGMA}
 *       (the 7-stage cube kings) and {@link ZombieKind#WORLD_ENDER}.</li>
 * </ul>
 *
 * <p><b>[remake] kinds the source does not name:</b> {@code THE_OLD_ONE},
 * {@code MINI_SPACE_BLASTER}, {@code IRON_GOLEM}, {@code FIRE_LORD},
 * {@code BLAZE}, {@code MOLTEN_ZOMBIE}, {@code CHARGED_CREEPER},
 * {@code GUARDIAN_ZOMBIE}, {@code ZOMBIE_WOLF}, {@code DA_BOMB} and all other
 * unlisted kinds are treated as <b>ordinary</b> (NOT immune). The source only
 * exempts Ghast / Giants / Boss; The Old One and Mini Space Blaster are elite
 * mobs in the round tables rather than Bosses, and the original power-up
 * one-shots ordinary zombies regardless of their health. Only the kinds the
 * source explicitly names (plus the three Bosses named by the task) are
 * immune.</p>
 *
 * <p>Consumers: {@code RuntimeSupport.isInstaKillActiveFor} (which feeds
 * {@code withInstaKill}, the centralized Insta Kill +50 kill payout and every
 * weapon behavior's Insta-Kill hit-gold switch) and
 * {@code RuntimeSupport.awardWeaponHitGoldFor}. An immune target is never
 * boosted, never pays the Insta Kill per-kill reward, and keeps its normal
 * per-hit / critical hit gold while Insta Kill is active.</p>
 */
public final class InstaKillRules {
    /** Ghast / every Giant form / the Boss family: Insta-Kill has no effect. */
    private static final Set<ZombieKind> IMMUNE = Collections.unmodifiableSet(EnumSet.of(
            ZombieKind.GHAST,
            ZombieKind.GIANT,
            ZombieKind.GIANT_IRON,
            ZombieKind.GIANT_DIAMOND,
            ZombieKind.RAINBOW_GIANT,
            ZombieKind.MEGA_BLOB,
            ZombieKind.MEGA_MAGMA,
            ZombieKind.WORLD_ENDER,
            ZombieKind.HEROBRINE));

    private InstaKillRules() {
    }

    /**
     * Whether Insta-Kill must NOT one-shot {@code kind}: Ghast, any Giant form,
     * or a Boss (Mega Blob / Mega Magma / World Ender). {@code null} is not a
     * tracked kind and is not immune.
     */
    public static boolean isImmune(final ZombieKind kind) {
        return kind != null && IMMUNE.contains(kind);
    }

    /** Unmodifiable set of all immune kinds (8 kinds), for tests / diagnostics. */
    public static Set<ZombieKind> immuneKinds() {
        return IMMUNE;
    }

    /**
     * Whether an Insta-Kill-active hit on a tracked zombie of {@code kind}
     * still pays the normal per-hit weapon gold (and takes normal damage):
     * exactly the immune kinds. Convenience alias used by tests and the
     * weapon-side gating so both sides read the same rule.
     */
    public static boolean keepsNormalHitGoldUnderInstaKill(final ZombieKind kind) {
        return isImmune(kind);
    }
}
