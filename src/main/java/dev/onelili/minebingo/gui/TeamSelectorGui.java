package dev.onelili.minebingo.gui;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.Arena;
import dev.onelili.minebingo.game.ArenaManager;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.TeamColor;
import dev.onelili.minebingo.util.Config;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class TeamSelectorGui implements Listener {

    /** 记录当前打开的 GUI Inventory，使用弱引用避免内存泄漏 */
    private static final Set<Inventory> OPEN_GUIS = Collections.newSetFromMap(new WeakHashMap<>());

    /** 4个队伍按钮在 54 格 GUI 中的槽位（每队占一列） */
    private static final int[] TEAM_SLOTS = {10, 19, 28, 37};

    /** 退出队伍按钮槽位 */
    private static final int LEAVE_SLOT = 13;

    private TeamSelectorGui() {}

    /**
     * 打开队伍选择 GUI。
     *
     * @param player 要打开 GUI 的玩家
     * @param arena  当前竞技场实例
     */
    public static void open(Player player, Arena arena) {
        Inventory inv = Bukkit.createInventory(null, 54,
                ChatColor.translateAlternateColorCodes('&', "&8&l选择队伍"));

        // 用黑色玻璃板填充所有格子
        ItemStack black = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, black);
        }

        // 放置4个队伍按钮
        int maxPerTeam = Config.getMaxPerTeam();
        TeamColor[] colors = TeamColor.values();
        BingoTeam currentTeam = arena.teamOf(player.getUniqueId());

        for (int i = 0; i < colors.length && i < TEAM_SLOTS.length; i++) {
            TeamColor tc = colors[i];
            BingoTeam team = arena.getTeams().get(tc);
            boolean isCurrent = (team != null && team.equals(currentTeam));
            inv.setItem(TEAM_SLOTS[i], makeTeamButton(tc, team, isCurrent, maxPerTeam));
        }

        // 退出队伍按钮
        inv.setItem(LEAVE_SLOT, makeItem(Material.BARRIER, "&c退出队伍"));

        OPEN_GUIS.add(inv);
        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 事件处理
    // -------------------------------------------------------------------------

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (!OPEN_GUIS.contains(e.getInventory())) return;

        e.setCancelled(true);

        int slot = e.getRawSlot();
        ArenaManager arenaManager = MineBingo.getInstance().getArenaManager();
        Arena arena = arenaManager.getArena(player);
        if (arena == null) {
            player.closeInventory();
            return;
        }

        // 检查是否点击了某个队伍按钮
        TeamColor[] colors = TeamColor.values();
        for (int i = 0; i < TEAM_SLOTS.length && i < colors.length; i++) {
            if (slot == TEAM_SLOTS[i]) {
                arenaManager.joinTeam(player, colors[i]);
                open(player, arena); // 刷新 GUI 显示最新状态
                return;
            }
        }

        // 点击退出队伍按钮
        if (slot == LEAVE_SLOT) {
            arenaManager.leaveTeam(player);
            open(player, arena);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        OPEN_GUIS.remove(e.getInventory());
    }

    // -------------------------------------------------------------------------
    // 私有工具方法
    // -------------------------------------------------------------------------

    /**
     * 根据队伍颜色返回对应的染色玻璃板材料。
     */
    private static Material getGlassMaterial(TeamColor tc) {
        return switch (tc) {
            case RED    -> Material.RED_STAINED_GLASS_PANE;
            case BLUE   -> Material.BLUE_STAINED_GLASS_PANE;
            case GREEN  -> Material.GREEN_STAINED_GLASS_PANE;
            case YELLOW -> Material.YELLOW_STAINED_GLASS_PANE;
        };
    }

    /**
     * 构建队伍选择按钮 ItemStack。
     *
     * @param tc          队伍颜色枚举
     * @param team        对应的 BingoTeam 实例
     * @param isCurrent   该玩家当前是否在此队伍
     * @param maxPerTeam  每队最大人数上限
     */
    private static ItemStack makeTeamButton(TeamColor tc, BingoTeam team, boolean isCurrent, int maxPerTeam) {
        Material mat = getGlassMaterial(tc);
        int size = (team != null) ? team.size() : 0;

        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&',
                "&7玩家: &a" + size + "/" + maxPerTeam));

        if (isCurrent) {
            lore.add(ChatColor.translateAlternateColorCodes('&', "&a✔ 当前队伍"));
        }
        if (size >= maxPerTeam) {
            lore.add(ChatColor.translateAlternateColorCodes('&', "&c已满"));
        }

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',
                    tc.getChatColor().toString() + "&l" + tc.getDisplayName()));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * 构建一个只有名字的 ItemStack（用于填充格或功能按钮）。
     */
    private static ItemStack makeItem(Material mat, String name) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            item.setItemMeta(meta);
        }
        return item;
    }
}
