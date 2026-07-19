package dev.onelili.minebingo.game;

import org.bukkit.Material;

import java.util.*;

public class BingoBoard {
    private final Material[][] grid = new Material[5][5]; // grid[row][col]
    private final Set<Material> allItems = EnumSet.noneOf(Material.class);

    public BingoBoard(Material[][] grid) {
        for (int r = 0; r < 5; r++) {
            for (int c = 0; c < 5; c++) {
                this.grid[r][c] = grid[r][c];
                allItems.add(grid[r][c]);
            }
        }
    }

    public Material get(int row, int col) { return grid[row][col]; }
    public boolean contains(Material m) { return allItems.contains(m); }
    public Material[][] getGrid() {
        Material[][] copy = new Material[5][5];
        for (int row = 0; row < 5; row++) {
            System.arraycopy(grid[row], 0, copy[row], 0, 5);
        }
        return copy;
    }
    public Set<Material> getAllItems() { return Set.copyOf(allItems); }

    /** 检查某队伍是否连线（行/列/对角） */
    public boolean hasLine(BingoTeam team) {
        // 行
        for (int r = 0; r < 5; r++) {
            boolean line = true;
            for (int c = 0; c < 5; c++) if (!team.hasCollected(grid[r][c])) { line = false; break; }
            if (line) return true;
        }
        // 列
        for (int c = 0; c < 5; c++) {
            boolean line = true;
            for (int r = 0; r < 5; r++) if (!team.hasCollected(grid[r][c])) { line = false; break; }
            if (line) return true;
        }
        // 对角
        boolean d1 = true, d2 = true;
        for (int i = 0; i < 5; i++) {
            if (!team.hasCollected(grid[i][i])) d1 = false;
            if (!team.hasCollected(grid[i][4-i])) d2 = false;
        }
        return d1 || d2;
    }
}
