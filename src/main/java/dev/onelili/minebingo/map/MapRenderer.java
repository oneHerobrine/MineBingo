package dev.onelili.minebingo.map;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketContainer;
import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.BingoBoard;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.TeamColor;
import org.bukkit.entity.Player;
import org.bukkit.map.MapPalette;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@SuppressWarnings("deprecation")
public class MapRenderer {

    // 地图布局常量
    private static final int MAP_SIZE = 128;
    private static final int GRID_COLS = 5;
    private static final int GRID_ROWS = 5;
    private static final int MARGIN = 4;       // 外边距
    private static final int CELL_SIZE = 24;   // 每格大小（含格线间距）
    private static final int ICON_SIZE = 16;   // 物品图标大小
    private static final int ICON_OFFSET = 4;  // 图标在格子内的偏移（居中于 24px 格子）
    private static final int CORNER_SIZE = 6;  // 队伍角落标记大小

    // 纹理缓存（全局共享）
    private static final ConcurrentHashMap<String, BufferedImage> TEXTURE_CACHE = new ConcurrentHashMap<>();

    // 颜色常量
    private static final Color BG_COLOR   = new Color(0x2A2A2A); // 背景深灰
    private static final Color CELL_COLOR = new Color(0x4A4A4A); // 格子背景
    // GRID_COLOR 仅用于格线（由背景色自然形成，无需单独绘制）

    private final int mapId;
    private final BingoBoard board;
    private final Map<TeamColor, BingoTeam> teams;

    // 渲染缓存（volatile 保证跨线程可见性）
    private volatile byte[] cachedPixels = null;

    public MapRenderer(int mapId, BingoBoard board, Map<TeamColor, BingoTeam> teams) {
        this.mapId = mapId;
        this.board = board;
        this.teams = teams;
    }

    /**
     * 重新渲染地图并推送给指定玩家列表。
     * 通常在有玩家收集物品、队伍状态变化后调用。
     */
    public void render(List<Player> players) {
        cachedPixels = compose();
        for (Player player : players) {
            sendMapPacket(player, cachedPixels);
        }
    }

    /**
     * 向单个玩家发送当前缓存的地图。
     * 用于玩家加入游戏或重新打开地图时补发。
     */
    public void sendCached(Player player) {
        byte[] pixels = cachedPixels;
        if (pixels == null) {
            pixels = compose();
            cachedPixels = pixels;
        }
        sendMapPacket(player, pixels);
    }

    /**
     * 合成 128×128 地图图像并转换为 Minecraft 地图调色板字节数组。
     */
    private byte[] compose() {
        BufferedImage image = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();

        // 整体背景（深灰，也充当格线颜色）
        g.setColor(BG_COLOR);
        g.fillRect(0, 0, MAP_SIZE, MAP_SIZE);

        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                int x = MARGIN + col * CELL_SIZE;
                int y = MARGIN + row * CELL_SIZE;

                // 格子背景（留 1px 边框作为格线）
                g.setColor(CELL_COLOR);
                g.fillRect(x + 1, y + 1, CELL_SIZE - 2, CELL_SIZE - 2);

                // 物品图标（16×16，偏移 4px 居中）
                org.bukkit.Material mat = board.get(row, col);
                BufferedImage icon = loadTexture(mat);
                if (icon != null) {
                    g.drawImage(icon, x + ICON_OFFSET, y + ICON_OFFSET, ICON_SIZE, ICON_SIZE, null);
                }

                // 四个角落的队伍收集标记
                // 顺序：RED=左上, BLUE=右上, GREEN=左下, YELLOW=右下
                TeamColor[] corners = {
                    TeamColor.RED,
                    TeamColor.BLUE,
                    TeamColor.GREEN,
                    TeamColor.YELLOW
                };
                int[][] cornerOffsets = {
                    {1, 1},                                                         // 左上
                    {CELL_SIZE - CORNER_SIZE - 1, 1},                              // 右上
                    {1, CELL_SIZE - CORNER_SIZE - 1},                              // 左下
                    {CELL_SIZE - CORNER_SIZE - 1, CELL_SIZE - CORNER_SIZE - 1}     // 右下
                };

                for (int ti = 0; ti < corners.length; ti++) {
                    TeamColor tc = corners[ti];
                    BingoTeam team = teams.get(tc);
                    if (team != null && team.hasCollected(mat)) {
                        g.setColor(tc.getMapColor());
                        g.fillRect(
                            x + cornerOffsets[ti][0],
                            y + cornerOffsets[ti][1],
                            CORNER_SIZE,
                            CORNER_SIZE
                        );
                    }
                }
            }
        }

        g.dispose();

        // MapPalette.imageToBytes 将 RGB 图像映射到 Minecraft 地图调色板索引
        return MapPalette.imageToBytes(image);
    }

    /**
     * 加载物品纹理。先尝试 textures/item/，再尝试 textures/block/，失败则用 barrier 占位。
     * 结果缓存到静态 Map 中，避免重复 IO。
     */
    private static BufferedImage loadTexture(org.bukkit.Material mat) {
        String name = mat.name().toLowerCase(Locale.ROOT);
        return TEXTURE_CACHE.computeIfAbsent(name, k -> {
            for (String prefix : new String[]{"textures/item/", "textures/block/"}) {
                InputStream in = MineBingo.getInstance().getResource(prefix + k + ".png");
                if (in != null) {
                    try {
                        BufferedImage img = ImageIO.read(in);
                        // 缩放到 ICON_SIZE × ICON_SIZE，使用最近邻插值保留像素风格
                        BufferedImage scaled = new BufferedImage(ICON_SIZE, ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D sg = scaled.createGraphics();
                        sg.setRenderingHint(
                            RenderingHints.KEY_INTERPOLATION,
                            RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                        );
                        sg.drawImage(img, 0, 0, ICON_SIZE, ICON_SIZE, null);
                        sg.dispose();
                        return scaled;
                    } catch (IOException e) {
                        MineBingo.getInstance().getLogger().warning(
                            "无法加载纹理: " + prefix + k + ".png — " + e.getMessage()
                        );
                    }
                }
            }
            // 兜底：barrier 占位图
            InputStream fallback = MineBingo.getInstance().getResource("textures/item/barrier.png");
            if (fallback != null) {
                try {
                    return ImageIO.read(fallback);
                } catch (IOException ignored) {
                    // 忽略，返回 null 让格子留空
                }
            }
            return null;
        });
    }

    /**
     * 通过 ProtocolLib 向玩家发送 Play.Server.MAP 数据包。
     *
     * MAP 包结构（1.20.x / 26.x NMS ClientboundMapItemDataPacket）：
     *   int      mapId
     *   byte     scale       = 0
     *   boolean  locked      = true  (防止服务端地图数据覆盖)
     *   Optional decorations = empty
     *   ColorPatch (内嵌结构):
     *     int   startX  = 0
     *     int   startY  = 0
     *     int   width   = 128
     *     int   height  = 128
     *     byte[] data   = 16384 字节
     */
    private void sendMapPacket(Player player, byte[] pixels) {
        try {
            var manager = ProtocolLibrary.getProtocolManager();
            PacketContainer packet = manager.createPacket(PacketType.Play.Server.MAP);

            // mapId
            packet.getIntegers().write(0, mapId);
            // scale = 0
            packet.getBytes().write(0, (byte) 0);
            // locked = true
            packet.getBooleans().write(0, true);
            // decorations = Optional.empty()
            packet.getSpecificModifier(Optional.class).write(0, Optional.empty());

            // ColorPatch 结构体
            var structures = packet.getStructures();
            if (structures.size() > 0) {
                // ProtocolLib 将 ColorPatch 包装为 InternalStructure
                var patch = structures.read(0);
                patch.getIntegers().write(0, 0);    // startX
                patch.getIntegers().write(1, 0);    // startY
                patch.getIntegers().write(2, 128);  // width
                patch.getIntegers().write(3, 128);  // height
                patch.getByteArrays().write(0, pixels);
                structures.write(0, patch);
            } else {
                // 旧版平铺字段降级处理
                packet.getByteArrays().write(0, pixels);
            }

            manager.sendServerPacket(player, packet);
        } catch (Exception e) {
            MineBingo.getInstance().getLogger().warning(
                "发送地图数据包失败 (mapId=" + mapId + ", player=" + player.getName() + "): " + e.getMessage()
            );
        }
    }
}
