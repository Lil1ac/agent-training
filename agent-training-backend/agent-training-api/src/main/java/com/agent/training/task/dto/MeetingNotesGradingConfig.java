package com.agent.training.task.dto;

import java.util.List;

/** 会议纪要的隐藏用例，只通过教师管理接口和服务间契约传递。 */
public record MeetingNotesGradingConfig(boolean enabled, List<Case> cases) {
    public static MeetingNotesGradingConfig disabled() {
        return new MeetingNotesGradingConfig(false, List.of());
    }

    public record Case(String name, String topic, String decisions, String actions) {}
}
