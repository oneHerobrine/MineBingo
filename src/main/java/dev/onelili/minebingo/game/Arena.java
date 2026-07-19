package dev.onelili.minebingo.game;

import dev.onelili.minebingo.map.MapRenderer;
import org.bukkit.World;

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
    private Integer mapId;
    private MapRenderer mapRenderer;

    public Arena(UUID id) {
        this.id = id;
        for (TeamColor color : TeamColor.values()) {
            teams.put(color, new BingoTeam(color));
        }
    }

    public synchronized BingoTeam teamOf(UUID player) { return playerTeams.get(player); }

    public synchronized boolean addPlayer(UUID uuid) {
        return players.add(uuid);
    }

    public synchronized boolean removePlayer(UUID uuid) {
        boolean removed = players.remove(uuid);
        readyPlayers.remove(uuid);
        drawVotes.remove(uuid);
        BingoTeam team = playerTeams.remove(uuid);
        if (team != null) team.removePlayer(uuid);
        return removed;
    }

    public synchronized void assignTeam(UUID uuid, BingoTeam team) {
        BingoTeam old = team == null ? playerTeams.remove(uuid) : playerTeams.put(uuid, team);
        if (old != null) old.removePlayer(uuid);
        if (team != null) team.addPlayer(uuid);
    }

    public synchronized boolean setReady(UUID uuid) { return readyPlayers.add(uuid); }
    public synchronized boolean unsetReady(UUID uuid) { return readyPlayers.remove(uuid); }
    public synchronized boolean isReady(UUID uuid) { return readyPlayers.contains(uuid); }
    public synchronized boolean allReady() { return !players.isEmpty() && readyPlayers.containsAll(players); }

    public synchronized boolean voteForDraw(UUID uuid) { return drawVotes.add(uuid); }
    public synchronized boolean unvoteForDraw(UUID uuid) { return drawVotes.remove(uuid); }
    public synchronized boolean hasVotedForDraw(UUID uuid) { return drawVotes.contains(uuid); }
    public synchronized int getDrawVotes() { return drawVotes.size(); }
    public synchronized void clearDrawVotes() { drawVotes.clear(); }

    public synchronized Collection<BingoTeam> activeTeams() {
        return teams.values().stream().filter(t -> !t.isEmpty()).toList();
    }

    public UUID getId() { return id; }
    public synchronized Map<TeamColor, BingoTeam> getTeams() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(teams));
    }
    public synchronized Map<UUID, BingoTeam> getPlayerTeams() { return Map.copyOf(playerTeams); }
    public synchronized Set<UUID> getPlayers() { return Set.copyOf(players); }
    public synchronized Set<UUID> getReadyPlayers() { return Set.copyOf(readyPlayers); }
    public synchronized GamePhase getPhase() { return phase; }
    public synchronized void setPhase(GamePhase phase) { this.phase = phase; }
    public synchronized BingoBoard getBoard() { return board; }
    public synchronized void setBoard(BingoBoard board) { this.board = board; }
    public synchronized World getOverworld() { return overworld; }
    public synchronized void setOverworld(World overworld) { this.overworld = overworld; }
    public synchronized BingoTeam getWinner() { return winner; }
    public synchronized void setWinner(BingoTeam winner) { this.winner = winner; }
    public synchronized int getCountdown() { return countdown; }
    public synchronized void setCountdown(int countdown) { this.countdown = countdown; }
    public synchronized boolean isAllReadyMode() { return allReadyMode; }
    public synchronized void setAllReadyMode(boolean allReadyMode) { this.allReadyMode = allReadyMode; }
    public synchronized Integer getMapId() { return mapId; }
    public synchronized void setMapId(Integer mapId) { this.mapId = mapId; }
    public synchronized MapRenderer getMapRenderer() { return mapRenderer; }
    public synchronized void setMapRenderer(MapRenderer mapRenderer) { this.mapRenderer = mapRenderer; }
}
