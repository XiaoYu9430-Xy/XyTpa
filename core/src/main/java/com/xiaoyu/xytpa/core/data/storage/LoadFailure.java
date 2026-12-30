package com.xiaoyu.xytpa.core.data.storage;

/** 数据文件加载失败的原因；NONE 表示加载成功。 */
public enum LoadFailure {
   NONE,
   READ_FAILED,
   MISSING_WITH_DATA,
   CORRUPT_BACKED_UP,
   CORRUPT_BACKUP_FAILED
}
