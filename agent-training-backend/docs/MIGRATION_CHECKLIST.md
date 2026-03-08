# 代码迁移 Checklist（历史文档）

> **说明**：本清单描述的是早期从单体迁移到 `dify-infra-sdk` + `agent-training-main` 的步骤。当前项目已演进为 **agent-training-common / infrastructure（双 SDK）/ api / service（6 个微服务）** 结构，迁移已完成。此处保留仅供历史参考，新同学可结合 [REFACTOR_LOG.md](history/REFACTOR_LOG.md) 与 [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) 了解现有架构。

## 1. 迁移业务代码到 agent-training-main 模块（历史步骤）

### 1.1 Controller 层
- [ ] 将 `src/main/java/com/dify/demo/controller/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/controller/`
  - DifyController.java
  - ExecutionController.java
  - StudentWorkflowController.java
  - TaskController.java
- [ ] 修改每个文件的包名从 `com.dify.demo.controller` 改为 `com.agent.training.controller`

### 1.2 Service 层
- [ ] 将 `src/main/java/com/dify/demo/service/` 目录下的所有接口文件移动到 `agent-training-main/src/main/java/com/agent/training/service/`
  - DifyInternalService.java
  - DifyService.java
  - ExecutionService.java
  - RedisDistributedLockService.java
  - StudentWorkflowService.java
  - TaskService.java
- [ ] 将 `src/main/java/com/dify/demo/service/impl/` 目录下的所有实现文件移动到 `agent-training-main/src/main/java/com/agent/training/service/impl/`
  - ExecutionServiceImpl.java
  - StudentWorkflowServiceImpl.java
  - TaskServiceImpl.java
- [ ] 修改每个文件的包名从 `com.dify.demo.service` 改为 `com.agent.training.service`

### 1.3 Mapper 层
- [ ] 将 `src/main/java/com/dify/demo/mapper/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/mapper/`
  - ExecutionTraceMapper.java
  - StudentWorkflowMapper.java
  - TaskRepositoryMapper.java
- [ ] 修改每个文件的包名从 `com.dify.demo.mapper` 改为 `com.agent.training.mapper`

### 1.4 Entity 层
- [ ] 将 `src/main/java/com/dify/demo/entity/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/entity/`
  - ExecutionTrace.java
  - StudentWorkflow.java
  - TaskRepository.java
- [ ] 修改每个文件的包名从 `com.dify.demo.entity` 改为 `com.agent.training.entity`

### 1.5 Model 层
- [ ] 将 `src/main/java/com/dify/demo/model/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/model/`
  - AgentExecution.java
  - ApiResponse.java
  - AppRequest.java
  - AppResponse.java
  - AuthInfo.java
  - ExecutionStatus.java
- [ ] 修改每个文件的包名从 `com.dify.demo.model` 改为 `com.agent.training.model`

### 1.6 Handler 层
- [ ] 将 `src/main/java/com/dify/demo/handler/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/handler/`
  - JacksonTypeHandler.java
  - UUIDTypeHandler.java
- [ ] 修改每个文件的包名从 `com.dify.demo.handler` 改为 `com.agent.training.handler`

### 1.7 Config 层（非SDK相关）
- [ ] 将 `src/main/java/com/dify/demo/config/` 目录下的所有文件移动到 `agent-training-main/src/main/java/com/agent/training/config/`
  - AuthInfoArgumentResolver.java
  - WebConfig.java
- [ ] 修改每个文件的包名从 `com.dify.demo.config` 改为 `com.agent.training.config`

## 2. 资源文件迁移

### 2.1 配置文件
- [ ] 将 `src/main/resources/application.yml` 移动到 `agent-training-main/src/main/resources/application.yml`
- [ ] 将 `src/main/resources/sql/init.sql` 移动到 `agent-training-main/src/main/resources/sql/init.sql`
- [ ] 将 `src/main/resources/static/test.html` 移动到 `agent-training-main/src/main/resources/static/test.html`

## 3. 删除原有的 src 目录

- [ ] 删除 `src/` 目录

## 4. 修改依赖和引用

### 4.1 修改业务代码中的引用
- [ ] 将业务代码中对 `com.dify.demo.client` 包的引用改为 `com.dify.infra.DifyClient`
- [ ] 移除所有对 `AuthInfo` 对象的直接传递，改为使用 `DifyClient` 封装的方法

### 4.2 更新 Dify 调用方式
- [ ] 将原有的 `DifyClient` 调用替换为新的 `com.dify.infra.DifyClient`
- [ ] 移除所有手动处理认证信息的代码，改为由 SDK 自动处理

## 5. 验证迁移结果

- [ ] 运行 `mvn clean install` 确保项目能正常构建
- [ ] 启动应用，确保能正常运行
- [ ] 测试核心功能，确保业务逻辑正常

## 6. 清理工作

- [ ] 删除不再需要的文件和目录
- [ ] 更新 README.md（如果有）以反映新的项目结构

---

## 注意事项

1. **包名一致性**：确保所有文件的包名与目录结构一致
2. **依赖注入**：确保所有的 `@Autowired` 注入都能正常工作
3. **Feign 客户端**：确保 Feign 客户端的包名被正确扫描
4. **MyBatis 映射**：确保 MyBatis 映射器的包名被正确扫描
5. **配置文件**：确保配置文件中的包扫描路径被正确更新
6. **日志配置**：确保日志配置能正常工作

## 迁移后的项目结构

```
agent-training-backend/
├── dify-infra-sdk/           # Dify SDK 模块
│   ├── src/main/java/com/dify/infra/
│   │   ├── api/              # Feign 接口
│   │   ├── config/           # 配置类
│   │   ├── manager/          # 管理类
│   │   └── DifyClient.java   # SDK 入口
│   └── pom.xml
├── agent-training-main/      # 业务模块
│   ├── src/main/java/com/agent/training/
│   │   ├── controller/       # 控制器
│   │   ├── service/          # 服务接口
│   │   ├── service/impl/     # 服务实现
│   │   ├── mapper/           # MyBatis 映射器
│   │   ├── entity/           # 实体类
│   │   ├── model/            # 数据模型
│   │   ├── handler/          # 类型处理器
│   │   ├── config/           # 配置类
│   │   └── MainApplication.java  # 启动类
│   └── pom.xml
└── pom.xml                   # 父工程
```