package com.xiaoyu.xytpa.core.api;

/** 创建传送请求的结果，便于命令给出准确提示。 */
public enum RequestCreationResult {
   SUCCESS,
   REQUESTER_LIMIT,
   TARGET_LIMIT,
   COOLDOWN
}
