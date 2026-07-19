package dev.onelili.minebingo.util;

import dev.onelili.minebingo.MineBingo;
import org.bukkit.configuration.file.FileConfiguration;

/** Thread-safe, immutable snapshot of the plugin configuration. */
public final class Config {

    private static volatile Values values = Values.defaults();

    private Config() {}

    public static void reload() {
        FileConfiguration config = MineBingo.getInstance().getConfig();
        values = new Values(
                atLeastOne(config.getInt("game.min-players", 2)),
                atLeastOne(config.getInt("game.max-players", 16)),
                nonNegative(config.getInt("game.countdown-seconds", 90)),
                nonNegative(config.getInt("game.all-ready-countdown-seconds", 15)),
                nonNegative(config.getInt("game.observation-seconds", 30)),
                nonNegative(config.getInt("game.observation-height-offset", 30)),
                nonNegative(config.getInt("game.finish-delay-seconds", 10)),
                config.getBoolean("game.allow-teammate-damage", false),
                stringOrDefault(config.getString("world.prefix", "bingo_"), "bingo_"),
                clamp(config.getInt("world.spawn-range", 500), 1, 1_000_000),
                clamp(config.getInt("board.difficulty-midpoint", 30), 0, 100),
                clamp(config.getInt("board.difficulty-range", 15), 0, 100),
                clamp(config.getInt("teams.max-teams", 4), 1, 4),
                atLeastOne(config.getInt("teams.max-per-team", 4))
        );
    }

    public static int getMinPlayers() { return values.minPlayers(); }
    public static int getMaxPlayers() { return values.maxPlayers(); }
    public static int getCountdownSeconds() { return values.countdownSeconds(); }
    public static int getAllReadyCountdownSeconds() { return values.allReadyCountdownSeconds(); }
    public static int getObservationSeconds() { return values.observationSeconds(); }
    public static int getObservationHeightOffset() { return values.observationHeightOffset(); }
    public static int getFinishDelaySeconds() { return values.finishDelaySeconds(); }
    public static boolean isAllowTeammateDamage() { return values.allowTeammateDamage(); }
    public static String getWorldPrefix() { return values.worldPrefix(); }
    public static int getSpawnRange() { return values.spawnRange(); }
    public static int getDifficultyMidpoint() { return values.difficultyMidpoint(); }
    public static int getDifficultyRange() { return values.difficultyRange(); }
    public static int getMaxTeams() { return values.maxTeams(); }
    public static int getMaxPerTeam() { return values.maxPerTeam(); }

    private static int atLeastOne(int value) {
        return Math.max(1, value);
    }

    private static int nonNegative(int value) {
        return Math.max(0, value);
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static String stringOrDefault(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private record Values(
            int minPlayers,
            int maxPlayers,
            int countdownSeconds,
            int allReadyCountdownSeconds,
            int observationSeconds,
            int observationHeightOffset,
            int finishDelaySeconds,
            boolean allowTeammateDamage,
            String worldPrefix,
            int spawnRange,
            int difficultyMidpoint,
            int difficultyRange,
            int maxTeams,
            int maxPerTeam) {

        private static Values defaults() {
            return new Values(2, 16, 90, 15, 30, 30, 10, false,
                    "bingo_", 500, 30, 15, 4, 4);
        }
    }
}
