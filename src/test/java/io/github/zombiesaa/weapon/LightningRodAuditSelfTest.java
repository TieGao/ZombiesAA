package io.github.zombiesaa.weapon;

import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.ZombieRoundStats;

/**
 * Read-only audit for the task-27 "invincible lightning king" report.
 *
 * <p>Confirms that the apparent survival of R60 The Old One / Mini Space
 * Blaster after three Lightning Rod casts is the expected arithmetic of the
 * authoritative 80-damage skill against the authoritative HP table, not an
 * immunity flag or a target-cap bug. No damage value is changed here.</p>
 */
public final class LightningRodAuditSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-9) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        // Authoritative capture (06_资料来源/2026-12-20_三份抓包数据整理归类.md:114)
        eq(80.0, RuntimeSupport.LIGHTNING_ROD_DAMAGE, "Lightning Rod single-hit damage = 80");
        eq(20_000L, SkillType.LIGHTNING_ROD.getCooldownMillis(), "Lightning Rod cooldown = 20 s");
        eq(50L, (long) RuntimeSupport.LIGHTNING_ROD_MAX_TARGETS, "Lightning Rod cap = 50 targets");

        // Neither elite is accidentally on the Insta-Kill immunity list.
        check(!InstaKillRules.isImmune(ZombieKind.THE_OLD_ONE),
                "The Old One is NOT Insta-Kill immune");
        check(!InstaKillRules.isImmune(ZombieKind.MINI_SPACE_BLASTER),
                "Mini Space Blaster is NOT Insta-Kill immune");
        eq(8L, (long) InstaKillRules.immuneKinds().size(),
                "immunity list stays Ghast / 4 Giants / 3 Bosses");

        // R60 HP from the same kind table the spawn path uses.
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MINI_SPACE_BLASTER, 60),
                "R60 Mini Space Blaster HP = 250");
        eq(250.0 + 400.0 * 20.0 / 24.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 60),
                "R60 The Old One HP interpolates R40 250 -> R64 650 (~583.33)");

        // Three casts = 240 nominal damage; both elites survive by design.
        final double threeCasts = 3.0 * RuntimeSupport.LIGHTNING_ROD_DAMAGE;
        eq(240.0, threeCasts, "three casts deliver 240 nominal damage");
        check(threeCasts < ZombieRoundStats.maxHealth(ZombieKind.MINI_SPACE_BLASTER, 60),
                "240 < 250: Mini Space Blaster survives three casts");
        check(threeCasts < ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 60),
                "240 < ~583: The Old One survives three casts");

        // Even four casts (t=0,20,40,60 s) cannot kill R60 The Old One.
        check(4.0 * RuntimeSupport.LIGHTNING_ROD_DAMAGE
                        < ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 60),
                "four casts (320) still do not kill R60 The Old One");

        System.out.println("LIGHTNING_ROD_AUDIT_SELFTEST_PASS=" + passed);
    }
}
