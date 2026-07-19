package dev.onelili.minebingo.game;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArenaTest {

    @Test
    void removingPlayerClearsEveryPerPlayerState() {
        Arena arena = new Arena(UUID.randomUUID());
        UUID player = UUID.randomUUID();
        BingoTeam team = arena.getTeams().get(TeamColor.RED);

        arena.addPlayer(player);
        arena.assignTeam(player, team);
        arena.setReady(player);
        arena.voteForDraw(player);

        assertTrue(arena.removePlayer(player));
        assertFalse(arena.getPlayers().contains(player));
        assertFalse(arena.getReadyPlayers().contains(player));
        assertFalse(team.hasPlayer(player));
        assertFalse(arena.hasVotedForDraw(player));
        assertNull(arena.teamOf(player));
    }

    @Test
    void boardDetectsCompletedLine() {
        Material[] materials = {
                Material.STONE, Material.COBBLESTONE, Material.DIRT, Material.SAND, Material.GRAVEL,
                Material.OAK_LOG, Material.SPRUCE_LOG, Material.BIRCH_LOG, Material.JUNGLE_LOG, Material.ACACIA_LOG,
                Material.COAL, Material.IRON_INGOT, Material.COPPER_INGOT, Material.GOLD_INGOT, Material.REDSTONE,
                Material.LAPIS_LAZULI, Material.DIAMOND, Material.EMERALD, Material.FLINT, Material.FEATHER,
                Material.STRING, Material.BONE, Material.APPLE, Material.CARROT, Material.POTATO
        };
        Material[][] grid = new Material[5][5];
        for (int index = 0; index < materials.length; index++) {
            grid[index / 5][index % 5] = materials[index];
        }

        BingoBoard board = new BingoBoard(grid);
        BingoTeam team = new BingoTeam(TeamColor.BLUE);
        for (int column = 0; column < 5; column++) {
            team.collect(grid[0][column]);
        }

        assertTrue(board.hasLine(team));
    }
}
