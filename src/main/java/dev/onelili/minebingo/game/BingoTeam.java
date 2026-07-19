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

    public synchronized boolean addPlayer(UUID uuid) { return players.add(uuid); }
    public synchronized boolean removePlayer(UUID uuid) { return players.remove(uuid); }
    public synchronized boolean hasPlayer(UUID uuid) { return players.contains(uuid); }
    public synchronized boolean collect(Material material) { return collected.add(material); }
    public synchronized boolean hasCollected(Material material) { return collected.contains(material); }
    public synchronized int size() { return players.size(); }
    public synchronized boolean isEmpty() { return players.isEmpty(); }

    public TeamColor getColor() { return color; }
    public synchronized Set<UUID> getPlayers() { return Set.copyOf(players); }
    public synchronized Set<Material> getCollected() { return Set.copyOf(collected); }
    public synchronized Location getSpawn() { return spawn == null ? null : spawn.clone(); }
    public synchronized void setSpawn(Location spawn) { this.spawn = spawn == null ? null : spawn.clone(); }
}
