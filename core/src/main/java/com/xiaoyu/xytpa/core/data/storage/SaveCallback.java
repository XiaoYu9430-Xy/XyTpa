package com.xiaoyu.xytpa.core.data.storage;

/**
 * 一次异步保存的完成回调。
 *
 * <p>回调在写入线程上执行；需要操作玩家或服务器状态的调用方应自行切回服务器主线程。</p>
 */
@FunctionalInterface
public interface SaveCallback {
   void onComplete(boolean success);
}
