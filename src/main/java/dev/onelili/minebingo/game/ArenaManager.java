package dev.onelili.minebingo.game;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.util.Config;
import dev.onelili.minebingo.util.Messages;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.logging.Level;

/**
 * 游戏核心控制器（单例）。
 * 持有唯一活跃的 Arena，驱动所有阶段转换。
 */
public class ArenaManager {

    // -----------------------------------------------------------------------
    // Folia 兼容检测
    // -----------------------------------------------------------------------
    private static final boolean IS_FOLIA;
    static {
        boolean folia;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = true;
        } catch (ClassNotFoundException e) {
            folia = false;
        }
        IS_FOLIA = folia;
    }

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
    private Arena arena;

    /** 等待/倒计时阶段的周期任务 ID（Bukkit）；Folia 时为 -1 */
    private int waitingTaskId = -1;
    /** 当前等待阶段剩余秒数 */
    private int waitCountdown = -1;

    /** 观察阶段周期任务 ID */
    private int observingTaskId = -1;
    /** 观察阶段剩余秒数 */
    private int observeCountdown = -1;

    /** 被冻结位置的玩家 UUID -> 冻结坐标 */
    private final Map<UUID, Location> frozenLocations = new HashMap<>();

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
    public Arena getOrCreateArena() {
        if (arena == null) {
            arena = new Arena(UUID.randomUUID());
            startWaitingLoop();
        }
        return arena;
    }

    public Arena getArena() {
        return arena;
    }

    /**
     * 获取玩家所在的 Arena（玩家必须在 players 集合中）。
     */
    public Arena getArena(Player player) {
        if (arena != null && arena.getPlayers().contains(player.getUniqueId())) {
            return arena;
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
    public boolean joinArena(Player player) {
        Arena a = getOrCreateArena();
        if (a.getPhase() != GamePhase.WAITING && a.getPhase() != GamePhase.STARTING) {
            Messages.send(player, "join.not-joinable");
            return false;
        }
        if (a.getPlayers().size() >= Config.getMaxPlayers()) {
            Messages.send(player, "join.full");
            return false;
        }
        if (!a.addPlayer(player.getUniqueId())) {
            Messages.send(player, "join.already-in");
            return false;
        }
        Messages.broadcast("join.joined", Map.of("player", player.getName(),
                "count", String.valueOf(a.getPlayers().size())));
        giveWaitingItems(player, a);
        return true;
    }

    /**
     * 玩家离开游戏（WAITING / STARTING 阶段）。
     */
    public void leaveArena(Player player) {
        if (arena == null) return;
        UUID uuid = player.getUniqueId();
        if (!arena.getPlayers().contains(uuid)) return;

        arena.removePlayer(uuid);
        player.getInventory().clear();
        Messages.broadcast("leave.left", Map.of("player", player.getName(),
                "count", String.valueOf(arena.getPlayers().size())));

        // 人数不足时检查是否需要取消倒计时
        tickWaiting();
    }

    // -----------------------------------------------------------------------
    // 等待阶段循环
    // -----------------------------------------------------------------------

    private void startWaitingLoop() {
        waitingTaskId = runRepeat(this::tickWaiting, 20L, 20L);
    }

    private void stopWaitingLoop() {
        if (waitingTaskId != -1 && !IS_FOLIA) {
            Bukkit.getScheduler().cancelTask(waitingTaskId);
            waitingTaskId = -1;
        }
        waitCountdown = -1;
    }

    /**
     * 每秒执行一次的等待逻辑。
     */
    private void tickWaiting() {
        if (arena == null) return;
        if (arena.getPhase() != GamePhase.WAITING && arena.getPhase() != GamePhase.STARTING) return;

        int playerCount = arena.getPlayers().size();
        int minPlayers = Config.getMinPlayers();

        if (playerCount < minPlayers) {
            // 人数不足：取消倒计时
            if (arena.getPhase() == GamePhase.STARTING) {
                arena.setPhase(GamePhase.WAITING);
                waitCountdown = -1;
                broadcastWaiting("waiting.need-more-players",
                        Map.of("current", String.valueOf(playerCount),
                                "needed", String.valueOf(minPlayers - playerCount)));
            }
            broadcastActionBar("waiting.waiting-for-players",
                    Map.of("current", String.valueOf(playerCount),
                            "needed", String.valueOf(minPlayers)));
            return;
        }

        // 人数达到
        if (arena.allReady()) {
            // 所有人准备：倒计时强制设为 all-ready-countdown（仅在尚未设置或还在普通倒计时时）
            int allReadySecs = Config.getAllReadyCountdownSeconds();
            if (waitCountdown < 0 || waitCountdown > allReadySecs) {
                waitCountdown = allReadySecs;
            }
            arena.setPhase(GamePhase.STARTING);
        } else {
            // 普通倒计时
            if (waitCountdown < 0) {
                waitCountdown = Config.getCountdownSeconds();
                arena.setPhase(GamePhase.STARTING);
                broadcastWaiting("waiting.countdown-start",
                        Map.of("seconds", String.valueOf(waitCountdown)));
            }
        }

        waitCountdown--;

        if (waitCountdown <= 0) {
            // 倒计时结束，进入 OBSERVING
            stopWaitingLoop();
            enterObserving();
            return;
        }

        // 广播倒计时 action bar
        broadcastActionBar("waiting.countdown",
                Map.of("seconds", String.valueOf(waitCountdown)));

        // 刷新等待阶段物品（ready 状态可能变化）
        for (UUID uuid : arena.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) giveWaitingItems(p, arena);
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
        teamMeta.setDisplayName("§e选择队伍");
        teamMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        teamSelector.setItemMeta(teamMeta);
        player.getInventory().setItem(0, teamSelector);

        // 槽位 1：准备 / 取消准备
        boolean ready = a.isReady(player.getUniqueId());
        ItemStack readyItem = new ItemStack(ready ? Material.GRAY_DYE : Material.LIME_DYE);
        ItemMeta readyMeta = readyItem.getItemMeta();
        readyMeta.setDisplayName(ready ? "§7取消准备" : "§a准备");
        readyMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        readyItem.setItemMeta(readyMeta);
        player.getInventory().setItem(1, readyItem);

        // 槽位 8：离开按钮
        ItemStack leaveItem = new ItemStack(Material.RED_DYE);
        ItemMeta leaveMeta = leaveItem.getItemMeta();
        leaveMeta.setDisplayName("§c离开游戏");
        leaveMeta.getPersistentDataContainer().set(noCheckKey, PersistentDataType.BYTE, (byte) 1);
        leaveItem.setItemMeta(leaveMeta);
        player.getInventory().setItem(8, leaveItem);
    }

    // -----------------------------------------------------------------------
    // OBSERVING 阶段
    // -----------------------------------------------------------------------

    private void enterObserving() {
        if (arena == null) return;
        arena.setPhase(GamePhase.OBSERVING);

        World world = arena.getOverworld();
        if (world == null) {
            plugin.getLogger().warning("[MineBingo] enterObserving: overworld 为 null，无法进入观察阶段！");
            return;
        }

        // 生成各队出生点
        generateTeamSpawns(world);

        // 传送玩家到出生点 + 高度偏移，冻结
        int heightOffset = Config.getObservationHeightOffset();
        for (UUID uuid : arena.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            BingoTeam team = arena.teamOf(uuid);
            Location spawnLoc = (team != null && team.getSpawn() != null)
                    ? team.getSpawn().clone().add(0, heightOffset, 0)
                    : world.getSpawnLocation().clone().add(0, heightOffset, 0);
            spawnLoc.setYaw(p.getLocation().getYaw());
            spawnLoc.setPitch(0f);
            p.teleport(spawnLoc);
            frozenLocations.put(uuid, spawnLoc.clone());
            p.getInventory().clear();
        }

        Messages.broadcast("observing.start", Map.of(
                "seconds", String.valueOf(Config.getObservationSeconds())));

        // 启动观察阶段倒计时
        observeCountdown = Config.getObservationSeconds();
        observingTaskId = runRepeat(this::tickObserving, 20L, 20L);
    }

    /**
     * 在冻结阶段每 tick 将玩家拉回冻结坐标（由 Listener 调用，或此处补充保险）。
     * Listener 中 PlayerMoveEvent 会处理精确拦截，此处作为保险兜底。
     */
    public void enforceFrozen(Player player) {
        Location frozen = frozenLocations.get(player.getUniqueId());
        if (frozen == null) return;
        Location current = player.getLocation();
        // 仅当 X/Z 移动时拉回（允许旋转视角）
        if (Math.abs(current.getX() - frozen.getX()) > 0.05
                || Math.abs(current.getZ() - frozen.getZ()) > 0.05
                || Math.abs(current.getY() - frozen.getY()) > 0.05) {
            Location allowed = frozen.clone();
            allowed.setYaw(current.getYaw());
            allowed.setPitch(current.getPitch());
            player.teleport(allowed);
        }
    }

    public boolean isFrozen(UUID uuid) {
        return frozenLocations.containsKey(uuid);
    }

    private void tickObserving() {
        if (arena == null || arena.getPhase() != GamePhase.OBSERVING) return;

        observeCountdown--;

        broadcastActionBar("observing.countdown", Map.of("seconds", String.valueOf(observeCountdown)));

        if (observeCountdown <= 0) {
            stopObservingLoop();
            enterRunning();
        }
    }

    private void stopObservingLoop() {
        if (observingTaskId != -1 && !IS_FOLIA) {
            Bukkit.getScheduler().cancelTask(observingTaskId);
            observingTaskId = -1;
        }
        observeCountdown = -1;
    }

    // -----------------------------------------------------------------------
    // RUNNING 阶段
    // -----------------------------------------------------------------------

    private void enterRunning() {
        if (arena == null) return;
        arena.setPhase(GamePhase.RUNNING);

        // 解冻所有玩家，给予物品和缓降效果
        for (UUID uuid : arena.getPlayers()) {
            frozenLocations.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.getInventory().clear();
            giveRunningItems(p);
            // 缓降效果（持续很长，落地时由 Listener 移除）
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, Integer.MAX_VALUE, 0, false, false));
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
        silkMeta.setDisplayName("§b§l精准之镐");
        silkMeta.addEnchant(Enchantment.SILK_TOUCH, 1, true);
        silkMeta.setLore(List.of("§7使用精准采集方块", "§c耐久有限，请珍惜"));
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
    }

    private ItemStack buildTool(Material mat, String name) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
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
    public boolean collect(Player player, Material material) {
        if (arena == null || arena.getPhase() != GamePhase.RUNNING) return false;

        BingoBoard board = arena.getBoard();
        if (board == null || !board.contains(material)) return false;

        BingoTeam team = arena.teamOf(player.getUniqueId());
        if (team == null) return false;
        if (team.hasCollected(material)) return false;

        // 收集成功
        team.collect(material);

        // TODO: 重绘地图（MapRenderer 尚未实现）

        Messages.broadcast("running.collected", Map.of(
                "player", player.getName(),
                "team", team.getColor().getChatColor() + team.getColor().getDisplayName(),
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

    private void enterFinishing(BingoTeam winner) {
        if (arena == null) return;
        arena.setPhase(GamePhase.FINISHING);
        arena.setWinner(winner);

        String teamDisplay = winner.getColor().getChatColor() + winner.getColor().getDisplayName();
        Messages.broadcast("finishing.win", Map.of("team", teamDisplay));

        int delaySeconds = Config.getFinishDelaySeconds();
        runLater(() -> destroyArena(), delaySeconds * 20L);
    }

    /**
     * 删除世界并重置 Arena。
     */
    private void destroyArena() {
        if (arena == null) return;

        // 踢出所有玩家到主世界
        World mainWorld = Bukkit.getWorlds().get(0);
        for (UUID uuid : new HashSet<>(arena.getPlayers())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.getInventory().clear();
                p.teleport(mainWorld.getSpawnLocation());
                Messages.send(p, "finishing.teleported-back");
            }
        }

        // 删除世界
        World world = arena.getOverworld();
        if (world != null) {
            Bukkit.unloadWorld(world, false);
            // 异步删除世界文件夹
            runLater(() -> {
                java.io.File worldFolder = world.getWorldFolder();
                deleteFolder(worldFolder);
            }, 20L);
        }

        frozenLocations.clear();
        arena = null;
        waitingTaskId = -1;
        waitCountdown = -1;
        observingTaskId = -1;
        observeCountdown = -1;
    }

    // -----------------------------------------------------------------------
    // 生命周期：shutdown / forceStart / forceStop
    // -----------------------------------------------------------------------

    /**
     * 插件卸载时调用，取消所有任务并清理 Arena。
     */
    public void shutdown() {
        stopWaitingLoop();
        if (observingTaskId != -1 && !IS_FOLIA) {
            Bukkit.getScheduler().cancelTask(observingTaskId);
            observingTaskId = -1;
        }
        if (arena != null) {
            destroyArena();
        }
    }

    /**
     * 管理员强制开始游戏（跳过倒计时，直接进入 OBSERVING）。
     */
    public void forceStart(org.bukkit.command.CommandSender sender) {
        if (arena == null || (arena.getPhase() != GamePhase.WAITING && arena.getPhase() != GamePhase.STARTING)) {
            sender.sendMessage("§c当前没有可开始的游戏（需要处于等待阶段）。");
            return;
        }
        stopWaitingLoop();
        sender.sendMessage("§a管理员强制开始游戏！");
        enterObserving();
    }

    /**
     * 管理员强制停止游戏，销毁当前 Arena。
     */
    public void forceStop(org.bukkit.command.CommandSender sender) {
        if (arena == null) {
            sender.sendMessage("§c当前没有活跃的游戏。");
            return;
        }
        sender.sendMessage("§a管理员强制停止游戏！");
        stopWaitingLoop();
        if (observingTaskId != -1 && !IS_FOLIA) {
            Bukkit.getScheduler().cancelTask(observingTaskId);
            observingTaskId = -1;
        }
        destroyArena();
    }

    // -----------------------------------------------------------------------
    // 平局投票
    // -----------------------------------------------------------------------

    /**
     * 玩家切换平局投票（再次调用则取消投票）。
     * 当所有有队伍的玩家都投票时，触发平局结算。
     */
    public void toggleDrawVote(Player player) {
        Arena a = getArena(player);
        if (a == null || a.getPhase() != GamePhase.RUNNING) {
            Messages.send(player, "not-in-game");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (a.teamOf(uuid) == null) {
            player.sendMessage("§c你没有队伍，无法投票平局。");
            return;
        }
        if (a.hasVotedForDraw(uuid)) {
            a.unvoteForDraw(uuid);
            player.sendMessage("§7你取消了平局投票。");
        } else {
            a.voteForDraw(uuid);
            long required = a.getPlayers().stream()
                    .filter(id -> a.teamOf(id) != null)
                    .count();
            int current = a.getDrawVotes();
            Bukkit.broadcastMessage("§e[MineBingo] §b" + player.getName()
                    + " §e投票平局！(" + current + "/" + required + ")");
            if (current >= required) {
                enterDraw();
            }
        }
    }

    private void enterDraw() {
        if (arena == null) return;
        arena.setPhase(GamePhase.FINISHING);
        Bukkit.broadcastMessage("§6§l[MineBingo] §e游戏平局！所有队伍势均力敌！");
        stopWaitingLoop();
        if (observingTaskId != -1 && !IS_FOLIA) {
            Bukkit.getScheduler().cancelTask(observingTaskId);
            observingTaskId = -1;
        }
        runLater(() -> destroyArena(), Config.getFinishDelaySeconds() * 20L);
    }



    /**
     * 为所有活跃队伍在游戏世界中生成出生点。
     * 以 (0, 0) 为中心，±spawn-range 范围内随机，各队相距 ≥ 200 格。
     */
    private void generateTeamSpawns(World world) {
        int range = Config.getSpawnRange();
        int minDistance = 200;
        List<Location> assignedSpawns = new ArrayList<>();
        Random rng = new Random();

        for (BingoTeam team : arena.activeTeams()) {
            Location spawn = null;
            int attempts = 0;
            while (attempts < 200) {
                attempts++;
                int x = rng.nextInt(range * 2) - range;
                int z = rng.nextInt(range * 2) - range;
                Location candidate = findSafeSpawn(world, x, z);
                if (candidate == null) continue;

                // 检查与其他出生点的距离
                boolean tooClose = false;
                for (Location existing : assignedSpawns) {
                    if (candidate.distanceSquared(existing) < minDistance * minDistance) {
                        tooClose = true;
                        break;
                    }
                }
                if (!tooClose) {
                    spawn = candidate;
                    break;
                }
            }
            if (spawn == null) {
                // 找不到合适位置时回退到随机位置
                int x = rng.nextInt(range * 2) - range;
                int z = rng.nextInt(range * 2) - range;
                int y = world.getHighestBlockYAt(x, z) + 1;
                spawn = new Location(world, x + 0.5, y, z + 0.5);
                plugin.getLogger().warning("[MineBingo] 无法为队伍 " + team.getColor().getDisplayName()
                        + " 找到合适的出生点，使用回退位置: " + spawn);
            }
            team.setSpawn(spawn);
            assignedSpawns.add(spawn);
        }
    }

    /**
     * 在给定 X/Z 处寻找安全的出生坐标（非水/岩浆，下方有实体方块）。
     *
     * @return 安全位置，或 null（无法找到）
     */
    private Location findSafeSpawn(World world, int x, int z) {
        int topY = world.getHighestBlockYAt(x, z);
        // 从最高处向下查找
        for (int y = topY; y > world.getMinHeight(); y--) {
            org.bukkit.block.Block block = world.getBlockAt(x, y, z);
            org.bukkit.block.Block below = world.getBlockAt(x, y - 1, z);
            if (block.getType().isAir()
                    && below.getType().isSolid()
                    && below.getType() != Material.LAVA
                    && below.getType() != Material.WATER
                    && block.getType() != Material.LAVA
                    && block.getType() != Material.WATER) {
                return new Location(world, x + 0.5, y, z + 0.5);
            }
        }
        return null;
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

    public NamespacedKey getNoCheckKey() {
        return noCheckKey;
    }

    // -----------------------------------------------------------------------
    // 调度器封装（Folia 兼容）
    // -----------------------------------------------------------------------

    /** 在主线程 / 全局调度器执行。 */
    private void runSync(Runnable task) {
        if (IS_FOLIA) {
            plugin.getServer().getGlobalRegionScheduler().run(plugin, t -> task.run());
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    /** 延迟执行。 */
    private void runLater(Runnable task, long delayTicks) {
        if (IS_FOLIA) {
            plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, t -> task.run(), delayTicks);
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks);
        }
    }

    /**
     * 重复执行，返回任务 ID（Folia 时返回 -1，需额外持有 ScheduledTask 引用取消）。
     */
    private int runRepeat(Runnable task, long delayTicks, long periodTicks) {
        if (IS_FOLIA) {
            plugin.getServer().getGlobalRegionScheduler()
                    .runAtFixedRate(plugin, t -> task.run(), delayTicks, periodTicks);
            return -1; // Folia 的任务取消需要保存 ScheduledTask 对象，此处简化
        } else {
            return Bukkit.getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks).getTaskId();
        }
    }

    // -----------------------------------------------------------------------
    // 内部工具
    // -----------------------------------------------------------------------

    private void broadcastWaiting(String key, Map<String, String> vars) {
        Messages.broadcast(key, vars);
    }

    private void broadcastActionBar(String key, Map<String, String> vars) {
        if (arena == null) return;
        for (UUID uuid : arena.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) Messages.sendActionBar(p, key, vars);
        }
    }

    private void deleteFolder(java.io.File folder) {
        if (folder == null || !folder.exists()) return;
        java.io.File[] files = folder.listFiles();
        if (files != null) {
            for (java.io.File f : files) {
                if (f.isDirectory()) deleteFolder(f);
                else {
                    if (!f.delete()) {
                        plugin.getLogger().log(Level.WARNING, "[MineBingo] 无法删除文件: " + f.getAbsolutePath());
                    }
                }
            }
        }
        if (!folder.delete()) {
            plugin.getLogger().log(Level.WARNING, "[MineBingo] 无法删除目录: " + folder.getAbsolutePath());
        }
    }
}
