# 分模块技术详解（索引）

#Agent实训 #毕业论文 #模块详解

本目录为 **Agent 实训平台** 各模块的 **毕设级技术说明**：核心类、接口、数据流与与仓库工程文档的对应关系。工程权威长文仍以仓库 `agent-training-backend/docs/architecture/` 为准；此处便于按「一章一个模块」写作与答辩。

| 编号 | 文档 | 模块 |
| --- | --- | --- |
| M01 | [[M01-common-公共模块与统一响应]] | `agent-training-common` |
| M02 | [[M02-api-Feign与DTO契约]] | `agent-training-api` |
| M03 | [[M03-infrastructure-Dify双通道SDK]] | `agent-training-infrastructure`（Console + Published SDK） |
| M04 | [[M04-gateway-服务网关]] | `service-gateway` |
| M05 | [[M05-user-用户与审计]] | `service-user` |
| M06 | [[M06-task-任务仓库与教学定义]] | `service-task` |
| M07 | [[M07-lab-standard-标准演练]] | `service-lab` / `lab.standard` |
| M08 | [[M08-lab-workflow-学生工作流与自由实验]] | `service-lab` / `lab.workflow`、`lab.freemode` |
| M09 | [[M09-lab-pool-应用池与并发/概览与论文要点]] | `service-lab` / `lab.pool` + 运行锁/登记 |
| M10 | [[M10-lab-speech-实训语音/语音模块]] | `service-lab` / `lab.speech` |
| M11 | [[M11-execution-执行轨迹与统计]] | `service-execution` |
| M12 | [[M12-dify-admin-Dify管理面]] | `service-dify-admin` |
| M13 | [[M13-web-前端工程]] | `agent-training-web` |

总览与数据流：[[系统模块总览与数据流]]。
