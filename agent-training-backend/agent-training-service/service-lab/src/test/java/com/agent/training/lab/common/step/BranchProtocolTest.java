package com.agent.training.lab.common.step;

import com.agent.training.lab.core.dto.StandardStepProtocolDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BranchProtocolTest {
    @Test
    void edgeExistsRequiresTheConfiguredExit() {
        var validator = new StandardStepProtocolDTO.ValidatorDTO();
        validator.setType("EDGE_EXISTS");
        validator.setSourceNodeId("branch");
        validator.setSourceHandle("true");
        validator.setTargetNodeId("next");
        var step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(validator));
        var engine = new StandardStepValidatorEngine();
        assertTrue(engine.validate(step, graph("true")).isPassed());
        assertFalse(engine.validate(step, graph("false")).isPassed());
        validator.setSourceHandle(null);
        assertTrue(engine.validate(step, graph("false")).isPassed());
    }

    private Map<String, Object> graph(String port) {
        return Map.of("nodes", List.of(), "edges", List.of(Map.of(
                "source", "branch", "target", "next", "port", port)));
    }
}
