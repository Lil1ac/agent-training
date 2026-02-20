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

## 迁移说明

项目已统一切换到 `com.dify.infra.app.*`（发布态应用 / service-api）接口封装；`com.dify.infra.published.*` 旧包已移除，请直接使用本文档中的新 Client。
