# Thesis Front Four Chapter Icons Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为毕业设计论文正文前四章设计一套学术风格、可编辑、可导出的章节图标。

**Architecture:** 图标先作为独立 ioDraw/draw.io 设计稿维护，不直接修改正文 Markdown 或 Word 文档。设计说明单独存放，后续确认风格后再导出 SVG/PNG 并插入章节正文。

**Tech Stack:** draw.io/ioDraw `.drawio` XML、Markdown 文档、论文正文 Markdown。

---

## File Structure

- Create: `docs/thesis/icons/front-four-chapter-icons.drawio`  
  可编辑的四章图标设计稿，每章一个独立图标组。
- Create: `docs/thesis/icons/front-four-chapter-icons-design.md`  
  记录图标语义、章节映射、尺寸建议和后续插入方式。
- Later modify after user approval: `docs/thesis/论文正文/01-第1章-绪论.md`  
  插入第1章图标引用。
- Later modify after user approval: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`  
  插入第2章图标引用。
- Later modify after user approval: `docs/thesis/论文正文/03-第3章-系统需求分析.md`  
  插入第3章图标引用。
- Later modify after user approval: `docs/thesis/论文正文/04-第4章-系统总体设计.md`  
  插入第4章图标引用。

### Task 1: 确认章节语义

**Files:**
- Read: `docs/thesis/论文正文/01-第1章-绪论.md`
- Read: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`
- Read: `docs/thesis/论文正文/03-第3章-系统需求分析.md`
- Read: `docs/thesis/论文正文/04-第4章-系统总体设计.md`

- [x] **Step 1: 读取前四章标题和核心内容**

Run:

```powershell
Get-Content -Encoding UTF8 'docs\thesis\论文正文\01-第1章-绪论.md' -TotalCount 40
Get-Content -Encoding UTF8 'docs\thesis\论文正文\02-第2章-相关技术与理论基础.md' -TotalCount 40
Get-Content -Encoding UTF8 'docs\thesis\论文正文\03-第3章-系统需求分析.md' -TotalCount 60
Get-Content -Encoding UTF8 'docs\thesis\论文正文\04-第4章-系统总体设计.md' -TotalCount 60
```

Expected: 能看到四章分别对应绪论、相关技术、需求分析、总体设计。

- [x] **Step 2: 建立章节到图标语义的映射**

Mapping:

```text
第1章 绪论 -> 放大镜 + 工作流节点，表达研究问题定位。
第2章 相关技术与理论基础 -> 书本 + 齿轮 + 流程节点，表达技术基础。
第3章 系统需求分析 -> 角色 + 检查清单，表达用户角色和需求确认。
第4章 系统总体设计 -> 分层服务块 + 连接线，表达系统架构和服务协同。
```

### Task 2: 生成 ioDraw/draw.io 设计稿

**Files:**
- Create: `docs/thesis/icons/front-four-chapter-icons.drawio`

- [x] **Step 1: 创建图标设计目录**

Run:

```powershell
New-Item -ItemType Directory -Force 'docs\thesis\icons'
```

Expected: `docs/thesis/icons` exists.

- [x] **Step 2: 写入可编辑 draw.io XML**

Implementation:

```xml
<mxfile host="app.diagrams.net" modified="2026-04-20T14:35:00.000Z" agent="Codex" version="24.7.17" type="device">
  <diagram id="front-four-chapter-icons" name="前四章图标设计">
    <mxGraphModel>
      <root>
        <mxCell id="0"/>
        <mxCell id="1" parent="0"/>
      </root>
    </mxGraphModel>
  </diagram>
</mxfile>
```

Expected: 文件能被 ioDraw/draw.io 打开，并包含四个独立图标组。

### Task 3: 生成设计说明

**Files:**
- Create: `docs/thesis/icons/front-four-chapter-icons-design.md`

- [x] **Step 1: 写入图标映射和使用建议**

Content:

```markdown
# 正文前四章图标设计说明

本稿按“正文前四章”理解用户所说的“前四张”。图标先不写入正文，只作为可编辑设计稿，后续可从 ioDraw/draw.io 单独导出 SVG 或 PNG，再插入对应章节标题或章节首页。
```

Expected: 设计说明包含图标语义、设计定位、文件路径和后续插入建议。

### Task 4: 下一步插入正文

**Files:**
- Modify after approval: `docs/thesis/论文正文/01-第1章-绪论.md`
- Modify after approval: `docs/thesis/论文正文/02-第2章-相关技术与理论基础.md`
- Modify after approval: `docs/thesis/论文正文/03-第3章-系统需求分析.md`
- Modify after approval: `docs/thesis/论文正文/04-第4章-系统总体设计.md`

- [ ] **Step 1: 导出每章独立图标**

Recommended output:

```text
docs/thesis/media/chapter-1-introduction-icon.svg
docs/thesis/media/chapter-2-technology-icon.svg
docs/thesis/media/chapter-3-requirements-icon.svg
docs/thesis/media/chapter-4-architecture-icon.svg
```

Expected: 每个 SVG 只包含对应章节图标，不包含说明卡片。

- [ ] **Step 2: 插入 Markdown 正文**

Example for chapter 1:

```markdown
# 第1章 绪论

![第1章绪论图标](../media/chapter-1-introduction-icon.svg)
```

Expected: Markdown 正文能引用图标，后续 Word/PDF 转换时图片可见。

## Self-Review

- Spec coverage: 已覆盖“前四章”“毕业设计风格”“先设计”“用 ioDraw/draw.io”。
- Placeholder scan: 未保留 TBD、TODO 或未定义步骤。
- Type consistency: 文件路径与实际创建路径一致；后续导出文件名在 Task 4 中统一。
