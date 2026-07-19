package dev.onelili.minebingo.util;

import dev.onelili.minebingo.MineBingo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public final class Messages {

    private static volatile FileConfiguration messages = new YamlConfiguration();

    private Messages() {}

    public static void reload() {
        File file = new File(MineBingo.getInstance().getDataFolder(), "messages.yml");
        if (!file.exists()) MineBingo.getInstance().saveResource("messages.yml", false);
        FileConfiguration loaded = YamlConfiguration.loadConfiguration(file);

        InputStream defaults = MineBingo.getInstance().getResource("messages.yml");
        if (defaults != null) {
            try (defaults) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(
                        new InputStreamReader(defaults, StandardCharsets.UTF_8)));
                loaded.options().copyDefaults(true);
            } catch (java.io.IOException impossible) {
                throw new IllegalStateException("无法关闭 messages.yml 资源流", impossible);
            }
        }
        messages = loaded;
    }

    private static String prefix() {
        return color(messages.getString("prefix", "&8[&bMineBingo&8] "));
    }

    public static String color(String s) {
        StringBuilder converted = new StringBuilder(s.length());
        for (int index = 0; index < s.length(); index++) {
            char current = s.charAt(index);
            if (current == '&' && index + 1 < s.length() && isLegacyCode(s.charAt(index + 1))) {
                converted.append('§');
            } else {
                converted.append(current);
            }
        }
        return converted.toString();
    }

    private static boolean isLegacyCode(char value) {
        char code = Character.toLowerCase(value);
        return (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')
                || (code >= 'k' && code <= 'o') || code == 'r';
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

    private static Component component(String legacyText) {
        return LegacyComponentSerializer.legacySection().deserialize(legacyText);
    }

    public static void send(Player player, String key, Map<String, String> vars) {
        String msg = replace(get(key), vars);
        Component component = component(prefix() + msg);
        MineBingo.getInstance().getFoliaScheduler()
                .runAtEntity(player, () -> player.sendMessage(component));
    }

    public static void send(Player player, String key) {
        Component component = component(prefix() + get(key));
        MineBingo.getInstance().getFoliaScheduler()
                .runAtEntity(player, () -> player.sendMessage(component));
    }

    public static void broadcast(String key, Map<String, String> vars) {
        String msg = prefix() + replace(get(key), vars);
        Component component = component(msg);
        MineBingo plugin = MineBingo.getInstance();
        plugin.getFoliaScheduler().runGlobal(() -> {
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                plugin.getFoliaScheduler()
                        .runAtEntity(player, () -> player.sendMessage(component));
            }
        });
    }

    public static void sendList(Player player, String key, Map<String, String> vars) {
        List<Component> lines = messages.getStringList(key).stream()
                .map(line -> component(color(replace(line, vars))))
                .toList();
        MineBingo.getInstance().getFoliaScheduler().runAtEntity(player,
                () -> lines.forEach(player::sendMessage));
    }

    public static void sendActionBar(Player player, String key, Map<String, String> vars) {
        String msg = replace(get(key), vars);
        Component component = component(color(msg));
        MineBingo.getInstance().getFoliaScheduler()
                .runAtEntity(player, () -> player.sendActionBar(component));
    }
}
