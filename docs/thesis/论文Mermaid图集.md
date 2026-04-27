# 论文 Mermaid 图集

本文档按论文正文中的插图占位整理，优先表达系统结构、业务流程和关键机制。正式插入 Word 时，正文中保留图题和编号，图片内部不写题注。

## 总表

| 图号 | 图名 | 正文位置 | 来源依据 | 处理方式 |
|---|---|---|---|---|
| 图2-1 | 工作流 DAG 示例图 | 2.1 | 工作流基本结构 | Mermaid |
| 图3-1 | 学生用例图 | 3.5.1 | 学生端核心用例 | 重新绘制 |
| 图3-2 | 教师与管理员用例图 | 3.5.2 | 教师端与管理端核心用例 | 重新绘制 |
| 图3-3 | 系统核心业务流程图 | 3.5.3 | 教学实训主流程 | Mermaid |
| 图4-1 | 系统总体架构图 | 4.1.1 | 平台分层架构 | Mermaid |
| 图4-2 | 系统模块图 | 4.2.2 | 前端、网关、业务服务、数据层 | 重新绘制 |
| 图4-3 | 数据库 ER 图 | 4.3.1 | 核心业务实体 | Mermaid ER |
| 图4-4 | 关键运行链路图 | 4.5 | 工作流运行主链路 | Mermaid sequence |
| 图5-1 | Sync-Before-Run 运行前同步时序图 | 5.1.3 | 运行前同步机制 | Mermaid sequence |
| 图5-2 | App Pool 模块结构图 | 5.2.1 | 应用池调度、等待队列、队列通知、Redis 组件 | Mermaid |
| 图5-3 | App Pool 原子分配流程图 | 5.2.3 | 原子分配、运行锁、等待队列 | Mermaid |
| 图5-4 | App Pool 三源一致性、队列通知与异常补偿关系图 | 5.2.6 / 5.2.7 | 池表、运行登记、运行锁、等待队列、通知补偿、回收调度 | Mermaid |
| 图5-5 | 标准演练步骤校验与状态推进流程图 | 5.3 | 步骤协议与进度推进机制 | Mermaid |
| 图5-6 | 工作流编辑器模块结构图 | 5.4.1 | 可视化编辑器分层结构 | Mermaid |
| 图5-7 | 变量上下文分析示意图 | 5.4.3 | BFS 有向图遍历前序节点与变量提取 | Mermaid |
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
        graphData["工作流图数据管理<br/>图结构保存与恢复"]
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

该图从系统职责角度划分前端展示、统一接入、业务服务、平台适配和基础设施，避免展开具体文件与类名。

```mermaid
flowchart TD
    subgraph web["前端应用层"]
        pages["业务页面<br/>学生实训 / 教师管理 / 执行复盘 / 资源监控"]
        components["交互组件<br/>工作流画布 / 任务配置 / 结果分析"]
        client["接口访问层<br/>REST 请求 / SSE 流式连接"]
        state["前端状态与路由<br/>角色路由 / 页面布局 / 本地状态"]
    end

    gateway["统一接入层<br/>鉴权、路由转发与流式响应处理"]

    subgraph services["业务服务层"]
        taskSvc["任务管理服务<br/>任务仓库 / 模板配置 / 发布管理"]
        labSvc["实训服务<br/>双模式实训 / 工作流保存 / 运行编排 / 资源池调度"]
        execSvc["执行记录服务<br/>轨迹存储 / 节点快照 / 统计报表"]
        userSvc["用户服务<br/>登录认证 / 角色权限 / 操作审计"]
        difySvc["外部资源管理服务<br/>Dify 应用 / 知识库 / 能力配置"]
    end

    subgraph shared["公共支撑模块"]
        apiModule["服务契约<br/>跨服务调用与数据对象"]
        common["通用能力<br/>分页、异常、审计和基础模型"]
    end

    subgraph sdk["平台适配层"]
        consoleSdk["Dify 控制台通道<br/>应用管理 / 草稿同步 / 草稿运行"]
        publishedSdk["Dify 服务通道<br/>发布态运行 / 应用信息 / 文件上传"]
    end

    subgraph data["数据与外部依赖"]
        pg[("PostgreSQL<br/>业务数据持久化")]
        redis[("Redis<br/>运行锁、运行登记、等待队列、认证缓存")]
        nacos[("Nacos<br/>服务注册发现")]
        dify[("Dify<br/>工作流、知识库、插件、模型能力")]
    end

    pages --> components --> client --> gateway
    state --> pages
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
    participant FE as 学生端
    participant GW as 统一网关
    participant LAB as 实训服务
    participant REDIS as Redis
    participant POOL as App Pool
    participant DIFY as Dify 平台
    participant EXEC as 执行记录服务
    participant PG as PostgreSQL

    FE->>GW: 发起运行 / SSE
    GW->>LAB: 鉴权后路由到实训服务
    LAB->>REDIS: 获取用户运行锁
    LAB->>POOL: 租用 App 槽位
    POOL->>PG: 原子分配空闲槽位
    PG-->>POOL: 返回可用应用
    LAB->>PG: 读取当前工作流图数据
    LAB->>DIFY: 同步当前草稿
    LAB->>DIFY: 启动草稿运行
    DIFY-->>LAB: SSE 运行事件
    LAB-->>FE: 流式回传执行反馈
    LAB->>EXEC: 写入轨迹与快照
    EXEC->>PG: 保存执行记录
    LAB->>POOL: 释放槽位
    LAB->>REDIS: 清理锁与运行登记
```

## 图5-1 Sync-Before-Run 运行前同步时序图

```mermaid
sequenceDiagram
    participant FE as 学生端
    participant LAB as 实训服务
    participant PG as PostgreSQL
    participant DRAFT as Dify 草稿
    participant RUN as Dify 运行接口
    participant TRACE as 执行轨迹模块

    FE->>LAB: 点击运行
    LAB->>PG: 读取当前工作流图数据
    LAB->>DRAFT: 获取草稿版本标识
    DRAFT-->>LAB: 返回版本标识
    LAB->>LAB: 生成待同步草稿数据
    LAB->>DRAFT: 同步当前工作流图
    DRAFT-->>LAB: 同步成功
    LAB->>RUN: 发起草稿运行
    RUN-->>LAB: SSE 事件流
    LAB-->>FE: 转发运行输出与节点状态
    LAB->>TRACE: 组装执行结果、日志和耗时
    TRACE->>PG: 写入执行记录与节点快照
```

## 图5-2 App Pool 模块结构图

```mermaid
flowchart TD
    runReq["学生工作流执行模块<br/>流式运行 / 阻塞运行"]

    subgraph poolModule["App Pool 模块"]
        controller["管理接口层<br/>槽位维护 / 强制释放 / 监控查询"]
        queueController["队列订阅接口<br/>等待通知 / 释放提醒"]
        service["应用池调度层<br/>申请 / 释放 / 回收 / 通知"]
        waitQueue["等待队列服务<br/>入队 / 出队 / 队列统计"]
        notify["队列通知服务<br/>在线推送 / 离线补发"]
        mapper["资源存储层<br/>池表 / 审计表"]
        state["状态控制层<br/>运行锁 / 运行登记"]
    end

    redis[("Redis<br/>运行锁 / 运行登记 / 等待队列")]
    pg[("PostgreSQL<br/>应用池表 / 池审计表")]
    dify["Dify App 实例<br/>普通工作流 / 对话工作流"]
    admin["教师/管理员池监控页"]
    fe["前端工作流编辑器<br/>订阅通知 / 自动重试"]

    runReq --> service
    fe --> queueController --> notify
    admin --> controller --> service
    service --> mapper --> pg
    service --> state --> redis
    service --> waitQueue --> redis
    service --> notify
    service --> dify
```

## 图5-3 App Pool 原子分配流程图

```mermaid
flowchart TD
    start["接收运行请求"]
    mode["确定应用类型<br/>普通工作流 / 对话工作流"]
    lock["获取用户运行锁"]
    locked{"锁获取成功?"}
    reject["返回重复运行提示"]
    allocate["按应用类型查询空闲槽位<br/>行级锁保证原子分配"]
    found{"存在空闲槽位?"}
    busy["标记槽位为占用<br/>记录占用用户和时间"]
    register["写入 Redis 运行登记"]
    ok["返回可用应用标识"]
    enqueue["写入等待队列<br/>返回排队错误码"]
    sseError["通过 SSE 错误事件<br/>返回排队状态"]
    subscribe["前端订阅队列通知"]
    retry["收到槽位可用通知后<br/>自动重新发起运行"]

    start --> mode --> lock --> locked
    locked -->|否| reject
    locked -->|是| allocate --> found
    found -->|是| busy --> register --> ok
    found -->|否| enqueue --> sseError --> subscribe --> retry --> start
```

## 图5-4 App Pool 三源一致性、队列通知与异常补偿关系图

```mermaid
flowchart TD
    start["开始运行请求"]

    db[("PostgreSQL<br/>workflow_app_pool<br/>idle / busy")]
    reg[("Redis运行登记<br/>用户-任务-应用")]
    lock[("Redis运行锁<br/>用户级互斥")]
    queue[("Redis等待队列<br/>按应用类型排队")]
    pending[("待补发通知缓存<br/>用户未连接时暂存")]
    audit[("池运维审计")]

    allocateFail["分配失败<br/>写入等待队列并返回排队状态"]
    subscribe["前端订阅队列通知"]
    normal["正常结束<br/>释放槽位 / 清登记 / 清锁"]
    poll["释放槽位后<br/>取出下一位等待用户"]
    notify["队列通知服务<br/>推送槽位可用事件"]
    frontend["前端收到槽位可用通知<br/>自动重试运行"]
    stale["异常中断<br/>busy槽位残留"]
    scan["超时扫描<br/>识别异常占用"]
    force["管理员强制释放"]
    compensate["补偿动作<br/>回收槽位 / 清登记 / 清锁 / 写审计"]

    start --> lock
    lock -->|"加锁成功"| db
    db -->|"分配成功"| reg

    db -->|"无空闲槽位"| allocateFail
    allocateFail --> queue
    allocateFail -->|"返回排队状态"| subscribe

    reg -->|"运行完成"| normal
    normal -->|"释放槽位"| db
    normal -->|"取出等待用户"| poll

    queue --> poll
    poll --> notify
    notify -->|"用户已订阅"| frontend
    notify -->|"用户未订阅"| pending
    pending -->|"订阅后补发"| frontend
    frontend -->|"重新发起运行"| lock

    db --> stale
    stale --> scan
    scan --> compensate
    force --> compensate

    compensate --> db
    compensate --> reg
    compensate --> lock
    compensate --> audit
```

## 图5-5 标准演练步骤校验与状态推进流程图

```mermaid
flowchart TD
    enter["进入标准演练"]
    load["加载步骤协议<br/>读取当前学习进度"]
    edit["按当前步骤编辑工作流"]
    save["保存工作流图数据"]
    validate["后端步骤校验"]
    pass{"校验通过?"}
    fail["返回校验失败信息<br/>保持当前步骤"]
    complete["记录已完成步骤<br/>推进当前步骤"]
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
        canvas["工作流画布<br/>节点与连线展示"]
        customNode["统一节点视图<br/>节点外观与交互状态"]
        containers["Loop / Iteration 容器节点"]
    end

    subgraph meta["节点元数据层"]
        nodeMeta["节点类型定义<br/>输入输出与配置项"]
        nodeIndex["节点注册中心<br/>统一管理可用节点"]
        defaults["默认配置<br/>节点初始参数与表单规则"]
    end

    subgraph config["属性配置层"]
        panel["属性面板"]
        vars["变量选择器"]
        model["模型与参数配置"]
    end

    subgraph io["图数据与运行交互层"]
        serializer["图数据序列化<br/>画布状态转工作流结构"]
        transformer["图数据恢复<br/>后端数据转画布状态"]
        labApi["实训接口<br/>保存 / 预检 / 执行"]
        stream["流式运行处理<br/>事件解析与状态更新"]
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

## 图5-7 变量上下文分析示意图

```mermaid
flowchart TB
    Start["学生在属性配置面板中触发变量引用"] --> Input["获取当前节点与工作流图数据"]

    subgraph Editor["工作流编辑器"]
        direction TB
        Canvas["工作流画布<br/>节点 / 连线 / 图数据"]
        Panel["属性配置面板<br/>参数字段配置"]
        Selector["变量选择器<br/>候选变量展示"]
    end

    Input --> Locate["定位当前目标节点"]
    Locate --> Init["初始化遍历<br/>Queue = 直接前驱节点<br/>Visited = 当前节点"]

    subgraph BFS["前序节点遍历分析"]
        direction TB
        Pop["取出队首节点"]
        Check{"是否已访问"}
        Record["记录节点并标记已访问"]
        FindPrev["查找该节点的前驱节点"]
        Enqueue["前驱节点加入队列"]
        EndLoop{"队列是否为空"}
    end

    Init --> Pop
    Pop --> Check
    Check -->|"否"| Record
    Record --> FindPrev
    FindPrev --> Enqueue
    Enqueue --> EndLoop
    Check -->|"是"| EndLoop
    EndLoop -->|"否"| Pop
    EndLoop -->|"是"| Ancestors["得到前序节点集合"]

    subgraph Resolve["变量解析与结果组织"]
        direction TB
        Parse["解析前序节点输出定义"]
        Merge["合并系统变量<br/>输入变量 / 会话变量 / 全局变量"]
        Build["变量去重、分类<br/>构建变量树"]
        Filter["按当前字段类型筛选候选变量"]
    end

    Ancestors --> Parse
    Parse --> Merge
    Merge --> Build
    Build --> Filter
    Filter --> Selector
    Selector -->|"选择变量并回填"| Panel
```

说明：该图展示变量选择器通过 BFS 遍历有向图找到当前节点的全部前序节点，并从前序节点输出中提取可用变量集合，供属性配置面板进行变量引用提示。

## 图5-8 SSE 事件分类表

| 事件类型 | 事件名称 | 说明 | 前端映射 |
|---|---|---|---|
| 生命周期 | `workflow_started` | 工作流开始 | 重置画布状态、显示运行中 |
| 生命周期 | `workflow_finished` | 工作流正常结束 | 显示完成状态、更新轨迹 |
| 生命周期 | `workflow_stopped` | 工作流被停止 | 显示停止状态 |
| 节点事件 | `node_started` | 节点开始执行 | 节点标记 running |
| 节点事件 | `node_finished` | 节点执行成功 | 节点标记 success |
| 节点事件 | `node_failed` | 节点执行失败 | 节点标记 failed、显示错误日志 |
| 文本输出 | `text` | 流式文本分片 | 实时追加到输出区域 |
| 文本输出 | `answer` | 最终答案 | 显示最终结果 |
| 错误事件 | `error` | 执行异常 | 显示错误提示、记录失败状态 |
| 队列通知 | `queue_notified` | 槽位可用通知 | 触发自动重试 |

## 图6-1 典型页面 Lighthouse 测试结果截图

该图应使用真实 Lighthouse 截图，不建议用 Mermaid 替代。建议截图来源为登录页、学生任务首页、实训实验页或执行记录页中的一到两张报告截图，插入正文时只保留截图和图题。

## 图6-2 高频接口并发测试响应时间对比图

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

## 图6-3 课堂并发运行成功数与失败数趋势图

```mermaid
xychart-beta
    title "课堂并发运行成功数与失败数趋势"
    x-axis [10, 20, 30, 40, 50, 60, 70, 80, 90, 100]
    y-axis "数量" 0 --> 100
    line "成功发起运行数" [10, 20, 30, 40, 50, 60, 68, 79, 83, 82]
    line "运行失败数" [0, 0, 0, 0, 0, 0, 2, 1, 7, 18]
```

## 图6-4 课堂并发运行首包时间与完成时间趋势图

```mermaid
xychart-beta
    title "课堂并发运行首包时间与完成时间趋势"
    x-axis [10, 20, 30, 40, 50, 60, 70, 80, 90, 100]
    y-axis "时间(s)" 0 --> 25
    line "平均首包返回时间" [0.320, 1.995, 4.280, 6.337, 7.067, 8.749, 10.007, 11.310, 11.372, 10.373]
    line "平均完成时间" [2.952, 6.924, 10.377, 12.735, 16.542, 17.812, 19.753, 20.723, 22.773, 24.316]
```
