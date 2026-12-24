package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.DifficultyRules;
import io.github.zombiesaa.core.session.DifficultyRoundRules;

import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.zombie.FireballRules;

import java.util.List;

/**
 * Pure self-test for the 2026-12-23 combined difficulty rules: EZ round-table
 * compression, regeneration/Resistance tuning, RIP monster tuning and the
 * Knife 1.5 s axe-disable scale.
 */
public final class DifficultyRulesSelfTest {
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

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-6) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static GamePlayer player(final long id, final String name) {
        return new GamePlayer(new java.util.UUID(0L, id), name);
    }

    private static void testRoundCompression() {
        check(DifficultyRoundRules.compressesRounds("aa", GameDifficulty.EZ),
                "EZ on AA compresses the round table");
        check(!DifficultyRoundRules.compressesRounds("aa", GameDifficulty.NORMAL),
                "Normal keeps the full 105-round table");
        check(!DifficultyRoundRules.compressesRounds("aa", GameDifficulty.RIP),
                "RIP keeps the full 105-round table");
        check(!DifficultyRoundRules.compressesRounds("deadend", GameDifficulty.EZ),
                "other maps keep their own EZ table");
        eq(75, DifficultyRoundRules.maxDisplayRound("aa", GameDifficulty.EZ, 105),
                "EZ AA last displayed round is 75");
        eq(105, DifficultyRoundRules.maxDisplayRound("aa", GameDifficulty.NORMAL, 105),
                "Normal AA last round stays 105");
        eq(30, DifficultyRoundRules.maxDisplayRound("deadend", GameDifficulty.EZ, 30),
                "non-AA EZ max round is not compressed");

        eq(70, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.EZ, 70, 105),
                "EZ displays source 1-70 unchanged");
        eq(101, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.EZ, 71, 105),
                "EZ displayed 71 uses source endgame round 101");
        eq(105, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.EZ, 75, 105),
                "EZ displayed 75 uses source endgame round 105");
        eq(-1, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.EZ, 76, 105),
                "EZ rejects rounds above 75");
        eq(-1, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.EZ, 0, 105),
                "EZ rejects round 0");
        eq(105, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.NORMAL, 105, 105),
                "Normal still accepts source 105");
        eq(-1, DifficultyRoundRules.sourceRoundForDisplay("aa", GameDifficulty.NORMAL, 106, 105),
                "Normal rejects 106");

        eq(71, DifficultyRoundRules.displayRound("aa", GameDifficulty.EZ, 101),
                "source 101 displays as EZ round 71");
        eq(75, DifficultyRoundRules.displayRound("aa", GameDifficulty.EZ, 105),
                "source 105 displays as EZ round 75");
        eq(70, DifficultyRoundRules.displayRound("aa", GameDifficulty.EZ, 70),
                "source 70 displays unchanged");
        eq(101, DifficultyRoundRules.displayRound("aa", GameDifficulty.NORMAL, 101),
                "Normal displays source 101 unchanged");

        eq(101, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.EZ, 70, 105),
                "EZ jumps from source 70 to 101, removing 71-100");
        eq(102, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.EZ, 101, 105),
                "EZ endgame advances 101 -> 102");
        eq(105, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.EZ, 104, 105),
                "EZ endgame advances 104 -> 105");
        eq(-1, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.EZ, 105, 105),
                "EZ ends at source 105 (display 75)");
        eq(2, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.EZ, 1, 105),
                "EZ early rounds advance normally");
        eq(71, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.NORMAL, 70, 105),
                "Normal keeps round 71");
        eq(-1, DifficultyRoundRules.nextSourceRound("aa", GameDifficulty.NORMAL, 105, 105),
                "Normal ends at 105");
        eq(-1, DifficultyRoundRules.nextSourceRound("deadend", GameDifficulty.EZ, 30, 30),
                "other maps still end at their configured max round");

        final GameSession session = new GameSession("aa", List.of(player(1L, "EZ")));
        eq(GameDifficulty.NORMAL, session.getDifficulty(),
                "AA defaults to Normal after the default-tier change");
        check(session.setDifficulty(GameDifficulty.EZ), "EZ remains selectable on AA in COUNTDOWN");
        eq(GameDifficulty.EZ, session.getDifficulty(), "EZ selected for the round-compression test");
        check(session.markRunning(), "AA EZ session starts");
        check(session.beginRound(101, 1), "source round 101 is accepted internally");
        eq(101, session.getRound(), "internal table round stays 101");
        eq(71, session.getDisplayRound(), "display round is compressed to 71");
        check(session.beginRound(105, 1), "source round 105 is accepted internally");
        eq(75, session.getDisplayRound(), "final source round 105 displays as 75");
    }

    private static void testDifficultyTuning() {
        eq(0, DifficultyRules.regenerationAmplifierAfterDamage(GameDifficulty.EZ),
                "EZ drops to Regeneration I (amp 0) after damage: the II bonus is removed");
        eq(0, DifficultyRules.regenerationAmplifierAfterDamage(GameDifficulty.NORMAL),
                "Normal drops to Regeneration I (amp 0)");
        eq(0, DifficultyRules.regenerationAmplifierAfterDamage(GameDifficulty.RIP),
                "RIP shares Normal's Regeneration I floor");
        eq(2, DifficultyRules.regenerationAmplifierOutOfCombat(),
                "all modes rise to Regeneration III out of combat");
        eq(0, DifficultyRules.permanentResistanceAmplifier(GameDifficulty.EZ),
                "EZ grants Resistance I (amp 0 = 20%), not Resistance II");
        eq(-1, DifficultyRules.permanentResistanceAmplifier(GameDifficulty.NORMAL),
                "Normal has no permanent Resistance");
        eq(-1, DifficultyRules.permanentResistanceAmplifier(GameDifficulty.RIP),
                "RIP has no permanent Resistance (same buffs as Normal)");

        close(0.0666, DifficultyRules.oldOneDiamondAxeChance(GameDifficulty.RIP),
                "RIP The Old One diamond-axe chance is 6.66%");
        close(0.0, DifficultyRules.oldOneDiamondAxeChance(GameDifficulty.NORMAL),
                "Normal The Old One never rolls the RIP diamond axe");
        close(0.0, DifficultyRules.oldOneDiamondAxeChance(GameDifficulty.EZ),
                "EZ The Old One never rolls the RIP diamond axe");
        check(DifficultyRules.pigZombieEnragesAtHalfHealth(GameDifficulty.RIP),
                "RIP pig zombies get the half-health +0.05 base speed bonus");
        check(!DifficultyRules.pigZombieEnragesAtHalfHealth(GameDifficulty.NORMAL)
                        && !DifficultyRules.pigZombieEnragesAtHalfHealth(GameDifficulty.EZ),
                "EZ/Normal pig zombies get no half-health speed bonus");
        check(DifficultyRules.eyeHunterHoldsStillWhenAbleToAttack(GameDifficulty.EZ)
                        && DifficultyRules.eyeHunterHoldsStillWhenAbleToAttack(GameDifficulty.NORMAL)
                        && !DifficultyRules.eyeHunterHoldsStillWhenAbleToAttack(GameDifficulty.RIP),
                "Eye Hunter holds still in EZ/Normal and moves in RIP");
    }

    /**
     * 2026-12-24 EZ regen fix: EZ, Normal and RIP share one regeneration rule
     * (III out of combat, I after real damage). Reproduces the user timeline:
     * a fresh participant starts in combat (I), 2 999 ms later is still I,
     * at exactly 3 000 ms becomes III, any real hit drops it back to I
     * immediately and restarts the 3 s timer, and a later sweep restores III.
     * Amplifier 1 (Regeneration II) must never be requested in any mode.
     */
    private static void testUnifiedRegenScenarioMatrix() {
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            // Fresh sighting: the manager seeds lastDamageAt = now (in combat).
            long lastDamageAt = 0L;
            for (final long t : new long[] {0L, 1_000L, 2_999L}) {
                final boolean out = DifficultyRules.regenerationOutOfCombat(
                        t, lastDamageAt, false, false, false);
                check(!out, difficulty + ": within 3 s of the first sighting is in combat");
                eq(0, DifficultyRules.regenerationAmplifier(difficulty, out),
                        difficulty + ": in combat uses Regeneration I (amp 0)");
                check(DifficultyRules.regenerationAmplifier(difficulty, out) != 1,
                        difficulty + ": Regeneration II is never requested");
            }
            // Exactly 3 000 ms after the last damage/sighting: back to III.
            final long threeSeconds = 3_000L;
            check(DifficultyRules.regenerationOutOfCombat(threeSeconds, lastDamageAt, false, false, false),
                    difficulty + ": 3 000 ms boundary counts as out of combat");
            eq(2, DifficultyRules.regenerationAmplifier(difficulty, true),
                    difficulty + ": out of combat uses Regeneration III (amp 2)");

            // A real hit at t=5 000: immediate I, still I at t=7 999, III at t=8 000.
            lastDamageAt = 5_000L;
            eq(0, DifficultyRules.regenerationAmplifier(difficulty, false),
                    difficulty + ": a hit drops III straight to Regeneration I");
            check(!DifficultyRules.regenerationOutOfCombat(7_999L, lastDamageAt, false, false, false)
                            && DifficultyRules.regenerationAmplifier(difficulty, false) == 0,
                    difficulty + ": 2 999 ms after a hit is still Regeneration I");
            check(DifficultyRules.regenerationOutOfCombat(8_000L, lastDamageAt, false, false, false),
                    difficulty + ": 3 000 ms after a hit is out of combat again");
            eq(2, DifficultyRules.regenerationAmplifier(difficulty, true),
                    difficulty + ": second 3 s timer restores Regeneration III");

            // Fire, poison and wither each hold the player at the combat floor.
            check(!DifficultyRules.regenerationOutOfCombat(9_000L, lastDamageAt, true, false, false)
                            && !DifficultyRules.regenerationOutOfCombat(9_000L, lastDamageAt, false, true, false)
                            && !DifficultyRules.regenerationOutOfCombat(9_000L, lastDamageAt, false, false, true),
                    difficulty + ": burning/poisoned/withered blocks the III upgrade");
            eq(0, DifficultyRules.regenerationAmplifier(difficulty, false),
                    difficulty + ": blocked out-of-combat keeps Regeneration I");
        }
        // The whole contract is difficulty-independent (EZ included).
        for (final boolean out : new boolean[] {false, true}) {
            final int ez = DifficultyRules.regenerationAmplifier(GameDifficulty.EZ, out);
            eq(ez, DifficultyRules.regenerationAmplifier(GameDifficulty.NORMAL, out),
                    "EZ and Normal share the same regeneration tier (outOfCombat=" + out + ")");
            eq(ez, DifficultyRules.regenerationAmplifier(GameDifficulty.RIP, out),
                    "EZ and RIP share the same regeneration tier (outOfCombat=" + out + ")");
        }
    }

    /**
     * Tiny Java model of the Paper 26.2 / Minecraft 26.2 infinite effect slot,
     * taken from the server bytecode dumped in
     * {@code verify/evidence/MobEffectInstance.javap.txt}:
     * {@code MobEffectInstance.update} accepts a plain add only when the new
     * amplifier is higher, or the same amplifier with a longer duration
     * (finite < infinite). An infinite effect can therefore be upgraded
     * (I -> III) with a plain add, but never downgraded (III -> I): the
     * manager must remove the old instance first. This test replays the exact
     * tier sequence the manager asks for and proves the old EZ II state is
     * corrected and can no longer stick.
     */
    private static void testPaperInfiniteEffectReplacementSemantics() {
        final EffectSlot naive = new EffectSlot();
        check(naive.addInfinite(2), "Paper 26.2: adding Regeneration III to an empty slot applies it");
        check(!naive.addInfinite(0),
                "Paper 26.2: plain add(Regeneration I infinite) is ignored while Regeneration III infinite is present");
        eq(2, naive.amplifier, "Paper 26.2: naive add leaves the stronger infinite amplifier in place");
        naive.remove();
        check(naive.addInfinite(0), "Paper 26.2: remove-then-add applies the lower infinite amplifier");
        eq(0, naive.amplifier, "Paper 26.2: remove-then-add reaches Regeneration I");

        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            final EffectSlot slot = new EffectSlot();
            // First sweep after joining: lastDamageAt is seeded to now -> I.
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, false));
            eq(0, slot.amplifier, difficulty + ": first sweep equips Regeneration I");
            // 3 s with no damage -> III (any hit in between keeps it at I).
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, true));
            eq(2, slot.amplifier, difficulty + ": out-of-combat sweep upgrades to Regeneration III");
            // Hit -> immediate I inside the damage event.
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, false));
            eq(0, slot.amplifier, difficulty + ": damage event immediately downgrades III to I");
            // 3 s later -> III again.
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, true));
            eq(2, slot.amplifier, difficulty + ": next out-of-combat sweep restores Regeneration III");
            // A stale Regeneration II left by the old EZ build (or any other
            // source) is replaced in both directions on the next sweep.
            slot.setInfinite(1);
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, true));
            eq(2, slot.amplifier,
                    difficulty + ": stale Regeneration II is replaced by III on an out-of-combat sweep");
            slot.setInfinite(1);
            slot.setInfinite(DifficultyRules.regenerationAmplifier(difficulty, false));
            eq(0, slot.amplifier,
                    difficulty + ": stale Regeneration II is replaced by I on an in-combat sweep");
        }
    }

    /** Paper 26.2 infinite effect slot used by {@link #testPaperInfiniteEffectReplacementSemantics}. */
    private static final class EffectSlot {
        private boolean present;
        private int amplifier;
        private int duration;
        /** Number of successful infinite-effect grants (remove-then-add calls). */
        private int grants;

        /** Plain {@code addPotionEffect(infinite, amp)} using MobEffectInstance.update semantics. */
        boolean addInfinite(final int amp) {
            if (!present) {
                present = true;
                amplifier = amp;
                duration = -1;
                grants++;
                return true;
            }
            if (amp > amplifier) {
                amplifier = amp;
                duration = -1;
                grants++;
                return true;
            }
            // current is infinite, so it is never "shorter" than the new one.
            return false;
        }

        void remove() {
            present = false;
            amplifier = 0;
            duration = 0;
        }

        /** HealthRegenManager.setInfiniteEffect: fast-path keep, otherwise remove-then-add. */
        void setInfinite(final int wantedAmplifier) {
            if (present && amplifier == wantedAmplifier && duration == -1) {
                return;
            }
            if (present) {
                remove();
            }
            addInfinite(wantedAmplifier);
        }
    }

    /**
     * 2026-12-24 combat-hit rewrite: a Space Blaster bolt (8.0) or The Old One
     * melee hit (9.0) under Resistance V / flat armor can resolve to zero final
     * damage, yet the player was still hit and must drop to Regeneration I.
     * Cancelled damage only counts when it still carries positive final damage
     * (the plugin's lethal interception), so invulnerability cancellations do
     * not reset the 3 s timer. EZ's permanent Resistance I is granted at most
     * once per player per session and never wipes an existing Resistance.
     */
    private static void testCombatHitAndResistancePolicy() {
        // Ordinary nonlethal hit.
        check(DifficultyRules.isCombatHit(8.0, 1.6, false),
                "Space Blaster 8.0 -> 1.6 after armor is a combat hit");
        check(DifficultyRules.isCombatHit(9.0, 1.8, false),
                "The Old One 9.0 -> 1.8 after armor is a combat hit");
        // Zero / negative final damage under Resistance V (100% reduction in 26.2)
        // or absorption still counts: the raw base damage is positive.
        check(DifficultyRules.isCombatHit(8.0, 0.0, false),
                "Space Blaster hit with zero final damage (Resistance V) still downgrades regen");
        check(DifficultyRules.isCombatHit(9.0, -2.9, false),
                "The Old One hit with negative final damage (flat armor + Resistance V) still counts");
        check(DifficultyRules.isCombatHit(3.0, 0.0, false),
                "Paper Old One 3.0 hit with zero final damage still counts");
        // Lethal damage cancelled by PlayerCombatService.handleEntityDamage
        // (downs the player) still counts as a hit.
        check(DifficultyRules.isCombatHit(18.0, 18.0, true),
                "cancelled lethal hit still records a combat hit");
        // Non-hits: zero base damage, pure invulnerability cancellations.
        check(!DifficultyRules.isCombatHit(0.0, 0.0, false),
                "zero base damage is not a hit");
        check(!DifficultyRules.isCombatHit(8.0, 0.0, true),
                "cancelled invulnerability hit with zero final damage is not a hit");
        check(!DifficultyRules.isCombatHit(Double.NaN, 0.0, false),
                "NaN base damage is not a hit");
        check(!DifficultyRules.isCombatHit(Double.POSITIVE_INFINITY, 1.0, false),
                "infinite base damage is not a hit");

        // One-time EZ Resistance grant; never clear or downgrade existing Resistance.
        check(DifficultyRules.shouldGrantPermanentResistance(GameDifficulty.EZ, false, false),
                "EZ grants Resistance I once on first sighting without Resistance");
        check(!DifficultyRules.shouldGrantPermanentResistance(GameDifficulty.EZ, true, false),
                "EZ does not re-grant Resistance on later ticks");
        check(!DifficultyRules.shouldGrantPermanentResistance(GameDifficulty.EZ, false, true),
                "EZ does not downgrade a player's own stronger Resistance");
        check(!DifficultyRules.shouldGrantPermanentResistance(GameDifficulty.NORMAL, false, false),
                "Normal never grants or clears Resistance");
        check(!DifficultyRules.shouldGrantPermanentResistance(GameDifficulty.RIP, false, false),
                "RIP never grants or clears Resistance");
        eq(0, DifficultyRules.permanentResistanceAmplifier(GameDifficulty.EZ),
                "EZ still asks for Resistance I when the one-time grant runs");
        eq(-1, DifficultyRules.permanentResistanceAmplifier(GameDifficulty.NORMAL),
                "Normal has no permanent Resistance amplifier");

        // setInfiniteEffect equivalent: matching infinite effect is a pure no-op,
        // so repeated sweeps never reset Resistance or Regeneration.
        final EffectSlot slot = new EffectSlot();
        slot.setInfinite(DifficultyRules.permanentResistanceAmplifier(GameDifficulty.EZ));
        eq(0, slot.amplifier, "EZ Resistance I applied once");
        final int grantsBefore = slot.grants;
        slot.setInfinite(0);
        eq(grantsBefore, slot.grants,
                "repeated setInfiniteEffect with same amplifier does not re-grant Resistance");
        slot.setInfinite(2);
        slot.setInfinite(0);
        eq(grantsBefore + 2, slot.grants,
                "only an actual amplifier change removes and re-adds the infinite effect");
    }

    private static void testCreeperRipLethal() {
        final double normalCentre = FireballRules.creeperExplosionDamage(0.0);
        final double ezCentre = FireballRules.creeperExplosionDamage(0.0, GameDifficulty.EZ);
        final double ripCentre = FireballRules.creeperExplosionDamage(0.0, GameDifficulty.RIP);
        close(54.0, normalCentre, "normal Charged Creeper centre remains 54 before armor");
        close(normalCentre, ezCentre, "EZ uses the existing base explosion table");
        close(200.0, ripCentre, "RIP uses the dedicated 200 pre-armor/pre-hard-scaling centre");
        // HARD multiplies non-player mob damage by 1.5; a full diamond set is
        // 20 armor -> 80% flat reduction (only 20% of damage lands).
        final double ripAfterHardAndDiamond = ripCentre * 1.5 * 0.2;
        check(ripAfterHardAndDiamond >= 60.0,
                "RIP Creeper centre downs even a 60 HP full-diamond player");
        close(0.0, FireballRules.creeperExplosionDamage(
                        FireballRules.CREEPER_EXPLOSION_RADIUS + 0.01, GameDifficulty.RIP),
                "RIP Creeper still has zero damage outside its radius");
    }

    private static void testKnifeAxeDisableScale() {
        close(1.5, WeaponItemFactory.KNIFE_AXE_DISABLE_SECONDS,
                "Knife block is disabled for 1.5 s in every mode");
        close(5.0, WeaponItemFactory.SHIELD_AXE_DISABLE_SECONDS,
                "vanilla shield reference duration stays 5.0 s");
        close(0.3, WeaponItemFactory.KNIFE_AXE_DISABLE_COOLDOWN_SCALE,
                "BlocksAttacks disable_cooldown_scale is 1.5 / 5.0 = 0.3");
    }

    public static void main(final String[] args) {
        testRoundCompression();
        testDifficultyTuning();
        testUnifiedRegenScenarioMatrix();
        testPaperInfiniteEffectReplacementSemantics();
        testCombatHitAndResistancePolicy();
        testCreeperRipLethal();
        testKnifeAxeDisableScale();
        System.out.println("DIFFICULTY_RULES_SELFTEST_PASS=" + passed);
    }
}
