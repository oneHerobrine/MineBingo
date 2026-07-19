package dev.onelili.minebingo.map;

import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMapData;
import dev.onelili.minebingo.game.BingoBoard;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.TeamColor;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MapRendererTest {

    @Test
    void rendersOneCompletePaletteBufferAndReflectsCollectedItems() {
        Material[][] grid = new Material[5][5];
        for (Material[] row : grid) Arrays.fill(row, Material.STONE);

        Map<TeamColor, BingoTeam> teams = new EnumMap<>(TeamColor.class);
        for (TeamColor color : TeamColor.values()) teams.put(color, new BingoTeam(color));

        MapRenderer renderer = new MapRenderer(new BingoBoard(grid), teams);
        byte[] before = renderer.renderAndCache();
        assertEquals(128 * 128, before.length);

        teams.get(TeamColor.RED).collect(Material.STONE);
        byte[] after = renderer.renderAndCache();
        assertEquals(128 * 128, after.length);
        assertFalse(Arrays.equals(before, after));
        assertFalse(org.bukkit.map.MapRenderer.class.isAssignableFrom(MapRenderer.class));
    }

    @Test
    void packetEventsExposesTheFullMapPayloadConstructor() throws NoSuchMethodException {
        assertNotNull(WrapperPlayServerMapData.class.getConstructor(
                int.class,
                byte.class,
                boolean.class,
                boolean.class,
                List.class,
                int.class,
                int.class,
                int.class,
                int.class,
                byte[].class));
    }

    @Test
    void rejectsPartialPixelBuffers() {
        assertThrows(IllegalArgumentException.class,
                () -> MapRenderer.createPacket(1, new byte[127 * 128]));
    }
}
