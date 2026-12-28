package tpa;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import tpa.command.CommandRegistry;
import tpa.event.PlayerDeathListener;
import tpa.event.ServerLifecycleListener;

import java.nio.file.Files;

/** 模组入口：只做初始化编排，具体业务由各服务负责。 */
public class TpaModInitializer implements ModInitializer {
   @Override
   public void onInitialize() {
      TpaServices.LOGGER.info("正在初始化 TPA Mod (MC {})", TpaServices.mcVersion());

      try {
         Files.createDirectories(TpaServices.CONFIG_DIR);
         TpaServices services = TpaServices.initialize();

         CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            new CommandRegistry(
               services.requestService(),
               services.homeService(),
               services.landmarkService(),
               services.backService(),
               services.requestPreferenceService(),
               services::teleportService,
               services.configLoader()
            ).register(dispatcher));

         PlayerDeathListener.register(services.backService(), services::cancelPendingTeleport, services::clearPlayerState);
         ServerLifecycleListener.register(services);

         TpaServices.LOGGER.info("TPA Mod (MC {}) 初始化完成！", TpaServices.mcVersion());
         TpaServices.LOGGER.info("数据上限: 家={}, 地标={}, 允许跨世界={}",
            services.configLoader().current().maxHomesPerPlayer,
            services.configLoader().current().maxLandmarks,
            services.configLoader().current().allowCrossWorld);
      } catch (Exception e) {
         TpaServices.LOGGER.error("TPA Mod 初始化失败", e);
         throw new RuntimeException(e);
      }
   }
}
