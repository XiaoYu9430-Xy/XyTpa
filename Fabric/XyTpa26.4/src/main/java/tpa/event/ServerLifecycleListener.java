package tpa.event;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import tpa.TpaServices;

/** 服务端生命周期与 tick 事件：只转发到 TpaServices，不放流程判断。 */
public final class ServerLifecycleListener {
   private ServerLifecycleListener() {
   }

   public static void register(TpaServices services) {
      ServerLifecycleEvents.SERVER_STARTED.register(server -> services.onServerStarted(server));
      ServerTickEvents.END_SERVER_TICK.register(server -> services.onServerTick(server));
      ServerLifecycleEvents.SERVER_STOPPING.register(server -> services.onServerStopping());
   }
}
