package io.github.zombiesaa.runtime;

import io.github.zombiesaa.api.GameView;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.MapDefinition;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Live implementation of {@link GameView}; it stores no copies of session state. */
public final class GameViewImpl implements GameView {
    private final GameManager manager;

    public GameViewImpl(final GameManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean active() {
        return manager.currentSession() != null;
    }

    @Override
    public UUID sessionId() {
        final GameSession session = manager.currentSession();
        return session == null ? null : session.getId();
    }

    @Override
    public String mapId() {
        final GameSession session = manager.currentSession();
        return session == null ? null : session.getMapId();
    }

    @Override
    public GamePhase phase() {
        final GameSession session = manager.currentSession();
        return session == null ? null : session.getPhase();
    }

    @Override
    public int round() {
        final GameSession session = manager.currentSession();
        return session == null ? 0 : session.getRound();
    }

    @Override
    public int displayRound() {
        final GameSession session = manager.currentSession();
        return session == null ? 0 : session.getDisplayRound();
    }

    @Override
    public int remainingZombies() {
        final GameSession session = manager.currentSession();
        return session == null ? 0 : session.getRemainingZombies();
    }

    @Override
    public boolean victory() {
        final GameSession session = manager.currentSession();
        return session != null && session.isVictory();
    }

    @Override
    public GameSession session() {
        return manager.currentSession();
    }

    @Override
    public MapDefinition map() {
        return manager.activeMap();
    }

    @Override
    public World world() {
        return manager.activeWorld();
    }

    @Override
    public Location spawn() {
        return manager.activeSpawn();
    }

    @Override
    public List<GamePlayer> players() {
        final GameSession session = manager.currentSession();
        return session == null ? List.of() : session.getPlayers();
    }

    @Override
    public List<Player> onlinePlayers() {
        final List<Player> result = new ArrayList<>();
        for (final GamePlayer gp : players()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                result.add(online);
            }
        }
        return result;
    }

    @Override
    public GamePlayer player(final UUID uuid) {
        final GameSession session = manager.currentSession();
        return session == null ? null : session.getPlayer(uuid);
    }

    @Override
    public boolean isParticipant(final UUID uuid) {
        return player(uuid) != null;
    }

    @Override
    public List<LivingEntity> liveZombies() {
        final List<LivingEntity> result = new ArrayList<>();
        for (final RuntimeSupport.TrackedZombie tracked : manager.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (entity != null && entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0) {
                result.add(entity);
            }
        }
        return result;
    }
}
