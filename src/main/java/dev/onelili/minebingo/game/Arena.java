package dev.onelili.minebingo.game;

import lombok.Getter;
import lombok.Setter;
import org.bukkit.World;

import java.util.*;

@Getter
public class Arena {
    private final UUID id;
    private final Map<TeamColor, BingoTeam> teams = new LinkedHashMap<>();
    private final Map<UUID, BingoTeam> playerTeams = new HashMap<>();
    private final Set<UUID> players = new HashSet<>();
    private final Set<UUID> readyPlayers = new HashSet<>();
    private final Set<UUID> drawVotes = new HashSet<>();

    @Setter private GamePhase phase = GamePhase.WAITING;
    @Setter private BingoBoard board;
    @Setter private World overworld;
    @Setter private BingoTeam winner;
    @Setter private int countdown; // 当前倒计时秒数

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
        players.remove(uuid);
        readyPlayers.remove(uuid);
        BingoTeam team = playerTeams.remove(uuid);
        if (team != null) team.removePlayer(uuid);
        return true;
    }

    public void assignTeam(UUID uuid, BingoTeam team) {
        BingoTeam old = playerTeams.put(uuid, team);
        if (old != null) old.removePlayer(uuid);
        team.addPlayer(uuid);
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
}
