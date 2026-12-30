package com.xiaoyu.xytpa.core.api;

/**
 * 传送最终结果回调（始终在服务端主线程调用）。
 *
 * @param player 当前在线的被传送玩家；倒计时结束时玩家已经离线时为 {@code null}
 */
@FunctionalInterface
public interface TeleportCallback {
   void onResult(TeleportResult result, PlayerView player);
}
