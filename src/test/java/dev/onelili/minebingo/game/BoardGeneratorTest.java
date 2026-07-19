package dev.onelili.minebingo.game;

import dev.onelili.minebingo.map.MapRenderer;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class BoardGeneratorTest {

    private static YamlConfiguration configuration;
    private static final Map<Material, Set<String>> MATERIAL_TAGS = new HashMap<>();
    private static final Map<String, Integer> TAG_LIMITS = new HashMap<>();

    @BeforeAll
    static void loadBoard() {
        configuration = YamlConfiguration.loadConfiguration(new InputStreamReader(
                BoardGeneratorTest.class.getResourceAsStream("/board.yml"), StandardCharsets.UTF_8));

        int loaded = BoardGenerator.loadConfiguration(configuration, message -> fail(message));
        assertEquals(1424, loaded);

        ConfigurationSection limits = configuration.getConfigurationSection("tags");
        assertNotNull(limits);
        for (String tag : limits.getKeys(false)) {
            TAG_LIMITS.put(tag, limits.getInt(tag + ".limit"));
        }

        for (String key : configuration.getKeys(false)) {
            if (key.equals("tags")) continue;
            Material material = Material.matchMaterial(key);
            assertNotNull(material, key);
            MATERIAL_TAGS.put(material, new HashSet<>(configuration.getStringList(key + ".tags")));
        }
    }

    @Test
    void generatesUniqueBoardsWithinEveryTagLimit() {
        Random random = new Random(0xB1A60L);
        for (int iteration = 0; iteration < 500; iteration++) {
            BingoBoard board = BoardGenerator.generate(30, 15, random);
            assertEquals(25, board.getAllItems().size());

            Map<String, Integer> counts = new HashMap<>();
            for (Material material : board.getAllItems()) {
                for (String tag : MATERIAL_TAGS.getOrDefault(material, Set.of())) {
                    counts.merge(tag, 1, Integer::sum);
                }
            }

            for (Map.Entry<String, Integer> limit : TAG_LIMITS.entrySet()) {
                assertTrue(counts.getOrDefault(limit.getKey(), 0) <= limit.getValue(),
                        () -> limit.getKey() + " exceeded: " + counts);
            }
        }
    }

    @Test
    void registryOnlyContainsCollectibleKinds() {
        Map<String, Long> kindCounts = configuration.getKeys(false).stream()
                .filter(key -> !key.equals("tags"))
                .map(key -> configuration.getString(key + ".kind"))
                .collect(java.util.stream.Collectors.groupingBy(kind -> kind, java.util.stream.Collectors.counting()));

        assertEquals(Map.of("BLOCK", 1022L, "ITEM", 402L), kindCounts);
    }

    @Test
    void barrierIsTheOnlyUnobtainableEntry() {
        assertFalse(configuration.contains("tags.CREATIVE_ONLY"));
        assertEquals(0, configuration.getInt("tags.UNOBTAINABLE.limit", -1));
        assertEquals(4, configuration.getInt("BARRIER.difficulty", -1));
        assertEquals(List.of("UNOBTAINABLE"), configuration.getStringList("BARRIER.tags"));

        long restrictedEntries = configuration.getKeys(false).stream()
                .filter(key -> !key.equals("tags"))
                .filter(key -> configuration.getStringList(key + ".tags").stream()
                        .anyMatch(tag -> tag.equals("CREATIVE_ONLY") || tag.equals("UNOBTAINABLE")))
                .count();
        assertEquals(1L, restrictedEntries);
    }

    @Test
    void everyMaterialHasReadableTexture() throws IOException {
        for (String key : configuration.getKeys(false)) {
            if (key.equals("tags")) continue;
            String name = key.toLowerCase(java.util.Locale.ROOT);
            InputStream stream = BoardGeneratorTest.class.getResourceAsStream("/textures/" + name + ".png");
            assertNotNull(stream, key);
            try (InputStream texture = stream) {
                BufferedImage image = ImageIO.read(texture);
                assertNotNull(image, key);
                assertTrue(image.getWidth() > 0 && image.getHeight() > 0, key);
            }
        }
    }

    @Test
    void rendersGeneratedBoardFromPackagedTextures() {
        BingoBoard board = BoardGenerator.generate(30, 15, new Random(42));
        Map<TeamColor, BingoTeam> teams = java.util.Arrays.stream(TeamColor.values())
                .collect(Collectors.toMap(color -> color, BingoTeam::new));
        MapRenderer renderer = new MapRenderer(board, teams);
        renderer.refresh(0, java.util.List.of());
    }
}
