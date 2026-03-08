package com.agent.training.lab.common.progress;

/**
 * 实训任务进度状态（student_workflow.status）。
 * 不包含批改功能，终态为已提交。
 */
public final class TaskProgressStatus {

    /** 未开始 */
    public static final String NOT_STARTED = "NOT_STARTED";
    /** 进行中 */
    public static final String IN_PROGRESS = "IN_PROGRESS";
    /** 已提交 */
    public static final String SUBMITTED = "SUBMITTED";

    private TaskProgressStatus() {
    }

    public static boolean isNotStartedOrNull(String status) {
        return status == null || status.isBlank() || NOT_STARTED.equals(status);
    }
}
