package io.github.zombiesaa.core.content;

/** Services offered by the AA Team Machine. Pure data. */
public enum TeamService {
    AMMO_SUPPLY("ammo_supply", "Ammo Supply", 1_000L),
    FULL_REVIVE("full_revive", "Full Revive", 2_000L),
    /** First use costs 3000; GameSession adds +1000 for every previous use. */
    DRAGONS_WRATH("dragons_wrath", "Dragon's Wrath", 3_000L);

    private final String id;
    private final String displayName;
    private final long baseCost;

    TeamService(final String id, final String displayName, final long baseCost) {
        this.id = id;
        this.displayName = displayName;
        this.baseCost = baseCost;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getBaseCost() {
        return baseCost;
    }

    public static TeamService byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final TeamService service : values()) {
            if (service.id.equals(id)) {
                return service;
            }
        }
        return null;
    }
}
