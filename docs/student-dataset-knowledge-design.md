# 学生 Dataset 知识库设计

## Dify 源码结论

本平台知识库应贴合 Dify 的 Dataset 模型，而不是重新抽象一套“知识库”。

- Dataset 是容器：Dify `DatasetService.create_empty_dataset` 只创建资料集容器，可带 `indexing_technique`、`embedding_model`、`retrieval_model` 等默认配置。
- 文档上传走 `POST /v1/datasets/{dataset_id}/document/create-by-file`，请求是 `multipart/form-data`：
  - `data`: JSON 字符串字段，不是 `application/json` 子 part。
  - `file`: 二进制文件字段。
- Dify 上传接口会读取 `request.form["data"]`，并自动补默认 `doc_form=text_model`、`doc_language=English`。
- 上传返回 `document + batch`，后续用 `GET /datasets/{dataset_id}/documents/{batch}/indexing-status` 查询索引进度。
- Dify 1.11.2 的上传接口在 `retrieval_model` 为 `null` 时可能触发服务端空指针；平台侧应少传 null，并在需要传 retrieval 配置时传完整对象。
- Dify `DocumentService.save_document_with_dataset_id` 对 `high_quality` 的默认 retrieval 配置是：
  - `search_method=semantic_search`
  - `reranking_enable=false`
  - `reranking_model={reranking_provider_name:"", reranking_model_name:""}`
  - `top_k=4`
  - `score_threshold_enabled=false`

## 平台边界

平台只负责“教学与权限层”，Dify 继续负责“知识库和索引层”。

- 平台记录学生和 Dify Dataset 的归属关系。
- 平台限制学生只能看到自己的 Dataset 和教师共享 Dataset。
- 平台把上传文档的 `document_id`、`batch`、索引状态保存下来，用于轮询和教师回看。
- 知识检索节点仍然只写入 Dify 原生字段 `data.dataset_ids`。
- 不在平台数据库保存分段内容，分段内容按需从 Dify 文档/段落接口读取。

## 后端设计

### 表

`student_dataset`

- `user_id`: 平台用户 ID。
- `dataset_id`: Dify Dataset ID。
- `dataset_name`: 平台展示名。Dify workspace 内名称必须唯一，平台允许不同学生使用相同展示名。
- `source_task_id`: 从某任务入口创建时记录任务 ID，可为空。
- `visibility`: `PRIVATE` 或 `TEACHER_SHARED`。

`student_dataset_document`

- `user_id`: 上传者。
- `dataset_id`: Dify Dataset ID。
- `document_id`: Dify Document ID。
- `batch`: Dify 索引批次 ID。
- `file_name`: 原始文件名。
- `indexing_status`: 最近一次查询到的索引状态。

### 接口

- `GET /api/knowledge/student/datasets?userId=&taskId=`
  - 返回当前学生自己的 Dataset 和教师共享 Dataset。
- `POST /api/knowledge/student/datasets?userId=`
  - 创建 Dify Dataset，并写入 `student_dataset`。
- `POST /api/knowledge/student/datasets/{datasetId}/documents/upload?userId=`
  - 上传文件到 Dify Dataset，并写入 `student_dataset_document`。
- `GET /api/knowledge/student/datasets/{datasetId}/documents/uploads?userId=`
  - 返回平台上传记录。
- `DELETE /api/knowledge/student/datasets/{datasetId}?userId=`
  - 删除学生自己的 PRIVATE Dataset，并清理平台映射和上传记录。
  - 不允许学生删除教师共享 Dataset。
- `DELETE /api/knowledge/student/datasets/{datasetId}/documents/{documentId}?userId=`
  - 删除学生自己 Dataset 下的 Dify 文档，并清理平台上传记录。
- `GET /api/knowledge/student/datasets/{datasetId}/documents/{batch}/indexing-status?userId=`
  - 调 Dify 查询索引状态，并回写本地上传记录。
- Dify 文档列表和段落列表接口保留只读能力，但必须先校验学生是否可读该 Dataset。

### Dify 请求默认值

创建 Dataset：

- `permission=only_me`
- `provider=vendor`
- `indexing_technique=high_quality`
- `retrieval_model` 使用 Dify 源码默认形状。

上传文档：

- `process_rule.mode=automatic`
- `doc_form=text_model`
- `doc_language=Chinese`
- `retrieval_model` 使用 Dify 源码默认形状。
- `data` 作为 multipart 普通字符串字段发送。
- 前端不接触 `DIFY_KNOWLEDGE_API_KEY`。

## 前端设计

知识检索节点属性面板分为：

- 基础：节点名称、输出变量。
- 资料集：选择 Dataset、新建 Dataset、上传文档、查看内容、上传记录和索引状态。
- 逻辑：查询变量、检索模式、TopK、重排、阈值等。

资料集标签页行为：

- 下拉只展示“我的 Dataset + 教师共享 Dataset”。
- 上传文档时选择目标 Dataset，上传成功后自动绑定到当前节点的 `data.dataset_ids`。
- 根据已选 Dataset 拉取平台上传记录。
- 对每条记录按 `batch` 查询 Dify 索引状态。
- 学生可删除自己的 Dataset 或文档；教师共享 Dataset 只读不可删。
- 查看内容读取 Dify 文档和段落，只做只读预览。

## 后续增强

- 任务校验可增加 `DATASET_INDEXED`，要求选中的 Dataset 至少有一个完成索引的文档。
- 教师端可增加 Dataset 共享开关，把某个 `student_dataset.visibility` 改为 `TEACHER_SHARED`。
- 任务可声明建议 Dataset 命名，但 v1 不强制每人每任务一个 Dataset。
