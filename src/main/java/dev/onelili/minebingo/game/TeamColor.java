package dev.onelili.minebingo.game;

import org.bukkit.ChatColor;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import java.awt.Color;

public enum TeamColor {
    RED("红队", ChatColor.RED, new Color(0xCC2222), DyeColor.RED, Material.RED_WOOL, 0),
    BLUE("蓝队", ChatColor.BLUE, new Color(0x2244CC), DyeColor.BLUE, Material.BLUE_WOOL, 1),
    GREEN("绿队", ChatColor.GREEN, new Color(0x22AA22), DyeColor.GREEN, Material.GREEN_WOOL, 2),
    YELLOW("黄队", ChatColor.YELLOW, new Color(0xDDAA00), DyeColor.YELLOW, Material.YELLOW_WOOL, 3);

    private final String displayName;
    private final ChatColor chatColor;
    private final Color mapColor;
    private final DyeColor dyeColor;
    private final Material material;
    private final int index;

    TeamColor(String displayName, ChatColor chatColor, Color mapColor, DyeColor dyeColor, Material material, int index) {
        this.displayName = displayName;
        this.chatColor = chatColor;
        this.mapColor = mapColor;
        this.dyeColor = dyeColor;
        this.material = material;
        this.index = index;
    }

    public String getDisplayName() { return displayName; }
    public ChatColor getChatColor() { return chatColor; }
    public Color getMapColor() { return mapColor; }
    public DyeColor getDyeColor() { return dyeColor; }
    public Material getMaterial() { return material; }
    public int getIndex() { return index; }
}
