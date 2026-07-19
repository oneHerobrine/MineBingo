package dev.onelili.minebingo.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArenaConcurrencyTest {

    @Test
    void concurrentRegionUpdatesKeepArenaAndTeamsConsistent() throws Exception {
        Arena arena = new Arena(UUID.randomUUID());
        List<BingoTeam> teams = new ArrayList<>(arena.getTeams().values());
        List<UUID> players = java.util.stream.IntStream.range(0, 256)
                .mapToObj(ignored -> UUID.randomUUID())
                .toList();

        runConcurrently(players.stream()
                .<Callable<Void>>map(uuid -> () -> {
                    int teamIndex = Math.floorMod(uuid.hashCode(), teams.size());
                    assertTrue(arena.addPlayer(uuid));
                    arena.assignTeam(uuid, teams.get(teamIndex));
                    arena.setReady(uuid);
                    return null;
                })
                .toList());

        assertEquals(players.size(), arena.getPlayers().size());
        assertEquals(players.size(), teams.stream().mapToInt(BingoTeam::size).sum());
        assertTrue(arena.allReady());
        assertTrue(players.stream().allMatch(uuid -> arena.teamOf(uuid) != null));

        runConcurrently(players.stream()
                .<Callable<Void>>map(uuid -> () -> {
                    assertTrue(arena.removePlayer(uuid));
                    return null;
                })
                .toList());

        assertTrue(arena.getPlayers().isEmpty());
        assertTrue(arena.getReadyPlayers().isEmpty());
        assertTrue(teams.stream().allMatch(BingoTeam::isEmpty));
    }

    @Test
    void exposedCollectionsAreImmutableSnapshots() {
        Arena arena = new Arena(UUID.randomUUID());
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        arena.addPlayer(first);

        Set<UUID> snapshot = arena.getPlayers();
        arena.addPlayer(second);

        assertEquals(Set.of(first), snapshot);
        assertFalse(snapshot.contains(second));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(UUID.randomUUID()));
    }

    private static void runConcurrently(List<Callable<Void>> tasks) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (var future : executor.invokeAll(tasks)) {
                future.get();
            }
        }
    }
}
