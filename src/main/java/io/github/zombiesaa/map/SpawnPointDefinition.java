package io.github.zombiesaa.map;

/**
 * A zombie spawn point from {@code maps/aa.yml}.
 *
 * @param x         feet X
 * @param y         feet Y
 * @param z         feet Z
 * @param windowId  optional owning window id (kept for later rounds / docs)
 * @param note      free-form note
 * @param confirmed whether the point was verified
 */
public record SpawnPointDefinition(double x, double y, double z, String windowId,
                                   String note, boolean confirmed) {
    public SpawnPointDefinition {
        windowId = windowId == null ? "" : windowId;
        note = note == null ? "" : note;
    }
}
