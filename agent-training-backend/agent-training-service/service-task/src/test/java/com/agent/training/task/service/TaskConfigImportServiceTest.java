package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.entity.TaskRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TaskConfigImportServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final TaskService tasks = mock(TaskService.class);
    private final TaskConverter converter = new TaskConverter();
    private final TaskConfigImportService imports = new TaskConfigImportService(mapper, converter, tasks);
    private final UUID teacher = UUID.randomUUID();

    @Test
    void meetingExamplePreviewsAndMapsAllPartsIntoOneDraftWrite() throws Exception {
        ObjectNode example = example();
        var preview = imports.preview(example);
        assertThat(preview.draft()).isEqualTo(example);
        assertThat(preview.warnings()).isEmpty();
        verifyNoInteractions(tasks);

        when(tasks.createTask(any(TaskRepository.class))).thenAnswer(call -> call.getArgument(0));
        var task = imports.create(preview.draft(), teacher);
        var draft = converter.toDTO(task);
        verify(tasks).createTask(any(TaskRepository.class));
        assertThat(task.getRuntimeMonitorTeacherId()).isEqualTo(teacher);
        assertThat(draft.getPublishedVersionId()).isNull();
        assertThat(draft.getWorkflowMode()).isEqualTo("workflow");
        assertThat(mapper.<JsonNode>valueToTree(draft.getTemplateGraph())).isEqualTo(example.path("templateGraph"));
        assertThat(mapper.<JsonNode>valueToTree(draft.getReferenceGraph())).isEqualTo(example.path("answerGraph"));
        assertThat(mapper.<JsonNode>valueToTree(draft.getStandardStepProtocol())).isEqualTo(example.path("standardStepProtocol"));
        assertThat(mapper.<JsonNode>valueToTree(draft.getTestCases())).isEqualTo(example.path("testCases"));
    }

    @Test
    void variableConfigurationCannotPrecedeConnectingTheUpstreamNode() throws Exception {
        ObjectNode draft = example();
        ArrayNode steps = (ArrayNode) draft.at("/standardStepProtocol/steps");
        steps.insert(1, steps.remove(3));
        for (int i = 0; i < steps.size(); i++) ((ObjectNode) steps.get(i)).put("index", i + 1);
        assertThatThrownBy(() -> imports.create(draft, teacher)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("上游节点");
        verifyNoInteractions(tasks);
    }

    @Test
    void studentCannotBeAskedToEditAFieldMissingFromThePropertyPanel() throws Exception {
        ObjectNode draft = example();
        ((ObjectNode) draft.at("/answerGraph/graph/nodes/1/data")).put("desc", "configured");
        ((ObjectNode) draft.at("/standardStepProtocol/steps/4/validators/0")).put("fieldPath", "data.desc");
        assertThatThrownBy(() -> imports.preview(draft)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("学生画布中不可编辑");
    }

    @Test
    void unlinkedTemplateReferenceAndNonexistentSuggestedInputAreRejected() throws Exception {
        ObjectNode draft = example();
        ArrayNode outputs = ((ObjectNode) draft.at("/templateGraph/graph/nodes/1/data")).putArray("outputs");
        outputs.addObject().put("variable", "minutes").putArray("value_selector").add("start").add("topic");
        assertThatThrownBy(() -> imports.preview(draft)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("上游节点");

        ObjectNode badTest = example();
        ((ObjectNode) badTest.at("/testCases/0/question")).put("unknown", "不在开始节点");
        assertThatThrownBy(() -> imports.create(badTest, teacher)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在的开始输入");
        verifyNoInteractions(tasks);
    }

    @Test
    void importRejectsCredentialsResourceReferencesAndServerOwnedFields() throws Exception {
        ObjectNode secret = example();
        ((ObjectNode) secret.at("/templateGraph/graph/nodes/0/data")).put("api_key", "credential");
        assertThatThrownBy(() -> imports.create(secret, teacher)).isInstanceOf(BusinessException.class).hasMessageContaining("凭据");

        ObjectNode resource = example();
        ((ObjectNode) resource.at("/answerGraph/graph/nodes/1/data")).put("dataset_id", "9f7844da-3970-4a51-bf8f-6ff77f677b5e");
        assertThatThrownBy(() -> imports.create(resource, teacher)).isInstanceOf(BusinessException.class).hasMessageContaining("知识库");

        ObjectNode publication = example();
        publication.put("publishStatus", "PUBLISHED");
        assertThatThrownBy(() -> imports.create(publication, teacher)).isInstanceOf(BusinessException.class).hasMessageContaining("publishStatus");
        verifyNoInteractions(tasks);
    }

    @Test
    void referenceModelWithoutConfigurationFailsCompilation() throws Exception {
        ObjectNode draft = example();
        ObjectNode model = (ObjectNode) draft.at("/answerGraph/graph/nodes/1/data");
        model.removeAll().put("type", "llm").putArray("prompt_template")
                .addObject().put("role", "user").put("text", "归纳会议纪要");
        ((ArrayNode) draft.at("/answerGraph/graph/nodes/2/data/outputs/0/value_selector")).set(1, "text");
        ((ObjectNode) draft.path("standardStepProtocol")).putArray("steps");
        assertThatThrownBy(() -> imports.preview(draft)).isInstanceOf(BusinessException.class).hasMessageContaining("模型");
        verifyNoInteractions(tasks);
    }

    @Test
    void portableKnowledgeTaskCanRequireStudentsToChooseADataset() throws Exception {
        ObjectNode draft = example();
        var graph = (ObjectNode) mapper.readTree("""
                {"graph":{"nodes":[{"id":"start","data":{"type":"start","variables":[{"variable":"question","type":"text-input"}]}},
                  {"id":"search","data":{"type":"knowledge-retrieval","dataset_id":"","query_variable_selector":["start","question"],"retrieval":{"top_k":2}}},
                  {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["search","result"]}]}}],
                  "edges":[{"id":"a","source":"start","target":"search"},
                    {"id":"b","source":"search","target":"end"}]}}
                """);
        var protocol = mapper.readTree("""
                {"mode":"STANDARD","version":"v1","steps":[{"stepId":"choose","index":1,"title":"选择知识库",
                  "policy":{"allowEditNodeIds":["search"],"editableFields":{"search":["data.dataset_id"]}},
                  "validators":[{"type":"FIELD_EQUALS","nodeId":"search","nodeType":"knowledge-retrieval",
                    "fieldPath":"data.dataset_id"}]}]}
                """);
        draft.set("templateGraph", graph.deepCopy());
        draft.set("answerGraph", graph);
        draft.set("standardStepProtocol", protocol);
        draft.putArray("testCases");

        var preview = imports.preview(draft);
        assertThat(preview.draft().at("/standardStepProtocol/steps/0/validators/0/equalsTo").isMissingNode()).isTrue();
        assertThat(preview.draft().at("/answerGraph/graph/nodes/1/data/dataset_id").textValue()).isEmpty();

        var explicit = draft.deepCopy();
        ((ObjectNode) explicit.at("/standardStepProtocol/steps/0/validators/0")).put("equalsTo", "9f7844da-3970-4a51-bf8f-6ff77f677b5e");
        assertThatThrownBy(() -> imports.preview(explicit)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("与参考答案不一致");

        ((ObjectNode) draft.at("/standardStepProtocol/steps/0/policy")).remove("editableFields");
        assertThatThrownBy(() -> imports.preview(draft)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("须允许学生编辑字段");
    }

    @Test
    void portableNativeDocumentsRequireLocalSelectionAndNeverExportResourceIdentifiers() throws Exception {
        var draft = example();
        draft.putArray("testCases");
        var graph = mapper.readTree("""
                {"graph":{"nodes":[{"id":"s","data":{"type":"start","variables":[]}},
                 {"id":"read","data":{"type":"document-extractor","dataset_id":"","document_id":""}},
                 {"id":"z","data":{"type":"answer","answer":"{{#read.text#}}"}}],
                 "edges":[{"source":"s","target":"read"},{"source":"read","target":"z"}]}}
                """);
        draft.set("templateGraph", graph.deepCopy());
        draft.set("answerGraph", graph);
        draft.set("standardStepProtocol", mapper.readTree("""
                {"mode":"STANDARD","version":"v1","steps":[{"stepId":"choose","index":1,"title":"选择文档",
                 "policy":{"allowEditNodeIds":["read"],"editableFields":{"read":["data.dataset_id","data.document_id"]}},
                 "validators":[{"type":"FIELD_EQUALS","nodeId":"read","fieldPath":"data.dataset_id"},
                               {"type":"FIELD_EQUALS","nodeId":"read","fieldPath":"data.document_id"}]}]}
                """));
        var preview = imports.preview(draft);
        assertThat(preview.draft().at("/answerGraph/graph/nodes/1/data/dataset_id").asText()).isEmpty();
        assertThat(preview.draft().at("/answerGraph/graph/nodes/1/data/document_id").asText()).isEmpty();
        assertThat(preview.warnings()).anyMatch(text -> text.contains("文档"));
        ((ObjectNode) graph.at("/graph/nodes/1/data")).put("document_id", UUID.randomUUID().toString());
        assertThatThrownBy(() -> imports.preview(draft)).isInstanceOf(BusinessException.class).hasMessageContaining("资源");
        verifyNoInteractions(tasks);
    }

    @Test
    void nativeImportsUseCompilerAndRetainBranchPorts() throws Exception {
        var lesson = example();
        lesson.remove(java.util.List.of("testCases", "standardStepProtocol"));
        var graph = mapper.readTree("""
                {"graph":{"flowVersion":"training.flow/1","nodes":[
                 {"id":"s","data":{"type":"start","variables":[{"variable":"n","type":"number"}]}},
                 {"id":"check","data":{"type":"if-else","cases":[{"case_id":"true","logical_operator":"and","conditions":[
                     {"variable_selector":["s","n"],"comparison_operator":">","value":"0"}]}]}},
                 {"id":"a","data":{"type":"tool","tool":"text.trim","arguments":{"text":" one "}}},
                 {"id":"b","data":{"type":"template-transform","variables":[],"template":"other"}},
                 {"id":"merge","data":{"type":"variable-aggregator","output_type":"string","variables":[["a","text"],["b","output"]]}},
                 {"id":"end","data":{"type":"end","outputs":[{"variable":"result","value_selector":["merge","output"]}]}}],
                "edges":[{"source":"s","target":"check"},{"source":"check","target":"a","port":"true"},
                 {"source":"check","target":"b","port":"false"},{"source":"a","target":"merge"},
                 {"source":"b","target":"merge"},{"source":"merge","target":"end"}]}}
                """);
        lesson.set("answerGraph", graph);
        lesson.set("templateGraph", graph.deepCopy());
        assertThat(imports.preview(lesson).draft().path("answerGraph")).isEqualTo(graph);
        ((ObjectNode) lesson.at("/templateGraph/graph/edges/1")).put("port", "false");
        assertThatThrownBy(() -> imports.preview(lesson)).isInstanceOf(BusinessException.class).hasMessageContaining("模板连线");
        lesson.set("templateGraph", graph.deepCopy());
        ((ObjectNode) graph.at("/graph/nodes/2/data")).put("tool", "text.unknown");
        assertThatThrownBy(() -> imports.preview(lesson)).isInstanceOf(BusinessException.class).hasMessageContaining("工具");
        lesson.put("unrecognized", "unknown");
        assertThatThrownBy(() -> imports.preview(lesson)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(tasks);
    }

    private ObjectNode example() throws Exception {
        return (ObjectNode) new TaskConfigExamples(mapper).meetingNotes();
    }
}
