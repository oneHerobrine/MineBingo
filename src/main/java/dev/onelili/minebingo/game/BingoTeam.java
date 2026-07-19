package dev.onelili.minebingo.game;

import org.bukkit.Location;
import org.bukkit.Material;

import java.util.*;

public class BingoTeam {
    private final TeamColor color;
    private final Set<UUID> players = new HashSet<>();
    private final Set<Material> collected = EnumSet.noneOf(Material.class);
    private Location spawn;

    public BingoTeam(TeamColor color) {
        this.color = color;
    }

    public boolean addPlayer(UUID uuid) { return players.add(uuid); }
    public boolean removePlayer(UUID uuid) { return players.remove(uuid); }
    public boolean hasPlayer(UUID uuid) { return players.contains(uuid); }
    public boolean collect(Material material) { return collected.add(material); }
    public boolean hasCollected(Material material) { return collected.contains(material); }
    public int size() { return players.size(); }
    public boolean isEmpty() { return players.isEmpty(); }

    public TeamColor getColor() { return color; }
    public Set<UUID> getPlayers() { return players; }
    public Set<Material> getCollected() { return collected; }
    public Location getSpawn() { return spawn; }
    public void setSpawn(Location spawn) { this.spawn = spawn; }
}
