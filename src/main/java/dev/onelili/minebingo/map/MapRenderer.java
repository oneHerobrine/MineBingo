package dev.onelili.minebingo.map;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMapData;
import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.BingoBoard;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.TeamColor;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Composes the Bingo board once per state change and sends its pixels directly
 * with PacketEvents. This class deliberately does not use Bukkit MapRenderer,
 * MapCanvas, or Player#sendMap.
 */
public final class MapRenderer {

    private static final int MAP_SIZE = 128;
    private static final int GRID_COLS = 5;
    private static final int GRID_ROWS = 5;
    private static final int MARGIN = 4;
    private static final int CELL_SIZE = 24;
    private static final int ICON_SIZE = 16;
    private static final int ICON_OFFSET = 4;
    private static final int CORNER_SIZE = 6;

    private static final ConcurrentHashMap<String, BufferedImage> TEXTURE_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Byte> MAP_COLOR_CACHE = new ConcurrentHashMap<>();

    private static final Color BG_COLOR = new Color(0x2A2A2A);
    private static final Color CELL_COLOR = new Color(0x4A4A4A);

    private final BingoBoard board;
    private final Map<TeamColor, BingoTeam> teams;

    private volatile byte[] cachedPixels;

    public MapRenderer(BingoBoard board, Map<TeamColor, BingoTeam> teams) {
        this.board = board;
        this.teams = teams;
    }

    /** Rebuilds the complete map image and sends one map-data packet per player. */
    public void refresh(int mapId, Collection<Player> players) {
        byte[] pixels = renderAndCache();
        for (Player player : players) {
            schedulePacket(player, mapId, pixels);
        }
    }

    /** Sends the most recently rendered board to one player. */
    public void sendCached(Player player, int mapId) {
        byte[] pixels = cachedPixels;
        if (pixels == null) pixels = renderAndCache();
        schedulePacket(player, mapId, pixels);
    }

    synchronized byte[] renderAndCache() {
        byte[] pixels = encode(compose());
        cachedPixels = pixels;
        return pixels;
    }

    private static void schedulePacket(Player player, int mapId, byte[] pixels) {
        MineBingo plugin = MineBingo.getInstance();
        plugin.getFoliaScheduler().runAtEntity(player, () -> {
            if (!player.isOnline()) return;
            WrapperPlayServerMapData packet = createPacket(mapId, pixels);
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
        });
    }

    static WrapperPlayServerMapData createPacket(int mapId, byte[] pixels) {
        if (pixels == null || pixels.length != MAP_SIZE * MAP_SIZE) {
            throw new IllegalArgumentException("A full map packet requires exactly 16384 pixels");
        }
        return new WrapperPlayServerMapData(
                mapId,
                (byte) 0,
                false,
                true,
                List.of(),
                MAP_SIZE,
                MAP_SIZE,
                0,
                0,
                pixels);
    }

    /** Converts RGB pixels once and caches every distinct palette lookup. */
    private static byte[] encode(BufferedImage image) {
        byte[] pixels = new byte[MAP_SIZE * MAP_SIZE];
        for (int y = 0; y < MAP_SIZE; y++) {
            for (int x = 0; x < MAP_SIZE; x++) {
                int rgb = image.getRGB(x, y) & 0xFFFFFF;
                pixels[y * MAP_SIZE + x] = MAP_COLOR_CACHE.computeIfAbsent(rgb, key ->
                        MapColorPalette.matchColor(key));
            }
        }
        return pixels;
    }

    private BufferedImage compose() {
        BufferedImage image = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(BG_COLOR);
            graphics.fillRect(0, 0, MAP_SIZE, MAP_SIZE);

            for (int row = 0; row < GRID_ROWS; row++) {
                for (int column = 0; column < GRID_COLS; column++) {
                    drawCell(graphics, row, column);
                }
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private void drawCell(Graphics2D graphics, int row, int column) {
        int x = MARGIN + column * CELL_SIZE;
        int y = MARGIN + row * CELL_SIZE;

        graphics.setColor(CELL_COLOR);
        graphics.fillRect(x + 1, y + 1, CELL_SIZE - 2, CELL_SIZE - 2);

        org.bukkit.Material material = board.get(row, column);
        BufferedImage icon = loadTexture(material);
        if (icon != null) {
            graphics.drawImage(icon, x + ICON_OFFSET, y + ICON_OFFSET, ICON_SIZE, ICON_SIZE, null);
        }

        TeamColor[] corners = {
                TeamColor.RED,
                TeamColor.BLUE,
                TeamColor.GREEN,
                TeamColor.YELLOW
        };
        int[][] offsets = {
                {1, 1},
                {CELL_SIZE - CORNER_SIZE - 1, 1},
                {1, CELL_SIZE - CORNER_SIZE - 1},
                {CELL_SIZE - CORNER_SIZE - 1, CELL_SIZE - CORNER_SIZE - 1}
        };

        for (int index = 0; index < corners.length; index++) {
            TeamColor color = corners[index];
            BingoTeam team = teams.get(color);
            if (team != null && team.hasCollected(material)) {
                graphics.setColor(color.getMapColor());
                graphics.fillRect(
                        x + offsets[index][0],
                        y + offsets[index][1],
                        CORNER_SIZE,
                        CORNER_SIZE);
            }
        }
    }

    private static BufferedImage loadTexture(org.bukkit.Material material) {
        String name = material.name().toLowerCase(Locale.ROOT);
        return TEXTURE_CACHE.computeIfAbsent(name, ignored -> loadTexture(name));
    }

    private static BufferedImage loadTexture(String name) {
        String resource = "textures/" + name + ".png";
        InputStream input = MapRenderer.class.getClassLoader().getResourceAsStream(resource);
        if (input != null) {
            try (input) {
                BufferedImage image = ImageIO.read(input);
                if (image != null) return scaleTexture(image);
            } catch (IOException error) {
                MineBingo plugin = MineBingo.getInstance();
                if (plugin != null) {
                    plugin.getLogger().warning(
                            "无法加载纹理: " + resource + " — " + error.getMessage());
                }
            }
        }

        InputStream fallback = MapRenderer.class.getClassLoader()
                .getResourceAsStream("textures/barrier.png");
        if (fallback == null) return null;
        try (fallback) {
            BufferedImage image = ImageIO.read(fallback);
            return image == null ? null : scaleTexture(image);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static BufferedImage scaleTexture(BufferedImage image) {
        BufferedImage scaled = new BufferedImage(ICON_SIZE, ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int frameSize = Math.min(image.getWidth(), image.getHeight());
            graphics.drawImage(image, 0, 0, ICON_SIZE, ICON_SIZE,
                    0, 0, frameSize, frameSize, null);
        } finally {
            graphics.dispose();
        }
        return scaled;
    }
}
