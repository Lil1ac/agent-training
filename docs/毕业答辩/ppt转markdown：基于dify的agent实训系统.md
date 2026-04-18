# 基于 Dify 的 Agent 实训系统

---

## 第1页 封面
- 基于 Dify 的 Agent 实训系统
- Agent training system based on Dify
- 指导教师：罗辛
- 答辩人：张文豪

---

## 第2页 目录
- 01 研究背景与目标
- 02 主要研究内容
- 03 已完成工作
- 04 核心功能点
- 05 下一步计划

---

## 第3页 研究背景与意义（1）
- 大语言模型（LLM）驱动 Agent 快速发展
- Dify 等低代码 Agent 开发平台兴起
- Agent 开发教育需求日益增长
- → 面向学生的 Agent 实训平台
- AI Agent 发展趋势

---

## 第4页 研究背景与意义（2）
- 设计并实现一个基于 Dify 的 Agent 实训平台
- 面向学生：
  - 可视化画布拖拽节点构建工作流
  - 配置参数、连接边并保存
  - 按步骤引导完成任务（带校验）
  - 支持自由编辑与运行
- 能力支持：
  - 多模型接入
  - Agent 对话
  - 文生图
  - TTS 等
- 运行监控：
  - 执行轨迹
  - 数据流
  - 学习统计
- 面向教师：
  - 学生执行统计汇总
  - 任务发布与进度管理

---

## 第5页 主要研究内容
- 构建实训平台的核心挑战

---

## 第6页 主要研究内容（补充页）
- （原 PPT 此页为空或仅标题）

---

## 第7页 已完成工作：技术栈
- 前端：
  - Vue 3、Vite 7、TypeScript 5
  - Element Plus、Pinia、Vue Router、Axios
  - Vue Flow、CodeMirror 6、ECharts 6
  - Marked、DOMPurify
- 后端：
  - Java 17、Spring Boot 3
  - Spring Cloud（Gateway / OpenFeign）
  - Spring Cloud Alibaba（Nacos）
  - MyBatis-Plus、MapStruct Plus
  - PostgreSQL 15、Redis 7
  - JJWT、Hutool、Lombok
- 外部平台：
  - Dify（Console API + Published API）
  - 沐曦算力 API
  - 水杉 SSO

---

## 第8页 已完成工作：系统架构
- （系统架构图，文本未给出）

---

## 第9页 已完成工作：后端模块完成度
- 6 个微服务
- Nacos + OpenFeign 协同
- Gateway 统一鉴权入口
- service-dify-admin 封装 Dify Console API
- 沐曦插件运行在 Dify 侧，提供 GPU 算力

**总结：**
- 微服务架构清晰，具备扩展性

---

## 第10页 已完成工作：前端模块完成度
- 三端：学生端、教师端、管理端
- 学生端：
  - Vue Flow 画布（22 种节点）
  - 普通工作流 / 聊天工作流
  - 标准模式 / 自由模式
- 教师端：
  - App 池监控
  - 执行统计
- 性能优化：
  - 路由懒加载
  - 组件按需引入
  - ECharts 预加载

**总结：**
- 前端功能完整，性能优化到位

---

## 第11页 核心功能点：工作流执行策略（问题）
- 核心挑战：学生人数 >> Dify App 数量
- 工作流需在 Dify 平台运行

问题：
- 保存即推送到 Dify：
  - 高频同步 → 性能浪费
  - 草稿被覆盖 → 竞态问题
- Dify 仅支持发布后调用，无法满足动态工作流

---

## 第12页 核心功能点：并发控制
- App 占满 → 进入 Redis 队列
- 释放后通过 SSE 通知前端重试

---

## 第13页 核心功能点：双模式实训
- 标准实训：
  - Step Protocol
  - validate / complete 双阶段校验
  - 强约束教学流程
- 自由实训：
  - 无步骤限制
  - 自由探索
  - App Pool + Sync-Before-Run
- 支持：
  - 普通工作流
  - 聊天工作流
  - 22 种节点
  - 数据流展示

---

## 第14页 核心功能点：外部算力集成
- 自研 Dify 沐曦模型插件
- 三层架构：
  - Provider / Model / YAML
- 动态模型发现：
  - 自动调用 API
  - 生成 YAML 配置
- 支持模型类型：
  - LLM
  - Embedding
  - Rerank
  - TTS
  - Speech2Text
  - 文生图
- 共 81 个模型

---

## 第15页 核心功能点：部署与性能优化
- 项目部署：
  - https://moop.shuishan.net.cn/agent
- 前端优化：
  - 组件按需加载
  - 路由懒加载
  - 代码分割、压缩、gzip
- 后端优化：
  - Redis 缓存（JWT、会话、Dify认证）
  - SQL 聚合（Dashboard）

---

## 第16页 下一步计划
- MCP 支持：扩展为 MCP 工具
- E2E 测试：
  - Playwright 覆盖关键流程
- 高并发测试：
  - 模拟 30–50 人课堂
  - 测试 App Pool 分配与排队

---

## 第17页 致谢
- THANK YOU
