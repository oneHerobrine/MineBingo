package dev.onelili.minebingo.game;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.util.Config;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/**
 * 从 board.yml 随机生成 5×5 Bingo 棋盘。
 * <p>
 * 调用 {@link #load()} 在插件启用时（或重载时）加载物品池，
 * 然后通过 {@link #generate()} 生成一个不重复的棋盘。
 */
public final class BoardGenerator {

    private BoardGenerator() {}

    /** 难度（0-4）到物品条目的映射，由 {@link #load()} 填充。 */
    private static final Map<Integer, List<BoardEntry>> POOL = new HashMap<>();
    private static final Map<String, Integer> TAG_LIMITS = new HashMap<>();

    private record BoardEntry(Material material, Set<String> tags) {}

    /**
     * 从数据目录（或 jar 内置资源）加载 board.yml，填充物品池。
     * <p>
     * 若 {@code plugins/MineBingo/board.yml} 不存在，会先从 jar 中释放默认文件。
     */
    public static void load() {
        MineBingo plugin = MineBingo.getInstance();
        File file = new File(plugin.getDataFolder(), "board.yml");
        if (!file.exists()) {
            plugin.saveResource("board.yml", false);
        }

        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        // 用 jar 内置值作为缺省，确保新增条目即使外部文件缺失也能读取
        InputStream in = plugin.getResource("board.yml");
        if (in != null) {
            try (in) {
                cfg.setDefaults(YamlConfiguration.loadConfiguration(
                        new InputStreamReader(in, StandardCharsets.UTF_8)));
                cfg.options().copyDefaults(true);
            } catch (java.io.IOException impossible) {
                throw new IllegalStateException("无法关闭 board.yml 资源流", impossible);
            }
        }

        int total = loadConfiguration(cfg, plugin.getLogger()::warning);
        plugin.getLogger().info("board.yml 加载完毕，共 " + total + " 种材料");
    }

    static synchronized int loadConfiguration(FileConfiguration cfg, Consumer<String> warning) {
        POOL.clear();
        TAG_LIMITS.clear();
        for (int i = 0; i <= 4; i++) {
            POOL.put(i, new ArrayList<>());
        }

        ConfigurationSection tagsSection = cfg.getConfigurationSection("tags");
        if (tagsSection != null) {
            for (String tag : tagsSection.getKeys(false)) {
                int limit = tagsSection.getInt(tag + ".limit", -1);
                if (limit >= 0) TAG_LIMITS.put(tag.toUpperCase(Locale.ROOT), limit);
            }
        }

        for (String key : cfg.getKeys(false)) {
            if (key.equalsIgnoreCase("tags")) continue;
            ConfigurationSection section = cfg.getConfigurationSection(key);
            if (section == null) continue;

            Material mat = Material.matchMaterial(key);
            if (mat == null) {
                warning.accept("board.yml: 未知材料 '" + key + "'，已跳过");
                continue;
            }

            int difficulty = Math.max(0, Math.min(4, section.getInt("difficulty", 0)));
            Set<String> tags = section.getStringList("tags").stream()
                    .map(tag -> tag.toUpperCase(Locale.ROOT))
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            POOL.get(difficulty).add(new BoardEntry(mat, tags));
        }

        return POOL.values().stream().mapToInt(List::size).sum();
    }

    /**
     * 生成一个 5×5 的不重复 Bingo 棋盘。
     * <p>
     * 每格的难度通过高斯分布随机选取，分布中心和范围由配置控制：
     * <ul>
     *   <li>{@code board.difficulty-midpoint}（0-100）映射到难度 0-4 的均值</li>
     *   <li>{@code board.difficulty-range} 控制标准差大小</li>
     * </ul>
     *
     * @return 生成的 {@link BingoBoard}
     * @throws IllegalStateException 若物品池不足以填满 25 格
     */
    public static BingoBoard generate() {
        return generate(Config.getDifficultyMidpoint(), Config.getDifficultyRange(), new Random());
    }

    static synchronized BingoBoard generate(int difficultyMidpoint, int difficultyRange, Random random) {
        // midpoint(0-100) 映射到难度均值 0-4
        double avgDifficulty = difficultyMidpoint / 25.0;
        double sigma = difficultyRange / 25.0;

        List<Material> chosen = new ArrayList<>(25);
        Set<Material> used = EnumSet.noneOf(Material.class);
        Map<String, Integer> tagCounts = new HashMap<>();

        for (int i = 0; i < 25; i++) {
            double g = random.nextGaussian() * sigma + avgDifficulty;
            int difficulty = Math.max(0, Math.min(4, (int) Math.round(g)));

            BoardEntry entry = pickFromPool(difficulty, used, tagCounts, random);
            if (entry == null) {
                // 回退：按难度从低到高遍历所有池
                for (int d = 0; d <= 4 && entry == null; d++) {
                    entry = pickFromPool(d, used, tagCounts, random);
                }
            }
            if (entry == null) {
                throw new IllegalStateException("board.yml 物品池不足以生成 25 个不重复物品");
            }
            Material mat = entry.material();
            chosen.add(mat);
            used.add(mat);
            for (String tag : entry.tags()) {
                tagCounts.merge(tag, 1, Integer::sum);
            }
        }

        Collections.shuffle(chosen, random);

        Material[][] grid = new Material[5][5];
        for (int i = 0; i < 25; i++) {
            grid[i / 5][i % 5] = chosen.get(i);
        }
        return new BingoBoard(grid);
    }

    /**
     * 从指定难度的池中随机选取一个尚未使用的物品。
     *
     * @param difficulty 目标难度（0-4）
     * @param used       已选物品集合
     * @param random     随机源
     * @return 选中的物品，池为空时返回 {@code null}
     */
    private static BoardEntry pickFromPool(
            int difficulty,
            Set<Material> used,
            Map<String, Integer> tagCounts,
            Random random) {
        List<BoardEntry> eligible = POOL.getOrDefault(difficulty, Collections.emptyList()).stream()
                .filter(entry -> !used.contains(entry.material()))
                .filter(entry -> withinTagLimits(entry, tagCounts))
                .toList();
        if (eligible.isEmpty()) return null;
        return eligible.get(random.nextInt(eligible.size()));
    }

    private static boolean withinTagLimits(BoardEntry entry, Map<String, Integer> tagCounts) {
        for (String tag : entry.tags()) {
            Integer limit = TAG_LIMITS.get(tag);
            if (limit != null && tagCounts.getOrDefault(tag, 0) >= limit) return false;
        }
        return true;
    }
}
