package tpa;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import tpa.command.CommandRegistry;
import tpa.event.PlayerDeathListener;
import tpa.event.ServerLifecycleListener;

import java.nio.file.Files;

@Mod(XyTpa.MODID)
public class XyTpa {
    public static final String MODID = "xy_tpa";
    private static final Logger LOGGER = LogUtils.getLogger();

    public XyTpa(IEventBus modEventBus) {
        LOGGER.info("正在初始化 TPA Mod (MC {})", TpaServices.mcVersion());

        try {
            Files.createDirectories(TpaServices.CONFIG_DIR);
            TpaServices services = TpaServices.initialize();

            NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event ->
                new CommandRegistry(
                    services.requestService(),
                    services.homeService(),
                    services.landmarkService(),
                    services.backService(),
                    services.requestPreferenceService(),
                    services::teleportService,
                    services.configLoader()
                ).register(event.getDispatcher()));

            PlayerDeathListener.register(services.backService(), services::cancelPendingTeleport, services::clearPlayerState);
            ServerLifecycleListener.register(services);

            LOGGER.info("TPA Mod (MC {}) 初始化完成！", TpaServices.mcVersion());
            LOGGER.info("数据上限: 家={}, 地标={}, 允许跨世界={}",
                services.configLoader().current().maxHomesPerPlayer,
                services.configLoader().current().maxLandmarks,
                services.configLoader().current().allowCrossWorld);
        } catch (Exception e) {
            LOGGER.error("TPA Mod 初始化失败", e);
            throw new RuntimeException(e);
        }
    }
}
