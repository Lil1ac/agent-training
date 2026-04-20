# Thesis Front Four Chapter Figures Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为毕业设计正文前四章设计一套可用 ioDraw 编辑、可导出插入正文的图表方案。

**Architecture:** 本轮不修改正文，只新增图表设计说明和 `.drawio` 可编辑源文件。正文插图后续通过 SVG/PNG 导出后插入，表格在 Markdown/Word 中维护，便于按学校模板统一格式。

**Tech Stack:** Markdown、ioDraw/draw.io `.drawio` XML、论文正文 Markdown。

---

## File Structure

- Create: `docs/thesis/iodraw/front-four-chapter-figures-design.md`  
  记录前四章图表编号、图表名称、插入位置、设计目的、表格初稿和后续落地步骤。
- Create: `docs/thesis/iodraw/front-four-chapter-figures.drawio`  
  保存 4 个核心图页，供 ioDraw 打开编辑并导出。
- Later modify after approval: `docs/thesis/论文正文/01-第1章-绪论.md`  
  插入图 1-1 与表 1-1。
- Later modify after approval: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`  
  插入图 2-1 与表 2-1。
- Later modify after approval: `docs/thesis/论文正文/03-第3章-系统需求分析.md`  
  插入或替换第3章用例与需求图，并插入表 3-1。
- Later modify after approval: `docs/thesis/论文正文/04-第4章-系统总体设计.md`  
  替换或补充第4章架构与运行链路图。

### Task 1: 读取正文前四章结构

**Files:**
- Read: `docs/thesis/论文正文/01-第1章-绪论.md`
- Read: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`
- Read: `docs/thesis/论文正文/03-第3章-系统需求分析.md`
- Read: `docs/thesis/论文正文/04-第4章-系统总体设计.md`

- [x] **Step 1: 提取章节标题和已有图表**

Run:

```powershell
Select-String -Path 'D:\prog\agent-training\docs\thesis\论文正文\*.md' -Pattern '^图 [0-9]-|^表 [0-9]-|```mermaid|!\['
```

Expected: 第3章已有 Mermaid 学生/教师用例图，第4章已有 Mermaid 架构图、ER 图和 3 张表。

- [x] **Step 2: 确定图表补充策略**

Decision:

```text
第1章补研究逻辑图和研究内容表。
第2章补技术支撑关系图和技术选型表。
第3章补功能需求分解图，并建议合并现有学生/教师用例图。
第4章补运行前同步与执行链路图，并保留已有表格。
```

### Task 2: 编写图表设计说明

**Files:**
- Create: `docs/thesis/iodraw/front-four-chapter-figures-design.md`

- [x] **Step 1: 写入图表总览**

Content includes:

```markdown
| 章节 | 建议编号 | 类型 | 图表名称 | 插入位置 | 设计目的 |
| --- | --- | --- | --- | --- | --- |
| 第1章 绪论 | 图 1-1 | 逻辑图 | 研究问题与解决思路逻辑图 | 1.3 主要研究内容之后 | 把教学痛点、需求归纳、本文方案和预期支撑串成研究主线。 |
```

Expected: 设计说明覆盖第1章至第4章，并明确哪些表格后续插入正文。

- [x] **Step 2: 写入表格初稿**

Content includes:

```markdown
### 表 2-1 关键技术选型与系统使用位置

| 技术 | 使用位置 | 主要作用 |
| --- | --- | --- |
| Dify | 工作流执行与外部能力接入 | 提供智能体工作流编排、草稿态运行和发布态辅助能力。 |
```

Expected: 表 1-1、表 2-1、表 3-1 均有可直接放入正文的初稿。

### Task 3: 生成 ioDraw 可编辑设计稿

**Files:**
- Create: `docs/thesis/iodraw/front-four-chapter-figures.drawio`

- [x] **Step 1: 创建多页 `.drawio` 文件**

Implementation structure:

```xml
<mxfile host="app.diagrams.net" modified="2026-04-20T15:10:00.000Z" agent="Codex" version="24.7.17" type="device">
  <diagram id="fig-1-1" name="图1-1 研究问题与解决思路逻辑图">
    <mxGraphModel>
      <root>
        <mxCell id="0"/>
        <mxCell id="1" parent="0"/>
      </root>
    </mxGraphModel>
  </diagram>
</mxfile>
```

Expected: 文件包含图 1-1、图 2-1、图 3-1、图 3-2、图 4-1、图 4-3 六个图页。

- [x] **Step 2: 完成四个图页内容**

Pages:

```text
图 1-1 研究问题与解决思路逻辑图
图 2-1 技术体系支撑关系图
图 3-1 系统角色与核心用例总览图
图 3-2 功能需求分解结构图
图 4-1 系统总体分层架构图
图 4-3 工作流运行前同步与执行链路图
```

Expected: 每个图页有标题、核心节点、连接线和论文语义说明。

### Task 4: 后续正文插入

**Files:**
- Modify after approval: `docs/thesis/论文正文/01-第1章-绪论.md`
- Modify after approval: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`
- Modify after approval: `docs/thesis/论文正文/03-第3章-系统需求分析.md`
- Modify after approval: `docs/thesis/论文正文/04-第4章-系统总体设计.md`

- [ ] **Step 1: 导出图像文件**

Recommended output:

```text
docs/thesis/media/figure-1-1-research-logic.svg
docs/thesis/media/figure-2-1-tech-stack.svg
docs/thesis/media/figure-3-1-use-case-overview.svg
docs/thesis/media/figure-3-2-requirement-tree.svg
docs/thesis/media/figure-4-1-layered-architecture.svg
docs/thesis/media/figure-4-3-run-link.svg
```

Expected: 每个 SVG 只包含对应图页内容，适合插入 Markdown 或 Word。

- [ ] **Step 2: 插入正文并修正编号**

Example:

```markdown
![图 1-1 研究问题与解决思路逻辑图](../media/figure-1-1-research-logic.svg)

图 1-1 研究问题与解决思路逻辑图
```

Expected: 正文图表编号连续，无重复图题。

## Self-Review

- Spec coverage: 已覆盖“正文前四章”“符合毕业设计”“先设计”“用 ioDraw”的要求。
- Placeholder scan: 未保留 TBD、TODO 或未定义步骤。
- Type consistency: 设计说明、`.drawio` 源文件和后续导出文件名一致。
