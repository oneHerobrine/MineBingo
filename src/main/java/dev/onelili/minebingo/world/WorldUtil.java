package dev.onelili.minebingo.world;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.util.Config;
import net.kyori.adventure.key.Key;
import net.thenextlvl.worlds.Dimension;
import net.thenextlvl.worlds.Level;
import net.thenextlvl.worlds.WorldsAccess;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 世界管理工具类，封装 Worlds API 的创建/删除操作。
 * <p>
 * 所有方法均返回 {@link CompletableFuture}，避免阻塞 Paper 主线程。
 */
public final class WorldUtil {

    private WorldUtil() {}

    /**
     * 异步创建游戏主世界（仅 Overworld，不生成下界/末地）。
     * <p>
     * 世界名格式：{prefix}{arenaId 前 8 位，无连字符}
     *
     * @param arenaId 竞技场 UUID
     * @return 创建完成后的世界，失败时返回 {@code null}
     */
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

        return WorldsAccess.access()
                .create(level)
                .exceptionally(ex -> {
                    MineBingo.getInstance().getLogger().severe(
                            "创建世界失败: " + worldName + " - " + ex.getMessage());
                    return null;
                });
    }

    /**
     * 异步删除游戏世界。
     * <p>
     * 先将世界内所有玩家传送到服务器主世界（{@code getWorlds().get(0)}），
     * 再通过 Worlds API 删除（卸载 + 清除文件）。
     *
     * @param world 要删除的世界，传 {@code null} 时直接返回 {@code true}
     * @return 删除成功返回 {@code true}，失败返回 {@code false}
     */
    public static CompletableFuture<Boolean> deleteGameWorld(World world) {
        if (world == null) {
            return CompletableFuture.completedFuture(true);
        }

        // 把世界内所有玩家传送到主世界出生点，避免卸载时出错
        World lobby = Bukkit.getWorlds().get(0);
        for (org.bukkit.entity.Player player : world.getPlayers()) {
            player.teleport(lobby.getSpawnLocation());
        }

        return WorldsAccess.access()
                .delete(world)
                .exceptionally(ex -> {
                    MineBingo.getInstance().getLogger().severe(
                            "删除世界失败: " + world.getName() + " - " + ex.getMessage());
                    return false;
                });
    }
}
