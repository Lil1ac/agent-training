# M13：知识库（Knowledge Base）核心模块

#Agent实训 #模块详解 #Dify #知识库

---

## 一、设计背景与定位

知识库是 Agent 实训平台的核心教学资源载体，学生在实验或演练中通过 **知识检索节点（Knowledge Retrieval）** 引用知识库内容，模拟 RAG（检索增强生成）场景。

**设计目标：**
- 教师可在平台内创建/绑定 Dify 知识库，维护文档与段落
- 学生工作流可引用知识库进行检索增强
- 知识库操作（Console API）与工作流执行（Published API）**分离**，符合最小权限原则

**仓库路径**：`agent-training-backend/agent-training-infrastructure/agent-training-dify-published-sdk/src/main/java/com/dify/infra/app/knowledge/`

---

## 二、架构分层

```
┌─────────────────────────────────────────────────────────────┐
│                    前端 (agent-training-web)                │
│  knowledgeApi.ts + 知识检索节点Config.vue + useRagStep.ts   │
└───────────────────────────┬─────────────────────────────────┘
                            │ HTTP /api/knowledge/*
┌───────────────────────────▼─────────────────────────────────┐
│              service-dify-admin (端口8088)                   │
│  KnowledgeBaseController → KnowledgeBaseService             │
└───────────────────────────┬─────────────────────────────────┘
                            │
┌───────────────────────────▼─────────────────────────────────┐
│         agent-training-dify-published-sdk                   │
│  DifyAppKnowledgeClient (门面)                              │
│    ├── DifyAppDatasetClient    (数据集)                    │
│    ├── DifyAppDocumentClient   (文档)                      │
│    ├── DifyAppSegmentClient    (段落)                       │
│    ├── DifyAppKnowledgeModelClient                          │
│    └── DifyAppKnowledgeMetadataClient                       │
└───────────────────────────┬─────────────────────────────────┘
                            │ HTTP Bearer Token
┌───────────────────────────▼─────────────────────────────────┐
│                    Dify Console API                         │
│              (knowledge_base / datasets API)               │
└─────────────────────────────────────────────────────────────┘
```

---

## 三、SDK 客户端结构

### 3.1 DifyAppKnowledgeClient（统一门面）

**文件**：`DifyAppKnowledgeClient.java`

```
DifyAppKnowledgeClient (统一门面)
  ├── DifyAppDatasetClient    (数据集 CRUD)
  ├── DifyAppDocumentClient   (文档 CRUD)
  ├── DifyAppSegmentClient    (段落 CRUD)
  ├── DifyAppKnowledgeModelClient   (模型配置)
  └── DifyAppKnowledgeMetadataClient (元数据)
```

### 3.2 数据集（Dataset）客户端

**文件**：`DifyAppDatasetClient.java`

| 阻塞方法 | 功能 |
|----------|------|
| `listDatasetsBlocking` | 获取知识库列表 |
| `createDatasetBlocking` | 创建知识库 |
| `getDatasetBlocking` | 获取知识库详情 |
| `updateDatasetBlocking` | 更新知识库 |
| `deleteDatasetBlocking` | 删除知识库 |
| `retrieveBlocking` | 检索知识库 |

### 3.3 文档（Document）客户端

**文件**：`DifyAppDocumentClient.java`

| 阻塞方法 | 功能 |
|----------|------|
| `createDocumentByTextBlocking` | 从文本创建文档 |
| `createDocumentByFileBlocking` | 从文件创建文档 |
| `listDocumentsBlocking` | 获取文档列表 |
| `getDocumentBlocking` | 获取文档详情 |
| `deleteDocumentBlocking` | 删除文档 |
| `getIndexingStatusBlocking` | 获取索引状态 |

### 3.4 段落（Segment）客户端

**文件**：`DifyAppSegmentClient.java`

| 阻塞方法 | 功能 |
|----------|------|
| `listSegmentsBlocking` | 获取段落列表 |
| `createSegmentsBlocking` | 创建段落 |
| `getSegmentBlocking` | 获取段落详情 |
| `listChildChunksBlocking` | 获取子块列表 |
| `createChildChunkBlocking` | 创建子块 |
| `updateChildChunkBlocking` | 更新子块 |
| `deleteChildChunkBlocking` | 删除子块 |

---

## 四、数据模型

### 4.1 Dataset（知识库）

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | 知识库ID |
| name | String | 名称 |
| description | String | 描述 |
| provider | String | 提供商 |
| permission | String | 权限 |
| dataSourceType | String | 数据源类型 |
| indexingTechnique | String | 索引技术（high_quality/economy） |
| documentCount | Integer | 文档数量 |
| wordCount | Integer | 字数 |
| embeddingModel | String | 嵌入模型 |
| embeddingModelProvider | String | 嵌入模型提供商 |
| createdAt | Long | 创建时间 |
| updatedAt | Long | 更新时间 |

### 4.2 Document（文档）

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | 文档ID |
| position | Integer | 位置 |
| name | String | 名称 |
| dataSourceType | String | 数据源类型 |
| indexingStatus | String | 索引状态 |
| displayStatus | String | 显示状态 |
| wordCount | Integer | 字数 |
| tokens | Integer | Token数 |
| enabled | Boolean | 是否启用 |
| createdAt | Long | 创建时间 |

### 4.3 Segment（段落）

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | 段落ID |
| documentId | String | 所属文档ID |
| content | String | 内容 |
| answer | String | 答案（QA场景） |
| wordCount | Integer | 字数 |
| tokens | Integer | Token数 |
| keywords | List<String> | 关键词 |
| hitCount | Integer | 命中次数 |
| enabled | Boolean | 是否启用 |
| status | String | 状态 |
| createdAt | Long | 创建时间 |

---

## 五、API 接口

### 5.1 后端 Controller

**文件**：`KnowledgeBaseController.java`

| 方法 | 路径 | 功能 |
|------|------|------|
| GET | `/api/knowledge/datasets` | 知识库列表 |
| GET | `/api/knowledge/datasets/{datasetId}` | 知识库详情 |
| GET | `/api/knowledge/datasets/{datasetId}/documents` | 文档列表（只读） |
| GET | `/api/knowledge/datasets/{datasetId}/documents/{documentId}/segments` | 段落列表（只读） |

### 5.2 前端 API

**文件**：`agent-training-web/src/api/knowledgeApi.ts`

```typescript
const knowledgeApi = {
  listDatasets(params?)                    // GET /knowledge/datasets
  getDataset(datasetId)                    // GET /knowledge/datasets/{datasetId}
  listDocuments(datasetId, params?)        // GET /knowledge/datasets/{datasetId}/documents
  listSegments(datasetId, documentId, params?) // GET /knowledge/datasets/{datasetId}/documents/{documentId}/segments
}
```

---

## 六、前端组件

### 6.1 知识检索节点配置

**文件**：`agent-training-web/src/components/workflow/nodes/knowledge-retrieval/`

| 文件 | 功能 |
|------|------|
| `Config.vue` | 知识检索节点配置面板 |
| `meta.ts` | 节点元数据定义（type: 'knowledge-retrieval'） |

**Config.vue 功能：**
- 知识库选择器（多选）
- 查询文本变量选择
- 检索模式切换（单路/多路）
- 多路检索参数：TopK、重排序开关、重排模型
- 单路检索参数：TopK、Score Threshold
- 查看知识库内容弹窗（文档列表、段落预览）

### 6.2 RAG 执行记录处理

**文件**：`agent-training-web/src/composables/useRagStep.ts`

```typescript
isRagStep(step)           // 判断是否为RAG节点
getRagQuery(step)         // 获取检索query
getRagChunks(step)        // 获取检索结果块
getRagResultText(step)    // 获取检索结果文本
formatRagScore(score)     // 格式化相关度分数
```

---

## 七、安全设计

| 项 | 说明 |
|----|------|
| API Key 分离 | 知识库使用 `DIFY_KNOWLEDGE_API_KEY` 环境变量，与任务级 API Key **分离** |
| 权限控制 | 仅教师/管理员角色可访问管理 API |
| 密钥管理 | `DIFY_AUTH_*`、`DIFY_KNOWLEDGE_API_KEY` 来自环境变量，不入库 |
| 不可逆操作 | 批量导入、删除知识库等操作**不可逆**，需要双确认 + 操作人审计 |

---

## 八、与工作流的集成

学生在工作流中通过 **知识检索节点** 引用知识库：

```
知识检索节点配置
    │
    ├── 选择知识库（多选）
    ├── 查询变量
    ├── 检索模式（单路/多路）
    └── 检索参数（TopK、Score Threshold、重排模型等）
```

执行时，工作流通过 Published API 调用 Dify，Dify 在运行时进行知识检索，返回结果给 LLM 生成回答。

---

## 九、故障排查

| 现象 | 可能原因 |
|------|----------|
| 知识库列表为空 | 检查 `DIFY_KNOWLEDGE_API_KEY` 是否配置正确 |
| 文档上传失败 | 检查 Dify 知识库 API 版本兼容性 |
| 检索无结果 | 检查知识库是否已完成索引（indexing_status） |

---

## 十、延伸阅读

- [[M03-infrastructure-Dify双通道SDK]]
- [[M12-dify-admin-Dify管理面]]
- [[M06-task-任务仓库与教学定义]]
- [[M04-gateway-服务网关]]
