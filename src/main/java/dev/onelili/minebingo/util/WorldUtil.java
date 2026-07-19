package dev.onelili.minebingo.util;

import dev.onelili.minebingo.MineBingo;
import net.kyori.adventure.key.Key;
import net.thenextlvl.worlds.Dimension;
import net.thenextlvl.worlds.Level;
import net.thenextlvl.worlds.WorldsAccess;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Folia-safe facade for the Worlds API. */
public final class WorldUtil {

    private WorldUtil() {}

    public static CompletableFuture<World> createGameWorld(UUID arenaId) {
        String shortId = arenaId.toString().replace("-", "").substring(0, 8);
        String prefix = Config.getWorldPrefix().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._-]", "_");
        if (prefix.isBlank()) prefix = "bingo_";
        String worldName = prefix + shortId;
        Key key = Key.key("minebingo", worldName);

        Level level = Level.builder(key)
                .dimension(Dimension.OVERWORLD)
                .structures(true)
                .build();

        MineBingo plugin = MineBingo.getInstance();
        CompletableFuture<World> result = new CompletableFuture<>();
        plugin.getFoliaScheduler().runGlobal(() -> WorldsAccess.access().create(level)
                .whenComplete((world, error) -> {
                    if (error != null) {
                        plugin.getLogger().severe(
                                "Failed to create world " + worldName + ": " + error.getMessage());
                        result.complete(null);
                    } else {
                        result.complete(world);
                    }
                })).whenComplete((ignored, schedulingError) -> {
                    if (schedulingError != null) {
                        plugin.getLogger().severe(
                                "Failed to schedule world creation for " + worldName + ": "
                                        + schedulingError.getMessage());
                        result.complete(null);
                    }
                });
        return result;
    }

    /**
     * Moves every online player out of the target world on their entity thread,
     * then invokes Worlds deletion from the global region.
     */
    public static CompletableFuture<Boolean> deleteGameWorld(World world) {
        if (world == null) {
            return CompletableFuture.completedFuture(true);
        }

        MineBingo plugin = MineBingo.getInstance();
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        plugin.getFoliaScheduler().runGlobal(() -> {
            World lobby = Bukkit.getWorlds().stream()
                    .filter(candidate -> candidate != world)
                    .findFirst()
                    .orElse(null);
            if (lobby == null) {
                plugin.getLogger().severe("Cannot delete " + world.getName()
                        + ": no fallback world is loaded");
                result.complete(false);
                return;
            }

            Location destination = lobby.getSpawnLocation();
            List<CompletableFuture<Boolean>> evacuations = new ArrayList<>();
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                evacuations.add(evacuateIfPresent(player, world, destination));
            }

            CompletableFuture.allOf(evacuations.toArray(CompletableFuture[]::new))
                    .whenComplete((ignored, evacuationError) -> {
                        boolean evacuated = evacuationError == null
                                && evacuations.stream().allMatch(future -> future.getNow(false));
                        if (!evacuated) {
                            plugin.getLogger().warning("Not deleting " + world.getName()
                                    + " because at least one player could not be evacuated");
                            result.complete(false);
                            return;
                        }
                        deleteOnGlobalRegion(world, result);
                    });
        }).whenComplete((ignored, schedulingError) -> {
            if (schedulingError != null) result.complete(false);
        });
        return result;
    }

    private static CompletableFuture<Boolean> evacuateIfPresent(
            Player player, World targetWorld, Location destination) {
        MineBingo plugin = MineBingo.getInstance();
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        plugin.getFoliaScheduler().runAtEntity(player, () -> {
            if (player.getWorld() != targetWorld) {
                result.complete(true);
                return;
            }
            plugin.getFoliaScheduler().teleportAsync(player, destination.clone())
                    .whenComplete((success, error) -> result.complete(
                            error == null && Boolean.TRUE.equals(success)));
        }, () -> result.complete(true)).whenComplete((taskResult, error) -> {
            if (error != null) result.complete(false);
        });
        return result;
    }

    private static void deleteOnGlobalRegion(World world, CompletableFuture<Boolean> result) {
        MineBingo plugin = MineBingo.getInstance();
        plugin.getFoliaScheduler().runGlobal(() -> WorldsAccess.access().delete(world)
                .whenComplete((success, error) -> {
                    if (error != null) {
                        plugin.getLogger().severe(
                                "Failed to delete world " + world.getName() + ": " + error.getMessage());
                        result.complete(false);
                    } else {
                        result.complete(Boolean.TRUE.equals(success));
                    }
                })).whenComplete((ignored, schedulingError) -> {
                    if (schedulingError != null) result.complete(false);
                });
    }
}
