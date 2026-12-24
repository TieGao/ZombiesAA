package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;

import java.util.ArrayList;
import java.util.List;

/**
 * One configured M4 machine/switch trigger. Coordinates are data-driven in
 * {@code maps/aa.yml}; the bundled M4 entries are provisional practice-hall
 * fixtures ({@code confirmed:false}), not official AA machine locations.
 *
 * <p>Interaction fields (all optional, defaults preserve the original exact
 * single-block behaviour):</p>
 * <ul>
 *   <li>{@link #radius()} — area trigger for right-clicks on any block within
 *       that many blocks (center-to-center) of the main trigger; {@code 0}
 *       (the default) means the exact trigger block only. The Ultimate Machine
 *       deliberately stays at radius 0 (button only).</li>
 *   <li>{@link #extraTriggers()} — additional exact trigger blocks that route
 *       to the same component, e.g. both halves of the Lucky Chest's double
 *       chest. They never create a second display. They also take part in the
 *       display-centroid calculation, so floating shops use the separate
 *       {@link #interactionCells()} field instead.</li>
 *   <li>{@link #interactionCells()} — optional explicit aim cells for floating
 *       shops. A non-empty list switches that component from block/radius
 *       lookup to a look-ray intersection with exactly these unit cells
 *       (2026-12-23: the two air cells above the quartz stair). {@code radius}
 *       must be zero for such a component, and the cells do not change the
 *       hologram/display centroid.</li>
 *   <li>{@link #weaponId()} — the base firearm sold by a {@code weapon_shop}
 *       (empty for every other type).</li>
 *   <li>{@link #uses()} — per-session uses for a {@code lucky_chest};
 *       {@code 0} means unlimited draws (the official AA Lucky Chest never
 *       runs empty).</li>
 * </ul>
 */
public record ComponentDefinition(String id, ComponentType type, String name, BlockPos trigger,
                                  String perkId, String weaponId, long cost, int uses,
                                  double radius, List<BlockPos> extraTriggers,
                                  List<BlockPos> interactionCells,
                                  boolean requiresPower, boolean confirmed, String note) {
    /** Backwards-compatible constructor for components without explicit aim cells. */
    public ComponentDefinition(final String id, final ComponentType type, final String name,
                               final BlockPos trigger, final String perkId, final String weaponId,
                               final long cost, final int uses, final double radius,
                               final List<BlockPos> extraTriggers, final boolean requiresPower,
                               final boolean confirmed, final String note) {
        this(id, type, name, trigger, perkId, weaponId, cost, uses, radius, extraTriggers,
                List.of(), requiresPower, confirmed, note);
    }

    public ComponentDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("component id must not be blank");
        }
        if (type == null) {
            throw new IllegalArgumentException("component type must not be null");
        }
        if (trigger == null) {
            throw new IllegalArgumentException("component trigger must not be null");
        }
        if (!Double.isFinite(radius) || radius < 0.0) {
            throw new IllegalArgumentException("component radius must be finite and >= 0: " + radius);
        }
        if (cost < 0L) {
            throw new IllegalArgumentException("component cost must be >= 0: " + cost);
        }
        if (uses < 0) {
            throw new IllegalArgumentException("component uses must be >= 0: " + uses);
        }
        name = name == null || name.isBlank() ? id : name;
        perkId = perkId == null ? "" : perkId;
        weaponId = weaponId == null ? "" : weaponId;
        note = note == null ? "" : note;
        if (extraTriggers == null) {
            extraTriggers = List.of();
        } else {
            for (final BlockPos extra : extraTriggers) {
                if (extra == null) {
                    throw new IllegalArgumentException("component extra trigger must not be null");
                }
            }
            extraTriggers = List.copyOf(extraTriggers);
        }
        if (interactionCells == null) {
            interactionCells = List.of();
        } else {
            final java.util.LinkedHashSet<BlockPos> unique = new java.util.LinkedHashSet<>();
            for (final BlockPos cell : interactionCells) {
                if (cell == null) {
                    throw new IllegalArgumentException("component interaction cell must not be null");
                }
                if (!unique.add(cell)) {
                    throw new IllegalArgumentException("duplicate component interaction cell " + cell);
                }
            }
            interactionCells = List.copyOf(unique);
        }
        if (!interactionCells.isEmpty() && radius != 0.0) {
            throw new IllegalArgumentException("component interaction-cells require radius 0");
        }
    }

    /** Whether {@code pos} is the main trigger or one of the extra triggers. */
    public boolean matchesTrigger(final BlockPos pos) {
        if (pos == null) {
            return false;
        }
        if (trigger.equals(pos)) {
            return true;
        }
        for (final BlockPos extra : extraTriggers) {
            if (extra.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Every exact trigger block of this component in configuration order:
     * the main trigger first, then {@code extraTriggers}. Never empty and
     * never contains duplicates (validated by {@link MapLoader}).
     */
    public List<BlockPos> allTriggers() {
        if (extraTriggers.isEmpty()) {
            return List.of(trigger);
        }
        final List<BlockPos> all = new ArrayList<>(1 + extraTriggers.size());
        all.add(trigger);
        all.addAll(extraTriggers);
        return List.copyOf(all);
    }
}
