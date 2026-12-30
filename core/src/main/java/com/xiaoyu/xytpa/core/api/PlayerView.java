package com.xiaoyu.xytpa.core.api;

import java.util.UUID;

/**
 * 玩家抽象：命令与业务层只依赖这个接口，不直接碰 {@code ServerPlayer}。
 */
public interface PlayerView {
   UUID getUuid();

   String getName();

   String getWorldIdentifier();

   double getX();

   double getY();

   double getZ();

   float getYaw();

   float getPitch();

   /** 发一条按模板替换的消息，例如 {@code sendMessage("tpamod.home.set", "基地")}。 */
   void sendMessage(String key, Object... args);
}
