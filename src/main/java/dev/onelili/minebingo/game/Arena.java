package dev.onelili.minebingo.game;

import dev.onelili.minebingo.map.MapRenderer;
import org.bukkit.World;
import org.bukkit.map.MapView;

import java.util.*;

public class Arena {
    private final UUID id;
    private final Map<TeamColor, BingoTeam> teams = new LinkedHashMap<>();
    private final Map<UUID, BingoTeam> playerTeams = new HashMap<>();
    private final Set<UUID> players = new HashSet<>();
    private final Set<UUID> readyPlayers = new HashSet<>();
    private final Set<UUID> drawVotes = new HashSet<>();

    private GamePhase phase = GamePhase.WAITING;
    private BingoBoard board;
    private World overworld;
    private BingoTeam winner;
    private int countdown;
    private boolean allReadyMode;
    private MapView mapView;
    private MapRenderer mapRenderer;

    public Arena(UUID id) {
        this.id = id;
        for (TeamColor color : TeamColor.values()) {
            teams.put(color, new BingoTeam(color));
        }
    }

    public BingoTeam teamOf(UUID player) { return playerTeams.get(player); }

    public boolean addPlayer(UUID uuid) {
        return players.add(uuid);
    }

    public boolean removePlayer(UUID uuid) {
        boolean removed = players.remove(uuid);
        readyPlayers.remove(uuid);
        drawVotes.remove(uuid);
        BingoTeam team = playerTeams.remove(uuid);
        if (team != null) team.removePlayer(uuid);
        return removed;
    }

    public void assignTeam(UUID uuid, BingoTeam team) {
        BingoTeam old = team == null ? playerTeams.remove(uuid) : playerTeams.put(uuid, team);
        if (old != null) old.removePlayer(uuid);
        if (team != null) team.addPlayer(uuid);
    }

    public boolean setReady(UUID uuid) { return readyPlayers.add(uuid); }
    public boolean unsetReady(UUID uuid) { return readyPlayers.remove(uuid); }
    public boolean isReady(UUID uuid) { return readyPlayers.contains(uuid); }
    public boolean allReady() { return !players.isEmpty() && readyPlayers.containsAll(players); }

    public boolean voteForDraw(UUID uuid) { return drawVotes.add(uuid); }
    public boolean unvoteForDraw(UUID uuid) { return drawVotes.remove(uuid); }
    public boolean hasVotedForDraw(UUID uuid) { return drawVotes.contains(uuid); }
    public int getDrawVotes() { return drawVotes.size(); }
    public void clearDrawVotes() { drawVotes.clear(); }

    public Collection<BingoTeam> activeTeams() {
        return teams.values().stream().filter(t -> !t.isEmpty()).toList();
    }

    public UUID getId() { return id; }
    public Map<TeamColor, BingoTeam> getTeams() { return teams; }
    public Map<UUID, BingoTeam> getPlayerTeams() { return playerTeams; }
    public Set<UUID> getPlayers() { return players; }
    public Set<UUID> getReadyPlayers() { return readyPlayers; }
    public GamePhase getPhase() { return phase; }
    public void setPhase(GamePhase phase) { this.phase = phase; }
    public BingoBoard getBoard() { return board; }
    public void setBoard(BingoBoard board) { this.board = board; }
    public World getOverworld() { return overworld; }
    public void setOverworld(World overworld) { this.overworld = overworld; }
    public BingoTeam getWinner() { return winner; }
    public void setWinner(BingoTeam winner) { this.winner = winner; }
    public int getCountdown() { return countdown; }
    public void setCountdown(int countdown) { this.countdown = countdown; }
    public boolean isAllReadyMode() { return allReadyMode; }
    public void setAllReadyMode(boolean allReadyMode) { this.allReadyMode = allReadyMode; }
    public MapView getMapView() { return mapView; }
    public void setMapView(MapView mapView) { this.mapView = mapView; }
    public MapRenderer getMapRenderer() { return mapRenderer; }
    public void setMapRenderer(MapRenderer mapRenderer) { this.mapRenderer = mapRenderer; }
}
