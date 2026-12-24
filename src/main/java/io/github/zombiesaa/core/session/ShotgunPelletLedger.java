package io.github.zombiesaa.core.session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-logic ledger for one Shotgun / DBSG trigger pull. The shotgun fires its
 * pellets as independent rays; this class decides which pellets actually land
 * on a live target and what each landed pellet is worth.
 *
 * <p>Damage is not applied to an entity until the whole trigger pull is
 * settled, so the ledger has to foresee the kill itself: it tracks each
 * target's projected HP as pellets land. Once a target's projected HP drops to
 * zero or below it is {@code killed}, and every later pellet that hits the same
 * zombie is void -- no damage, no gold -- so a player only earns for the
 * pellets that connect before the kill. A target whose real health is already
 * zero or negative is never recorded at all.
 *
 * <p>Each target is identified by its UUID with the display name kept alongside
 * for reporting (the pair is the ledger's human-readable key). Pure JDK only --
 * no Bukkit/Paper types -- so it is unit testable without a server classpath.
 */
public final class ShotgunPelletLedger {

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    /**
     * Records one pellet landing on a target.
     *
     * @param id            target UUID
     * @param name          target display name
     * @param currentHealth the target's real health when this pellet hit; only
     *                      consulted when the target is first seen this trigger
     * @param damage        damage this pellet would deal
     * @param gold          gold this pellet would pay
     * @return {@code true} when the pellet lands and is settled; {@code false}
     *         when the target was already killed by this trigger pull or its
     *         health is already zero/negative (the pellet is void)
     */
    public boolean recordHit(final UUID id, final String name, final double currentHealth,
                             final double damage, final long gold) {
        Entry entry = entries.get(id);
        if (entry == null) {
            if (currentHealth <= 0.0) {
                return false;
            }
            entry = new Entry(name, currentHealth);
            entries.put(id, entry);
        } else if (entry.killed || entry.projectedHealth <= 0.0) {
            return false;
        }
        entry.damage += damage;
        entry.gold += gold;
        entry.pelletsHit++;
        entry.projectedHealth -= damage;
        if (entry.projectedHealth <= 0.0) {
            entry.killed = true;
        }
        return true;
    }

    /** Total gold earned by all landed pellets of this trigger pull. */
    public long totalGold() {
        long total = 0L;
        for (final Entry entry : entries.values()) {
            total += entry.gold;
        }
        return total;
    }

    /** Number of pellets that actually landed (void pellets are not counted). */
    public int landedPellets() {
        int total = 0;
        for (final Entry entry : entries.values()) {
            total += entry.pelletsHit;
        }
        return total;
    }

    /** Whether no pellet landed on any target. */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Immutable per-target outcome of this trigger pull, in first-hit order. */
    public List<TargetHit> targets() {
        final List<TargetHit> snapshot = new ArrayList<>(entries.size());
        for (final Map.Entry<UUID, Entry> mapEntry : entries.entrySet()) {
            final Entry entry = mapEntry.getValue();
            snapshot.add(new TargetHit(mapEntry.getKey(), entry.name, entry.pelletsHit,
                    entry.damage, entry.gold, entry.killed));
        }
        return snapshot;
    }

    /** Final per-target totals for one shotgun trigger pull. */
    public record TargetHit(UUID id, String name, int pelletsHit, double damage, long gold,
                            boolean killed) {
    }

    private static final class Entry {
        private final String name;
        private double projectedHealth;
        private double damage;
        private long gold;
        private int pelletsHit;
        private boolean killed;

        private Entry(final String name, final double projectedHealth) {
            this.name = name;
            this.projectedHealth = projectedHealth;
        }
    }
}
