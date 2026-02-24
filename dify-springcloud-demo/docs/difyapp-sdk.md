# Dify 发布态应用（Service API）SDK 使用说明

本文档面向 **发布态应用（service-api）**，鉴权方式为 `Authorization: Bearer {APP_API_KEY}`，与 Console API（cookie/csrf 登录）完全不同。

## 配置说明

SDK 使用的 baseUrl 支持两种写法，都会被自动规范化到 `/v1`：

- `dify.app.base-url=http://localhost`（推荐）
- `dify.app.base-url=http://localhost/v1`

兼容旧配置：如果未配置 `dify.app.base-url`，则会回退使用 `dify.api.base-url`。

## Workflow：执行（blocking）

对应接口：`POST /v1/workflows/run`

```java
import com.dify.infra.app.workflow.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.dto.WorkflowRunResponse;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

public class DemoService {

    @Autowired
    private DifyAppWorkflowClient workflowClient;

    public WorkflowRunResponse runBlocking(String appApiKey) {
        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setInputs(Map.of("query", "你好"));
        request.setResponseMode("blocking");
        request.setUser("abc-123");
        return workflowClient.runWorkflowBlocking(appApiKey, request);
    }
}
```

## Workflow：执行（streaming SSE）

对应接口：`POST /v1/workflows/run`，`Accept: text/event-stream`

```java
import com.dify.infra.app.workflow.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.dto.WorkflowStreamEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.Map;

public class DemoService {

    @Autowired
    private DifyAppWorkflowClient workflowClient;

    public Flux<ServerSentEvent<WorkflowStreamEvent>> runStreaming(String appApiKey) {
        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setInputs(Map.of("query", "你好"));
        request.setResponseMode("streaming");
        request.setUser("abc-123");
        return workflowClient.runWorkflowStream(appApiKey, request);
    }
}
```

## Files：上传文件

对应接口：`POST /v1/files/upload`（multipart/form-data）

```java
import com.dify.infra.app.files.client.DifyAppFilesClient;
import com.dify.infra.app.files.dto.UploadFileResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;

public class DemoService {

    @Autowired
    private DifyAppFilesClient filesClient;

    public UploadFileResponse upload(String appApiKey) {
        return filesClient.uploadFileBlocking(
                appApiKey,
                new FileSystemResource("D:/tmp/a.txt"),
                "abc-123"
        );
    }
}
```

## Workflow：带文件输入变量执行

典型流程：先上传得到 `upload_file_id`，再把文件变量放入 `inputs` 中。

```java
import com.dify.infra.app.files.client.DifyAppFilesClient;
import com.dify.infra.app.files.dto.UploadFileResponse;
import com.dify.infra.app.workflow.client.DifyAppWorkflowClient;
import com.dify.infra.app.workflow.dto.WorkflowInputFile;
import com.dify.infra.app.workflow.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.dto.WorkflowRunResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;

import java.util.List;
import java.util.Map;

public class DemoService {

    @Autowired
    private DifyAppFilesClient filesClient;

    @Autowired
    private DifyAppWorkflowClient workflowClient;

    public WorkflowRunResponse runWithFile(String appApiKey) {
        UploadFileResponse uploaded = filesClient.uploadFileBlocking(
                appApiKey,
                new FileSystemResource("D:/tmp/a.txt"),
                "abc-123"
        );

        WorkflowInputFile fileVar = new WorkflowInputFile();
        fileVar.setType("document");
        fileVar.setTransferMethod("local_file");
        fileVar.setUploadFileId(uploaded.getId());

        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setUser("abc-123");
        request.setResponseMode("blocking");
        request.setInputs(Map.of(
                "orig_mail",
                List.of(fileVar)
        ));

        return workflowClient.runWorkflowBlocking(appApiKey, request);
    }
}
```

## AppInfo：获取应用信息/站点配置/参数表单

- `GET /v1/info`
- `GET /v1/site`
- `GET /v1/parameters`

```java
import com.dify.infra.app.appinfo.client.DifyAppInfoClient;
import org.springframework.beans.factory.annotation.Autowired;

public class DemoService {

    @Autowired
    private DifyAppInfoClient appInfoClient;

    public void loadAppMeta(String appApiKey) {
        appInfoClient.getInfoBlocking(appApiKey);
        appInfoClient.getSiteBlocking(appApiKey);
        appInfoClient.getParametersBlocking(appApiKey);
    }
}
```

## 知识库（Knowledge API）

知识库 API 与 Workflow/Files 使用相同 base URL 与鉴权（`Authorization: Bearer {API_KEY}`）。SDK 按 Dify 官方分类分为五类 Client，也可使用统一门面 `DifyAppKnowledgeClient` 获取各子 Client。**知识库 Client 仅提供阻塞方法**（与 AppInfo、Files 一致）；需响应式时请直接注入对应 Manager（返回 `Mono`）。

### 数据集（Dataset）

对应接口：`GET/POST/PATCH/DELETE /v1/datasets`、`POST /v1/datasets/{dataset_id}/retrieve`。

```java
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.dataset.dto.*;

public class DemoService {

    @Autowired
    private DifyAppDatasetClient datasetClient;

    public DatasetListResponse listDatasets(String apiKey) {
        DatasetListQuery query = new DatasetListQuery();
        query.setPage(1);
        query.setLimit(20);
        return datasetClient.listDatasetsBlocking(apiKey, query);
    }

    public RetrieveResponse retrieve(String apiKey, String datasetId, String queryText) {
        RetrieveRequest request = new RetrieveRequest();
        request.setQuery(queryText);
        return datasetClient.retrieveBlocking(apiKey, datasetId, request);
    }
}
```

### 文档（Document）

对应接口：`POST /v1/datasets/{id}/document/create-by-text`、`create-by-file`，`GET/DELETE /v1/datasets/{id}/documents`，索引进度、批量更新状态等。

```java
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.document.dto.*;
import org.springframework.core.io.Resource;

public class DemoService {

    @Autowired
    private DifyAppDocumentClient documentClient;

    public DocumentCreationResponse createByText(String apiKey, String datasetId, String name, String text) {
        CreateDocumentByTextRequest request = new CreateDocumentByTextRequest();
        request.setName(name);
        request.setText(text);
        return documentClient.createDocumentByTextBlocking(apiKey, datasetId, request);
    }

    public DocumentCreationResponse createByFile(String apiKey, String datasetId, Resource file, CreateDocumentByFileRequest data) {
        return documentClient.createDocumentByFileBlocking(apiKey, datasetId, file, data);
    }
}
```

### 文档块（Segment）

对应接口：`GET/POST /v1/datasets/{id}/documents/{doc_id}/segments`，以及子块（child_chunks）的 CRUD。

```java
import com.dify.infra.app.knowledge.segment.client.DifyAppSegmentClient;
import com.dify.infra.app.knowledge.segment.dto.*;

public class DemoService {

    @Autowired
    private DifyAppSegmentClient segmentClient;

    public SegmentListResponse listSegments(String apiKey, String datasetId, String documentId) {
        return segmentClient.listSegmentsBlocking(apiKey, datasetId, documentId, new SegmentListQuery());
    }

    public SegmentListResponse addSegments(String apiKey, String datasetId, String documentId, CreateSegmentsRequest request) {
        return segmentClient.createSegmentsBlocking(apiKey, datasetId, documentId, request);
    }
}
```

### 模型（Model）

对应接口：`GET /v1/workspaces/current/models/model-types/text-embedding`（可用嵌入模型列表）。

```java
import com.dify.infra.app.knowledge.model.client.DifyAppKnowledgeModelClient;
import com.dify.infra.app.knowledge.model.dto.EmbeddingModelsResponse;

public class DemoService {

    @Autowired
    private DifyAppKnowledgeModelClient modelClient;

    public EmbeddingModelsResponse getEmbeddingModels(String apiKey) {
        return modelClient.getEmbeddingModelsBlocking(apiKey);
    }
}
```

### 元数据和标签（Metadata / Tags）

对应接口：`GET/POST/DELETE /v1/datasets/tags`。

```java
import com.dify.infra.app.knowledge.metadata.client.DifyAppKnowledgeMetadataClient;
import com.dify.infra.app.knowledge.metadata.dto.*;

import java.util.List;

public class DemoService {

    @Autowired
    private DifyAppKnowledgeMetadataClient metadataClient;

    public List<DatasetTag> listTags(String apiKey) {
        return metadataClient.listTagsBlocking(apiKey);
    }

    public DatasetTag createTag(String apiKey, String name) {
        CreateTagRequest request = new CreateTagRequest();
        request.setName(name);
        return metadataClient.createTagBlocking(apiKey, request);
    }
}
```

### 统一门面

若希望单点注入后按需取子 Client，可使用 `DifyAppKnowledgeClient`：

```java
import com.dify.infra.app.knowledge.DifyAppKnowledgeClient;

public class DemoService {

    @Autowired
    private DifyAppKnowledgeClient knowledgeClient;

    public void useDatasets(String apiKey) {
        knowledgeClient.getDatasetClient().listDatasetsBlocking(apiKey, null);
    }

    public void useDocuments(String apiKey, String datasetId) {
        knowledgeClient.getDocumentClient().listDocumentsBlocking(apiKey, datasetId, null);
    }
}
```

## 迁移说明

项目已统一切换到 `com.dify.infra.app.*`（发布态应用 / service-api）接口封装；`com.dify.infra.published.*` 旧包已移除，请直接使用本文档中的新 Client。
