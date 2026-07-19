package dev.onelili.minebingo.game;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.map.MapRenderer;
import dev.onelili.minebingo.util.Config;
import dev.onelili.minebingo.util.Messages;
import dev.onelili.minebingo.util.WorldUtil;
import com.tcoded.folialib.wrapper.task.WrappedTask;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.MapId;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 游戏核心控制器（单例）。
 * 持有唯一活跃的 Arena，驱动所有阶段转换。
 */
public class ArenaManager {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();
    private static final AtomicInteger NEXT_VIRTUAL_MAP_ID = new AtomicInteger(Integer.MAX_VALUE);

    // -----------------------------------------------------------------------
    // 单例
    // -----------------------------------------------------------------------
    private static ArenaManager instance;

    public static ArenaManager getInstance() {
        return instance;
    }

    public static void init(MineBingo plugin) {
        instance = new ArenaManager(plugin);
    }

    // -----------------------------------------------------------------------
    // 字段
    // -----------------------------------------------------------------------
    private final MineBingo plugin;
    private volatile Arena arena;

    /** 等待/倒计时阶段的周期任务。 */
    private TaskHandle waitingTask;
    /** 当前等待阶段剩余秒数 */
    private int waitCountdown = -1;

    /** 观察阶段周期任务。 */
    private TaskHandle observingTask;
    /** 观察阶段剩余秒数 */
    private int observeCountdown = -1;

    /** 当前竞技场的世界创建是否已经失败。 */
    private boolean worldCreationFailed;

    /** 正在执行的出生点生成与观察阶段传送链。 */
    private CompletableFuture<Void> observationSetupTask;

    // PDC key
    private final NamespacedKey noCheckKey;

    // -----------------------------------------------------------------------
    // 构造
    // -----------------------------------------------------------------------
    private ArenaManager(MineBingo plugin) {
        this.plugin = plugin;
        this.noCheckKey = new NamespacedKey(plugin, "no_check");
    }

    // -----------------------------------------------------------------------
    // 对外 API：Arena 访问
    // -----------------------------------------------------------------------

    /** 获取当前活跃的 Arena，不存在时自动创建。 */
    public synchronized Arena getOrCreateArena() {
        if (arena == null) {
            Arena created = new Arena(UUID.randomUUID());
            created.setBoard(BoardGenerator.generate());
            created.setCountdown(-1);
            arena = created;
            worldCreationFailed = false;
            startWaitingLoop();

            WorldUtil.createGameWorld(created.getId()).thenAccept(world -> {
                if (!plugin.isEnabled()) {
                    if (world != null) WorldUtil.deleteGameWorld(world);
                    return;
                }
                runGlobal(() -> handleWorldCreated(created, world));
            });
        }
        return arena;
    }

    private synchronized void handleWorldCreated(Arena created, World world) {
        if (arena != created) {
            if (world != null) WorldUtil.deleteGameWorld(world);
            return;
        }
        if (world == null) {
            worldCreationFailed = true;
            Messages.broadcast("waiting.world-failed", Map.of());
            return;
        }
        created.setOverworld(world);
        refreshWaitingState();
    }

    public Arena getArena() {
        return arena;
    }

    /**
     * 获取玩家所在的 Arena（玩家必须在 players 集合中）。
     */
    public Arena getArena(Player player) {
        Arena current = arena;
        if (current != null && current.getPlayers().contains(player.getUniqueId())) {
            return current;
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // 玩家加入 / 离开
    // -----------------------------------------------------------------------

    /**
     * 玩家加入游戏大厅。
     *
     * @return true 加入成功；false 满员或阶段不允许
     */
    public synchronized boolean joinArena(Player player) {
        Arena a = getOrCreateArena();
        if ((a.getPhase() != GamePhase.WAITING && a.getPhase() != GamePhase.STARTING)
                || a.isAllReadyMode()) {
            Messages.send(player, "join.not-joinable");
            return false;
        }
        if (a.getPlayers().size() >= playableCapacity()) {
            Messages.send(player, "join.full");
            return false;
        }
        if (!a.addPlayer(player.getUniqueId())) {
            Messages.send(player, "join.already-in");
            return false;
        }
        Messages.broadcast("join.joined", Map.of("player", player.getName(),
                "count", String.valueOf(a.getPlayers().size())));
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        giveWaitingItems(player, a);
        refreshWaitingState();
        return true;
    }

    /**
     * 玩家离开游戏（WAITING / STARTING 阶段）。
     */
    public synchronized void leaveArena(Player player) {
        removePlayer(player, true);
    }

    /** 玩家断线时仅清理竞技场状态，不再发起传送。 */
    public synchronized void handleDisconnect(Player player) {
        removePlayer(player, false);
    }

    private synchronized void removePlayer(Player player, boolean teleportToLobby) {
        Arena current = arena;
        if (current == null) return;
        UUID uuid = player.getUniqueId();
        if (!current.getPlayers().contains(uuid)) return;

        if (!current.removePlayer(uuid)) return;
        player.getInventory().clear();
        Messages.broadcast("leave.left", Map.of("player", player.getName(),
                "count", String.valueOf(current.getPlayers().size())));

        boolean arenaEmpty = current.getPlayers().isEmpty();
        if (teleportToLobby && player.isOnline() && !arenaEmpty) {
            teleportToLobby(player, current.getOverworld());
        }
        if (arenaEmpty) {
            if (teleportToLobby) {
                destroyArena();
            } else {
                runLater(() -> {
                    if (arena == current && current.getPlayers().isEmpty()) destroyArena();
                }, 1L);
            }
            return;
        }

        if (current.getPhase() == GamePhase.RUNNING) {
            checkDrawConsensus(current);
        } else {
            refreshWaitingState();
        }
    }

    /** 将玩家加入指定队伍。 */
    public synchronized boolean joinTeam(Player player, TeamColor color) {
        Arena a = getArena(player);
        if (a == null) {
            Messages.send(player, "not-in-game");
            return false;
        }
        if ((a.getPhase() != GamePhase.WAITING && a.getPhase() != GamePhase.STARTING)
                || a.isAllReadyMode()) {
            Messages.send(player, "team.locked");
            return false;
        }

        BingoTeam target = color.getIndex() < enabledTeamCount() ? a.getTeams().get(color) : null;
        BingoTeam current = a.teamOf(player.getUniqueId());
        if (target == current) return true;
        if (target == null || target.size() >= Config.getMaxPerTeam()) {
            Messages.send(player, "team.full");
            return false;
        }

        a.assignTeam(player.getUniqueId(), target);
        a.unsetReady(player.getUniqueId());
        Messages.send(player, "team.joined", Map.of(
                "team", color.getLegacyColor() + color.getDisplayName()));
        giveWaitingItems(player, a);
        refreshWaitingState();
        return true;
    }

    /** 让玩家退出当前队伍，但仍留在游戏大厅。 */
    public synchronized void leaveTeam(Player player) {
        Arena a = getArena(player);
        if (a == null) {
            Messages.send(player, "not-in-game");
            return;
        }
        if ((a.getPhase() != GamePhase.WAITING && a.getPhase() != GamePhase.STARTING)
                || a.isAllReadyMode()) {
            Messages.send(player, "team.locked");
            return;
        }
        if (a.teamOf(player.getUniqueId()) == null) return;

        a.assignTeam(player.getUniqueId(), null);
        a.unsetReady(player.getUniqueId());
        Messages.send(player, "team.left");
        giveWaitingItems(player, a);
        refreshWaitingState();
    }

    /** 将玩家标记为准备；玩家必须先选择队伍。 */
    public synchronized void setReady(Player player) {
        Arena a = getArena(player);
        if (a == null) {
            Messages.send(player, "not-in-game");
            return;
        }
        if (a.teamOf(player.getUniqueId()) == null) {
            Messages.send(player, "ready.team-required");
            return;
        }
        if (a.isAllReadyMode()) return;
        if (a.setReady(player.getUniqueId())) {
            Messages.send(player, "ready.set");
            giveWaitingItems(player, a);
            refreshWaitingState();
        }
    }

    /** 取消玩家的准备状态。 */
    public synchronized void unsetReady(Player player) {
        Arena a = getArena(player);
        if (a == null) {
            Messages.send(player, "not-in-game");
            return;
        }
        if (a.isAllReadyMode()) {
            Messages.send(player, "cannot-unready");
            return;
        }
        if (a.unsetReady(player.getUniqueId())) {
            Messages.send(player, "ready.unset");
            giveWaitingItems(player, a);
            refreshWaitingState();
        }
    }

    private int enabledTeamCount() {
        return Math.max(1, Math.min(Config.getMaxTeams(), TeamColor.values().length));
    }

    private int playableCapacity() {
        int teamCapacity = enabledTeamCount() * Math.max(1, Config.getMaxPerTeam());
        return Math.max(1, Math.min(Config.getMaxPlayers(), teamCapacity));
    }

    /** 将倒计时结束时仍未选队的玩家分配到当前人数最少的可用队伍。 */
    private boolean assignUnassignedPlayers(Arena current) {
        int maxPerTeam = Math.max(1, Config.getMaxPerTeam());
        List<BingoTeam> availableTeams = Arrays.stream(TeamColor.values())
                .limit(enabledTeamCount())
                .map(current.getTeams()::get)
                .filter(Objects::nonNull)
                .toList();

        for (UUID uuid : current.getPlayers()) {
            if (current.teamOf(uuid) != null) continue;
            BingoTeam target = availableTeams.stream()
                    .filter(team -> team.size() < maxPerTeam)
                    .min(Comparator.comparingInt(BingoTeam::size))
                    .orElse(null);
            if (target == null) return false;

            current.assignTeam(uuid, target);
            Player player = plugin.getFoliaScheduler().getPlayer(uuid);
            if (player != null) {
                Messages.send(player, "team.joined", Map.of(
                        "team", target.getColor().getLegacyColor() + target.getColor().getDisplayName()));
            }
        }
        return true;
    }

    // -----------------------------------------------------------------------
    // 等待阶段循环
    // -----------------------------------------------------------------------

    private synchronized void startWaitingLoop() {
        if (waitingTask == null) {
            waitingTask = runRepeat(this::tickWaiting, 20L, 20L);
        }
    }

    private synchronized void stopWaitingLoop() {
        if (waitingTask != null) {
            waitingTask.cancel();
            waitingTask = null;
        }
        waitCountdown = -1;
        if (arena != null) arena.setCountdown(-1);
    }

    /**
     * 每秒执行一次的等待逻辑。
     */
    private synchronized void tickWaiting() {
        updateWaitingState(true);
    }

    /** 在玩家/世界状态变化后刷新等待阶段，但不额外消耗一秒倒计时。 */
    private synchronized void refreshWaitingState() {
        updateWaitingState(false);
    }

    private synchronized void updateWaitingState(boolean advanceCountdown) {
        Arena current = arena;
        if (current == null) return;
        if (current.getPhase() != GamePhase.WAITING && current.getPhase() != GamePhase.STARTING) return;

        int playerCount = current.getPlayers().size();
        int minPlayers = Math.min(Config.getMinPlayers(), playableCapacity());

        if (worldCreationFailed) {
            current.setPhase(GamePhase.WAITING);
            current.setCountdown(-1);
            waitCountdown = -1;
            broadcastActionBar("waiting.world-failed", Map.of());
            return;
        }

        if (current.getOverworld() == null || current.getBoard() == null) {
            current.setPhase(GamePhase.WAITING);
            current.setCountdown(-1);
            waitCountdown = -1;
            broadcastActionBar("waiting.world-loading", Map.of());
            return;
        }

        if (playerCount < minPlayers) {
            // 人数不足：取消倒计时
            if (current.getPhase() == GamePhase.STARTING) {
                waitCountdown = -1;
                broadcastWaiting("waiting.need-more-players",
                        Map.of("current", String.valueOf(playerCount),
                                "needed", String.valueOf(minPlayers - playerCount)));
            }
            current.setPhase(GamePhase.WAITING);
            current.setAllReadyMode(false);
            current.setCountdown(-1);
            broadcastActionBar("waiting.waiting-for-players",
                    Map.of("current", String.valueOf(playerCount),
                            "needed", String.valueOf(minPlayers)));
            return;
        }

        if (!current.isAllReadyMode() && current.allReady()) {
            current.setAllReadyMode(true);
            int allReadySecs = Config.getAllReadyCountdownSeconds();
            waitCountdown = waitCountdown < 0
                    ? allReadySecs
                    : Math.min(waitCountdown, allReadySecs);
            Messages.broadcast("ready.all", Map.of("seconds", String.valueOf(waitCountdown)));
        } else if (!current.isAllReadyMode() && waitCountdown < 0) {
            waitCountdown = Config.getCountdownSeconds();
            broadcastWaiting("waiting.countdown-start",
                    Map.of("seconds", String.valueOf(waitCountdown)));
        }

        current.setPhase(GamePhase.STARTING);

        if (advanceCountdown && waitCountdown <= 1) {
            current.setCountdown(0);
            // 倒计时结束，进入 OBSERVING
            stopWaitingLoop();
            enterObserving();
            return;
        }

        if (advanceCountdown) waitCountdown--;
        current.setCountdown(waitCountdown);

        // 广播倒计时 action bar
        broadcastActionBar("waiting.countdown",
                Map.of("seconds", String.valueOf(waitCountdown)));

        // 刷新等待阶段物品（ready 状态可能变化）
        for (UUID uuid : current.getPlayers()) {
            Player p = plugin.getFoliaScheduler().getPlayer(uuid);
            if (p != null) {
                plugin.getFoliaScheduler().runAtEntity(p, () -> {
                    if (arena == current && current.getPlayers().contains(uuid)) {
                        giveWaitingItems(p, current);
                    }
                });
            }
        }
    }

    // -----------------------------------------------------------------------
    // 等待阶段物品
    // -----------------------------------------------------------------------

    /**
     * 给予等待阶段快捷栏物品（槽位 0/1/8）。
     * 背包锁定由 Listener 层面处理。
     */
    public void giveWaitingItems(Player player, Arena a) {
        player.getInventory().clear();

        // 槽位 0：队伍选择器
        ItemStack teamSelector = new ItemStack(Material.COMPASS);
        ItemMeta teamMeta = teamSelector.getItemMeta();
        teamMeta.displayName(legacy("§e选择队伍"));
        teamMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        teamSelector.setItemMeta(teamMeta);
        player.getInventory().setItem(0, teamSelector);

        // 槽位 1：准备 / 取消准备
        boolean ready = a.isReady(player.getUniqueId());
        ItemStack readyItem = new ItemStack(ready ? Material.GRAY_DYE : Material.LIME_DYE);
        ItemMeta readyMeta = readyItem.getItemMeta();
        readyMeta.displayName(legacy(ready ? "§7取消准备" : "§a准备"));
        readyMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        readyItem.setItemMeta(readyMeta);
        player.getInventory().setItem(1, readyItem);

        // 槽位 8：离开按钮
        ItemStack leaveItem = new ItemStack(Material.RED_DYE);
        ItemMeta leaveMeta = leaveItem.getItemMeta();
        leaveMeta.displayName(legacy("§c离开游戏"));
        leaveMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        leaveItem.setItemMeta(leaveMeta);
        player.getInventory().setItem(8, leaveItem);
    }

    // -----------------------------------------------------------------------
    // OBSERVING 阶段
    // -----------------------------------------------------------------------

    private synchronized void enterObserving() {
        Arena current = arena;
        if (current == null) return;

        World world = current.getOverworld();
        if (world == null || current.getBoard() == null) {
            plugin.getLogger().warning("[MineBingo] 世界或棋盘尚未就绪，已恢复等待阶段。");
            current.setPhase(GamePhase.WAITING);
            startWaitingLoop();
            return;
        }
        if (!assignUnassignedPlayers(current)) {
            plugin.getLogger().warning("[MineBingo] 队伍容量不足，已恢复等待阶段。");
            current.setPhase(GamePhase.WAITING);
            startWaitingLoop();
            return;
        }
        current.setPhase(GamePhase.OBSERVING);
        current.setCountdown(-1);

        CompletableFuture<Void> setupTask = generateTeamSpawns(current, world)
                .thenCompose(ignored -> teleportPlayersToObservation(current));
        observationSetupTask = setupTask;
        setupTask.whenComplete((ignored, error) -> runGlobal(
                () -> finishObservationSetup(current, setupTask, error)));
    }

    private synchronized void finishObservationSetup(
            Arena current, CompletableFuture<Void> setupTask, Throwable error) {
        if (arena != current || current.getPhase() != GamePhase.OBSERVING) return;
        if (observationSetupTask == setupTask) observationSetupTask = null;
        if (error != null) {
            plugin.getLogger().severe("[MineBingo] 准备出生点失败: " + error.getMessage());
            destroyArena();
            return;
        }

        Messages.broadcast("observing.start", Map.of(
                "seconds", String.valueOf(Config.getObservationSeconds())));
        observeCountdown = Config.getObservationSeconds();
        current.setCountdown(observeCountdown);
        observingTask = runRepeat(this::tickObserving, 20L, 20L);
    }

    private synchronized void tickObserving() {
        if (arena == null || arena.getPhase() != GamePhase.OBSERVING) return;

        observeCountdown--;
        arena.setCountdown(Math.max(0, observeCountdown));

        broadcastActionBar("observing.countdown", Map.of("seconds", String.valueOf(observeCountdown)));

        if (observeCountdown <= 0) {
            stopObservingLoop();
            enterRunning();
        }
    }

    private synchronized void stopObservingLoop() {
        if (observingTask != null) {
            observingTask.cancel();
            observingTask = null;
        }
        observeCountdown = -1;
        if (arena != null) arena.setCountdown(-1);
    }

    // -----------------------------------------------------------------------
    // RUNNING 阶段
    // -----------------------------------------------------------------------

    private synchronized void enterRunning() {
        Arena current = arena;
        if (current == null) return;
        current.setPhase(GamePhase.RUNNING);
        current.setCountdown(-1);
        prepareBoardMap(current);

        // 解冻所有玩家，给予物品和缓降效果
        List<Player> onlinePlayers = new ArrayList<>();
        for (UUID uuid : current.getPlayers()) {
            Player p = plugin.getFoliaScheduler().getPlayer(uuid);
            if (p == null) continue;
            onlinePlayers.add(p);
            plugin.getFoliaScheduler().runAtEntity(p, () -> {
                if (arena != current || current.getPhase() != GamePhase.RUNNING
                        || !current.getPlayers().contains(uuid)) return;
                p.setGameMode(GameMode.SURVIVAL);
                p.getInventory().clear();
                giveRunningItems(p);
                Messages.sendList(p, "game-start-instruction", Map.of());
                // 缓降效果（持续很长，落地时由 Listener 移除）
                p.addPotionEffect(new PotionEffect(
                        PotionEffectType.SLOW_FALLING, Integer.MAX_VALUE, 0, false, false));
            });
        }

        if (current.getMapRenderer() != null) {
            current.getMapRenderer().refresh(current.getMapId(), onlinePlayers);
        }

        Messages.broadcast("running.start", Map.of());
    }

    /**
     * 给予 RUNNING 阶段的默认物品（精准镐 + 三件工具）。
     */
    public void giveRunningItems(Player player) {
        // 精准之镐：IRON_PICKAXE，丝绸之触 1，耐久仅剩 5
        ItemStack silkPick = new ItemStack(Material.IRON_PICKAXE);
        ItemMeta silkMeta = silkPick.getItemMeta();
        silkMeta.displayName(legacy("§b§l精准之镐"));
        silkMeta.addEnchant(Enchantment.SILK_TOUCH, 1, true);
        silkMeta.lore(List.of(legacy("§7使用精准采集方块"), legacy("§c耐久有限，请珍惜")));
        // 设置耐久：只剩 5 次
        if (silkMeta instanceof Damageable damageable) {
            short maxDur = silkPick.getType().getMaxDurability();
            damageable.setDamage(maxDur - 5);
        }
        markNoCheck(silkMeta);
        silkPick.setItemMeta(silkMeta);

        // 矿镐：WOODEN_PICKAXE，效率 5 + 不坏 255
        ItemStack woodPick = buildTool(Material.WOODEN_PICKAXE, "§7矿镐");
        // 斧头：WOODEN_AXE，效率 5 + 不坏 255
        ItemStack woodAxe = buildTool(Material.WOODEN_AXE, "§7斧头");
        // 铲子：WOODEN_SHOVEL，效率 5 + 不坏 255
        ItemStack woodShovel = buildTool(Material.WOODEN_SHOVEL, "§7铲子");

        player.getInventory().setItem(0, silkPick);
        player.getInventory().setItem(1, woodPick);
        player.getInventory().setItem(2, woodAxe);
        player.getInventory().setItem(3, woodShovel);

        Arena current = getArena(player);
        if (current != null && current.getMapId() != null) {
            ItemStack boardMap = new ItemStack(Material.FILLED_MAP);
            MapMeta mapMeta = (MapMeta) boardMap.getItemMeta();
            mapMeta.displayName(legacy("§e§lBingo 棋盘"));
            markNoCheck(mapMeta);
            boardMap.setItemMeta(mapMeta);
            boardMap.setData(DataComponentTypes.MAP_ID, MapId.mapId(current.getMapId()));
            player.getInventory().setItem(8, boardMap);
        }
    }

    /** 玩家复活后恢复基础工具和棋盘地图。 */
    public void restoreRunningLoadout(Player player) {
        Arena current = getArena(player);
        if (current == null || current.getPhase() != GamePhase.RUNNING) return;
        giveRunningItems(player);
        if (current.getMapRenderer() != null) {
            current.getMapRenderer().sendCached(player, current.getMapId());
        }
    }

    private void prepareBoardMap(Arena current) {
        if (current.getMapId() != null || current.getBoard() == null) return;

        current.setMapId(NEXT_VIRTUAL_MAP_ID.getAndDecrement());
        MapRenderer renderer = new MapRenderer(current.getBoard(), current.getTeams());
        current.setMapRenderer(renderer);
    }

    private ItemStack buildTool(Material mat, String name) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
        meta.addEnchant(Enchantment.UNBREAKING, 255, true);
        markNoCheck(meta);
        item.setItemMeta(meta);
        return item;
    }

    // -----------------------------------------------------------------------
    // 收集物品逻辑
    // -----------------------------------------------------------------------

    /**
     * 玩家收集物品时调用（由 Listener 在 RUNNING 阶段触发）。
     *
     * @param player   收集者
     * @param material 收集的方块/物品类型
     * @return true 表示成功收集并记录
     */
    public synchronized boolean collect(Player player, Material material) {
        if (arena == null || arena.getPhase() != GamePhase.RUNNING) return false;

        BingoBoard board = arena.getBoard();
        if (board == null || !board.contains(material)) return false;

        BingoTeam team = arena.teamOf(player.getUniqueId());
        if (team == null) return false;
        if (team.hasCollected(material)) return false;

        // 收集成功
        team.collect(material);

        if (arena.getMapRenderer() != null) {
            List<Player> recipients = arena.getPlayers().stream()
                    .map(plugin.getFoliaScheduler()::getPlayer)
                    .filter(Objects::nonNull)
                    .toList();
            arena.getMapRenderer().refresh(arena.getMapId(), recipients);
        }

        Messages.broadcast("running.collected", Map.of(
                "player", player.getName(),
                "team", team.getColor().getLegacyColor() + team.getColor().getDisplayName(),
                "item", material.name()));

        // 检测连线
        if (board.hasLine(team)) {
            enterFinishing(team);
        }
        return true;
    }

    // -----------------------------------------------------------------------
    // FINISHING 阶段
    // -----------------------------------------------------------------------

    private synchronized void enterFinishing(BingoTeam winner) {
        if (arena == null) return;
        stopWaitingLoop();
        stopObservingLoop();
        arena.setPhase(GamePhase.FINISHING);
        arena.setWinner(winner);
        arena.clearDrawVotes();

        String teamDisplay = winner.getColor().getLegacyColor() + winner.getColor().getDisplayName();
        Messages.broadcast("finishing.win", Map.of("team", teamDisplay));

        int delaySeconds = Config.getFinishDelaySeconds();
        Arena finishing = arena;
        runLater(() -> {
            if (arena == finishing) destroyArena();
        }, delaySeconds * 20L);
    }

    /**
     * 删除世界并重置 Arena。
     */
    private synchronized void destroyArena() {
        Arena closing = arena;
        if (closing == null) return;

        stopWaitingLoop();
        stopObservingLoop();
        arena = null;
        worldCreationFailed = false;

        Set<UUID> participants = closing.getPlayers();
        World world = closing.getOverworld();
        List<CompletableFuture<?>> cleanups = new ArrayList<>();
        CompletableFuture<Void> setupTask = observationSetupTask;
        observationSetupTask = null;
        if (setupTask != null) {
            cleanups.add(setupTask.handle((ignored, error) -> null));
        }
        for (UUID uuid : participants) {
            Player player = plugin.getFoliaScheduler().getPlayer(uuid);
            if (player != null) {
                cleanups.add(plugin.getFoliaScheduler().runAtEntity(
                        player, () -> player.getInventory().clear(), () -> {}));
            }
        }

        CompletableFuture.allOf(cleanups.toArray(CompletableFuture[]::new))
                .whenComplete((ignored, cleanupError) -> {
            CompletableFuture<Boolean> deletion = world == null
                    ? CompletableFuture.completedFuture(true)
                    : WorldUtil.deleteGameWorld(world);
            deletion.thenAccept(success -> {
                if (!success) {
                    plugin.getLogger().warning("[MineBingo] 世界删除失败: " + world.getName());
                    return;
                }
                for (UUID uuid : participants) {
                    Player player = plugin.getFoliaScheduler().getPlayer(uuid);
                    if (player != null) Messages.send(player, "finishing.teleported-back");
                }
            });
        });
    }

    // -----------------------------------------------------------------------
    // 生命周期：shutdown / forceStart / forceStop
    // -----------------------------------------------------------------------

    /**
     * 插件卸载时调用，取消所有任务并清理 Arena。
     */
    public synchronized void shutdown() {
        stopWaitingLoop();
        stopObservingLoop();
        arena = null;
        observationSetupTask = null;
        worldCreationFailed = false;
    }

    /**
     * 管理员强制开始游戏（跳过倒计时，直接进入 OBSERVING）。
     */
    public synchronized void forceStart(org.bukkit.command.CommandSender sender) {
        if (arena == null || (arena.getPhase() != GamePhase.WAITING && arena.getPhase() != GamePhase.STARTING)) {
            sender.sendMessage("§c当前没有可开始的游戏（需要处于等待阶段）。");
            return;
        }
        if (arena.getOverworld() == null || arena.getBoard() == null || worldCreationFailed) {
            sender.sendMessage("§c游戏世界尚未准备完成，暂时无法开始。");
            return;
        }
        if (arena.activeTeams().isEmpty()) {
            sender.sendMessage("§c至少需要一个已分配玩家的队伍才能开始。");
            return;
        }
        stopWaitingLoop();
        sender.sendMessage("§a管理员强制开始游戏！");
        enterObserving();
    }

    /**
     * 管理员强制停止游戏，销毁当前 Arena。
     */
    public synchronized void forceStop(org.bukkit.command.CommandSender sender) {
        if (arena == null) {
            sender.sendMessage("§c当前没有活跃的游戏。");
            return;
        }
        sender.sendMessage("§a管理员强制停止游戏！");
        destroyArena();
    }

    // -----------------------------------------------------------------------
    // 平局投票
    // -----------------------------------------------------------------------

    /**
     * 玩家切换平局投票（再次调用则取消投票）。
     * 当所有有队伍的玩家都投票时，触发平局结算。
     */
    public synchronized void toggleDrawVote(Player player) {
        Arena a = getArena(player);
        if (a == null || a.getPhase() != GamePhase.RUNNING) {
            Messages.send(player, "not-in-game");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (a.teamOf(uuid) == null) {
            Messages.send(player, "cannot-vote-draw");
            return;
        }
        if (a.hasVotedForDraw(uuid)) {
            a.unvoteForDraw(uuid);
            Messages.broadcast("draw-vote-remove", Map.of("player", player.getName()));
        } else {
            a.voteForDraw(uuid);
            long required = requiredDrawVotes(a);
            int current = a.getDrawVotes();
            Messages.broadcast("draw-vote-add", Map.of(
                    "player", player.getName(),
                    "current", String.valueOf(current),
                    "required", String.valueOf(required)));
            checkDrawConsensus(a);
        }
    }

    private long requiredDrawVotes(Arena current) {
        return current.getPlayers().stream()
                .filter(id -> current.teamOf(id) != null)
                .count();
    }

    private synchronized void checkDrawConsensus(Arena current) {
        long required = requiredDrawVotes(current);
        if (current == arena && current.getPhase() == GamePhase.RUNNING
                && required > 0 && current.getDrawVotes() >= required) {
            enterDraw();
        }
    }

    private synchronized void enterDraw() {
        if (arena == null) return;
        stopWaitingLoop();
        stopObservingLoop();
        arena.setPhase(GamePhase.FINISHING);
        arena.setWinner(null);
        arena.clearDrawVotes();
        Messages.broadcast("draw-result", Map.of());
        Arena drawing = arena;
        runLater(() -> {
            if (arena == drawing) destroyArena();
        }, Config.getFinishDelaySeconds() * 20L);
    }

    /**
     * Generates spawn points one region at a time. Every height/block lookup is
     * executed by FoliaLib on the region that owns the candidate chunk.
     */
    private CompletableFuture<Void> generateTeamSpawns(Arena current, World world) {
        int range = Math.max(1, Config.getSpawnRange());
        int minDistance = Math.min(200, range);
        Random random = new Random();
        CompletableFuture<List<Location>> sequence =
                CompletableFuture.completedFuture(new ArrayList<>());

        for (BingoTeam team : current.activeTeams()) {
            sequence = sequence.thenCompose(assigned -> findTeamSpawn(
                    current, world, team, assigned, range, minDistance, random, 0)
                    .thenApply(spawn -> {
                        ensureArenaActive(current);
                        team.setSpawn(spawn);
                        List<Location> updated = new ArrayList<>(assigned);
                        updated.add(spawn);
                        return updated;
                    }));
        }
        return sequence.thenApply(ignored -> null);
    }

    private CompletableFuture<Location> findTeamSpawn(
            Arena current,
            World world,
            BingoTeam team,
            List<Location> assigned,
            int range,
            int minDistance,
            Random random,
            int attempt) {
        if (arena != current) {
            return CompletableFuture.failedFuture(
                    new CancellationException("Arena was closed during spawn generation"));
        }
        int x = random.nextInt(range * 2 + 1) - range;
        int z = random.nextInt(range * 2 + 1) - range;
        boolean fallback = attempt >= 200;

        return inspectSpawn(world, x, z, !fallback).thenCompose(candidate -> {
            ensureArenaActive(current);
            if (fallback) {
                plugin.getLogger().warning("[MineBingo] 无法为队伍 "
                        + team.getColor().getDisplayName()
                        + " 找到完全安全的出生点，使用回退位置: " + candidate);
                return CompletableFuture.completedFuture(candidate);
            }
            if (candidate != null && isFarEnough(candidate, assigned, minDistance)) {
                return CompletableFuture.completedFuture(candidate);
            }
            return findTeamSpawn(
                    current, world, team, assigned, range, minDistance, random, attempt + 1);
        });
    }

    private void ensureArenaActive(Arena expected) {
        if (arena != expected) {
            throw new CancellationException("Arena was closed during observation setup");
        }
    }

    private CompletableFuture<Location> inspectSpawn(
            World world, int x, int z, boolean requireSafeLocation) {
        Location regionKey = new Location(world, x, 0, z);
        CompletableFuture<Location> result = new CompletableFuture<>();
        plugin.getFoliaScheduler().runAtLocation(regionKey, () -> {
            try {
                if (requireSafeLocation) {
                    result.complete(findSafeSpawn(world, x, z));
                } else {
                    int y = world.getHighestBlockYAt(x, z) + 1;
                    result.complete(new Location(world, x + 0.5, y, z + 0.5));
                }
            } catch (Throwable throwable) {
                result.completeExceptionally(throwable);
            }
        }).whenComplete((ignored, schedulingError) -> {
            if (schedulingError != null) result.completeExceptionally(schedulingError);
        });
        return result;
    }

    private static boolean isFarEnough(
            Location candidate, Collection<Location> assigned, int minDistance) {
        double requiredDistanceSquared = (double) minDistance * minDistance;
        return assigned.stream().allMatch(existing ->
                candidate.distanceSquared(existing) >= requiredDistanceSquared);
    }

    private CompletableFuture<Void> teleportPlayersToObservation(Arena current) {
        int heightOffset = Config.getObservationHeightOffset();
        List<CompletableFuture<Boolean>> teleports = new ArrayList<>();
        for (UUID uuid : current.getPlayers()) {
            Player player = plugin.getFoliaScheduler().getPlayer(uuid);
            BingoTeam team = current.teamOf(uuid);
            Location teamSpawn = team == null ? null : team.getSpawn();
            if (player == null || teamSpawn == null) continue;

            CompletableFuture<Boolean> teleported = new CompletableFuture<>();
            teleports.add(teleported);
            plugin.getFoliaScheduler().runAtEntity(player, () -> {
                if (arena != current || !current.getPlayers().contains(uuid)) {
                    teleported.complete(true);
                    return;
                }
                Location destination = teamSpawn.clone().add(0, heightOffset, 0);
                destination.setYaw(player.getLocation().getYaw());
                destination.setPitch(0f);
                player.getInventory().clear();
                plugin.getFoliaScheduler().teleportAsync(player, destination)
                        .whenComplete((success, error) -> teleported.complete(
                                error == null && Boolean.TRUE.equals(success)));
            }, () -> teleported.complete(true)).whenComplete((taskResult, error) -> {
                if (error != null) teleported.complete(false);
            });
        }

        return CompletableFuture.allOf(teleports.toArray(CompletableFuture[]::new))
                .thenRun(() -> {
                    long failures = teleports.stream().filter(future -> !future.getNow(false)).count();
                    if (failures > 0) {
                        plugin.getLogger().warning("[MineBingo] " + failures
                                + " 名玩家未能传送到观察点");
                    }
                });
    }

    /**
     * 在给定 X/Z 处寻找安全的出生坐标（非水/岩浆，下方有实体方块）。
     *
     * @return 安全位置，或 null（无法找到）
     */
    private Location findSafeSpawn(World world, int x, int z) {
        int groundY = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        org.bukkit.block.Block ground = world.getBlockAt(x, groundY, z);
        org.bukkit.block.Block feet = world.getBlockAt(x, groundY + 1, z);
        org.bukkit.block.Block head = world.getBlockAt(x, groundY + 2, z);

        Material groundType = ground.getType();
        if (!groundType.isSolid() || groundType == Material.LAVA || groundType == Material.WATER
                || !feet.isPassable() || !head.isPassable()) {
            return null;
        }
        return new Location(world, x + 0.5, groundY + 1, z + 0.5);
    }

    // -----------------------------------------------------------------------
    // PDC 工具
    // -----------------------------------------------------------------------

    /** 在 ItemMeta 上打上 no_check 标记。 */
    public void markNoCheck(ItemMeta meta) {
        meta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** 检查一个物品是否有 no_check 标记。 */
    public boolean isNoCheck(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .has(noCheckKey, PersistentDataType.BYTE);
    }

    // -----------------------------------------------------------------------
    // 调度器封装
    // -----------------------------------------------------------------------

    /** 在 Paper 主线程或 Folia 全局区域执行。 */
    private void runGlobal(Runnable task) {
        plugin.getFoliaScheduler().runGlobal(task);
    }

    /** 延迟执行。 */
    private void runLater(Runnable task, long delayTicks) {
        plugin.getFoliaScheduler().runGlobalLater(task, delayTicks);
    }

    /** 延迟执行玩家相关任务。 */
    public void runForPlayerLater(Player player, Runnable task, long delayTicks) {
        plugin.getFoliaScheduler().runAtEntityLater(player, task, delayTicks);
    }

    /** 创建一个可取消的周期任务。 */
    private TaskHandle runRepeat(Runnable task, long delayTicks, long periodTicks) {
        WrappedTask scheduled = plugin.getFoliaScheduler()
                .runGlobalTimer(task, delayTicks, periodTicks);
        return scheduled::cancel;
    }

    @FunctionalInterface
    private interface TaskHandle {
        void cancel();
    }

    // -----------------------------------------------------------------------
    // 内部工具
    // -----------------------------------------------------------------------

    private void teleportToLobby(Player player, World sourceWorld) {
        if (sourceWorld == null) return;
        plugin.getFoliaScheduler().runGlobal(() -> {
            World lobby = Bukkit.getWorlds().stream()
                    .filter(world -> world != sourceWorld)
                    .findFirst()
                    .orElse(null);
            if (lobby == null) {
                plugin.getLogger().warning("[MineBingo] 没有可用的大厅世界，无法传送玩家");
                return;
            }
            Location destination = lobby.getSpawnLocation();
            plugin.getFoliaScheduler().runAtEntity(player, () -> {
                if (player.isOnline() && player.getWorld() == sourceWorld) {
                    plugin.getFoliaScheduler().teleportAsync(player, destination);
                }
            }, () -> {});
        });
    }

    private void broadcastWaiting(String key, Map<String, String> vars) {
        Messages.broadcast(key, vars);
    }

    private static Component legacy(String text) {
        return LEGACY.deserialize(text);
    }

    private void broadcastActionBar(String key, Map<String, String> vars) {
        Arena current = arena;
        if (current == null) return;
        for (UUID uuid : current.getPlayers()) {
            Player p = plugin.getFoliaScheduler().getPlayer(uuid);
            if (p != null) Messages.sendActionBar(p, key, vars);
        }
    }

}
