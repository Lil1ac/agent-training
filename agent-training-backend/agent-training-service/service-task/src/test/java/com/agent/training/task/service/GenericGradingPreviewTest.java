package com.agent.training.task.service;

import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.GenericGradingConfig.CheckType;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class GenericGradingPreviewTest {
    @Test
    void previewsUnsavedCaseAgainstStoredReferenceAndNeverUpdatesDraft() throws Exception {
        var mapper = new ObjectMapper();
        var tasks = mock(TaskRepositoryMapper.class);
        var converter = mock(TaskConverter.class);
        var jdbc = mock(NamedParameterJdbcTemplate.class);
        var knowledge = mock(KnowledgeAccessClient.class);
        var models = mock(PlatformModelClient.class);
        var service = new GenericGradingService(tasks, converter, jdbc, mapper, knowledge, models);
        var taskId = UUID.randomUUID();
        var repository = new TaskRepository();
        var task = new TaskDTO();
        task.setWorkflowMode("workflow");
        task.setStandardStepProtocol(mapper.readValue("""
                {"mode":"STANDARD","steps":[{}]}
                """, new TypeReference<>() {}));
        Map<String, Object> graph = mapper.readValue("""
                {"graph":{"nodes":[
                  {"id":"start","data":{"type":"start","variables":[{"variable":"input","type":"paragraph","required":true}]}},
                  {"id":"end","data":{"type":"end","outputs":[{"variable":"reply","value_selector":["start","input"]}]}}
                ],"edges":[{"id":"edge","source":"start","target":"end"}]}}
                """, new TypeReference<>() {});
        task.setReferenceGraph(graph);
        task.setTemplateGraph(graph);
        when(tasks.selectById(taskId)).thenReturn(repository);
        when(converter.toDTO(repository)).thenReturn(task);
        var testCase = mapper.readTree("""
                {"name":"尚未保存","inputs":{"input":"去服务台"},"checks":[
                  {"id":"contains","label":"办理指引","type":"CONTAINS","output":"reply","expected":"校园服务台"}
                ]}
                """);

        var preview = service.preparePreview(taskId, new GenericGradingPreview.Request(null, null, testCase));
        assertThat(preview.graph()).isEqualTo(graph);
        assertThat(preview.config().cases()).singleElement().satisfies(item -> {
            assertThat(item.name()).isEqualTo("尚未保存");
            assertThat(item.checks()).singleElement().satisfies(check -> {
                assertThat(check.type()).isEqualTo(CheckType.CONTAINS);
                assertThat(check.expected().asText()).isEqualTo("校园服务台");
            });
        });
        verify(tasks).selectById(taskId);
        verifyNoMoreInteractions(tasks);
        verifyNoInteractions(jdbc, knowledge, models);

        var invalidCase = mapper.readTree(testCase.toString().replace("\"reply\"", "\"invented\""));
        assertThatThrownBy(() -> service.preparePreview(taskId, new GenericGradingPreview.Request(null, null, invalidCase)))
                .hasMessageContaining("不存在的输出");
        verifyNoInteractions(jdbc);

        var parallel = mapper.readValue("""
                {"graph":{"nodes":[
                  {"id":"start","data":{"type":"start","variables":[{"variable":"input","type":"paragraph","required":true}]}},
                  {"id":"a","data":{"type":"template-transform","variables":[],"template":"固定"}},
                  {"id":"b","data":{"type":"template-transform","variables":[],"template":"文本"}},
                  {"id":"end","data":{"type":"end","outputs":[{"variable":"reply","value_selector":["b","output"]}]}}
                ],"edges":[{"id":"1","source":"start","target":"a"},{"id":"2","source":"start","target":"b"},
                {"id":"3","source":"a","target":"end"},{"id":"4","source":"b","target":"end"}]}}
                """, new TypeReference<Map<String, Object>>() {});
        task.setReferenceGraph(parallel);
        task.setTemplateGraph(parallel);
        var request = new GenericGradingPreview.Request(null, null, testCase);
        assertThat(service.preparePreview(taskId, request).graph()).isEqualTo(parallel);
        var nativeGraph = mapper.valueToTree(parallel);
        var node = (com.fasterxml.jackson.databind.node.ObjectNode) nativeGraph.at("/graph/nodes/2/data");
        node.removeAll().put("type", "tool").put("tool", "text.trim").putObject("arguments")
                .putObject("text").putArray("ref").add("start").add("input");
        ((com.fasterxml.jackson.databind.node.ArrayNode) nativeGraph.at("/graph/nodes/3/data/outputs/0/value_selector"))
                .set(1, mapper.getNodeFactory().textNode("text"));
        task.setTemplateGraph(mapper.convertValue(nativeGraph, new TypeReference<>() {}));
        task.setReferenceGraph(task.getTemplateGraph());
        assertThat(service.preparePreview(taskId, request).graph()).isEqualTo(task.getTemplateGraph());
        node.removeAll().put("type", "http-request").put("endpoint", "course-info").putObject("arguments");
        task.setReferenceGraph(mapper.convertValue(nativeGraph, new TypeReference<>() {}));
        assertThatThrownBy(() -> service.preparePreview(taskId, request)).hasMessageContaining("HTTP");
    }
}
