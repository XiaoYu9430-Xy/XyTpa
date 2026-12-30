package tpa.adapter;

import net.minecraft.server.level.ServerPlayer;
import com.xiaoyu.xytpa.core.api.PlayerView;
import tpa.chat.Messages;

import java.util.UUID;

/**
 * 平台适配层：把 Minecraft 的 {@link ServerPlayer} 包装成业务层使用的 {@link PlayerView}。
 * 只做转换，不放业务判断，也不做版本分支。
 */
public class ServerPlayerAdapter implements PlayerView {
   public final ServerPlayer player;

   public ServerPlayerAdapter(ServerPlayer player) {
      this.player = player;
   }

   @Override
   public UUID getUuid() {
      return this.player.getUUID();
   }

   @Override
   public String getName() {
      return this.player.getName().getString();
   }

   @Override
   public String getWorldIdentifier() {
      return this.player.level().dimension().identifier().toString();
   }

   @Override
   public double getX() {
      return this.player.getX();
   }

   @Override
   public double getY() {
      return this.player.getY();
   }

   @Override
   public double getZ() {
      return this.player.getZ();
   }

   @Override
   public float getYaw() {
      return this.player.getYRot();
   }

   @Override
   public float getPitch() {
      return this.player.getXRot();
   }

   @Override
   public void sendMessage(String key, Object... args) {
      Messages.sendKey(this.player, key, args);
   }

}
