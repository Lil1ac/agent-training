# 中期答辩PPT（Markdown格式）

> 复制以下内容到支持Markdown幻灯片的工具（如 Mume/VSCode Preview Slides、Slidev）
> 或手动导入到 PowerPoint/Keynote

---

# Slide 1：封面

# 基于 Dify 的 Agent 实训平台设计与实现

## 中期答辩

**答辩人**：XXX
**学号**：XXXXXXXXXX
**专业**：计算机科学与技术
**导师**：XXX 教授
**日期**：2026年XX月

---

# Slide 2：目录

## 汇报提纲

1. 研究背景与目标
2. 主要研究内容（做什么）
3. 已完成工作（做到什么程度）
4. 核心创新点
5. 待完成工作
6. 下一步计划

---

# Slide 3：研究背景与目标

## 研究背景

### AI Agent 发展趋势

- 大语言模型（LLM）驱动 Agent 快速发展
- Dify、LangChain 等低代码 Agent 开发平台兴起
- Agent 开发教育需求日益增长

### 构建 Agent 实训平台的核心挑战

| 挑战    | 描述                                  |
| ----- | ----------------------------------- |
| 实时性   | 学生编辑工作流后需立即看到执行效果                   |
| 资源利用率 | 课堂场景 30-50 人同时运行，Dify App 不能按人头固定绑定 |
| 教学可控性 | 需要步骤引导，防止学生跳跃式完成                    |
| 算力扩展  | 国产 GPU 算力接入（TTS/STT/文生图）            |

### 本研究目标

本研究旨在设计并实现一个基于 Dify 的 Agent 实训平台。系统面向学生和教师两类用户：学生可通过可视化画布拖拽 Dify 节点、配置参数、连接边来编辑工作流并保存；支持以标准演练模式按步骤引导完成任务，每步需通过校验才可推进，也支持以自由实验模式无约束地随意编辑和运行；可使用 TTS 语音朗读和 STT 语音输入与 Agent 对话，或通过文生图功能生成图像；运行结束后可查看执行轨迹记录和个人学习统计数据。面向教师，系统提供 App 池监控查看当前 Dify App 分配与负载状态、全班学生执行统计汇总、以及任务发布与学生进度管理功能。

---

# Slide 4：主要研究内容（做什么）

## 10个核心研究点

| #   | 研究内容                   | 分类   |
| --- | ---------------------- | ---- |
| 1   | **Dify API 调用策略分析**    | 平台决策 |
| 2   | **Dify 节点类型分析与设计**     | 平台决策 |
| 3   | **App Pool 资源池化设计**    | 核心创新 |
| 4   | **沐曦 GPU + 文生图外部算力集成** | 核心创新 |
| 5   | **工作流编辑与执行架构**         | 核心决策 |
| 6   | **双模式实训流程设计**          | 业务功能 |
| 7   | **教学任务与步骤校验机制**        | 业务功能 |
| 8   | **微服务拆分与治理架构**         | 基础设施 |
| 9   | **Redis 综合应用**         | 基础设施 |
| 10  | **实时交互 + 系统可观测性**      | 运维保障 |

---

# Slide 5：已完成工作（按服务 + 按功能域）

## 后端 - 按服务模块

| 服务 | 完成的功能 | 状态 |
|------|----------|------|
| **service-lab** | App Pool / 工作流执行（双模式）/ 语音实训 / Sync-Before-Run | ✅ |
| **service-task** | 任务仓库 / Dify App 管理 / 任务发布与查询 | ✅ |
| **service-execution** | 执行轨迹记录（execution_trace）/ 统计聚合 API | ✅ |
| **service-user** | 用户管理 / 角色权限 / 审计日志 | ✅ |
| **service-dify-admin** | Dify Console API 封装（供其他服务调用） | ✅ |
| **service-gateway** | 统一入口 / JWT 鉴权 / SSO / SSE 优化 | ✅ |
| **基础设施** | Nacos 注册发现 / OpenFeign / 公共模块 | ✅ |

## Dify 侧扩展模块

| 模块 | 完成的功能 | 状态 |
|------|----------|------|
| **沐曦 muxi 插件** | Dify 模型供应商插件 / 动态模型发现 / 81个模型 / LLM/TTS/STT/文生图 | ✅ |

**小结**：6 个微服务各司其职，通过 Nacos + OpenFeign 协同，Gateway 统一鉴权入口，service-dify-admin 封装 Dify Console API 供其他服务调用。muxi 插件运行于 Dify 侧，为平台提供沐曦 GPU 算力。

## 前端 - 按学生端 / 教师端

### 学生端 `/learning`

| 页面/组件                | 完成的功能                                                 | 状态  |
| -------------------- | ----------------------------------------------------- | --- |
| **Vue Flow 画布**      | 22种节点 / 元数据驱动 / CustomNode / 增量变更 / 容器嵌套 / 多出口分支      | ✅   |
| **普通工作流编辑**          | Sync-Before-Run / SSOT / Draft Hash                   | ✅   |
| **聊天工作流编辑**          | advanced-chat 池 / 多轮对话                                | ✅   |
| **标准演练（STANDARD）**   | WorkflowWorkbench / 步骤引导 / validate+complete 校验 / 状态机 | ✅   |
| **自由实验（EXPERIMENT）** | 自由编辑 / 一键运行                                           | ✅   |
| **执行记录可视化**          | ExecutionTrace / MyStatistics / ECharts               | ✅   |
| **语音交互**             | useSpeech / webm→WAV 转换 / TTS/STT                     | ✅   |

### 教师端 `/workspace`

| 页面          | 完成的功能                         | 状态  |
| ----------- | ----------------------------- | --- |
| **App 池监控** | PoolMonitor / 负载可视化 / ECharts | ✅   |
| **执行统计**    | ExecutionStatistics / 全班数据聚合  | ✅   |
| **任务管理**    | TaskManage / 学生进度             | ✅   |

**小结**：前端分为学生端与教师端。学生端以 Vue Flow 画布（22种节点）为核心，支持普通工作流与聊天工作流两种模式，STANDARD 与 EXPERIMENT 双实训流程；教师端提供 App 池监控与执行统计。性能优化覆盖路由懒加载、组件按需引入、ECharts 预加载三个层面。

## 论文素材

| 素材                 | 内容                 | 状态  |
| ------------------ | ------------------ | --- |
| M01-M13 模块文档       | 13个技术模块详解          | ✅   |
| App Pool 长文（500+行） | 池化设计 + SQL + 优化    | ✅   |
| 沐曦插件开发文档           | muxi 插件架构 + 动态模型发现 | ✅   |
| 架构文档               | 微服务 + Feign + 网关   | ✅   |
| 运维文档               | 观测 + SOP           | ✅   |

**小结**：论文所需核心素材（M09 App Pool、M10 沐曦插件）已完成500+行详细文档，架构与运维文档支撑第4章系统架构，第5章核心模块素材完整。

---

# Slide 7：核心创新点一：App Pool 资源池化

## 设计起点

> 动态执行工作流 → Console API 方案 → 每学生需独占一个 Dify App

## 问题：固定绑定导致资源浪费

并且按照学生数量线性增长

```
学生A → App_A（长期闲置）
学生B → App_B（长期闲置）
学生N → App_N（固定绑定）
```

## 解决：池化分时复用

```
Pool: [App_1, App_2, App_3]
         ↓
    allocate() → 使用 → release()
```

## 核心指标提升

| 指标 | 优化前 | 优化后 | 提升 |
|------|--------|--------|------|
| DB 往返 | 2次 | 1次 | 50%↓ |
| 附带 COUNT(*) | 4次 | 0次 | 100%↓ |
| 行锁持有 | ms级 | μs级 | 数量级↓ |

---

# Slide 8：核心创新点一续：SKIP LOCKED + 三源一致

## 原子分配 SQL

```sql
UPDATE workflow_app_pool
SET status = 'busy', locked_at = NOW(), locked_by_user_id = #{userId}
WHERE id = (
    SELECT id FROM workflow_app_pool
    WHERE status = 'idle' AND app_mode = #{appMode}
    ORDER BY id LIMIT 1
    FOR UPDATE SKIP LOCKED
)
RETURNING app_id
```

## 三源一致性保障

| 数据源 | 存储 | 作用 |
|--------|------|------|
| PostgreSQL | workflow_app_pool | 槽位 idle/busy 真相 |
| Redis 运行锁 | SETNX + TTL | 用户级互斥 |
| Redis 登记 | Hash | 跨进程可见 |

## 僵死回收策略

- **定时回收**：每分钟扫描超时槽位
- **分配前回收**：无空闲时先回收再重试
- **补偿机制**：reconcileRunningStateForUsers()

---

# Slide 9：核心创新点二：Sync-Before-Run

## 问题：标准发布模式无法实时反映编辑

- Published API：需先发布，无法实时同步学生编辑内容
- 引擎直调：安全隔离问题

## 解决：Console API + Sync-Before-Run

**核心思想**：
- 前端 Vue Flow 为**单一真实数据源（SSOT）**
- 执行前才将本地 JSON 同步到 Dify Draft

**执行流程**：
```
1. 获取当前 Draft Hash
2. 注入 Hash 到本地 graph_data
3. 调用 update-draft 同步到 Dify
4. 调用 run 执行工作流
```

---

# Slide 10：核心创新点三：沐曦 GPU + 文生图外部算力集成

## Dify 插件体系

Dify 通过插件机制对接外部模型推理服务，本系统自研 `muxi` 插件接入沐曦算力

## 调用链路

```
用户 → Dify Web UI → Dify API → muxi 插件 → Gitee AI API → 沐曦 GPU
```

## 核心创新：动态模型发现

| 对比项 | 官方 Gitee AI 插件 | 本沐曦插件 |
|--------|-------------------|-----------|
| 模型来源 | 手动编写 YAML | API 自动获取 + 脚本生成 |
| 模型范围 | 所有算力厂商 | 仅沐曦 GPU（vendor=METAX） |
| 模型数量 | ~40个 | **81个** |
| TTS/STT | ❌ 不支持 | ✅ 完整支持 |
| 可维护性 | 需手动维护 | 运行脚本自动刷新 |

## 支持模型类型

| 类型 | 数量 | 代表模型 |
|------|------|---------|
| LLM | 53 | Qwen3.5-122B-A10B、DeepSeek-R1 |
| Text Embedding | 10 | Qwen3-Embedding-8B、bge-large |
| Rerank | 3 | Qwen3-Reranker 系列 |
| TTS | 11 | CosyVoice2、F5-TTS |
| Speech2Text | 4 | SenseVoiceSmall、whisper-large |
| **文生图** | 沐曦提供 | 图像生成模型 |

---

# Slide 11：核心创新点四：双模式实训

## STANDARD（标准演练）

- 步骤强约束：validate → complete → 下一步
- 后端状态机校验，教学可控
- 适合：正式教学、考核

## EXPERIMENT（自由实验）

- 无步骤约束，自由编辑运行
- App Pool + Sync-Before-Run
- 适合：探索性学习

## 对比

| 维度 | STANDARD | EXPERIMENT |
|------|----------|------------|
| 步骤 | 固定顺序强校验 | 无约束 |
| 校验 | validate + complete | 弱/无 |
| 适用 | 正式教学 | 自由探索 |

---

# Slide 12：待完成工作

## 明确不实现的功能 ❌

> 以下功能在论文中**不实现**，在7.3节简要提及为"未来扩展方向"

| 功能 | 原因 |
|------|------|
| Hook 机制 | 未纳入主路径 |
| 执行快照 | 表存在但未集成 |
| 国际化 | vue-i18n 有预留 |

## 待完成工作

| 工作 | 优先级 | 预计工时 |
|------|--------|----------|
| **E2E 测试** | 高 | 3天 |
| **性能测试数据补充** | 中 | 2天 |
| 截图素材 | 中 | 1天 |
| 答辩演讲稿 | 高 | 1天 |

---

# Slide 13：论文撰写进度

## 各章节状态

| 章节 | 内容 | 状态 | 字数目标 |
|------|------|------|----------|
| 第1章 绪论 | 研究背景、现状、内容 | ⏳ 需撰写 | 2000字 |
| 第2章 相关技术 | Dify/Spring Cloud/Vue | ⏳ 需整合 | 2000字 |
| 第3章 需求分析 | 用例/功能/非功能 | ⏳ 需撰写 | 2000字 |
| 第4章 架构设计 | 总体/服务/数据/接口 | ✅ 素材完整 | 3000字 |
| 第5章 核心模块 | App Pool/双模式/画布 | ✅ 素材完整 | 5000字 |
| 第6章 系统测试 | 功能/性能/E2E | ⏳ 需撰写 | 2000字 |
| 第7章 总结 | 创新点/不足/展望 | ⏳ 需撰写 | 1000字 |

---

# Slide 14：下一步计划

## 下一步计划

- **增加 MCP 支持**：将沐曦 muxi 插件扩展为 MCP（Model Context Protocol）工具，为 Agent 提供更丰富的上下文交互能力
- **E2E 测试**：使用 Playwright 覆盖关键业务流程，包括登录、进入标准演练、编辑工作流、运行执行等核心路径
- **高并发性能测试**：模拟课堂 30-50 人同时运行场景，测试 App Pool 在峰值并发下的分配延迟、排队机制、僵死回收等表现

---

# Slide 15：总结

## 主要创新点

1. **App Pool 资源池化 + Sync-Before-Run 执行策略**
   - 基于 Console API 方案，每学生独占 Dify App，引出 App Pool 池化需求
   - PostgreSQL FOR UPDATE SKIP LOCKED 原子分配，Redis 三源一致性保障
   - 前端 Vue Flow 为单一真实数据源（SSOT），执行前同步草稿即时生效
   - 僵死槽位自动回收 + 排队通知机制

2. **沐曦 GPU + 文生图外部算力集成**
   - Dify muxi 插件（Provider / Model / YAML 三层架构）
   - 动态模型发现脚本（API 自动获取，81个模型）
   - 完整支持 LLM / Embedding / Rerank / TTS / Speech2Text / 文生图

3. **双模式实训设计**
   - STANDARD：Step Protocol + validate/complete 两阶段校验，步骤强约束
   - EXPERIMENT：自由编辑探索，App Pool + Sync-Before-Run 支撑

## 预期成果

- 完整的 Agent 实训教学平台
- 可复用的 Dify 教育集成方案（含国产 GPU 插件）
- 约2万字毕业论文

---

# Slide 16：致谢

## 谢谢聆听

**请各位老师批评指正**
