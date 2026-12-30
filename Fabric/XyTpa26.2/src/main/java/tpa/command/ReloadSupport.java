package tpa.command;

import net.minecraft.server.level.ServerPlayer;
import com.xiaoyu.xytpa.core.api.ReloadPlan;
import com.xiaoyu.xytpa.core.api.ReloadResult;
import tpa.chat.Translations;

/**
 * 重新载入命令共用的失败原因描述。
 */
final class ReloadSupport {
   private ReloadSupport() {
   }

   /** 描述家/地标数据准备失败的原因；全部成功返回空串。 */
   static String describeFailures(ServerPlayer player, ReloadPlan homes, ReloadPlan landmarks) {
      return (homes.success() ? "" : describeFailure(player, "tpamod.command.component.homes", homes.result()))
         + (!homes.success() && !landmarks.success() ? ", " : "")
         + (landmarks.success() ? "" : describeFailure(player, "tpamod.command.component.landmarks", landmarks.result()));
   }

   static String describeFailure(ServerPlayer player, String componentKey, ReloadResult result) {
      return Translations.tr(player, componentKey) + ": " + Translations.tr(player, result.messageKey());
   }
}
