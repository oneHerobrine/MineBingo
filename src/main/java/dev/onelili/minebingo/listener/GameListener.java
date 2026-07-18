package dev.onelili.minebingo.listener;

import dev.onelili.minebingo.MineBingo;
import dev.onelili.minebingo.game.Arena;
import dev.onelili.minebingo.game.BingoTeam;
import dev.onelili.minebingo.game.GamePhase;
import dev.onelili.minebingo.game.ArenaManager;
import dev.onelili.minebingo.gui.TeamSelectorGui;
import dev.onelili.minebingo.util.Config;
import dev.onelili.minebingo.util.Messages;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class GameListener implements Listener {

    // -------------------------------------------------------------------------
    // 辅助方法
    // -------------------------------------------------------------------------

    private ArenaManager getArenaManager() {
        return MineBingo.getInstance().getArenaManager();
    }

    private TeamSelectorGui getTeamSelectorGui() {
        return MineBingo.getInstance().getTeamSelectorGui();
    }

    private NamespacedKey noCheckKey() {
        return new NamespacedKey(MineBingo.getInstance(), "no_check");
    }

    /** 判断物品是否有 no_check PDC 标记 */
    private boolean isNoCheck(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .has(noCheckKey(), PersistentDataType.BYTE);
    }

    /** 给物品打上 no_check PDC 标记 */
    private void markNoCheck(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(noCheckKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
    }

    // -------------------------------------------------------------------------
    // 1. 玩家退出 / 被踢出 → 强制离开竞技场
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        getArenaManager().leaveArena(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerKick(PlayerKickEvent event) {
        getArenaManager().leaveArena(event.getPlayer());
    }

    // -------------------------------------------------------------------------
    // 2. 实体伤害：非 RUNNING 阶段取消所有伤害
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;
        if (arena.getPhase() != GamePhase.RUNNING) {
            event.setCancelled(true);
        }
    }

    // -------------------------------------------------------------------------
    // 3. 实体互相伤害：禁止队友伤害（RUNNING 阶段）
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        // 找到真实攻击者（穿透箭矢等投射物）
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;

        Arena arena = getArenaManager().getArena(victim);
        if (arena == null || arena.getPhase() != GamePhase.RUNNING) return;

        if (Config.isAllowTeammateDamage()) return;

        BingoTeam victimTeam = arena.teamOf(victim.getUniqueId());
        BingoTeam attackerTeam = arena.teamOf(attacker.getUniqueId());
        if (victimTeam != null && victimTeam.equals(attackerTeam)) {
            event.setCancelled(true);
        }
    }

    /** 从伤害实体中解析出真实的玩家攻击者（处理投射物） */
    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof org.bukkit.entity.Projectile proj
                && proj.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // 4. 玩家丢弃物品：非 RUNNING 阶段取消
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        Arena arena = getArenaManager().getArena(event.getPlayer());
        if (arena == null) return;
        if (arena.getPhase() != GamePhase.RUNNING) {
            event.setCancelled(true);
        }
    }

    // -------------------------------------------------------------------------
    // 5. 实体捡取物品：非 RUNNING 阶段取消
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;
        if (arena.getPhase() != GamePhase.RUNNING) {
            event.setCancelled(true);
        }
    }

    // -------------------------------------------------------------------------
    // 6. 玩家移动事件
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;

        GamePhase phase = arena.getPhase();

        if (phase == GamePhase.OBSERVING) {
            // 只允许转头，XYZ 不变
            Location from = event.getFrom();
            Location to = event.getTo();
            if (to == null) return;

            boolean xyzChanged = from.getBlockX() != to.getBlockX()
                    || from.getBlockY() != to.getBlockY()
                    || from.getBlockZ() != to.getBlockZ();

            if (xyzChanged) {
                // 重置到出生点（保留视角方向）
                BingoTeam team = arena.teamOf(player.getUniqueId());
                if (team != null && team.getSpawn() != null) {
                    Location spawn = team.getSpawn().clone();
                    spawn.setYaw(to.getYaw());
                    spawn.setPitch(to.getPitch());
                    event.setTo(spawn);
                }
            }
            return;
        }

        if (phase == GamePhase.RUNNING) {
            // 落地时移除缓降效果
            if (player.isOnGround()) {
                player.removePotionEffect(PotionEffectType.SLOW_FALLING);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 7. 玩家复活：RUNNING 阶段传送到出生点并给予缓降效果
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Arena arena = getArenaManager().getArena(player);
        if (arena == null || arena.getPhase() != GamePhase.RUNNING) return;

        BingoTeam team = arena.teamOf(player.getUniqueId());
        if (team == null || team.getSpawn() == null) return;

        event.setRespawnLocation(team.getSpawn());

        // 复活后给予缓降效果（稍微延迟以确保传送生效）
        MineBingo.getInstance().getServer().getScheduler().runTaskLater(
                MineBingo.getInstance(),
                () -> {
                    if (player.isOnline()) {
                        player.addPotionEffect(new PotionEffect(
                                PotionEffectType.SLOW_FALLING,
                                Integer.MAX_VALUE,
                                0,
                                false,
                                false,
                                false
                        ));
                    }
                },
                1L
        );
    }

    // -------------------------------------------------------------------------
    // 8. 背包点击 / 拖拽：WAITING / STARTING 阶段锁定背包
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;

        GamePhase phase = arena.getPhase();
        if (phase == GamePhase.WAITING || phase == GamePhase.STARTING) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;

        GamePhase phase = arena.getPhase();
        if (phase == GamePhase.WAITING || phase == GamePhase.STARTING) {
            event.setCancelled(true);
        }
    }

    // -------------------------------------------------------------------------
    // 9. 玩家交互：WAITING / STARTING 阶段快捷栏物品功能
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPlayerInteract(PlayerInteractEvent event) {
        // 只处理右键动作
        org.bukkit.event.block.Action action = event.getAction();
        boolean isRightClick = action == org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                || action == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK;
        if (!isRightClick) return;

        // 只处理主手
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;

        GamePhase phase = arena.getPhase();
        if (phase != GamePhase.WAITING && phase != GamePhase.STARTING) return;

        PlayerInventory inv = player.getInventory();
        int heldSlot = inv.getHeldItemSlot();
        ItemStack heldItem = inv.getItemInMainHand();
        Material heldType = heldItem.getType();

        // 槽位 0：罗盘 → 打开队伍选择 GUI
        if (heldSlot == 0 && heldType == Material.COMPASS) {
            event.setCancelled(true);
            getTeamSelectorGui().open(player, arena);
            return;
        }

        // 槽位 1：染料 → 准备 / 取消准备
        if (heldSlot == 1) {
            if (heldType == Material.LIME_DYE) {
                // 未准备 → 准备
                event.setCancelled(true);
                getArenaManager().setReady(player);
                return;
            }
            if (heldType == Material.GRAY_DYE) {
                // 已准备 → 尝试取消
                event.setCancelled(true);
                if (!arena.isAllReadyMode()) {
                    getArenaManager().unsetReady(player);
                } else {
                    Messages.send(player, "cannot-unready");
                }
                return;
            }
        }

        // 槽位 8：红色染料 → 离开
        if (heldSlot == 8 && heldType == Material.RED_DYE) {
            event.setCancelled(true);
            getArenaManager().leave(player);
        }
    }

    // -------------------------------------------------------------------------
    // 10. 背包槽位变化（Paper 特有）：RUNNING 阶段物品收集检测
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerInventorySlotChange(PlayerInventorySlotChangeEvent event) {
        Player player = event.getPlayer();
        Arena arena = getArenaManager().getArena(player);
        if (arena == null || arena.getPhase() != GamePhase.RUNNING) return;

        ItemStack newItem = event.getNewItem();
        if (newItem == null || newItem.getType() == Material.AIR) return;

        // 已标记 no_check 的物品跳过
        if (isNoCheck(newItem)) return;

        Material material = newItem.getType();
        BingoTeam team = arena.teamOf(player.getUniqueId());
        if (team == null) return;

        // 检查材料是否在棋盘中
        if (arena.getBoard() == null || !arena.getBoard().contains(material)) return;

        // 通知 ArenaManager 尝试收集
        boolean collected = getArenaManager().collect(player, material);

        if (collected) {
            // 将背包中所有该材料的物品打上 no_check 标记
            PlayerInventory inv = player.getInventory();
            for (ItemStack stack : inv.getContents()) {
                if (stack != null && stack.getType() == material) {
                    markNoCheck(stack);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 11. 饥饿：游戏中始终禁止饥饿值变化
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Arena arena = getArenaManager().getArena(player);
        if (arena == null) return;
        // 游戏任意阶段都禁止饥饿
        event.setCancelled(true);
    }
}
