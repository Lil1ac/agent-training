package com.agent.training.lab.standard.hook;

import lombok.Data;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Hook 执行结果：可能包含警告信息及修改后的 inputs/outputs。
 */
@Data
public class HookResult {
    private List<String> warnings = Collections.emptyList();
    private Map<String, Object> modifiedInputs;
    private Map<String, Object> modifiedOutputs;

    public static HookResult empty() {
        return new HookResult();
    }

    public static HookResult withWarnings(List<String> warnings) {
        HookResult r = new HookResult();
        r.setWarnings(warnings != null ? warnings : Collections.emptyList());
        return r;
    }
}
