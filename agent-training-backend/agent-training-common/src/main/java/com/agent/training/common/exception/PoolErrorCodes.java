package com.agent.training.common.exception;

/**
 * App 池与排队相关 {@link BusinessException#getErrorCode()} 语义常量，便于与前端、Feign 及文档对齐。
 */
public final class PoolErrorCodes {

    private PoolErrorCodes() {
    }

    /** 池无空闲且未进入队列（或队列未启用） */
    public static final String WORKFLOW_POOL_EXHAUSTED = "workflow_pool_exhausted";
    /** 池满，请求已入队等待通知 */
    public static final String APP_POOL_QUEUED = "app_pool_queued";
    /** 分配前/运行链路等：暂无可用 App */
    public static final String APP_POOL_UNAVAILABLE = "app_pool_unavailable";

    public static final String INVALID_PARAM = "invalid_param";
    public static final String APP_POOL_SLOT_EXISTS = "app_pool_slot_exists";
    public static final String APP_POOL_SLOT_NOT_FOUND = "app_pool_slot_not_found";
    public static final String APP_POOL_SLOT_BUSY = "app_pool_slot_busy";
    public static final String APP_POOL_SLOT_REMOVE_FAILED = "app_pool_slot_remove_failed";
}
