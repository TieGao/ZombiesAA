package io.github.zombiesaa.api;

import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.MapDefinition;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/**
 * Read-only facade over the one live ZombiesAA game session.
 *
 * <p>This is intentionally a view, not a copy: every call reads the live
 * session/session state. Companion code must not mutate the returned
 * {@link GameSession} or map definitions directly; all gameplay actions go
 * through {@link CompanionActions}.</p>
 */
public interface GameView {

    boolean active();

    UUID sessionId();

    String mapId();

    GamePhase phase();

    int round();

    int displayRound();

    int remainingZombies();

    boolean victory();

    GameSession session();

    MapDefinition map();

    World world();

    Location spawn();

    /** Live session participants (including companions; caller must not mutate). */
    List<GamePlayer> players();

    /** Online Bukkit players for the session participants, in session order. */
    List<Player> onlinePlayers();

    GamePlayer player(final UUID uuid);

    boolean isParticipant(final UUID uuid);

    /** Live tracked zombies (valid entities only). */
    List<LivingEntity> liveZombies();
}
