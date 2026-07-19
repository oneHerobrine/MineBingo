package dev.onelili.minebingo.map;

import org.bukkit.map.MapPalette;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MapColorPaletteTest {

    @Test
    @SuppressWarnings({"deprecation", "removal"})
    void exactlyMatchesTheMinecraftPaletteAndNearestColorAlgorithm() {
        assertEquals(247, MapColorPalette.lastProtocolIndex());
        for (int index = 4; index <= MapColorPalette.lastProtocolIndex(); index++) {
            assertEquals(
                    MapPalette.getColor((byte) index).getRGB() & 0xFFFFFF,
                    MapColorPalette.color(index),
                    "palette index " + index);
        }

        Random random = new Random(0xB16B00B5L);
        for (int iteration = 0; iteration < 10_000; iteration++) {
            int rgb = random.nextInt(0x1000000);
            assertEquals(
                    MapPalette.matchColor(
                            (rgb >> 16) & 0xFF,
                            (rgb >> 8) & 0xFF,
                            rgb & 0xFF),
                    MapColorPalette.matchColor(rgb),
                    () -> "rgb #" + String.format("%06X", rgb));
        }
    }
}
