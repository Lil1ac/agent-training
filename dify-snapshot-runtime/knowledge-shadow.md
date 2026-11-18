# 知识库索引并行切换

`rebuild_knowledge_shadow.py` 在 Dify API 的 Python 环境执行。将平台归档里每份原件的 SHA-256 按 `{"旧知识库 ID":{"旧文档 ID":"SHA-256"}}` 组织成 JSON，再以 Base64 传入 `AGENT_TRAINING_ARCHIVED_SHA256`。可通过 Base64 编码的 `AGENT_TRAINING_SHADOW_PROFILES` 按旧库 ID 指定 `top_k` 和 `reranker`。脚本核对工作区、原件和分段，建立独立的通义向量集合，并在输出中生成 `KNOWLEDGE_SHADOW_MANIFEST`。脚本适用于已完成索引的私有普通文本库。已完成的候选库可复用。

先用 `verify_knowledge_shadow.py` 和从原文制定的查询用例验证候选库。再在隔离 API 实例只读挂载清单，通过 `AGENT_TRAINING_KNOWLEDGE_ALIAS_FILE` 指定路径，用 `--active` 验证旧知识库 ID、旧重排配置和返回的来源 ID。通过后将相同镜像和清单用于正式 API。

映射在实训图引擎执行知识节点时生效。平台保存的工作流图和 Dify 原库继续使用旧 ID。回退时从 API 配置移除 `AGENT_TRAINING_KNOWLEDGE_ALIAS_FILE` 并重启 API。原索引和候选索引均可继续保留。
