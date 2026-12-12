# 教师后台设计系统 (Master)

## 设计原则
- 教育/管理后台：清晰、专业、易扫读
- 主色用于强调与操作，背景保持中性

## 色彩
| 角色 | 变量/值 | 用途 |
|------|---------|------|
| 主色 | `--student-accent` | 按钮、链接、选中态、强调 |
| 主色 hover | `--student-accent-hover` | 悬停 |
| 正文 | `--student-text` | 标题、正文 |
| 次要文案 | `--student-muted` | 描述、占位 |
| 边框 | `--student-border` | 分割线、卡片边框 |
| 背景 | `--student-shell-bg` / `--student-surface` | 页面背景、卡片 |

## 字体
- 无衬线：`-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif`
- 标题：600，正文：400

## 圆角与间距
- 卡片/按钮圆角：8px；输入框/搜索栏：8px 或 20px（胶囊）
- 区块间距：16–24px；卡片内边距：16–20px

## 交互
- 可点击元素：`cursor-pointer`，hover 反馈（颜色/背景），过渡 150–300ms
- 图标统一尺寸（如 24x24），使用 SVG（Element Plus Icons）

## 教师端范围
Layout、Sidebar、工作台、执行统计、任务管理、执行记录管理、用户管理、数据报表、操作审计 共用上述变量与规则。
