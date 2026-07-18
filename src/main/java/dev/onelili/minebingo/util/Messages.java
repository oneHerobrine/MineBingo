package dev.onelili.minebingo.util;

import dev.onelili.minebingo.MineBingo;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.List;
import java.util.Map;

public final class Messages {

    private static FileConfiguration messages;

    private Messages() {}

    public static void reload() {
        File file = new File(MineBingo.getInstance().getDataFolder(), "messages.yml");
        if (!file.exists()) MineBingo.getInstance().saveResource("messages.yml", false);
        messages = YamlConfiguration.loadConfiguration(file);
    }

    private static String prefix() {
        return color(messages.getString("prefix", "&8[&bMineBingo&8] "));
    }

    public static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static String get(String key) {
        return color(messages.getString(key, "&c[Missing message: " + key + "]"));
    }

    private static String replace(String template, Map<String, String> vars) {
        for (var entry : vars.entrySet()) {
            template = template.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return template;
    }

    public static void send(Player player, String key, Map<String, String> vars) {
        String msg = replace(get(key), vars);
        player.sendMessage(prefix() + msg);
    }

    public static void send(Player player, String key) {
        player.sendMessage(prefix() + get(key));
    }

    public static void broadcast(String key, Map<String, String> vars) {
        String msg = prefix() + replace(get(key), vars);
        Bukkit.broadcastMessage(msg);
    }

    public static void sendList(Player player, String key, Map<String, String> vars) {
        List<String> lines = messages.getStringList(key);
        for (String line : lines) {
            player.sendMessage(color(replace(line, vars)));
        }
    }

    public static void sendActionBar(Player player, String key, Map<String, String> vars) {
        String msg = replace(get(key), vars);
        player.sendActionBar(net.kyori.adventure.text.Component.text(color(msg)));
    }
}
