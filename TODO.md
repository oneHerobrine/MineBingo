# MineBingo — 待完成事项

## 🔴 编译错误（必须修复）

### 1. Arena.java — 缺少平局投票方法
ArenaManager.java 第 578-586 行调用了以下方法，但 Arena.java 中不存在：
- `arena.hasVotedForDraw(UUID)`
- `arena.unvoteForDraw(UUID)`
- `arena.voteForDraw(UUID)`
- `arena.getDrawVotes()` — 返回 int，但目前返回 `Set<UUID>`（类型不兼容，第 586 行）

**修复方案：** 在 Arena.java 中添加：
```java
private final Set<UUID> drawVotes = new HashSet<>();
public boolean voteForDraw(UUID uuid) { return drawVotes.add(uuid); }
public boolean unvoteForDraw(UUID uuid) { return drawVotes.remove(uuid); }
public boolean hasVotedForDraw(UUID uuid) { return drawVotes.contains(uuid); }
public int getDrawVotes() { return drawVotes.size(); }
public void clearDrawVotes() { drawVotes.clear(); }
```

### 2. GameListener.java — import 包路径错误
- 第 7 行：`import dev.onelili.minebingo.manager.ArenaManager;`
- 应改为：`import dev.onelili.minebingo.game.ArenaManager;`

### 3. GameListener.java — 调用了不存在的方法
已确认（通过 grep 核实）：
- **第 325 行**：`getArenaManager().leave(player)` → 改为 `getArenaManager().leaveArena(player)`（ArenaManager 中方法名是 leaveArena）
- **第 313 行**：`arena.isAllReadyMode()` — Arena 上没有此方法，需在 Arena.java 中添加：
  ```java
  // ArenaManager 需写入这个字段，或者把 allReadyMode 状态放到 Arena 中
  private boolean allReadyMode = false;
  public boolean isAllReadyMode() { return allReadyMode; }
  public void setAllReadyMode(boolean v) { allReadyMode = v; }
  ```
  然后将 ArenaManager 中的 `allReadyMode` 字段操作全部改为 `arena.setAllReadyMode(...)` / `arena.isAllReadyMode()`

### 4. MineBingo.java — ArenaManager 构造器问题
已确认：ArenaManager 使用静态单例（`init(plugin)` + `getInstance()`），但 MineBingo.java 里是 `new ArenaManager(this)`（构造器是 private）。
需将 MineBingo.java 中改为：
```java
ArenaManager.init(this);
arenaManager = ArenaManager.getInstance();
```

---

## 🟡 功能未完成

### 5. board.yml — 需扩充至 MC 26.x 全量物品
当前只有约 42 种物品，目标 150+ 种。
需要加入的新物品（MC 1.21/26.x）：
- 苍白橡木：PALE_OAK_LOG, PALE_OAK_PLANKS, PALE_OAK_SAPLING
- 原矿：RAW_IRON, RAW_COPPER, RAW_GOLD
- 紫水晶：AMETHYST_SHARD, AMETHYST_BLOCK, BUDDING_AMETHYST
- 铜：COPPER_BLOCK, CUT_COPPER, EXPOSED_COPPER, WEATHERED_COPPER, OXIDIZED_COPPER
- 幽匿系列：SCULK, SCULK_SENSOR, SCULK_SHRIEKER, SCULK_CATALYST, SCULK_VEIN
- 呻吟木：MANGROVE_LOG, MANGROVE_ROOTS, MUDDY_MANGROVE_ROOTS, MANGROVE_PROPAGULE
- 泥土变体：MUD, PACKED_MUD, MUD_BRICKS
- 樱花木：CHERRY_LOG, CHERRY_PLANKS, CHERRY_SAPLING, PINK_PETALS
- 竹：BAMBOO, BAMBOO_BLOCK, BAMBOO_PLANKS
- 嗅探兽掉落：TORCHFLOWER_SEEDS, PITCHER_POD, SNIFFER_EGG
- 试炼密室：TRIAL_KEY, OMINOUS_TRIAL_KEY, BREEZE_ROD, WIND_CHARGE, OMINOUS_BOTTLE
- 盔甲纹饰模版（COAST/DUNE/EYE/HOST/RAISER/RIB/SENTRY/SHAPER/SILENCE/SNOUT/SPIRE/TIDE/VEX/WARD/WAYFINDER/WILD 等 _ARMOR_TRIM_SMITHING_TEMPLATE）
- 锻造升级模版：NETHERITE_UPGRADE_SMITHING_TEMPLATE
- 蜡烛：CANDLE（及各颜色变种，但只需收集原版 CANDLE 和少数颜色即可）
- 骷髅类头颅：SKELETON_SKULL, WITHER_SKELETON_SKULL, ZOMBIE_HEAD, CREEPER_HEAD
- 其他：ECHO_SHARD, DISC_FRAGMENT_5, RECOVERY_COMPASS（difficulty: 4），HEART_OF_THE_SEA（difficulty: 4），NAUTILUS_SHELL（difficulty: 3, tags: [UNDERWATER]）

tags 标签的 limit 配置也需要在 board.yml 顶部：
```yaml
tags:
  NETHER:
    limit: 5
  THE_END:
    limit: 3
  UNDERWATER:
    limit: 4
  RARE_DROP:
    limit: 3
```

### 6. GUI / 命令视觉优化（被用户中断，未完成）
- TeamSelectorGui：改为更好看的布局（每队用 3x3 图案，中心羊毛+周围玻璃板，显示队员列表）
- GUI标题改为：`"§0§l⚑ 选择你的队伍"`
- BingoCommand：status 输出显示每队成员列表，颜色更鲜明

### 7. BingoCommand.java — 缺少 draw 子命令
`toggleDrawVote` 已在 ArenaManager 实现，但命令层未接入。需在 BingoCommand 中添加：
```java
case "draw" -> {
    if (!requirePlayer(sender)) return true;
    arenaManager.toggleDrawVote((Player) sender);
}
```
并在 Tab 补全列表和 plugin.yml usage 中加入 `draw`。

### 8. messages.yml — 缺少平局投票消息键
需补充：
```yaml
draw-vote-add: "&b{player} &e投票平局！(&a{current}&e/&a{required}&e)"
draw-vote-remove: "&7{player} 取消了平局投票。"
draw-result: "&6&l游戏平局！所有队伍势均力敌！"
cannot-vote-draw: "&c你没有队伍，无法投票平局。"
```

---

## 🟠 警告（不影响编译，但建议处理）

- ArenaManager.java 多处 `Bukkit.broadcastMessage()` 已弃用 → 改用 `Bukkit.getServer().broadcast(Component)`
- `toggleDrawVote`、`isNoCheck`、`getNoCheckKey` 方法未被外部调用（等修复 GameListener import 后应会消失）
- `runSync` 未使用（可删除或保留备用）
- Folia 调度器 lambda 参数 `t` 未使用（加 `@SuppressWarnings` 或改为 `_`）

---

## ✅ 已完成

- GamePhase, TeamColor, BingoTeam, BingoBoard, Arena（数据模型）
- Config.java, Messages.java（配置/消息系统）
- WorldUtil.java（Worlds API 世界管理）
- BoardGenerator.java（棋盘生成，带高斯难度分布）
- MapRenderer.java（ProtocolLib MAP 包地图渲染）
- ArenaManager.java（游戏流程：WAITING→STARTING→OBSERVING→RUNNING→FINISHING，含平局投票逻辑骨架）
- GameListener.java（11个事件处理）
- TeamSelectorGui.java（队伍选择GUI）
- BingoCommand.java（命令系统）
- MineBingo.java（主类）
- plugin.yml（含权限节）
- config.yml, messages.yml
- board.yml（42种物品，需扩充）
- 纹理文件（42种物品PNG已从 assets 复制）
