# 《面向教学场景的Agent实训平台设计与实现》学术文献引用整理（修订版）

> 筛选规则：以论文技术主线为准，优先保留能够直接支撑 **App Pool 应用池、Sync-Before-Run、双模式实训、SSE 流式执行、JSONB 存储、执行轨迹记录** 的文献。本文献表不再单纯追求“近三年”数量，而是采用“经典基础文献 + 近年综述/应用文献 + 官方技术文档”的组合方式。对于租约机制、工作流模式、数据流编程等基础理论，保留少量 2016 年以前经典文献；与论文主线关联较弱的多智能体协作、助教智能体、业务流程聚类等文献已删除或降级为不建议引用。

## 一、LLM Agent 架构基础

### A. ReAct 范式与 Agent 基础

| 序号  | 论文基本信息                                                                                                                                                               | 核心观点                                                           | 与论文关联说明                                                          | 建议引用章节                    |
| --- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------- | ---------------------------------------------------------------- | ------------------------- |
| A1  | Yao S, Zhao J, Yu D, et al. ReAct: Synergizing Reasoning and Acting in Language Models[C]. ICLR, 2023. arXiv:2210.03629                                              | 提出推理与行动交替的 Agent 执行范式，通过 Thought-Act-Observation 循环增强模型解决任务的能力 | 支撑论文中“Agent 不只是单轮问答，而是包含工具调用、状态观察和流程执行”的背景表述，也可支撑执行轨迹中记录中间过程的必要性 | 第1章研究背景；第2章 Agent 技术基础    |
| A2  | Wei J, Wang X, Schuurmans D, et al. Chain-of-Thought Prompting Elicits Reasoning in Large Language Models[C]. NeurIPS, 2022. arXiv:2201.11903                        | 说明中间推理步骤能够提升大语言模型在复杂任务上的表现                                     | 可用于说明大模型能力从直接生成扩展到可解释推理过程，但与系统实现关联不如 ReAct 强，建议少量引用              | 第1章研究背景；第2章大模型推理基础        |
| A3  | Wang L, Ma C, Feng X, et al. A Survey on Large Language Model Based Autonomous Agents[J]. Frontiers of Computer Science, 2024, 18(6). DOI:10.1007/s11704-024-40231-1 | 系统综述 LLM Agent 的组成、规划、记忆、工具使用和应用场景                             | 作为 Agent 实训平台建设背景的综合性参考，适合放在国内外研究现状中                             | 第1章国内外研究现状；第2章 Agent 技术基础 |

### B. Tool Learning / Tool Use

| 序号  | 论文基本信息                                                                                                                                    | 核心观点                      | 与论文关联说明                                      | 建议引用章节                |
| --- | ----------------------------------------------------------------------------------------------------------------------------------------- | ------------------------- | -------------------------------------------- | --------------------- |
| B1  | Schick T, Dwivedi-Yu J, Dessì R, et al. Toolformer: Language Models Can Teach Themselves to Use Tools[C]. NeurIPS, 2023. arXiv:2302.04761 | 探讨大语言模型使用外部工具的能力          | 支撑 Dify 工作流中知识检索、HTTP 请求、代码执行、外部工具调用等节点的技术背景 | 第2章工具调用；第4章 Dify 能力接入 |
| B2  | Qu C, Zhang B, Wang Z, et al. Tool Learning with Large Language Models: A Survey[R]. arXiv:2405.17935, 2024                               | 对 LLM 工具学习的任务形式、方法和挑战进行综述 | 可作为工具调用方向的综述性引用，不必展开过多                       | 第2章相关技术与理论基础          |

## 二、工作流编排与执行

### D. Workflow Orchestration

| 序号  | 论文基本信息                                                                                                                                                                                                                     | 核心观点                            | 与论文关联说明                                        | 建议引用章节                 |
| --- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------- | ---------------------------------------------- | ---------------------- |
| D1  | Georgakopoulos D, Hornick M, Sheth A. An Overview of Workflow Management: From Process Modeling to Workflow Automation Infrastructure[J]. Distributed and Parallel Databases, 1995, 3(2):119-153. DOI:10.1007/BF01277643   | 经典工作流管理综述，说明工作流从过程建模到自动化执行的基本思想 | 支撑第2章对工作流编排、流程建模和执行基础的说明                       | 第2章工作流编排技术             |
| D2  | van der Aalst W M P, ter Hofstede A H M, Kiepuszewski B, Barros A P. Workflow Patterns[J]. Distributed and Parallel Databases, 2003, 14(1):5-51. DOI:10.1023/A:1022883727209                                               | 总结工作流控制流模式，是工作流系统设计的经典文献        | 支撑工作流节点、边、条件、循环、并行/顺序等结构表达，也能支撑标准演练中的流程校验      | 第2章工作流技术；第5章双模式实训      |
| D3  | Masdari M, ValiKardan S, Shahi Z, Imani Azar S. Towards workflow scheduling in cloud computing: A comprehensive analysis[J]. Journal of Network and Computer Applications, 2016, 66:64-82. DOI:10.1016/j.jnca.2016.01.018. | 分析云环境下工作流调度问题，包括任务依赖、资源约束和调度目标  | 可用于支撑“工作流执行需要考虑节点依赖与执行资源”的论述                   | 第2章工作流调度；第4章执行链路设计     |
| D4  | Bucaioni A, Cicchetti A, Ciccozzi F. Modelling in Low-Code Development: A Multi-Vocal Systematic Review[J]. Software and Systems Modeling, 2022, 21:1959-1981. DOI:10.1007/s10270-021-00964-0                              | 低代码开发依赖模型驱动和可视化建模               | 支撑前端 graph_data 作为工作流结构表达与低代码建模基础              | 第2章低代码与可视化建模；第5章工作流编辑器 |
| D5  | Pinho D, Aguiar A, Amaral V. What About the Usability in Low-Code Platforms? A Systematic Literature Review[J]. Journal of Computer Languages, 2023, 74:101185. DOI:10.1016/j.cola.2022.101185                             | 综述低代码平台的可用性问题                   | 可用于说明通用低代码/工作流平台虽然降低开发门槛，但仍需要针对教学场景补充任务组织和过程引导 | 第1章研究现状；第2章低代码平台       |

### E. Sync-Before-Run 与工作流版本一致性

| 序号  | 论文基本信息                                                                                                                                                                                        | 核心观点                      | 与论文关联说明                                                                    | 建议引用章节                                        |
| --- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------- | -------------------------------------------------------------------------- | --------------------------------------------- |
| E1  | Bucaioni A, Cicchetti A, Ciccozzi F. Modelling in Low-Code Development: A Multi-Vocal Systematic Review[J]. Software and Systems Modeling, 2022, 21:1959-1981. DOI:10.1007/s10270-021-00964-0 | 低代码系统以模型作为应用构建与执行基础       | 可用于说明本文以前端 graph_data / DSL 作为执行前同步依据，即“模型驱动运行”的设计思路                       | 第5章 Sync-Before-Run                           |
| E2  | Dify Documentation. Workflow, Draft and Application API Documentation[EB/OL].                                                                                                                 | 官方文档说明 Dify 工作流、草稿和应用接口能力 | 用于支撑 Dify Console Draft / Published API 的工程接口依据。该类内容建议作为官方文档引用，不作为学术论文核心引用 | 第2章 Dify 平台；第4章 Dify 集成方案；第5章 Sync-Before-Run |

## 三、资源池化与并发控制

### G. 租约、资源池化与异常回收

| 序号  | 论文基本信息                                                                                                                                                                                                                    | 核心观点                       | 与论文关联说明                                                                           | 建议引用章节                         |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------- | --------------------------------------------------------------------------------- | ------------------------------ |
| G1  | Gray C, Cheriton D. Leases: An Efficient Fault-Tolerant Mechanism for Distributed File Cache Consistency[C]. Proceedings of the 12th ACM Symposium on Operating Systems Principles, 1989:202-210. DOI:10.1145/74850.74870 | 提出 Lease 作为一种带时间边界的容错一致性机制 | 强烈建议引用。你的 App Pool 中 `locked_at`、最大租约时长、超时回收、异常释放，本质上就是资源租约思想在 Dify App 槽位上的工程化应用 | 第2章资源池化与并发控制；第5章 App Pool 异常回收 |
| G2  | Trach B, Faqeh R, Oleksenko O, Ozga W, Bhatotia P, Fetzer C. T-Lease: A Trusted Lease Primitive for Distributed Systems[C]. ACM Symposium on Cloud Computing, 2020. DOI:10.1145/3419111.3421273                           | 探讨分布式系统中的可信租约原语            | 可进一步增强 App Pool 租约管理、状态回收和运行态治理的理论支撑                                              | 第5章 App Pool 租约管理与三源补偿         |
| G3  | Misra P A, Radhakrishnan S, Chase J S, et al. Lightweight Inter-transaction Caching with Precise Clocks and Dynamic Self-invalidation[C]. CIDR, 2021.                                                                     | 基于精确时钟和自失效机制处理缓存一致性        | 可作为 Redis 锁 TTL、自失效和运行态过期管理的补充参考，但不建议作为主引用                                        | 第2章缓存状态管理；第5章运行锁               |

### H. PostgreSQL 行级锁与原子分配

| 序号  | 论文/文档基本信息                                                                                              | 核心观点                                             | 与论文关联说明                                                       | 建议引用章节              |
| --- | ------------------------------------------------------------------------------------------------------ | ------------------------------------------------ | ------------------------------------------------------------- | ------------------- |
| H1  | PostgreSQL Global Development Group. PostgreSQL Documentation: SELECT, FOR UPDATE, SKIP LOCKED[EB/OL]. | `FOR UPDATE` 可对选中行加锁，`SKIP LOCKED` 会跳过已被其他事务锁定的行 | 这是 App Pool 原子分配 SQL 的最直接依据，必须引用。用于解释为什么多个学生并发分配时不会重复拿到同一 App | 第5章 App Pool 原子分配机制 |
| H2  | PostgreSQL Global Development Group. PostgreSQL Documentation: UPDATE RETURNING[EB/OL].                | `RETURNING` 可在 UPDATE 后直接返回更新结果                  | 支撑你的单条 SQL “更新槽位状态并返回 app_id”，可减少数据库往返                        | 第5章 App Pool 原子分配机制 |

### I. Redis 分布式锁与运行态管理

| 序号  | 文献/文档基本信息                                                                                                                                        | 核心观点                                                              | 与论文关联说明                                                        | 建议引用章节                           |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------- | -------------------------------------------------------------- | -------------------------------- |
| I1  | Redis Documentation. SET command / Distributed Locks with Redis[EB/OL].                                                                          | Redis `SET key value NX EX` 可用于实现带过期时间的互斥锁，释放时应校验持有者或使用 Lua 保证原子性 | 支撑运行锁 `SETNX + TTL`、Lua 原子释放、同一用户重复运行拦截等设计。属于工程文档，不必强行替换为弱相关论文 | 第2章 Redis 运行态管理；第5章 App Pool 运行锁 |
| I2  | Gray C, Cheriton D. Leases: An Efficient Fault-Tolerant Mechanism for Distributed File Cache Consistency[C]. SOSP, 1989. DOI:10.1145/74850.74870 | Lease 机制强调在时间边界内授予资源使用权                                           | 可与 Redis TTL 锁结合，解释为什么运行锁需要过期兜底和异常清理                           | 第5章 Redis 运行锁与异常补偿               |

## 四、数据存储与 PostgreSQL 高级特性

### K. JSON / JSONB 与半结构化数据存储

| 序号  | 论文/文档基本信息                                                                                                                                                                                                            | 核心观点                                      | 与论文关联说明                                                                                    | 建议引用章节              |
| --- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------- | ------------------------------------------------------------------------------------------ | ------------------- |
| K1  | Piech M, Marcjan R. A New Approach to Storing Dynamic Data in Relational Databases Using JSON[J]. Computer Science, 2018, 19(1):3. DOI:10.7494/csci.2018.19.1.2505.                                                  | 讨论在关系数据库中使用 JSON 存储动态结构数据的方式              | 支撑 `graph_data`、`template_graph`、`standard_step_protocol`、`parsed_logs` 等半结构化字段使用 JSONB 存储 | 第2章数据存储；第4章数据库设计    |
| K2  | Liu Z H, Hammerschmidt B, McMahon D. Native JSON Datatype Support: Maturing SQL and NoSQL Convergence in Oracle Database[J]. Proceedings of the VLDB Endowment, 2020, 13(12):3059-3071. DOI:10.14778/3415478.3415534 | 说明关系数据库原生 JSON 支持体现 SQL 与 NoSQL 能力融合趋势    | 可用于增强“关系数据库 + 半结构化 JSON 数据”方案的理论基础                                                         | 第2章数据存储技术           |
| K3  | PostgreSQL Global Development Group. PostgreSQL Documentation: JSON Types and GIN Indexes[EB/OL].                                                                                                                    | PostgreSQL 支持 `json` / `jsonb` 类型与 GIN 索引 | 直接支撑你的 PostgreSQL JSONB 设计，尤其是工作流 DSL、执行输入输出和节点日志存储                                        | 第4章数据模型设计；第5章执行轨迹存储 |

## 五、实时通信与前端交互

### L. Server-Sent Events 与流式响应

| 序号  | 论文/文档基本信息                                                                                                                                                                                                                                                                                                                                               | 核心观点                                     | 与论文关联说明                          | 建议引用章节                 |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------- | -------------------------------- | ---------------------- |
| L1  | Słodziak W, Nowak Z. Performance Analysis of Web Systems Based on XMLHttpRequest, Server-Sent Events and WebSocket[C]//Information Systems Architecture and Technology: Proceedings of 36th International Conference on Information Systems Architecture and Technology–ISAT 2015–Part II. Cham: Springer, 2016:71-83. DOI:10.1007/978-3-319-28561-0_6. | 对 XHR、SSE 和 WebSocket 等 Web 通信方式进行对比     | 支撑论文中选择 SSE 作为工作流运行结果单向流式推送方案的依据 | 第2章 SSE 流式响应；第5章运行事件返回 |
| L2  | de la Torre L, Chacón J, Chaos D, Dormido S, Sánchez J. Using Server-Sent Events for Event-Based Control in Networked Control Systems[J]. IFAC-PapersOnLine, 2019, 52(9):260-265. DOI:10.1016/j.ifacol.2019.08.218.                                                                                                                                     | 说明 SSE 适合事件驱动的服务端推送场景                    | 支撑 Dify 流式事件解析、节点状态更新和前端实时展示     | 第2章实时通信；第5章 SSE 事件处理   |
| L3  | WHATWG. HTML Living Standard: Server-Sent Events / EventSource[EB/OL].                                                                                                                                                                                                                                                                                  | 定义浏览器 EventSource 和 text/event-stream 机制 | 可作为 SSE 原理和浏览器支持的官方标准引用          | 第2章 SSE 原理             |

### M. 可视化节点编辑器与数据流编程

| 序号  | 论文/文档基本信息                                                                                                                                                                                | 核心观点                           | 与论文关联说明                             | 建议引用章节                  |
| --- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------ | ----------------------------------- | ----------------------- |
| M1  | Hils D D. Visual Languages and Computing Survey: Data Flow Visual Programming Languages[J]. Journal of Visual Languages & Computing, 1992, 3(1):69-101. DOI:10.1016/1045-926X(92)90034-J | 总结数据流可视化编程语言的基本思想              | 支撑工作流画布中“节点表示处理单元、边表示数据流或执行依赖”的理论基础 | 第2章可视化编辑；第5章工作流编辑器      |
| M2  | Johnston W M, Hanna J R P, Millar R J. Advances in Dataflow Programming Languages[J]. ACM Computing Surveys, 2004, 36(1):1-34. DOI:10.1145/1013208.1013209                               | 系统总结数据流编程语言的发展和特征              | 支撑变量上下文、节点输入输出、图结构数据流分析等设计          | 第2章数据流编程；第5章变量选择器与节点数据流 |
| M3  | Vue Flow Documentation. Vue Flow: Highly Customizable Flowchart and Graph Editor[EB/OL].                                                                                                 | Vue Flow 提供节点、边、拖拽、连线、自定义节点等能力 | 作为前端工程实现依据引用即可，不建议作为学术文献主引用         | 第5章工作流编辑器实现             |

## 六、微服务架构与服务治理

### N. 微服务与网关治理

| 序号  | 论文/文档基本信息                                                                                                                                                                            | 核心观点                         | 与论文关联说明                               | 建议引用章节             |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ---------------------------- | ------------------------------------- | ------------------ |
| N1  | Pahl C, Jamshidi P. Microservices: A Systematic Mapping Study[C]. CLOSER, 2016:137-146. DOI:10.5220/0005785501370146                                                                 | 对微服务研究进行系统映射，分析服务拆分、部署和治理等主题 | 支撑系统采用微服务架构进行任务、实训、执行、用户、Dify 管理等模块拆分 | 第2章微服务架构；第4章服务模块设计 |
| N2  | Di Francesco P, Lago P, Malavolta I. Architecting with Microservices: A Systematic Mapping Study[J]. Journal of Systems and Software, 2019, 150:77-97. DOI:10.1016/j.jss.2019.01.001 | 系统分析微服务架构设计实践与研究方向           | 支撑服务边界划分、独立演进和架构设计依据                  | 第2章相关技术；第4章总体架构    |
| N3  | 吴化尧,邓文俊.面向微服务软件开发方法研究进展[J].计算机研究与发展,2020,57(03):525-541.<br>                                                                                                                         | 中文微服务研究综述                    | 适合放入中文研究现状或相关技术基础中，增强中文文献比例           | 第2章微服务架构           |
| N4  | 冯志勇,徐砚伟,薛霄,等.微服务技术发展的现状与展望[J].计算机研究与发展,2020,57(05):1103-1122.                                                                                                                        | 对微服务架构特点、关键问题与发展趋势进行综述       | 可与 N3 二选一，若学校要求中文核心，可保留两篇             | 第2章微服务架构；第4章系统设计   |
| N5  | Jones M, Bradley J, Sakimura N. JSON Web Token (JWT)[S]. RFC 7519, 2015. DOI:10.17487/RFC7519                                                                                        | 定义 JWT 标准                    | 支撑网关统一认证、访问令牌和刷新令牌设计                  | 第4章统一认证与访问控制       |

## 七、执行轨迹、日志记录与审计

### O. Execution Trace / Provenance / 日志

| 序号  | 论文基本信息                                                                                                                                                                                                                                                       | 核心观点                                  | 与论文关联说明                             | 建议引用章节                   |
| --- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------- | ----------------------------------- | ------------------------ |
| O1  | Versluis L, Neacsu A, van Wingerden E, et al. The Workflow Trace Archive: Open-Access Data From Public and Private Computing Infrastructures[J]. IEEE Transactions on Parallel and Distributed Systems, 2020, 31(9):2170-2184. DOI:10.1109/TPDS.2020.2984821 | 建立工作流执行 trace 数据集，用于分析计算基础设施中的工作流运行行为 | 强烈建议引用。支撑执行轨迹作为工作流运行分析、复盘和性能观察的数据基础 | 第2章执行轨迹；第5章执行记录与统计       |
| O2  | Leo S, Crusoe M R, Rodríguez-Navas L, et al. Recording Provenance of Workflow Runs with RO-Crate[J]. PLOS ONE, 2024, 19(9):e0309210. DOI:10.1371/journal.pone.0309210.                                                                                       | 研究如何记录工作流运行 provenance，以支持复现和追踪       | 支撑节点级输入输出、状态、错误、耗时等过程数据记录           | 第5章执行轨迹与教学复盘             |
| O3  | Carata L, Akoush S, Balakrishnan N, et al. A Primer on Provenance[J]. Communications of the ACM, 2014, 57(5):52-60. DOI:10.1145/2596628                                                                                                                      | 介绍 provenance 的概念、价值与系统设计意义           | 可用于解释为什么教学平台不能只保存最终输出，还要保存过程来源和中间状态 | 第2章过程记录技术；第5章执行轨迹        |
| O4  | 廖湘科,李姗姗,董威,等.大规模软件系统日志研究综述[J].软件学报,2016,27(08):1934-1947.DOI:10.13328/j.cnki.jos.004936.<br>                                                                                                                                                                 | 总结软件系统日志在故障诊断、行为分析和运行维护中的作用           | 支撑审计日志、运行日志和执行记录在系统可观测性中的价值         | 第2章日志与审计；第5章执行轨迹；第6章测试分析 |


###
## 八、教育与训练应用

### Q. 教学场景与智能体教育背景

| 序号  | 论文基本信息                                                                                                      | 核心观点              | 与论文关联说明                          | 建议引用章节                  |
| --- | ----------------------------------------------------------------------------------------------------------- | ----------------- | -------------------------------- | ----------------------- |
| Q1  | 郭先会,张梦姣,马军.基于大语言模型的智能体构建综述[J].通信技术,2024,57(09):873-879.<br>                                                 | 中文 LLM Agent 构建综述 | 可用于国内研究现状，说明智能体构建工具和平台化趋势        | 第1章国内外研究现状              |
| Q2  | 周棪忠,罗俊仁,谷学强,等.大语言模型视角下的智能规划方法综述[J].系统仿真学报,2025,37(04):823-844.DOI:10.16182/j.issn1004731x.joss.23-1468.<br> | 综述大语言模型视角下的智能规划方法 | 与标准演练的步骤引导有一定间接关系，但不是核心引用，可视篇幅保留 | 第2章 Agent 规划；第3章双模式实训需求 |

## 九、建议最终参考文献清单

> 本清单按“论文正文最可能用到”的顺序整理，不强制按年份排序。正式提交时可根据学校模板改为 GB/T 7714 顺序编码制。

### 1. Agent 与工具调用

[1] Yao S, Zhao J, Yu D, Du N, Shafran I, Narasimhan K, Cao Y. ReAct: Synergizing Reasoning and Acting in Language Models[C]. International Conference on Learning Representations, 2023. arXiv:2210.03629.

[2] Schick T, Dwivedi-Yu J, Dessì R, et al. Toolformer: Language Models Can Teach Themselves to Use Tools[R]. arXiv:2302.04761, 2023.

[3] Wang L, Ma C, Feng X, et al. A Survey on Large Language Model Based Autonomous Agents[J]. Frontiers of Computer Science, 2024, 18(6):186345. DOI:10.1007/s11704-024-40231-1.

[4] Wei J, Wang X, Schuurmans D, et al. Chain-of-Thought Prompting Elicits Reasoning in Large Language Models[C]. Advances in Neural Information Processing Systems, 2022, 35:24824-24837. DOI:10.52202/068431-1800.

[5] 郭先会, 张梦姣, 马军. 基于大语言模型的智能体构建研究综述[J]. 通信技术, 2024, 57(9):1-12. DOI:10.3969/j.issn.1002-0802.2024.09.001.

### 2. 工作流、低代码与可视化编程

[6] Georgakopoulos D, Hornick M, Sheth A. An Overview of Workflow Management: From Process Modeling to Workflow Automation Infrastructure[J]. Distributed and Parallel Databases, 1995, 3(2):119-153. DOI:10.1007/BF01277643.

[7] van der Aalst W M P, ter Hofstede A H M, Kiepuszewski B, Barros A P. Workflow Patterns[J]. Distributed and Parallel Databases, 2003, 14(1):5-51. DOI:10.1023/A:1022883727209.

[8] Masdari M, ValiKardan S, Shahi Z, Imani Azar S. Towards workflow scheduling in cloud computing: A comprehensive analysis[J]. Journal of Network and Computer Applications, 2016, 66:64-82. DOI:10.1016/j.jnca.2016.01.018

[9] Bucaioni A, Cicchetti A, Ciccozzi F. Modelling in Low-Code Development: A Multi-Vocal Systematic Review[J]. Software and Systems Modeling, 2022, 21:1959-1981. DOI:10.1007/s10270-021-00964-0.

[10] Pinho D, Aguiar A, Amaral V. What About the Usability in Low-Code Platforms? A Systematic Literature Review[J]. Journal of Computer Languages, 2023, 74:101185. DOI:10.1016/j.cola.2022.101185.

[11] Johnston W M, Hanna J R P, Millar R J. Advances in Dataflow Programming Languages[J]. ACM Computing Surveys, 2004, 36(1):1-34. DOI:10.1145/1013208.1013209.

[12] Hils D D. Visual Languages and Computing Survey: Data Flow Visual Programming Languages[J]. Journal of Visual Languages & Computing, 1992, 3(1):69-101. DOI:10.1016/1045-926X(92)90034-J.

### 3. App Pool、租约、并发控制与一致性

[13] Gray C, Cheriton D. Leases: An Efficient Fault-Tolerant Mechanism for Distributed File Cache Consistency[C]. Proceedings of the 12th ACM Symposium on Operating Systems Principles, 1989:202-210. DOI:10.1145/74850.74870.

[14] Trach B, Faqeh R, Oleksenko O, Ozga W, Bhatotia P, Fetzer C. T-Lease: A Trusted Lease Primitive for Distributed Systems[C]. Proceedings of the 11th ACM Symposium on Cloud Computing, 2020:387-402. DOI:10.1145/3419111.3421273.

[15] 田俊峰, 王彦骉, 何欣枫, 等. 数据因果一致性研究综述[J]. 通信学报, 2020, 41(3):154-167. DOI:10.11959/j.issn.1000-436x.2020055.

[16] PostgreSQL Global Development Group. PostgreSQL Documentation: SELECT, FOR UPDATE and SKIP LOCKED[EB/OL].

[17] Redis Documentation. SET command / Distributed locks with Redis[EB/OL].

### 4. 微服务架构、网关与认证

[18] Pahl C, Jamshidi P. Microservices: A Systematic Mapping Study[C]. Proceedings of the 6th International Conference on Cloud Computing and Services Science, 2016:137-146. DOI:10.5220/0005785501370146.

[19] Di Francesco P, Lago P, Malavolta I. Architecting with Microservices: A Systematic Mapping Study[J]. Journal of Systems and Software, 2019, 150:77-97. DOI:10.1016/j.jss.2019.01.001.

[20] 吴化尧, 邓文俊. 面向微服务软件开发方法研究进展[J]. 计算机研究与发展, 2020, 57(3):525-541. DOI:10.7544/issn1000-1239.2020.20190624.

[21] Jones M, Bradley J, Sakimura N. JSON Web Token (JWT)[S]. RFC 7519, 2015. DOI:10.17487/RFC7519.

[22] Spring Cloud Gateway Documentation[EB/OL].

[23] Nacos Documentation[EB/OL].

### 5. SSE 实时通信

[24] Słodziak W, Nowak Z. Performance Analysis of Web Systems Based on XMLHttpRequest, Server-Sent Events and WebSocket[C]//Information Systems Architecture and Technology: Proceedings of 36th International Conference on Information Systems Architecture and Technology–ISAT 2015–Part II. Cham: Springer, 2016:71-83. DOI:10.1007/978-3-319-28561-0_6.

[25] de la Torre L, Chacón J, Chaos D, Dormido S, Sánchez J. Using Server-Sent Events for Event-Based Control in Networked Control Systems[J]. IFAC-PapersOnLine, 2019, 52(9):260-265. DOI:10.1016/j.ifacol.2019.08.218.

[26] WHATWG. HTML Living Standard: Server-sent events[EB/OL].

### 6. JSONB、执行轨迹、日志与审计

[27] Piech M, Marcjan R. A New Approach to Storing Dynamic Data in Relational Databases Using JSON[J]. Computer Science, 2018, 19(1):3. DOI:10.7494/csci.2018.19.1.2505.

[28] PostgreSQL Global Development Group. PostgreSQL Documentation: JSON Types and jsonb Indexing[EB/OL].

[29] Versluis L, Mathá R, Talluri S, et al. The Workflow Trace Archive: Open-Access Data From Public and Private Computing Infrastructures[J]. IEEE Transactions on Parallel and Distributed Systems, 2020, 31(9):2170-2184. DOI:10.1109/TPDS.2020.2984821.

[30] Leo S, Crusoe M R, Rodríguez-Navas L, et al. Recording Provenance of Workflow Runs with RO-Crate[J]. PLOS ONE, 2024, 19(9):e0309210. DOI:10.1371/journal.pone.0309210.

[31] Carata L, Akoush S, Balakrishnan N, et al. A Primer on Provenance[J]. Communications of the ACM, 2014, 57(5):52-60. DOI:10.1145/2596628.

[32] 廖湘科, 李姗姗, 董威, 贾周阳, 刘晓东, 周书林. 大规模软件系统日志研究综述[J]. 软件学报, 2016, 27(8):1934-1947. DOI:10.13328/j.cnki.jos.004936.

## 十、引用位置建议

1. **第1章 研究背景与国内外研究现状**：
   - 引用 A1、A3、B1、Q1，说明 LLM Agent、工具调用和智能体构建平台的发展背景。
   - 引用 D5，说明低代码平台降低了应用构建门槛，但并不天然满足教学实训中的过程引导、资源调度和复盘需求。
   - 不建议引用 MetaGPT、Gorilla、多智能体失败分析等偏离主线的文献。

2. **第2章 相关技术与理论基础**：
   - Agent 基础：A1、A2、A3、B1。
   - 工作流编排：D1、D2、D3。
   - 低代码与可视化建模：D4、D5。
   - 资源池化与并发控制：G1、G2、H1、I1。
   - 数据存储：K1、K2、K3。
   - SSE 流式通信：L1、L2、L3。
   - 微服务架构：N1、N2、N3 或 N4。
   - 执行轨迹与日志：O1、O2、O3、O4。

3. **第4章 系统总体设计**：
   - 微服务模块划分：N1、N2、N3/N4。
   - 统一认证与网关：N5。
   - 数据模型设计：K1、K3。
   - Dify 集成方案：E2、D4。
   - Redis 与运行态管理：G1、I1。

4. **第5章 核心模块设计与实现**：
   - Sync-Before-Run：D4、E1、E2。
   - App Pool：G1、G2、H1、H2、I1。
   - 双模式实训：D2、Q2。
   - 工作流编辑器与变量上下文：M1、M2、M3。
   - SSE 解析与前端状态更新：L1、L2、L3。
   - 执行轨迹：O1、O2、O3、O4。

5. **第6章 系统测试与分析**：
   - SSE 测试说明：L1、L2。
   - 执行轨迹与日志可观测性：O1、O4。
   - 不建议在测试章大量引用 Agent 理论文献，测试章主要依赖你自己的测试数据。

## 十一、补充说明

1. **关于 2016 年以前文献**：
   - 本修订版保留了少量早期经典文献，如 Lease、Workflow Patterns、Dataflow Programming、Provenance。这些不是为了凑文献，而是用于支撑系统底层机制，属于计算机专业论文中可以保留的经典基础文献。

2. **关于 arXiv 预印本文献**：
   - ReAct、Toolformer、CoT 这类论文虽然常以 arXiv 编号引用，但在 LLM Agent 领域影响较大，可以保留。
   - 2025 年的新预印本建议谨慎使用，除非确实和论文主线强相关。

3. **关于官方文档引用**：
   - PostgreSQL `FOR UPDATE SKIP LOCKED`、PostgreSQL `jsonb`、Redis SETNX/Lua、SSE EventSource、Dify Console API、Vue Flow 都更适合引用官方文档。
   - 不建议为了“学术化”强行找弱相关论文替代官方文档，因为工程实现细节必须以官方文档为准。

4. **关于中文文献比例**：
   - 中文文献建议保留微服务综述、日志综述、LLM Agent 中文综述和智能规划综述即可。

5. **最终数量建议**：
   - 正文主要引用 22—26 篇即可。
   - 参考文献总表可以保留 30 篇左右。
   - 官方文档单独列在最后，作为工程实现依据。
