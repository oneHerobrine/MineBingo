package dev.onelili.minebingo;

import dev.onelili.minebingo.command.BingoCommand;
import dev.onelili.minebingo.game.ArenaManager;
import dev.onelili.minebingo.game.BoardGenerator;
import dev.onelili.minebingo.gui.TeamSelectorGui;
import dev.onelili.minebingo.listener.GameListener;
import dev.onelili.minebingo.util.Messages;
import lombok.Getter;
import org.bukkit.plugin.java.JavaPlugin;

public class MineBingo extends JavaPlugin {

    private static MineBingo instance;

    @Getter
    private ArenaManager arenaManager;

    @Getter
    private TeamSelectorGui teamSelectorGui;

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        Messages.reload();
        BoardGenerator.load();

        ArenaManager.init(this);
        arenaManager = ArenaManager.getInstance();
        teamSelectorGui = new TeamSelectorGui();

        getServer().getPluginManager().registerEvents(teamSelectorGui, this);
        getServer().getPluginManager().registerEvents(new GameListener(), this);

        BingoCommand bingoCommand = new BingoCommand();
        var cmd = getCommand("bingo");
        if (cmd != null) {
            cmd.setExecutor(bingoCommand);
            cmd.setTabCompleter(bingoCommand);
        }

        getLogger().info("MineBingo 已启动！");
    }

    @Override
    public void onDisable() {
        if (arenaManager != null) {
            arenaManager.shutdown();
        }
        getLogger().info("MineBingo 已关闭。");
    }

    public void reloadPlugin() {
        reloadConfig();
        Messages.reload();
        BoardGenerator.load();
    }

    public static MineBingo getInstance() {
        return instance;
    }
}
