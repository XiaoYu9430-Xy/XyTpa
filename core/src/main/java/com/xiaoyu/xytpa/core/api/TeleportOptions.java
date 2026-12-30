package com.xiaoyu.xytpa.core.api;

import java.util.UUID;

/**
 * 可选传送上下文。
 *
 * @param cooldownOwnerId 玩家间传送成功后获得冷却的玩家 UUID（默认与发起请求者一致）
 * @param liveAnchorId TPA 类传送的另一名玩家 UUID；倒计时结束时重新读取该玩家位置，避免落到旧坐标
 */
public record TeleportOptions(UUID cooldownOwnerId, UUID liveAnchorId) {
   public static final TeleportOptions NONE = new TeleportOptions(null, null);
}
