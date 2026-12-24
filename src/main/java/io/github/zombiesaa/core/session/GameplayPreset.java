package io.github.zombiesaa.core.session;

/**
 * Two quick-select presets for the per-session gameplay switches.
 *
 * <p>Manual toggling may produce a custom combination; that state is derived
 * from {@link GameplayOptions} rather than stored as a third enum value.</p>
 */
public enum GameplayPreset {
    OFFICIAL("official"),
    ENHANCED("enhanced");

    private final String id;

    GameplayPreset(final String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static GameplayPreset byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(java.util.Locale.ROOT);
        for (final GameplayPreset preset : values()) {
            if (preset.id.equals(normalized)) {
                return preset;
            }
        }
        return null;
    }
}
