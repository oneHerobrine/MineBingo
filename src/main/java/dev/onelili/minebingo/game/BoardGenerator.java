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

/**
 * 从 board.yml 随机生成 5×5 Bingo 棋盘。
 * <p>
 * 调用 {@link #load()} 在插件启用时（或重载时）加载物品池，
 * 然后通过 {@link #generate()} 生成一个不重复的棋盘。
 */
public final class BoardGenerator {

    private BoardGenerator() {}

    /** 难度（0-4）到物品列表的映射，由 {@link #load()} 填充。 */
    private static final Map<Integer, List<Material>> POOL = new HashMap<>();

    /**
     * 从数据目录（或 jar 内置资源）加载 board.yml，填充物品池。
     * <p>
     * 若 {@code plugins/MineBingo/board.yml} 不存在，会先从 jar 中释放默认文件。
     */
    public static void load() {
        POOL.clear();
        for (int i = 0; i <= 4; i++) {
            POOL.put(i, new ArrayList<>());
        }

        MineBingo plugin = MineBingo.getInstance();
        File file = new File(plugin.getDataFolder(), "board.yml");
        if (!file.exists()) {
            plugin.saveResource("board.yml", false);
        }

        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        // 用 jar 内置值作为缺省，确保新增条目即使外部文件缺失也能读取
        InputStream in = plugin.getResource("board.yml");
        if (in != null) {
            cfg.setDefaults(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8)));
        }

        for (String key : cfg.getKeys(false)) {
            ConfigurationSection section = cfg.getConfigurationSection(key);
            if (section == null) continue;

            Material mat = Material.matchMaterial(key);
            if (mat == null) {
                plugin.getLogger().warning("board.yml: 未知材料 '" + key + "'，已跳过");
                continue;
            }

            int difficulty = Math.max(0, Math.min(4, section.getInt("difficulty", 0)));
            POOL.get(difficulty).add(mat);
        }

        int total = POOL.values().stream().mapToInt(List::size).sum();
        plugin.getLogger().info("board.yml 加载完毕，共 " + total + " 种物品");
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
        Random random = new Random();
        // midpoint(0-100) 映射到难度均值 0-4
        double avgDifficulty = Config.getDifficultyMidpoint() / 25.0;
        double sigma = Config.getDifficultyRange() / 25.0;

        List<Material> chosen = new ArrayList<>(25);
        Set<Material> used = EnumSet.noneOf(Material.class);

        for (int i = 0; i < 25; i++) {
            double g = random.nextGaussian() * sigma + avgDifficulty;
            int difficulty = Math.max(0, Math.min(4, (int) Math.round(g)));

            Material mat = pickFromPool(difficulty, used, random);
            if (mat == null) {
                // 回退：按难度从低到高遍历所有池
                for (int d = 0; d <= 4 && mat == null; d++) {
                    mat = pickFromPool(d, used, random);
                }
            }
            if (mat == null) {
                throw new IllegalStateException("board.yml 物品池不足以生成 25 个不重复物品");
            }
            chosen.add(mat);
            used.add(mat);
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
    private static Material pickFromPool(int difficulty, Set<Material> used, Random random) {
        List<Material> pool = new ArrayList<>(POOL.getOrDefault(difficulty, Collections.emptyList()));
        pool.removeAll(used);
        if (pool.isEmpty()) return null;
        return pool.get(random.nextInt(pool.size()));
    }
}
