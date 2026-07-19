package dev.onelili.minebingo.game;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import java.awt.Color;

public enum TeamColor {
    RED("红队", "§c", new Color(0xCC2222), DyeColor.RED, Material.RED_WOOL, 0),
    BLUE("蓝队", "§9", new Color(0x2244CC), DyeColor.BLUE, Material.BLUE_WOOL, 1),
    GREEN("绿队", "§a", new Color(0x22AA22), DyeColor.GREEN, Material.GREEN_WOOL, 2),
    YELLOW("黄队", "§e", new Color(0xDDAA00), DyeColor.YELLOW, Material.YELLOW_WOOL, 3);

    private final String displayName;
    private final String legacyColor;
    private final Color mapColor;
    private final DyeColor dyeColor;
    private final Material material;
    private final int index;

    TeamColor(String displayName, String legacyColor, Color mapColor, DyeColor dyeColor, Material material, int index) {
        this.displayName = displayName;
        this.legacyColor = legacyColor;
        this.mapColor = mapColor;
        this.dyeColor = dyeColor;
        this.material = material;
        this.index = index;
    }

    public String getDisplayName() { return displayName; }
    public String getLegacyColor() { return legacyColor; }
    public Color getMapColor() { return mapColor; }
    public DyeColor getDyeColor() { return dyeColor; }
    public Material getMaterial() { return material; }
    public int getIndex() { return index; }
}
