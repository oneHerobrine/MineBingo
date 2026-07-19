package dev.onelili.minebingo.util;

import dev.onelili.minebingo.MineBingo;
import org.bukkit.configuration.file.FileConfiguration;

public final class Config {

    private Config() {}

    private static FileConfiguration get() {
        return MineBingo.getInstance().getConfig();
    }

    public static int getMinPlayers() { return Math.max(1, get().getInt("game.min-players", 2)); }
    public static int getMaxPlayers() { return Math.max(1, get().getInt("game.max-players", 16)); }
    public static int getCountdownSeconds() { return Math.max(0, get().getInt("game.countdown-seconds", 90)); }
    public static int getAllReadyCountdownSeconds() { return Math.max(0, get().getInt("game.all-ready-countdown-seconds", 15)); }
    public static int getObservationSeconds() { return Math.max(0, get().getInt("game.observation-seconds", 30)); }
    public static int getObservationHeightOffset() { return Math.max(0, get().getInt("game.observation-height-offset", 30)); }
    public static int getFinishDelaySeconds() { return Math.max(0, get().getInt("game.finish-delay-seconds", 10)); }
    public static boolean isAllowTeammateDamage() { return get().getBoolean("game.allow-teammate-damage", false); }

    public static String getWorldPrefix() { return get().getString("world.prefix", "bingo_"); }
    public static int getSpawnRange() {
        return Math.max(1, Math.min(1_000_000, get().getInt("world.spawn-range", 500)));
    }

    public static int getDifficultyMidpoint() {
        return Math.max(0, Math.min(100, get().getInt("board.difficulty-midpoint", 30)));
    }
    public static int getDifficultyRange() {
        return Math.max(0, Math.min(100, get().getInt("board.difficulty-range", 15)));
    }

    public static int getMaxTeams() { return Math.max(1, Math.min(4, get().getInt("teams.max-teams", 4))); }
    public static int getMaxPerTeam() { return Math.max(1, get().getInt("teams.max-per-team", 4)); }
}
