package com.agent.training.task.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/** 发布快照上的学生题面。只按白名单投影公开样例，不序列化检查器或教师参考图。 */
public record PracticeProblem(Settings settings, List<Sample> samples, int totalCases, int totalWeight,
                              @JsonInclude(JsonInclude.Include.NON_NULL) UUID datasetId)
        implements Serializable {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Settings(String code, String inputFormat, String outputFormat, List<String> hints,
                           String solution, Integer maxSteps, Integer maxModels, Integer maxTools,
                           Integer maxMillis, com.fasterxml.jackson.databind.JsonNode solutionGraph,
                           Integer maxTokens) implements Serializable {
        public Settings(String code, String inputFormat, String outputFormat, List<String> hints, String solution,
                        Integer maxSteps, Integer maxModels, Integer maxTools, Integer maxMillis,
                        com.fasterxml.jackson.databind.JsonNode solutionGraph) {
            this(code, inputFormat, outputFormat, hints, solution, maxSteps, maxModels, maxTools, maxMillis, solutionGraph, null);
        }
        public Settings(String code, String inputFormat, String outputFormat, List<String> hints,
                        String solution, Integer maxSteps, Integer maxModels, Integer maxTools, Integer maxMillis) {
            this(code,inputFormat,outputFormat,hints,solution,maxSteps,maxModels,maxTools,maxMillis,null);
        }
    }

    public record Sample(int index, String name, Map<String, String> inputs, String expected, int weight,
                         String action, Integer exactTools,
                         @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> dialogue) implements Serializable {
        public Sample(int index, String name, Map<String,String> inputs, String expected, int weight, String action,
                      Integer exactTools) {
            this(index,name,inputs,expected,weight,action,exactTools,null);
        }
    }

    public static PracticeProblem from(GenericGradingConfig config) {
        if (!config.enabled() || config.practice() == null) return null;
        var tests = config.cases();
        var samples = IntStream.range(0, tests.size())
                .filter(i -> tests.get(i).sample() != null)
                .mapToObj(i -> {
                    var test = tests.get(i);
                    return new Sample(i, test.name(), test.inputs(), test.sample(), test.points(), test.action(), test.exactTools(),
                            test.dialogue()==null ? null : test.dialogue().stream().map(GenericGradingConfig.Turn::question).toList());
                }).toList();
        return new PracticeProblem(config.practice(), samples, tests.size(),
                tests.stream().mapToInt(GenericGradingConfig.Case::points).sum(), config.datasetId());
    }
}
