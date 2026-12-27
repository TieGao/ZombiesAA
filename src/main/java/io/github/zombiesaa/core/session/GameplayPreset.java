package io.github.zombiesaa.core.session;

/**
 * Three quick-select presets for the per-session gameplay switches:
 * Official, Enhanced, and Enhanced+. Enhanced+ keeps every Enhanced value and
 * additionally enables the new optional skill rules (default on only there).
 *
 * <p>Manual toggling may produce a custom combination; that state is derived
 * from {@link GameplayOptions} rather than stored as an enum value.</p>
 */
public enum GameplayPreset {
    OFFICIAL("official"),
    ENHANCED("enhanced"),
    ENHANCED_PLUS("enhanced_plus");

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
        final String normalized = raw.trim().toLowerCase(java.util.Locale.ROOT)
                .replace("+", "_plus");
        for (final GameplayPreset preset : values()) {
            if (preset.id.equals(normalized)) {
                return preset;
            }
        }
        return null;
    }
}
