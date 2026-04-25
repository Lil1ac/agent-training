# 论文 Mermaid 图集

本文档按 `docs/thesis/论文正文/` 当前正文中的插图占位重新整理，优先参考 `docs/thesis/iodraw/_legacy-unused/chapter-1-4-thesis-diagrams.drawio` 中的用例图和前四章图稿，并以当前代码结构、路由、Controller、SQL 表和前端组件为准。正式插入 Word 时，正文中保留图题和编号，图片内部不写题注。

## 总表

| 图号 | 图名 | 正文位置 | 来源依据 | 处理方式 |
|---|---|---|---|---|
| 图2-1 | 工作流 DAG 示例图 | 2.1 | legacy 图2-1、Vue Flow 节点代码 | Mermaid |
| 图3-1 | 学生用例图 | 3.5.1 | legacy 图3-1、学生端路由与 Lab API | 重新绘制 |
| 图3-2 | 教师与管理员用例图 | 3.5.2 | legacy 图3-2、教师端路由与管理接口 | 重新绘制 |
| 图3-3 | 系统核心业务流程图 | 3.5.3 | legacy 图3-3、Task/Lab/Execution 服务 | Mermaid |
| 图4-1 | 系统总体架构图 | 4.1.1 | legacy 图4-1、后端架构文档 | Mermaid |
| 图4-2 | 系统模块图 | 4.2.2 | 当前前端、网关、微服务、SDK 与数据层 | 重新绘制 |
| 图4-3 | 数据库 ER 图 | 4.3.1 | 各服务 `schema.sql` | Mermaid ER |
| 图4-4 | 关键运行链路图 | 4.5 | `LabController`、App Pool、Dify SDK、Execution | Mermaid sequence |
| 图5-1 | Sync-Before-Run 运行前同步时序图 | 5.1.3 | `ConsoleDraftSyncService`、`LabWorkflowExecutionService` | Mermaid sequence |
| 图5-2 | App Pool 模块结构图 | 5.2.1 | `WorkflowAppPoolServiceImpl`、Pool Controller、队列通知组件、Redis 组件 | Mermaid |
| 图5-3 | App Pool 原子分配流程图 | 5.2.3 | `WorkflowAppPoolMapper.xml`、运行锁 | Mermaid |
| 图5-4 | App Pool 三源一致性、队列通知与异常补偿关系图 | 5.2.6 / 5.2.7 | 池表、运行登记、运行锁、等待队列、通知补偿、回收调度 | Mermaid |
| 图5-5 | 标准演练步骤校验与状态推进流程图 | 5.3 | Step Protocol、`StandardStepValidatorEngine` | Mermaid |
| 图5-6 | 工作流编辑器模块结构图 | 5.5.1 | `WorkflowWorkbench.vue`、`components/workflow/` | Mermaid |
| 图5-7 | 执行轨迹写入与查询链路图 | 5.6.1 | `ExecutionTraceController`、`ExecutionServiceImpl` | Mermaid |
| 图5-8 | 外部模型能力插件化接入架构图 | 5.7.2 | `muxi` 插件文档、Dify 插件链路、前端工具适配 | Mermaid |
| 图6-1 | 测试环境部署与压测链路图 | 6.1.2 | 第6章测试环境、部署依赖 | Mermaid |
| 图6-2 | 典型页面 Lighthouse 测试结果截图 | 6.3 | 真实 Lighthouse 截图 | 运行截图，不建议 Mermaid 替代 |
| 图6-3 | 高频接口并发测试响应时间对比图 | 6.4.1 | 表6-5 | Mermaid xyChart |
| 图6-4 | 课堂并发运行成功数与失败数趋势图 | 6.4.2 | 表6-6 | Mermaid xyChart |
| 图6-5 | 课堂并发运行首包时间与完成时间趋势图 | 6.4.2 | 表6-6 | Mermaid xyChart |

## 图2-1 工作流 DAG 示例图

```mermaid
flowchart LR
    start["Start<br/>输入变量"]
    rag["Knowledge Retrieval<br/>知识检索"]
    doc["Document Extractor<br/>文件解析"]
    llm["LLM<br/>生成推理"]
    cond{"条件判断<br/>结果是否可用"}
    tool["HTTP Request / Tool<br/>外部工具"]
    answer["Answer<br/>返回答案"]
    endNode["End<br/>结构化输出"]

    start --> rag --> llm --> cond
    start --> doc --> llm
    cond -->|是| answer --> endNode
    cond -->|否| tool --> llm
```

## 图3-1 学生用例图

该图参照 legacy 图3-1，保留论文正文提到的普通工作流、对话工作流、语音、执行轨迹、统计复盘等主用例；细分按钮级操作用 `include` 表示，避免图面过密。

```mermaid
flowchart LR
    student(("学生"))

    subgraph account["账号入口"]
        login["登录系统"]
    end

    subgraph task["任务参与"]
        browse["浏览实训任务"]
        search["搜索筛选任务"]
        detail["查看任务详情"]
        progress["查看当前任务完成情况"]
    end

    subgraph mode["实训模式"]
        standard["参加标准演练"]
        experiment["开展自由实验"]
    end

    subgraph standardOps["标准演练操作"]
        guide["查看步骤引导"]
        validate["校验本步"]
        complete["完成本步"]
        saveProgress["保存演练进度"]
        submit["提交任务"]
        resetProgress["重置进度"]
    end

    subgraph editor["工作流编辑"]
        restore["恢复保存"]
        saveFlow["保存实验工作流"]
        resetTemplate["重置为模板"]
        addNode["添加节点"]
        connect["连接节点"]
        config["配置节点参数"]
    end

    subgraph run["运行工作流"]
        normalRun["运行普通工作流"]
        chatRun["运行对话工作流"]
        runInput["编辑运行输入"]
        upload["上传运行文件"]
        stop["停止运行"]
        sendMsg["发送对话消息"]
        chatReply["查看对话回复"]
        stt["语音转文字"]
        tts["文字转语音"]
    end

    subgraph review["学习复盘"]
        result["查看运行结果"]
        history["查看运行记录"]
        detailRun["查看运行详情"]
        nodeLog["查看节点日志"]
        compare["对比运行记录"]
        refill["回填历史输入"]
        feedback["评价运行结果"]
        badcase["标记失败原因"]
        trend["查看执行趋势"]
        successRate["查看任务成功率"]
        weak["查看薄弱环节"]
        radar["查看能力雷达"]
    end

    student --> login --> browse
    browse -.-> search
    browse -.-> detail
    browse -.-> progress
    browse --> standard
    browse --> experiment

    standard -.-> guide
    standard -.-> saveProgress
    standard -.-> validate
    validate --> complete
    standard -.-> submit
    standard -.-> resetProgress
    standard --> editor
    experiment --> editor

    editor -.-> restore
    editor -.-> saveFlow
    editor -.-> resetTemplate
    editor -.-> addNode
    editor -.-> connect
    editor -.-> config
    editor --> run

    normalRun -.-> runInput
    normalRun -.-> upload
    normalRun -.-> stop
    chatRun -.-> sendMsg
    chatRun -.-> chatReply
    chatRun -.-> stt
    chatRun -.-> tts
    run --> normalRun
    run --> chatRun

    run --> result --> history
    history --> detailRun
    detailRun -.-> nodeLog
    detailRun -.-> compare
    detailRun -.-> refill
    detailRun -.-> feedback
    detailRun -.-> badcase
    history --> trend
    trend -.-> successRate
    trend -.-> weak
    trend -.-> radar
```

## 图3-2 教师与管理员用例图

该图参照 legacy 图3-2，系统管理员对教师工作台查询类能力复用，管理员独有用户、审计和 App Pool 运维能力。

```mermaid
flowchart LR
    teacher(("教师"))
    admin(("系统管理员"))
    admin -.->|"权限扩展"| teacher

    subgraph common["工作台查询能力"]
        login["登录系统"]
        overview["查看工作台概览"]
        stats["查看执行统计"]
        executions["分析执行记录"]
        progress["查看学生进度"]
        resources["查看资源状态"]
    end

    subgraph taskManage["教学任务管理"]
        task["管理实训任务"]
        fromDify["从 Dify 添加任务"]
        base["配置基础信息"]
        templateGraph["配置模板图"]
        protocol["配置标准协议"]
        answer["预览答案图"]
        publish["发布任务"]
        unpublish["取消发布任务"]
        order["调整任务展示顺序"]
    end

    subgraph report["教学分析"]
        detail["查看执行详情"]
        export["导出执行报表"]
    end

    subgraph adminOps["平台治理"]
        users["管理用户角色"]
        audit["查看审计日志"]
        pool["监控 App 池"]
        addSlot["添加池槽位"]
        force["强制释放槽位"]
        removeSlot["删除池槽位"]
        poolAudit["查看池运维审计"]
    end

    teacher --> login --> overview
    teacher --> stats
    teacher --> executions
    teacher --> progress
    teacher --> resources
    teacher --> task

    task -.-> fromDify
    task -.-> base
    task -.-> templateGraph
    task -.-> protocol
    task -.-> answer
    task -.-> publish
    task -.-> unpublish
    task -.-> order

    executions --> detail
    executions --> export

    admin --> users
    admin --> audit
    admin --> pool
    pool -.-> addSlot
    pool -.-> force
    pool -.-> removeSlot
    pool -.-> poolAudit
```

## 图3-3 系统核心业务流程图

```mermaid
flowchart TD
    subgraph teacherLane["教师侧"]
        create["创建任务"]
        config["配置模板图与步骤协议"]
        publish["发布任务"]
    end

    subgraph studentLane["学生侧"]
        choose["选择实训任务"]
        mode{"实训模式"}
        standard["标准演练<br/>步骤编辑与校验"]
        experiment["自由实验<br/>自主编辑运行"]
        save["保存工作流"]
        run["发起运行"]
        review["查看结果并复盘"]
    end

    subgraph systemLane["系统侧"]
        preflight["运行前检查"]
        allocate["分配执行资源"]
        sync["同步运行环境"]
        feedback["返回执行反馈"]
        trace["记录执行轨迹与统计分析"]
    end

    create --> config --> publish --> choose --> mode
    mode -->|standard| standard --> save
    mode -->|experiment| experiment --> save
    save --> run --> preflight --> allocate --> sync --> feedback --> trace --> review
```

## 图4-1 系统总体架构图

```mermaid
flowchart TD
    subgraph ui["用户交互层"]
        studentUi["学生端<br/>任务学习 / 工作流实验 / 结果复盘"]
        teacherUi["教师端<br/>任务配置 / 进度查看 / 数据分析"]
        adminUi["管理端<br/>用户管理 / 资源维护 / 审计查看"]
    end

    gateway["统一接入与权限控制<br/>登录认证 / 访问控制 / 请求转发 / 流式响应"]

    subgraph business["教学业务应用层"]
        task["实训任务管理模块<br/>任务仓库 / 模板图 / 标准步骤协议"]
        lab["工作流实训模块<br/>标准演练 / 自由实验 / 工作流编辑"]
        orchestration["运行编排模块<br/>运行前同步 / App 资源池 / 执行控制"]
        analysis["过程分析模块<br/>执行轨迹 / 节点快照 / 统计复盘"]
        difyAdmin["外部资源管理模块<br/>Dify 应用 / 知识库 / 语音能力"]
        userAudit["用户与审计模块<br/>身份、角色与操作留痕"]
    end

    subgraph runtime["运行支撑层"]
        graphData["工作流图数据管理<br/>graph_data 保存与恢复"]
        step["步骤约束管理<br/>Step Protocol 校验与推进"]
        pool["资源池调度<br/>槽位分配 / 并发互斥 / 超时回收"]
        event["运行态采集<br/>SSE 事件 / 执行日志 / 运行快照"]
    end

    subgraph adapter["平台能力适配层"]
        difySdk["Dify 能力适配<br/>草稿同步 / 工作流运行 / 文件与语音接口"]
        plugin["插件扩展能力<br/>业务工具与模型能力增强"]
    end

    subgraph infra["数据与基础支撑层"]
        pg[("PostgreSQL<br/>用户 / 任务 / 工作流 / 执行轨迹")]
        redis[("Redis<br/>会话 / 锁 / 队列")]
        nacos[("Nacos<br/>服务发现 / 配置管理")]
        dify[("Dify 平台<br/>工作流引擎 / 知识库 / 模型能力")]
    end

    ui --> gateway --> business
    task --> graphData
    lab --> graphData
    lab --> step
    orchestration --> pool
    orchestration --> event
    analysis --> event
    difyAdmin --> difySdk
    runtime --> adapter
    graphData --> pg
    step --> pg
    pool --> pg
    pool --> redis
    event --> pg
    event --> redis
    gateway -.-> nacos
    difySdk --> dify
    plugin --> dify
```

## 图4-2 系统模块图

该图按实际代码组织重画，区分前端页面/组件、Gateway、业务服务、共享模块、SDK 适配层和基础设施。

```mermaid
flowchart TD
    subgraph web["agent-training-web"]
        views["views<br/>TrainingDashboard / WorkflowWorkbench / TaskManage / ExecutionManage / PoolMonitor"]
        components["components<br/>workflow / experiment-analysis / task-manage / execution-trace"]
        apis["api<br/>taskApi / labApi / executionTraceApi / workflowPoolApi / userApi"]
        router["router / layout / stores<br/>角色路由、学生布局、教师布局、Pinia 状态"]
    end

    gateway["service-gateway<br/>统一入口、JWT 鉴权、路由转发、SSE 头处理"]

    subgraph services["agent-training-service"]
        taskSvc["service-task<br/>任务列表、任务管理、Dify App 导入、发布下架、排序"]
        labSvc["service-lab<br/>标准演练、自由实验、工作流保存、运行编排、App Pool、语音代理"]
        execSvc["service-execution<br/>执行轨迹、节点快照、统计聚合、报表导出"]
        userSvc["service-user<br/>登录、SSO 回调、用户角色、操作审计"]
        difySvc["service-dify-admin<br/>Dify 应用管理、API Key、知识库查询"]
    end

    subgraph shared["共享与契约模块"]
        apiModule["agent-training-api<br/>Feign Client / DTO"]
        common["agent-training-common<br/>PageResult、异常、审计注解、通用模型"]
    end

    subgraph sdk["平台适配模块"]
        consoleSdk["Dify Console SDK<br/>App CRUD、Draft 获取/同步、Draft Run、语音"]
        publishedSdk["Dify Published SDK<br/>Workflow Stream、AppInfo、文件上传"]
    end

    subgraph data["数据与外部依赖"]
        pg[("PostgreSQL<br/>schema.sql 持久化表")]
        redis[("Redis<br/>运行锁、运行登记、等待队列、认证缓存")]
        nacos[("Nacos<br/>服务注册发现")]
        dify[("Dify<br/>工作流、知识库、插件、模型能力")]
    end

    views --> components --> apis --> gateway
    router --> views
    gateway --> taskSvc
    gateway --> labSvc
    gateway --> execSvc
    gateway --> userSvc
    gateway --> difySvc
    gateway -.-> nacos

    taskSvc --> apiModule
    labSvc --> apiModule
    execSvc --> apiModule
    userSvc --> apiModule
    difySvc --> apiModule
    services --> common

    taskSvc --> consoleSdk
    labSvc --> consoleSdk
    labSvc --> publishedSdk
    difySvc --> consoleSdk
    difySvc --> publishedSdk

    taskSvc --> pg
    labSvc --> pg
    labSvc --> redis
    execSvc --> pg
    userSvc --> pg
    consoleSdk --> dify
    publishedSdk --> dify
```

## 图4-3 数据库 ER 图

```mermaid
erDiagram
    users ||--o{ audit_log : "operator_id"
    users ||--o{ student_workflow : "user_id"
    users ||--o{ workflow_app_pool : "locked_by_user_id"
    task_repository ||--o{ student_workflow : "task_id"
    task_repository ||--o{ execution_trace : "task_id"
    student_workflow ||--o{ execution_trace : "workflow_id"
    execution_trace ||--o{ execution_snapshot : "execution_trace_id"
    workflow_app_pool ||--o{ workflow_app_pool_audit : "app_id"

    users {
        uuid id PK
        string username
        string role
        string external_id
        jsonb external_info
    }
    task_repository {
        uuid id PK
        string name
        string dify_app_id
        jsonb template_graph
        jsonb standard_step_protocol
        string publish_status
        jsonb test_cases
    }
    student_workflow {
        uuid id PK
        uuid user_id
        uuid task_id
        string mode
        jsonb graph_data
        jsonb completed_steps
        int current_step_index
    }
    workflow_app_pool {
        uuid id PK
        string app_id
        string app_mode
        string status
        uuid locked_by_user_id
        timestamp locked_at
    }
    execution_trace {
        uuid id PK
        uuid user_id
        uuid task_id
        uuid workflow_id
        string execution_mode
        string status
        jsonb parsed_logs
    }
    execution_snapshot {
        uuid id PK
        uuid execution_trace_id
        string node_id
        int node_index
        jsonb snapshot_data
    }
    audit_log {
        bigint id PK
        uuid operator_id
        string action
        string target_id
    }
    workflow_app_pool_audit {
        uuid id PK
        string app_id
        string app_mode
        string action
        string before_status
        string after_status
    }
```

## 图4-4 关键运行链路图

```mermaid
sequenceDiagram
    participant FE as Vue Flow 前端
    participant GW as service-gateway
    participant LAB as service-lab
    participant REDIS as Redis
    participant POOL as App Pool
    participant DIFY as Dify Console
    participant EXEC as service-execution
    participant PG as PostgreSQL

    FE->>GW: 发起运行 / SSE
    GW->>LAB: 鉴权后路由到实训服务
    LAB->>REDIS: 获取用户运行锁
    LAB->>POOL: 租用 App 槽位
    POOL->>PG: 原子分配 workflow_app_pool
    PG-->>POOL: 返回 difyAppId
    LAB->>PG: 保存/读取 student_workflow.graph_data
    LAB->>DIFY: 读取 hash 并同步 Draft
    LAB->>DIFY: 启动 Draft Run
    DIFY-->>LAB: SSE 运行事件
    LAB-->>FE: 流式回传执行反馈
    LAB->>EXEC: 写入轨迹与快照
    EXEC->>PG: 保存 execution_trace / execution_snapshot
    LAB->>POOL: finally 释放槽位
    LAB->>REDIS: 清理锁与运行登记
```

## 图5-1 Sync-Before-Run 运行前同步时序图

```mermaid
sequenceDiagram
    participant FE as 学生端
    participant LAB as Lab 执行服务
    participant PG as PostgreSQL
    participant DRAFT as Dify Draft
    participant RUN as Dify Run
    participant TRACE as 执行轨迹模块

    FE->>LAB: 点击运行
    LAB->>PG: 读取当前 graph_data
    LAB->>DRAFT: 获取 Draft hash
    DRAFT-->>LAB: 返回 hash
    LAB->>LAB: 注入 hash 并生成草稿数据
    LAB->>DRAFT: update-draft 同步当前图
    DRAFT-->>LAB: 同步成功
    LAB->>RUN: 发起 Draft Run
    RUN-->>LAB: SSE 事件流
    LAB-->>FE: 转发运行输出与节点状态
    LAB->>TRACE: 组装执行结果、日志和耗时
    TRACE->>PG: 写入 execution_trace / snapshot
```

## 图5-2 App Pool 模块结构图

```mermaid
flowchart TD
    runReq["学生工作流执行模块<br/>runStream / runChatStream / runBlocking"]

    subgraph poolModule["App Pool 模块"]
        controller["管理接口层<br/>WorkflowAppPoolController"]
        queueController["队列通知接口<br/>WorkflowAppPoolQueueController"]
        service["业务服务层<br/>WorkflowAppPoolServiceImpl"]
        notify["队列通知服务<br/>AppPoolQueueNotifyService"]
        mapper["资源存储层<br/>WorkflowAppPoolMapper<br/>WorkflowAppPoolAuditMapper"]
        state["状态控制层<br/>WorkflowRunLockManager<br/>RunningWorkflowRegistry"]
    end

    redis[("Redis<br/>运行锁 / 运行登记 / 等待队列")]
    pg[("PostgreSQL<br/>workflow_app_pool<br/>workflow_app_pool_audit")]
    dify["Dify App 实例<br/>workflow / advanced-chat"]
    admin["教师/管理员池监控页<br/>PoolMonitorView"]
    fe["前端工作流编辑器<br/>waitForPoolSlot / 自动重试"]

    runReq --> service
    fe --> queueController --> notify
    admin --> controller --> service
    service --> mapper --> pg
    service --> state --> redis
    service --> notify --> redis
    service --> dify
```

## 图5-3 App Pool 原子分配流程图

```mermaid
flowchart TD
    start["接收运行请求"]
    mode["确定 app_mode<br/>workflow / advanced-chat"]
    lock["获取用户运行锁"]
    locked{"锁获取成功?"}
    reject["返回重复运行提示"]
    allocate["按 app_mode 查询 idle 槽位<br/>FOR UPDATE SKIP LOCKED"]
    found{"存在空闲槽位?"}
    busy["更新状态为 busy<br/>写入 locked_by_user_id / locked_at"]
    register["写入 Redis 运行登记"]
    ok["返回 difyAppId"]
    enqueue["写入 Redis 等待队列<br/>返回 app_pool_queued"]
    sseError["SSE event:error<br/>保留 code/message"]
    subscribe["前端订阅队列通知<br/>waitForPoolSlot"]

    start --> mode --> lock --> locked
    locked -->|否| reject
    locked -->|是| allocate --> found
    found -->|是| busy --> register --> ok
    found -->|否| enqueue --> sseError --> subscribe
```

## 图5-4 App Pool 三源一致性、队列通知与异常补偿关系图

```mermaid
flowchart TD
    db[("PostgreSQL<br/>workflow_app_pool<br/>idle / busy")]
    reg[("Redis 运行登记<br/>userId-taskId-appId")]
    lock[("Redis 运行锁<br/>userId mutex")]
    queue[("Redis 等待队列<br/>按 app_mode 排队")]
    pending[("待补发通知<br/>pendingNotificationsByUser")]

    normal["正常结束<br/>release + unregister + unlock"]
    slot["释放槽位后唤醒下一位<br/>slot_available"]
    frontend["前端订阅队列通知<br/>收到后自动重试"]
    stale["异常中断<br/>busy 槽位残留"]
    scan["超时扫描<br/>WorkflowTimeoutScheduler"]
    force["管理员强制释放<br/>forceRelease"]
    compensate["补偿动作<br/>回收槽位 / 清登记 / 清锁 / 写审计"]
    audit[("workflow_app_pool_audit<br/>池运维审计")]

    db -->|"分配成功"| reg
    reg -->|"运行期间"| lock
    queue -->|"池满入队"| frontend
    lock --> normal --> slot
    slot -->|"用户已订阅"| frontend
    slot -->|"用户未订阅"| pending --> frontend
    normal --> db
    db --> stale --> scan --> compensate
    force --> compensate
    compensate --> db
    compensate --> reg
    compensate --> lock
    compensate --> queue
    compensate --> audit
```

## 图5-5 标准演练步骤校验与状态推进流程图

```mermaid
flowchart TD
    enter["进入标准演练"]
    load["加载任务 Step Protocol<br/>读取 student_workflow 进度"]
    edit["按当前步骤编辑工作流"]
    save["保存 graph_data"]
    validate["后端步骤校验"]
    pass{"校验通过?"}
    fail["返回校验失败信息<br/>保持当前步骤"]
    complete["写入 completed_steps<br/>推进 current_step_index"]
    allDone{"步骤全部完成?"}
    preflight["运行前预检<br/>运行锁与资源状态"]
    run["允许发起执行"]

    enter --> load --> edit --> save --> validate --> pass
    pass -->|否| fail --> edit
    pass -->|是| complete --> allDone
    allDone -->|否| edit
    allDone -->|是| preflight --> run
```

## 图5-6 工作流编辑器模块结构图

```mermaid
flowchart LR
    subgraph render["画布渲染层"]
        canvas["WorkflowCanvas<br/>Vue Flow 节点与连线"]
        customNode["CustomNode<br/>统一节点外观"]
        containers["Loop / Iteration 容器节点"]
    end

    subgraph meta["节点元数据层"]
        nodeMeta["workflowNodeMeta.ts"]
        nodeIndex["components/workflow/nodes/index.ts"]
        defaults["各节点 meta.ts / Config.vue"]
    end

    subgraph config["属性配置层"]
        panel["PropertyPanel"]
        vars["VariableSelector"]
        model["ModelSelectAndConfig"]
    end

    subgraph io["图数据与运行交互层"]
        serializer["workflowSerializer.ts"]
        transformer["workflowTransformer.ts"]
        labApi["labApi<br/>保存 / 预检 / 执行"]
        stream["useWorkflowStream / useWorkflowRun"]
    end

    nodeMeta --> nodeIndex --> canvas
    defaults --> panel
    canvas --> customNode
    canvas --> containers
    canvas --> serializer --> labApi
    panel --> serializer
    vars --> panel
    model --> panel
    transformer --> canvas
    labApi --> stream --> canvas
```

## 图5-7 执行轨迹写入与查询链路图

```mermaid
flowchart TD
    runEvent["工作流执行事件<br/>SSE / blocking result"]
    build["轨迹构建<br/>inputs / outputs / parsed_logs / duration"]
    trace[("execution_trace")]
    snapshot[("execution_snapshot")]

    subgraph query["查询聚合层"]
        list["分页查询<br/>/execution-trace/list"]
        detail["记录详情<br/>/execution-trace/{id}"]
        stats["统计聚合<br/>stats / dashboard-stats / by-mode"]
        report["报表导出<br/>teacher/report/export"]
    end

    subgraph ui["前端展示层"]
        student["学生端<br/>ExecutionTrace / MyExecutionStatistics"]
        teacher["教师端<br/>ExecutionManage / ExecutionStatistics / TeacherDashboard"]
    end

    runEvent --> build
    build --> trace
    build --> snapshot
    trace --> list
    trace --> detail
    trace --> stats
    trace --> report
    snapshot --> detail
    list --> student
    detail --> student
    stats --> student
    list --> teacher
    stats --> teacher
    report --> teacher
```

## 图5-8 外部模型能力插件化接入架构图

该图用于论文 5.7，依据 `docs/graduation-thesis-obsidian/沐曦GPU插件开发总结.md` 和 `文生图接入总结.md`；实训系统侧的代码证据包括 `defaultModel.ts`、`components/workflow/tools/muxiImage.ts`、Tool 节点配置与 Dify SDK 调用链路。

```mermaid
flowchart LR
    user["学生工作流 / 对话应用"]
    training["Agent 实训平台<br/>工作流编辑、任务组织、运行观察"]
    dify["Dify 编排层<br/>Workflow / Chatflow / Tool Node"]
    daemon["Plugin Daemon<br/>插件生命周期与请求路由"]

    subgraph plugins["自定义插件"]
        muxi["muxi 模型供应商插件<br/>LLM / Embedding / Rerank / TTS / Speech2Text"]
        imageTool["muxi-image-tool<br/>文生图 Tool"]
    end

    gitee["Gitee AI API<br/>OpenAI 兼容推理接口"]
    gpu["沐曦 GPU 算力<br/>模型推理与多模态能力"]

    user --> training --> dify --> daemon
    daemon --> muxi --> gitee --> gpu
    daemon --> imageTool --> gitee
    gpu --> gitee --> muxi --> daemon --> dify --> training
```

## 图6-1 测试环境部署与压测链路图

```mermaid
flowchart LR
    browser["Microsoft Edge<br/>功能验证 / Lighthouse"]
    jmeter["Apache JMeter<br/>接口并发 / 课堂并发"]
    network["公网带宽<br/>1 Mbps"]

    subgraph server["云服务器 Ubuntu 22.04.5"]
        gateway["service-gateway"]
        services["后端微服务<br/>task / lab / execution / user / dify-admin"]
        web["前端静态资源<br/>Vue 3 / Vite"]
        pg[("PostgreSQL 18")]
        redis[("Redis 8")]
        nacos[("Nacos 2.2")]
    end

    dify["Dify 1.11.2<br/>私有部署工作流平台"]

    browser --> network --> web
    browser --> network --> gateway
    jmeter --> network --> gateway
    gateway --> services
    services --> pg
    services --> redis
    services -.-> nacos
    services --> dify
```

## 图6-2 典型页面 Lighthouse 测试结果截图

该图应使用真实 Lighthouse 截图，不建议用 Mermaid 替代。建议截图来源为登录页、学生任务首页、实训实验页或执行记录页中的一到两张报告截图，插入正文时只保留截图和图题。

## 图6-3 高频接口并发测试响应时间对比图

```mermaid
xychart-beta
    title "主要高频接口平均响应时间对比"
    x-axis ["10并发", "20并发", "50并发"]
    y-axis "平均响应时间(ms)" 0 --> 17000
    line "任务列表" [3040, 6299, 16572]
    line "工作流视图加载" [752, 1520, 4026]
    line "步骤校验" [227, 430, 664]
    line "运行前预检" [194, 388, 853]
    line "执行轨迹列表" [544, 1096, 2917]
```

## 图6-4 课堂并发运行成功数与失败数趋势图

```mermaid
xychart-beta
    title "课堂并发运行成功数与失败数趋势"
    x-axis [10, 20, 30, 40, 50, 60, 70, 80, 90, 100]
    y-axis "数量" 0 --> 100
    line "成功发起运行数" [10, 20, 30, 40, 50, 60, 68, 79, 83, 82]
    line "运行失败数" [0, 0, 0, 0, 0, 0, 2, 1, 7, 18]
```

## 图6-5 课堂并发运行首包时间与完成时间趋势图

```mermaid
xychart-beta
    title "课堂并发运行首包时间与完成时间趋势"
    x-axis [10, 20, 30, 40, 50, 60, 70, 80, 90, 100]
    y-axis "时间(s)" 0 --> 25
    line "平均首包返回时间" [0.320, 1.995, 4.280, 6.337, 7.067, 8.749, 10.007, 11.310, 11.372, 10.373]
    line "平均完成时间" [2.952, 6.924, 10.377, 12.735, 16.542, 17.812, 19.753, 20.723, 22.773, 24.316]
```
