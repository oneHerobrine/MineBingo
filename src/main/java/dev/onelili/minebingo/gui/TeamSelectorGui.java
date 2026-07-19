package dev.onelili.minebingo.gui;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.Arena;
import dev.onelili.minebingo.game.ArenaManager;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.TeamColor;
import dev.onelili.minebingo.util.Config;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public class TeamSelectorGui implements Listener {

    private static final Component TITLE = legacy("§0§l⚑ 选择你的队伍");
    private static final int[] TEAM_CENTERS = {11, 15, 38, 42};
    private static final int LEAVE_SLOT = 49;
    private static final Set<Inventory> OPEN_GUIS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Integer, TeamColor> TEAM_SLOT_COLORS = createTeamSlotColors();

    public TeamSelectorGui() {}

    public void open(Player player, Arena arena) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        ItemStack filler = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inv.getSize(); slot++) {
            inv.setItem(slot, filler);
        }

        int maxPerTeam = Config.getMaxPerTeam();
        BingoTeam currentTeam = arena.teamOf(player.getUniqueId());
        TeamColor[] colors = TeamColor.values();
        int teamCount = Math.max(1, Math.min(Config.getMaxTeams(), colors.length));

        for (int index = 0; index < TEAM_CENTERS.length && index < teamCount; index++) {
            TeamColor color = colors[index];
            BingoTeam team = arena.getTeams().get(color);
            boolean current = team != null && team == currentTeam;
            int center = TEAM_CENTERS[index];

            for (int slot : patternSlots(center)) {
                if (slot == center) {
                    inv.setItem(slot, makeTeamCenter(color, team, current, maxPerTeam));
                } else {
                    inv.setItem(slot, makeTeamFrame(color, team, current, maxPerTeam));
                }
            }
        }

        inv.setItem(LEAVE_SLOT, makeItem(Material.BARRIER, "§c§l退出当前队伍",
                List.of("§7留在游戏大厅，但清除队伍与准备状态")));

        OPEN_GUIS.add(inv);
        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!OPEN_GUIS.contains(event.getInventory())) return;

        event.setCancelled(true);
        ArenaManager arenaManager = MineBingo.getInstance().getArenaManager();
        Arena arena = arenaManager.getArena(player);
        if (arena == null) {
            player.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        TeamColor selected = TEAM_SLOT_COLORS.get(slot);
        int teamCount = Math.max(1, Math.min(Config.getMaxTeams(), TeamColor.values().length));
        if (selected != null && selected.getIndex() < teamCount) {
            arenaManager.joinTeam(player, selected);
            open(player, arena);
            return;
        }

        if (slot == LEAVE_SLOT) {
            arenaManager.leaveTeam(player);
            open(player, arena);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        OPEN_GUIS.remove(event.getInventory());
    }

    private static Map<Integer, TeamColor> createTeamSlotColors() {
        Map<Integer, TeamColor> slots = new HashMap<>();
        TeamColor[] colors = TeamColor.values();
        for (int index = 0; index < TEAM_CENTERS.length && index < colors.length; index++) {
            for (int slot : patternSlots(TEAM_CENTERS[index])) {
                slots.put(slot, colors[index]);
            }
        }
        return Map.copyOf(slots);
    }

    private static List<Integer> patternSlots(int center) {
        List<Integer> slots = new ArrayList<>(9);
        for (int rowOffset = -1; rowOffset <= 1; rowOffset++) {
            for (int columnOffset = -1; columnOffset <= 1; columnOffset++) {
                slots.add(center + rowOffset * 9 + columnOffset);
            }
        }
        return slots;
    }

    private static ItemStack makeTeamCenter(
            TeamColor color, BingoTeam team, boolean current, int maxPerTeam) {
        int size = team == null ? 0 : team.size();
        List<String> lore = new ArrayList<>();
        lore.add("§7队员 §f" + size + "§7/§f" + maxPerTeam);

        List<String> names = memberNames(team);
        if (names.isEmpty()) {
            lore.add("§8- 暂无队员");
        } else {
            for (String name : names) {
                lore.add("§8- " + color.getLegacyColor() + name);
            }
        }

        lore.add(" ");
        if (current) {
            lore.add("§a§l已选择");
        } else if (size >= maxPerTeam) {
            lore.add("§c§l队伍已满");
        } else {
            lore.add("§e点击加入");
        }

        return makeItem(color.getMaterial(),
                color.getLegacyColor() + "§l" + color.getDisplayName(), lore);
    }

    private static ItemStack makeTeamFrame(
            TeamColor color, BingoTeam team, boolean current, int maxPerTeam) {
        int size = team == null ? 0 : team.size();
        String action = current ? "§a当前队伍" : size >= maxPerTeam ? "§c队伍已满" : "§e点击加入";
        return makeItem(getGlassMaterial(color),
                color.getLegacyColor() + "§l" + color.getDisplayName(),
                List.of("§7人数 §f" + size + "§7/§f" + maxPerTeam, action));
    }

    private static List<String> memberNames(BingoTeam team) {
        if (team == null) return List.of();
        return team.getPlayers().stream()
                .map(TeamSelectorGui::playerName)
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private static String playerName(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return offline.getName() == null ? uuid.toString().substring(0, 8) : offline.getName();
    }

    private static Material getGlassMaterial(TeamColor color) {
        return switch (color) {
            case RED -> Material.RED_STAINED_GLASS_PANE;
            case BLUE -> Material.BLUE_STAINED_GLASS_PANE;
            case GREEN -> Material.GREEN_STAINED_GLASS_PANE;
            case YELLOW -> Material.YELLOW_STAINED_GLASS_PANE;
        };
    }

    private static ItemStack makeItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        meta.lore(lore.stream().map(TeamSelectorGui::legacy).toList());
        item.setItemMeta(meta);
        return item;
    }

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text);
    }
}
