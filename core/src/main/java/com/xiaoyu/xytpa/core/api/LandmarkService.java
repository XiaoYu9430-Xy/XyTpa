package com.xiaoyu.xytpa.core.api;

import java.util.List;

public interface LandmarkService {
   boolean setLandmark(PlayerView player, String landmarkName);

   boolean teleportLandmark(PlayerView player, String landmarkName);

   boolean deleteLandmark(PlayerView player, String landmarkName);

   List<String> getLandmarkNames();

   List<String> getLandmarkNamesForTabComplete(String input);

   int getLandmarkCount();

   int getMaxLandmarks();

   ReloadPlan prepareReload(String configuredPath);

   boolean saveLandmarksAsync();

   boolean hasUnsavedData();

   boolean retrySaveIfDirty();

   boolean saveLandmarksNow();
}
