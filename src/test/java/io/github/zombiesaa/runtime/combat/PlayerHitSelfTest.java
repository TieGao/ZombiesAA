package io.github.zombiesaa.runtime.combat;

import com.google.common.base.Function;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.zombie.AaDamageRules;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;

import java.util.EnumMap;

import static org.bukkit.event.entity.EntityDamageEvent.DamageModifier.*;

/** Real Paper event modifier maps, no running server or Bukkit entity required. */
@SuppressWarnings("deprecation")
public final class PlayerHitSelfTest {
    private static int checks;

    private static EntityDamageEvent hit(final double raw, final double modernArmor) {
        final var values = new EnumMap<DamageModifier, Double>(DamageModifier.class);
        final var rules = new EnumMap<DamageModifier, Function<Double, Double>>(DamageModifier.class);
        for (final var key : DamageModifier.values()) {
            values.put(key, 0.0);
            rules.put(key, input -> 0.0);
        }
        values.put(BASE, raw);
        values.put(ARMOR, modernArmor);
        return new EntityDamageEvent(null, EntityDamageEvent.DamageCause.ENTITY_ATTACK, null, values, rules);
    }

    private static void expect(final EntityDamageEvent event, final int armor, final boolean enhanced,
                               final double hp, final double damage, final boolean down) {
        final boolean result = PlayerHit.resolve(event, armor, enhanced, hp);
        if (result != down || !Double.isFinite(event.getFinalDamage())
                || Math.abs(event.getFinalDamage() - damage) > 1e-6) {
            throw new AssertionError("raw=" + event.getDamage() + " armor=" + armor + " hp=" + hp
                    + " expected " + damage + "/" + down + " got " + event.getFinalDamage() + "/" + result);
        }
        checks++;
    }

    public static void main(final String[] args) {
        // Reproduce the previous edge hit, independently of the new blast curve.
        expect(hit(90, -14.4), 20, false, 60, 18, false);
        expect(hit(27, -3.24), 15, false, 20, 10.8, false);
        expect(hit(27, -14.31), 20, false, 10, 5.4, false);
        expect(hit(27, -14.31), 20, false, 5.4, 5.4, true);
        expect(hit(90, 0), 20, false, 60, 90, true); // bypass
        final var cancelled = hit(90, -14.4);
        cancelled.setCancelled(true);
        expect(cancelled, 20, false, 5, 75.6, false);
        final var resisted = hit(20, -12);
        resisted.setDamage(RESISTANCE, -1.6);
        expect(resisted, 20, false, 4, 3.2, false);
        final var immune = hit(20, -12);
        immune.setDamage(RESISTANCE, -8);
        expect(immune, 20, false, 1, 0, false);
        final var partial = hit(20, -12);
        partial.setDamage(RESISTANCE, -1.6);
        partial.setDamage(MAGIC, -1.6);
        partial.setDamage(ABSORPTION, -1);
        expect(partial, 20, false, 2, 1.4, false);
        final var absorbed = hit(20, -12);
        absorbed.setDamage(ABSORPTION, -7);
        expect(absorbed, 20, false, 1, 0, false);
        final var stronger = hit(22, -7);
        stronger.setDamage(INVULNERABILITY_REDUCTION, -12);
        expect(stronger, 20, false, 3, 2, false);
        for (final boolean enhanced : new boolean[]{false, true}) {
            final var blocked = hit(20, -7);
            blocked.setDamage(BLOCKING, -10);
            expect(blocked, 20, enhanced, 3, enhanced ? 0 : 2, false);
        }
        for (final int r : new int[]{48, 73, 83, 93}) {
            for (int i = 0; i <= 40; i++) {
                final double base = AaDamageRules.creeper(r, GameDifficulty.RIP, i / 10.0) * 1.5;
                final double modern = Math.max(4, 20 - base / 4);
                expect(hit(base, -base * modern / 25), 20, false, 60, base / 5, i == 0);
            }
        }
        System.out.println("PLAYER_HIT_SELFTEST_PASS=" + checks);
    }
}
