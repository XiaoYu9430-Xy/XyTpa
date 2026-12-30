package tpa.teleport;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tpa.chat.Messages;
import com.xiaoyu.xytpa.core.config.ConfigLoader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 按玩家跟踪传送倒计时；倒计时期间在聊天栏逐秒提示，结束时执行完成回调。
 * 所有方法都在服务端主线程调用。
 */
public final class TeleportCountdownService {
   private static final Logger LOGGER = LoggerFactory.getLogger("xy_tpa");

   private final Map<UUID, Countdown> countdowns = new HashMap<>();

   public boolean isPending(UUID playerId) {
      return this.countdowns.containsKey(playerId);
   }

   /** 开始倒计时。 */
   public void start(ServerPlayer player, int seconds, Runnable onComplete) {
      this.start(player, seconds, onComplete, () -> {
      });
   }

   /** 开始倒计时；取消时执行 onCancel（用于释放预占的冷却）。 */
   public void start(ServerPlayer player, int seconds, Runnable onComplete, Runnable onCancel) {
      int secondsClamped = Math.max(1, Math.min(seconds, ConfigLoader.MAX_WARMUP));
      UUID playerId = player.getUUID();
      Countdown countdown = new Countdown(secondsClamped * 20, secondsClamped, onComplete, onCancel);
      this.countdowns.put(playerId, countdown);
      try {
         Messages.sendKey(player, "tpamod.teleport.countdown", secondsClamped);
      } catch (RuntimeException e) {
         this.countdowns.remove(playerId, countdown);
         throw e;
      }
   }

   /** 取消指定玩家的倒计时并执行取消回调；没有倒计时返回 false。 */
   public boolean cancel(UUID playerId) {
      Countdown countdown = this.countdowns.remove(playerId);
      if (countdown == null) {
         return false;
      }
      try {
         countdown.onCancel.run();
      } catch (Exception e) {
         LOGGER.error("执行传送倒计时取消回调失败", e);
      }
      return true;
   }

   public void onServerTick(MinecraftServer server) {
      if (this.countdowns.isEmpty()) {
         return;
      }

      List<UUID> ids = new ArrayList<>(this.countdowns.keySet());
      for (UUID playerId : ids) {
         Countdown countdown = this.countdowns.get(playerId);
         if (countdown == null) {
            continue;
         }

         countdown.remainingTicks--;
         if (countdown.remainingTicks <= 0) {
            this.countdowns.remove(playerId);
            try {
               countdown.onComplete.run();
            } catch (Exception e) {
               LOGGER.error("执行传送倒计时完成回调失败", e);
            }
            continue;
         }

         int displayedSeconds = (countdown.remainingTicks + 19) / 20;
         if (displayedSeconds != countdown.lastDisplayedSeconds) {
            countdown.lastDisplayedSeconds = displayedSeconds;
            ServerPlayer current = server.getPlayerList().getPlayer(playerId);
            if (current != null) {
               Messages.sendKey(current, "tpamod.teleport.countdown", displayedSeconds);
            }
         }
      }
   }

   public void clear() {
      this.countdowns.clear();
   }

   private static final class Countdown {
      private int remainingTicks;
      private int lastDisplayedSeconds;
      private final Runnable onComplete;
      private final Runnable onCancel;

      private Countdown(int remainingTicks, int lastDisplayedSeconds, Runnable onComplete, Runnable onCancel) {
         this.remainingTicks = remainingTicks;
         this.lastDisplayedSeconds = lastDisplayedSeconds;
         this.onComplete = onComplete;
         this.onCancel = onCancel;
      }
   }
}
