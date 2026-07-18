package dev.onelili.minebingo.game;

public enum GamePhase {
    WAITING,    // 等待玩家加入/准备
    STARTING,   // 倒计时中（人数足够）
    OBSERVING,  // 已传送到出生点，观察阶段（缓降前）
    RUNNING,    // 游戏进行中
    FINISHING   // 游戏结束
}
