package com.dify.infra.app.workflow.run.dto;

import lombok.Data;

/**
 * Workflow 执行日志查询参数（service-api）。
 * <p>
 * 对应 API：GET /v1/workflows/logs。用于「我的运行记录」、按用户/状态筛选、分页。
 * </p>
 */
@Data
public class WorkflowLogsQuery {

    /** 关键字搜索。 */
    private String keyword;

    /** 执行状态过滤：succeeded / failed / stopped。 */
    private String status;

    /** 当前页码，默认 1。 */
    private Integer page;

    /** 每页条数，默认 20。 */
    private Integer limit;

    /** 按终端用户会话 ID 过滤（与 run 时的 user 对应，如当前登录用户 ID）。 */
    private String createdByEndUserSessionId;

    /** 按账号邮箱过滤。 */
    private String createdByAccount;
}
