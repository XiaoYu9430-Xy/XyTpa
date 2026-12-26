package tpa.event;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import tpa.TpaServices;

/** 服务端生命周期与 tick 事件：只转发到 TpaServices，不放流程判断。 */
public final class ServerLifecycleListener {
   private ServerLifecycleListener() {
   }

   public static void register(TpaServices services) {
      NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> services.onServerStarted(event.getServer()));
      NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> services.onServerTick(event.getServer()));
      NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> services.onServerStopping());
   }
}
