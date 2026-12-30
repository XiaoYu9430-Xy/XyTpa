package com.xiaoyu.xytpa.core.api;

import java.util.List;

public interface HomeService {
   boolean setHome(PlayerView player, String homeName);

   boolean teleportHome(PlayerView player, String homeName);

   boolean deleteHome(PlayerView player, String homeName);

   List<String> getHomeNames(PlayerView player);

   List<String> getHomeNamesForTabComplete(PlayerView player, String input);

   int getMaxHomesPerPlayer();

   ReloadPlan prepareReload(String configuredPath);

   boolean saveHomesAsync();

   boolean hasUnsavedData();

   boolean retrySaveIfDirty();

   boolean saveHomesNow();
}
