package dev.onelili.minebingo.command;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.Arena;
import dev.onelili.minebingo.game.ArenaManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 处理 /bingo 主命令及所有子命令。
 *
 * <p>子命令列表：
 * <ul>
 *   <li>join   — 加入游戏（玩家专用）</li>
 *   <li>leave  — 离开游戏（玩家专用）</li>
 *   <li>start  — 管理员强制开始（权限 minebingo.admin）</li>
 *   <li>stop   — 管理员强制停止（权限 minebingo.admin）</li>
 *   <li>reload — 重载插件配置（权限 minebingo.admin）</li>
 *   <li>status — 查看当前游戏状态（所有人可用）</li>
 * </ul>
 */
public class BingoCommand implements CommandExecutor, TabCompleter {

    private static final String PERM_ADMIN = "minebingo.admin";
    private static final String MSG_PLAYER_ONLY = "§c只有玩家可以使用此命令。";
    private static final String MSG_NO_PERM    = "§c你没有权限执行此命令。";

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            showHelp(sender);
            return true;
        }

        ArenaManager arenaManager = MineBingo.getInstance().getArenaManager();

        switch (args[0].toLowerCase()) {
            case "join" -> {
                Player player = requirePlayer(sender);
                if (player == null) return true;
                arenaManager.joinArena(player);
            }
            case "leave" -> {
                Player player = requirePlayer(sender);
                if (player == null) return true;
                arenaManager.leaveArena(player);
            }
            case "start" -> {
                if (!sender.hasPermission(PERM_ADMIN)) {
                    sender.sendMessage(MSG_NO_PERM);
                    return true;
                }
                arenaManager.forceStart(sender);
            }
            case "stop" -> {
                if (!sender.hasPermission(PERM_ADMIN)) {
                    sender.sendMessage(MSG_NO_PERM);
                    return true;
                }
                arenaManager.forceStop(sender);
            }
            case "reload" -> {
                if (!sender.hasPermission(PERM_ADMIN)) {
                    sender.sendMessage(MSG_NO_PERM);
                    return true;
                }
                MineBingo.getInstance().reloadPlugin();
                sender.sendMessage("§aMineBingo 配置已重载。");
            }
            case "status" -> handleStatus(sender, arenaManager);
            default -> showHelp(sender);
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Tab 补全
    // -------------------------------------------------------------------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(Arrays.asList("join", "leave", "status"));
            if (sender.hasPermission(PERM_ADMIN)) {
                subs.addAll(Arrays.asList("start", "stop", "reload"));
            }
            String input = args[0].toLowerCase();
            return subs.stream()
                    .filter(s -> s.startsWith(input))
                    .toList();
        }
        return Collections.emptyList();
    }

    // -------------------------------------------------------------------------
    // 私有辅助方法
    // -------------------------------------------------------------------------

    /**
     * 校验执行者是否为玩家，不是则发送提示并返回 null。
     */
    private Player requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) return player;
        sender.sendMessage(MSG_PLAYER_ONLY);
        return null;
    }

    /**
     * 输出当前竞技场状态信息。
     */
    private void handleStatus(CommandSender sender, ArenaManager arenaManager) {
        Arena arena = arenaManager.getArena();
        if (arena == null) {
            sender.sendMessage("§7当前没有活跃的游戏。");
        } else {
            sender.sendMessage("§e游戏状态: §f" + arena.getPhase().name());
            sender.sendMessage("§e在线玩家: §f" + arena.getPlayers().size());
            sender.sendMessage("§e倒计时:   §f" + arena.getCountdown() + " 秒");
        }
    }

    /**
     * 输出帮助信息，管理员可见额外子命令。
     */
    private void showHelp(CommandSender sender) {
        sender.sendMessage("§8§l== §bMineBingo §8§l==");
        sender.sendMessage("§e/bingo join   §7- 加入游戏");
        sender.sendMessage("§e/bingo leave  §7- 离开游戏");
        sender.sendMessage("§e/bingo status §7- 查看状态");
        if (sender.hasPermission(PERM_ADMIN)) {
            sender.sendMessage("§e/bingo start  §7- 强制开始");
            sender.sendMessage("§e/bingo stop   §7- 强制停止");
            sender.sendMessage("§e/bingo reload §7- 重载配置");
        }
    }
}
