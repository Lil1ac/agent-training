# 开发手册 (DEVELOPER_GUIDE.md)

## 1. 新功能添加指南

### 1.1 对接新的 Dify 接口

#### 1.1.1 开发流程

##### Step 1: 确定接口需求
- 明确新接口的功能、参数、返回值
- 参考 Dify 官方 API 文档
- 确定请求方法（GET/POST）和路径

##### Step 2: 在 SDK 中添加 Feign 接口
- **项目内有两套 SDK**，按鉴权方式选择：
  - **Console API（Cookie/CSRF）**：`agent-training-infrastructure/agent-training-dify-console-sdk`
    - 包名：`com.dify.infra.console`
    - Feign 位置：`.../console/api/`（如 `DifyAppFeign.java`、`DifyWorkflowDraftFeign.java`、`DifyWorkflowRunFeign.java`）
  - **发布态 Service API（API Key）**：`agent-training-infrastructure/agent-training-dify-published-sdk`
    - 包名：`com.dify.infra.app`
    - 使用 WebClient，见 `.../app/workflow/client/DifyAppWorkflowClient.java`、`.../app/appinfo/client/DifyAppInfoClient.java` 等
- **示例（Console 新增接口）**：
  ```java
  // 在 DifyAppFeign.java 中添加新接口（路径以 Dify Console 实际为准）
  @PostMapping(value = "/console/api/apps/{appId}/xxx", consumes = MediaType.APPLICATION_JSON_VALUE)
  Map<String, Object> createAppModel(@PathVariable("appId") String appId, @RequestBody Map<String, Object> requestBody);
  ```

##### Step 3: 在 Manager/Client 层添加业务逻辑
- **Console SDK**：`agent-training-dify-console-sdk/.../manager/`（如 `DifyWorkflowManager`）、对外入口为 `DifyAppClient`、`DifyWorkflowClient`
- **Published SDK**：直接使用各 `*Client`（如 `DifyAppWorkflowClient`、`DifyAppInfoClient`），无统一 Facade
- **原则**：业务层只依赖 Client 层，不直接依赖 Feign 或内部 Manager

##### Step 4: 业务层调用
- **Console 能力（应用 CRUD、草稿、Console 执行）**：在 `service-task`、`service-lab` 等中注入 `DifyAppClient`、`DifyWorkflowClient`；自由实验与标准演练均通过 App 池分配实例后同步草稿并执行。
- **发布态执行（独立联调或第三方集成、API Key 调用）**：在 `service-lab` 中可注入 `DifyAppWorkflowClient`、`DifyAppInfoClient`（包 `com.dify.infra.app.*`），与教学主路径（Console 草稿 + App 池）分离。
- **示例**：
  ```java
  // 应用管理（service-task）
  @Autowired
  private DifyAppClient difyAppClient;
  List<DifyApp> list = difyAppClient.getAppList();

  // 发布态运行（独立联调等；教学主路径见 Console 草稿）
  @Autowired
  private DifyAppWorkflowClient difyAppWorkflowClient;
  Flux<ServerSentEvent<WorkflowStreamEvent>> stream = difyAppWorkflowClient.runWorkflowStream(appApiKey, request);
  ```

### 1.2 添加 SSE / 流式接口支持

- **Console 草稿执行**：由 `agent-training-dify-console-sdk` 的 `DifyWorkflowManager` + `DifyWorkflowRunFeign` 处理，返回已解析的结构化结果（或 SSE 由 SDK 内部解析后交给业务层）。
- **发布态流式执行**：使用 `agent-training-dify-published-sdk` 的 `DifyAppWorkflowClient.runWorkflowStream(appApiKey, request)`，返回 `Flux<ServerSentEvent<WorkflowStreamEvent>>`，业务层直接消费流即可。
- **原则**：SSE 解析与鉴权均在 SDK/Client 内完成，业务层不处理原始 SSE 字符串。

## 2. 规范检查点

### 2.1 开发前检查清单

| 检查项 | 规范要求 | 检查状态 |
|--------|----------|----------|
| 包名规范 | 使用反向域名（如 `com.dify.infra`） | □ |
| 类名规范 | 首字母大写驼峰式（如 `DifyClient`） | □ |
| 方法名规范 | 首字母小写驼峰式（如 `getAppList`） | □ |
| 常量命名 | 全大写，下划线分隔（如 `AUTH_EXPIRE_TIME`） | □ |
| 依赖关系 | 业务层依赖 SDK 层，SDK 层不依赖业务层 | □ |
| 唯一入口 | 业务层通过各 SDK 的 Client 调用（如 `DifyAppClient`、`DifyWorkflowClient`、`DifyAppWorkflowClient`），严禁直接依赖 Feign 或 SDK 内部 Manager | □ |
| 认证透明 | 业务代码中严禁出现 Cookie/CSRF（Console）或手写 API Key 注入（Published）；由各 SDK 内部处理 | □ |
| 方法签名 | 业务层方法签名应保持简洁，只包含业务相关参数 | □ |
| 日志记录 | 关键操作必须记录日志，包含必要的上下文信息 | □ |
| 异常处理 | 捕获异常并记录详细信息，向上抛出有意义的异常，不包含敏感信息 | □ |
| 代码注释 | 方法必须添加 Javadoc 注释，说明功能、参数、返回值 | □ |
| 测试覆盖 | 新增功能必须编写单元测试 | □ |

### 2.2 Facade 模式规范

#### 2.2.1 SDK Client 使用规范
- **Console SDK**：通过 `DifyAppClient`、`DifyWorkflowClient` 调用应用管理与草稿/执行，不直接使用 Feign 或 `DifyWorkflowManager`
- **Published SDK**：通过 `DifyAppWorkflowClient`、`DifyAppInfoClient`、`DifyAppFilesClient` 调用发布态 API，鉴权由 SDK 内部完成
- **参数与异常**：Client 方法参数保持简洁，抛出有意义的业务异常，不暴露敏感信息

#### 2.2.2 业务层调用规范
- **不感知认证**：业务代码中不出现 Cookie/CSRF 或 API Key 的拼接逻辑，由各 SDK 自动处理
- **不直接调 Feign**：业务层只依赖 `*Client` 门面，不依赖 `*Feign`、`*Manager`
- **直接调用 Client**：如 `difyAppClient.getAppList()`、`difyWorkflowClient.syncWorkflowDraft()`、`difyAppWorkflowClient.runWorkflowStream()` 等
- **关注业务逻辑**：业务层只关心业务流程与领域模型，不关心 Dify 请求细节

### 2.3 方法签名规范

#### 2.3.1 业务层方法签名
- **参数精简**：只包含业务相关参数，不包含任何认证相关参数
- **返回值明确**：返回值类型明确，避免使用过于复杂的嵌套结构

### 2.4 通用分页返回规范

- **统一类型**：后端所有需要分页返回的列表接口，统一返回 `com.agent.training.common.model.PageResult<T>`
- **字段约定**：
  - `items`：当前页数据列表
  - `total`：总记录数（用于前端分页器展示）
  - `page`：当前页码（从 1 开始）
  - `pageSize`：每页大小
- **示例**：应用列表分页接口 `GET /api/app/app-list-page?page=1&pageSize=10&keyword=xx`
- **命名清晰**：方法名应准确反映其功能，使用动词+名词的形式
- **避免冗余**：避免在方法签名中出现冗余的参数

#### 2.3.2 SDK 层方法签名
- **门面方法**：只暴露必要的门面方法，参数简洁
- **内部方法**：内部实现方法使用 `private` 修饰，对外隐藏
- **异常统一**：统一异常处理，抛出有意义的 `RuntimeException`

### 2.2 依赖管理规范

#### 2.2.1 依赖范围
- **compile**：默认范围，编译、测试、运行都需要
- **test**：只在测试时需要
- **provided**：编译和测试时需要，运行时由容器提供
- **runtime**：测试和运行时需要，编译时不需要

#### 2.2.2 依赖版本管理
- 在父 `pom.xml` 中统一管理依赖版本
- 使用 `<dependencyManagement>` 标签定义版本
- 子模块中直接引用，不指定版本

### 2.3 日志规范

#### 2.3.1 日志级别
- **ERROR**：系统错误、异常信息
- **WARN**：警告信息，可能导致问题的情况
- **INFO**：重要的业务操作、状态变化
- **DEBUG**：调试信息，详细的流程和参数
- **TRACE**：最详细的日志，一般不使用

#### 2.3.2 日志格式
- 包含时间戳、日志级别、类名、方法名、日志内容
- 异常日志必须包含完整的堆栈信息
- 示例：
  ```java
  log.info("获取应用列表成功，共 {} 个应用", appList.size());
  log.error("获取应用列表失败: {}", e.getMessage(), e);
  ```

### 2.4 异常处理规范

#### 2.4.1 异常类型
- **RuntimeException**：运行时异常，不需要显式捕获
- **CheckedException**：检查型异常，必须显式捕获或声明抛出

#### 2.4.2 异常处理原则
- 捕获异常后必须记录详细日志
- 向上抛出的异常必须包含有意义的错误信息
- 避免捕获所有异常（`catch (Exception e)`），尽量捕获具体异常
- 不要在 finally 块中抛出异常

## 3. 开发工具配置

### 3.1 IDE 配置
- **推荐 IDE**：IntelliJ IDEA
- **编码格式**：UTF-8
- **缩进**：4个空格
- **换行符**：LF（Unix格式）
- **自动导入**：启用自动导入功能
- **代码格式化**：使用项目提供的代码风格配置

### 3.2 Maven 配置
- **Maven 版本**：3.6.0+ 
- **镜像配置**：建议配置国内镜像，提高依赖下载速度
- **命令行工具**：熟悉常用 Maven 命令
  - `mvn clean install`：清理并安装所有模块
  - `mvn compile`：编译项目
  - `mvn test`：运行测试
  - `mvn package`：打包项目

## 4. 代码审查规范

### 4.1 审查内容
- **代码质量**：可读性、可维护性、可扩展性
- **功能正确性**：实现是否符合需求
- **性能**：是否存在性能瓶颈
- **安全**：是否存在安全隐患
- **规范符合性**：是否符合开发规范

### 4.2 审查流程
1. 开发者提交代码到 Git 仓库
2. 创建 Pull Request（PR）
3. 至少两名团队成员进行代码审查
4. 审查者提出修改意见
5. 开发者修改代码
6. 审查者确认修改
7. 合并 PR

## 5. 测试规范

### 5.1 单元测试
- **框架**：JUnit 5
- **覆盖率要求**：核心代码覆盖率不低于 80%
- **测试命名**：使用 `should_xxx_when_xxx` 格式
- **示例**：
  ```java
  @Test
  void should_get_app_list_successfully_when_auth_valid() {
      // 测试逻辑
  }
  ```

### 5.2 集成测试
- **框架**：Spring Boot Test
- **测试范围**：模块间的集成、外部系统的集成
- **测试环境**：独立的测试环境，不影响生产环境

### 5.3 自动化测试
- 配置 CI/CD 流水线，自动运行测试
- 测试失败时，流水线自动中断

## 6. 部署规范

### 6.1 环境配置
- **开发环境**：开发者本地环境
- **测试环境**：独立的测试服务器
- **预发布环境**：与生产环境配置一致的环境
- **生产环境**：正式运行的环境

### 6.2 配置管理
- 使用 Spring Boot 的 `application.yml` 或 `application.properties` 管理配置
- 不同环境使用不同的配置文件（如 `application-dev.yml`、`application-prod.yml`）
- 敏感信息（如密码、密钥）使用环境变量或配置中心管理

### 6.3 部署流程
1. 代码合并到主分支
2. CI/CD 流水线自动构建、测试
3. 构建成功后，部署到测试环境
4. 测试通过后，手动部署到预发布环境
5. 预发布环境验证通过后，手动部署到生产环境

## 7. 常见问题及解决方案

### 7.1 认证失败
- **现象**：调用 Dify API 时返回 401 Unauthorized
- **原因**：
  - Redis 中的认证信息过期
  - Dify 平台登录状态失效
  - 认证信息解析错误
- **解决方案**：
  - 检查 Redis 连接是否正常
  - 检查 Dify 平台的登录凭证是否有效
  - 查看日志，确认认证信息的提取和注入是否正确

### 7.2 404 路径错误
- **现象**：调用 Dify API 时返回 404 Not Found
- **原因**：
  - API 路径配置错误
  - 请求方法（GET/POST）错误
  - 路径参数占位符错误
- **解决方案**：
  - 检查 Feign 客户端的 `@RequestMapping` 注解
  - 确认 API 路径与 Dify 官方文档一致
  - 检查路径参数的名称和类型是否正确

### 7.3 400 参数错误
- **现象**：调用 Dify API 时返回 400 Bad Request
- **原因**：
  - 请求参数格式不符合要求
  - 缺少必填参数
  - 参数类型错误
- **解决方案**：
  - 检查请求参数的结构和类型
  - 确认所有必填参数都已提供
  - 参考 Dify 官方文档，确保参数格式正确

## 8. 联系方式

### 8.1 团队联系方式
- **架构师**：负责架构设计和技术决策
- **开发负责人**：负责开发流程和进度管理
- **测试负责人**：负责测试策略和质量保证

### 8.2 技术支持
- 遇到技术问题时，先查看日志和文档
- 无法解决时，联系对应模块的负责人
- 提交问题时，提供详细的错误信息、日志和复现步骤

## 9. 附录

### 9.1 核心类说明

| 类名 | 包名 | 职责 |
|------|------|------|
| DifyAppClient | com.dify.infra.console.client | Console：应用列表/创建/删除、API Key 创建 |
| DifyWorkflowClient | com.dify.infra.console.client | Console：草稿获取/同步、草稿执行（Draft Run） |
| DifyWorkflowManager | com.dify.infra.console.manager | Console：内部封装 Feign 与认证，业务层不直接依赖 |
| DifyAppWorkflowClient | com.dify.infra.app.workflow.client | 发布态：Workflow 运行（blocking/stream）、停止、日志 |
| DifyAppInfoClient | com.dify.infra.app.appinfo.client | 发布态：应用 info/site/parameters |
| DifyAppFilesClient | com.dify.infra.app.files.client | 发布态：文件上传 |
| DifyAppFeign / DifyWorkflowDraftFeign / DifyWorkflowRunFeign | com.dify.infra.console.api | Console Feign，仅 SDK 内部使用 |

### 9.2 核心配置说明

| 配置项 | 说明 | 默认值 |
|--------|------|--------|
| dify.console.* | Console SDK：Dify 控制台地址、登录等（见 agent-training-dify-console-sdk） | - |
| dify.app.base-url | 发布态 API 根地址（如 `http://localhost` 或 `http://localhost/v1`） | - |
| spring.redis.* | Redis（Console 认证缓存等） | host localhost, port 6379 |
| NACOS_SERVER | Nacos 地址，服务发现与配置 | 127.0.0.1:8848 |

### 9.3 依赖关系图

```
agent-training-service (各微服务)
├── service-task、service-lab、service-execution、service-user、service-dify-admin 等
│   └── 依赖 agent-training-api、agent-training-common
│   └── 依赖 agent-training-dify-console-sdk（DifyAppClient, DifyWorkflowClient）；App 池与动态工作流在 service-lab
│   └── service-lab 另依赖 agent-training-dify-published-sdk（DifyAppWorkflowClient, DifyAppInfoClient，用于发布态 API 等）
├── agent-training-infrastructure
│   ├── agent-training-dify-console-sdk（Feign + Redis 认证）
│   └── agent-training-dify-published-sdk（WebClient + API Key）
└── agent-training-common
```
