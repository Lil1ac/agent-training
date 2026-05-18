from pathlib import Path

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.dml import MSO_LINE_DASH_STYLE
from pptx.enum.shapes import MSO_CONNECTOR, MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Inches, Pt


OUT = Path(r"D:\prog\agent-training\docs\system-architecture-image2-style-editable.pptx")

prs = Presentation()
prs.slide_width = Inches(13.333333)
prs.slide_height = Inches(7.5)
slide = prs.slides.add_slide(prs.slide_layouts[6])
slide.background.fill.solid()
slide.background.fill.fore_color.rgb = RGBColor(250, 251, 252)


def rgb(value: str) -> RGBColor:
    value = value.strip("#")
    return RGBColor(int(value[0:2], 16), int(value[2:4], 16), int(value[4:6], 16))


def set_text(run, size=9, bold=False, color="#111111"):
    run.font.name = "Microsoft YaHei"
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = rgb(color)


def textbox(x, y, w, h, text, size=9, bold=False, color="#111111", align=PP_ALIGN.CENTER):
    shape = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = shape.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = tf.paragraphs[0]
    p.alignment = align
    r = p.add_run()
    r.text = text
    set_text(r, size, bold, color)
    return shape


def rich_textbox(x, y, w, h, lines, size=8.2, title_size=9.2, color="#111111", align=PP_ALIGN.CENTER):
    shape = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = shape.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.margin_left = Inches(0.04)
    tf.margin_right = Inches(0.04)
    tf.margin_top = Inches(0.03)
    tf.margin_bottom = Inches(0.03)
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    for i, line in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        r = p.add_run()
        r.text = line
        set_text(r, title_size if i == 0 else size, i == 0, color)
    return shape


def box(x, y, w, h, lines, fill="#ffffff", line="#1d63b8", text="#111111", size=8.2, title=9.2, radius=True, width=1.0):
    shape = slide.shapes.add_shape(
        MSO_SHAPE.ROUNDED_RECTANGLE if radius else MSO_SHAPE.RECTANGLE,
        Inches(x),
        Inches(y),
        Inches(w),
        Inches(h),
    )
    shape.fill.solid()
    shape.fill.fore_color.rgb = rgb(fill)
    shape.line.color.rgb = rgb(line)
    shape.line.width = Pt(width)
    tf = shape.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.margin_left = Inches(0.06)
    tf.margin_right = Inches(0.06)
    tf.margin_top = Inches(0.04)
    tf.margin_bottom = Inches(0.04)
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    for i, line_text in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = PP_ALIGN.CENTER
        r = p.add_run()
        r.text = line_text
        set_text(r, title if i == 0 else size, i == 0, text)
    return shape


def panel(x, y, w, h, title, line="#1d63b8", fill="#f8fbff", title_color="#123f99"):
    p = box(x, y, w, h, [""], fill=fill, line=line, radius=True, width=1.1)
    textbox(x + 0.08, y + 0.08, w - 0.16, 0.28, title, size=11, bold=True, color=title_color)
    return p


def dashed_rect(x, y, w, h, line="#2e7d32"):
    s = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    s.fill.background()
    s.line.color.rgb = rgb(line)
    s.line.width = Pt(1)
    s.line.dash_style = MSO_LINE_DASH_STYLE.DASH
    return s


def icon_text(x, y, symbol, label, color="#0b4da2"):
    textbox(x, y, 0.32, 0.28, symbol, size=15, bold=True, color=color)
    textbox(x + 0.28, y + 0.02, 0.95, 0.20, label, size=7.2, bold=False, color="#111111", align=PP_ALIGN.LEFT)


def arrow(x1, y1, x2, y2, color="#111111", dashed=False, width=1.2, label=None, label_x=None, label_y=None):
    c = slide.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(x1), Inches(y1), Inches(x2), Inches(y2))
    c.line.color.rgb = rgb(color)
    c.line.width = Pt(width)
    c.line.end_arrowhead = True
    if dashed:
        c.line.dash_style = MSO_LINE_DASH_STYLE.DASH
    if label:
        textbox(label_x if label_x is not None else (x1 + x2) / 2 - 0.35, label_y if label_y is not None else (y1 + y2) / 2 - 0.1, 0.8, 0.2, label, size=6.6, color=color)
    return c


def line(x1, y1, x2, y2, color="#111111", dashed=False, width=1.0):
    c = slide.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(x1), Inches(y1), Inches(x2), Inches(y2))
    c.line.color.rgb = rgb(color)
    c.line.width = Pt(width)
    if dashed:
        c.line.dash_style = MSO_LINE_DASH_STYLE.DASH
    return c


# Title
textbox(3.8, 0.05, 5.8, 0.35, "Agent 实训平台系统架构", size=22, bold=True, color="#111111")

# Main panels
panel(0.05, 0.58, 1.95, 6.05, "用户与前端层", "#1d63b8", "#f8fbff", "#113f99")
panel(2.55, 0.58, 6.05, 4.5, "后端服务层：Spring Cloud 微服务", "#2e7d32", "#f4fff5", "#0b6b23")
panel(2.55, 5.2, 5.2, 1.55, "工作流执行策略", "#f28c20", "#fff8ef", "#d46b08")
panel(8.88, 0.58, 1.85, 6.05, "数据与中间件层", "#1d63b8", "#f7fbff", "#123f99")
panel(11.30, 0.58, 1.95, 6.05, "外部 AI 平台：Dify", "#7e3fb2", "#fcf8ff", "#4a148c")

# Frontend layer
users = box(0.28, 1.06, 1.50, 0.62, [""], "#ffffff", "#7aa8e8", size=7.2)
textbox(0.38, 1.16, 0.42, 0.26, "🎓", size=19)
textbox(1.22, 1.16, 0.42, 0.26, "👩", size=19, color="#138a4b")
textbox(0.31, 1.45, 0.65, 0.15, "学生端用户", size=6.8)
textbox(1.15, 1.45, 0.65, 0.15, "教师端用户", size=6.8)
arrow(1.02, 1.68, 1.02, 2.10, label="访问", label_x=1.06, label_y=1.82)

front = box(0.18, 2.13, 1.70, 4.20, [""], "#ffffff", "#1d63b8")
textbox(0.30, 2.24, 0.40, 0.35, "V", size=25, bold=True, color="#19a974")
rich_textbox(0.68, 2.24, 1.04, 0.38, ["agent-training-web", "(Vue 3 / Vite / TypeScript)"], size=6.7, title_size=8.0)
box(0.25, 2.78, 1.55, 1.64, ["核心页面"], "#f8fbff", "#7aa8e8", text="#0b4da2", size=6.7, title=8.2)
icon_text(0.36, 3.05, "▤", "任务管理")
icon_text(0.36, 3.29, "▦", "工作流编辑器")
icon_text(0.36, 3.53, "▣", "实验执行")
icon_text(0.36, 3.77, "▭", "Trace 审计")
icon_text(0.36, 4.01, "♟", "教师看板")
icon_text(0.36, 4.25, "♟", "学生演练")
box(0.25, 4.58, 1.55, 1.52, ["前端能力"], "#f8fbff", "#7aa8e8", text="#0b4da2", size=6.7, title=8.2)
icon_text(0.36, 4.85, "◉", "Pinia")
icon_text(0.36, 5.09, "V", "Vue Router", "#19a974")
icon_text(0.36, 5.33, "◇", "Element Plus")
icon_text(0.36, 5.57, "⌘", "Vue Flow")
icon_text(0.36, 5.81, "≈", "Tailwind CSS", "#14b8a6")
icon_text(0.36, 6.05, "○", "ECharts", "#c2185b")

# Backend layer
dashed_rect(2.62, 1.00, 5.86, 3.95, "#2e7d32")
gateway = box(2.80, 1.10, 5.52, 0.60, [""], "#fffdf7", "#f4a41d")
textbox(2.92, 1.24, 0.45, 0.25, "☁", size=19, color="#5fbf28")
rich_textbox(3.55, 1.17, 1.20, 0.35, ["service-gateway", "（统一入口 / 路由 / 鉴权入口）", "Port 8080"], size=6.4, title_size=8.2)
for i, t in enumerate(["路由转发", "统一鉴权", "限流熔断", "全局异常处理", "日志追踪"]):
    box(5.00 + i * 0.67, 1.28, 0.55, 0.22, [t], "#fff9e6", "#f4a41d", size=5.5, title=5.5)
line(5.30, 1.72, 5.30, 2.07)
textbox(5.38, 1.78, 0.46, 0.18, "路由分发", size=6.1)
for x in [3.15, 4.30, 5.30, 6.60, 7.75]:
    arrow(x, 1.86, x, 2.10)

service_specs = [
    (2.70, 2.08, 0.95, "☑", "service-task", ["任务管理", "Dify App 管理"]),
    (3.82, 2.08, 1.05, "⚗", "service-lab", ["学生工作流", "EXPERIMENT /", "STANDARD", "App Pool 分配"]),
    (4.98, 2.08, 1.10, "▣", "service-execution", ["执行审计", "Trace 跟踪"]),
    (6.20, 2.08, 1.08, "♟", "service-user", ["用户 / 权限", "审计日志"]),
    (7.38, 2.08, 0.98, "⬡", "service-dify-", ["admin", "Dify Console 能力", "应用 / 知识库管理", "API Key 管理"]),
]
service_boxes = []
for x, y, w, ic, name, bullets in service_specs:
    s = box(x, y, w, 1.25, [""], "#ffffff", "#5caa38")
    textbox(x + 0.08, y + 0.18, 0.22, 0.20, ic, size=15, color="#0b4da2")
    rich_textbox(x + 0.32, y + 0.15, w - 0.38, 0.25, [name], size=6.4, title_size=7.2, align=PP_ALIGN.LEFT)
    yy = y + 0.55
    for b in bullets:
        textbox(x + 0.15, yy, w - 0.20, 0.14, "• " + b, size=6.2, align=PP_ALIGN.LEFT)
        yy += 0.22
    service_boxes.append(s)

api = box(2.78, 3.52, 5.40, 0.28, ["agent-training-api（Feign Client / DTO）"], "#eef7ff", "#1d63b8", text="#123f99", size=7.0, title=7.0)
common = box(2.78, 4.00, 5.40, 0.28, ["agent-training-common（实体 / 工具 / PageResult / MapStruct-Plus）"], "#fbf5ff", "#8e5ed9", text="#4a148c", size=7.0, title=7.0)
infra = box(2.78, 4.42, 4.60, 0.45, ["agent-training-infrastructure", "Dify SDK Client 封装，Console SDK：Cookie / CSRF，Published SDK：API Key"], "#ffffff", "#9aa3ad", size=6.5, title=7.2)

for x in [3.15, 4.30, 5.30, 6.60, 7.75]:
    arrow(x, 3.32, x, 3.52)
    arrow(x, 3.80, x, 4.00)
arrow(4.17, 4.28, 4.17, 4.42)

# Workflow strategy
box(2.78, 5.55, 1.12, 0.92, [""], "#f6fff0", "#5caa38")
textbox(2.92, 5.65, 0.22, 0.20, "1", size=11, bold=True, color="#ffffff")
circle1 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(2.88), Inches(5.64), Inches(0.22), Inches(0.22))
circle1.fill.solid(); circle1.fill.fore_color.rgb = rgb("#128a36"); circle1.line.color.rgb = rgb("#128a36")
textbox(3.14, 5.62, 0.55, 0.18, "保存策略", size=8, bold=True, color="#128a36")
rich_textbox(2.95, 5.88, 0.72, 0.42, ["前端 graph_data", "直存 JSONB"], size=6.6, title_size=6.6)
textbox(3.10, 6.24, 0.32, 0.22, "▰", size=15, color="#178a3b")

box(4.08, 5.55, 2.05, 0.92, [""], "#fffaf2", "#f28c20")
circle2 = slide.shapes.add_shape(MSO_SHAPE.OVAL, Inches(4.20), Inches(5.64), Inches(0.22), Inches(0.22))
circle2.fill.solid(); circle2.fill.fore_color.rgb = rgb("#e85d1c"); circle2.line.color.rgb = rgb("#e85d1c")
textbox(4.23, 5.65, 0.16, 0.16, "2", size=9, bold=True, color="#ffffff")
textbox(4.45, 5.62, 0.70, 0.18, "执行流程", size=8, bold=True, color="#e85d1c")
for i, t in enumerate(["① 取 Draft Hash", "② 注入本地 JSON（graph_data）", "③ 更新 Dify Draft", "④ Run（同步 / 流式执行）"]):
    textbox(4.18, 5.88 + i * 0.16, 1.64, 0.14, t, size=6.4, align=PP_ALIGN.LEFT)

box(6.30, 5.55, 1.15, 0.92, [""], "#fffaf2", "#f28c20")
textbox(6.47, 5.65, 0.30, 0.22, "🔒", size=16, color="#174a9c")
textbox(6.74, 5.65, 0.55, 0.16, "并发控制", size=8, bold=True, color="#174a9c")
rich_textbox(6.48, 5.92, 0.70, 0.40, ["Redis 锁", "+", "Running Registry"], size=6.5, title_size=6.5)
arrow(4.35, 5.08, 4.35, 4.87)
arrow(4.35, 5.55, 4.35, 3.33)

# Data middleware layer
pg = box(9.15, 1.30, 1.35, 1.05, [""], "#ffffff", "#1d63b8")
textbox(9.28, 1.47, 0.35, 0.28, "🐘", size=19)
rich_textbox(9.62, 1.43, 0.65, 0.22, ["PostgreSQL"], size=8, title_size=8.8, color="#123f99")
rich_textbox(9.40, 1.80, 0.78, 0.30, ["业务数据 /", "graph_data JSONB"], size=6.5, title_size=6.5)
textbox(9.65, 2.16, 0.45, 0.16, "Port: 5434", size=6.5, color="#123f99")

rd = box(9.15, 2.80, 1.35, 1.05, [""], "#fffafa", "#e53935")
textbox(9.28, 2.98, 0.35, 0.28, "▰", size=20, color="#d71920")
rich_textbox(9.75, 2.96, 0.40, 0.20, ["Redis"], size=8, title_size=8.8, color="#c41212")
rich_textbox(9.45, 3.28, 0.80, 0.30, ["运行锁 / 认证缓存 /", "App Pool 状态"], size=6.2, title_size=6.2)
textbox(9.65, 3.66, 0.48, 0.16, "Port: 16379", size=6.5, color="#c41212")

nacos = box(9.15, 4.18, 1.35, 1.05, [""], "#ffffff", "#6f35c6")
textbox(9.26, 4.45, 0.45, 0.20, "NACOS", size=8, bold=True, color="#1d63b8")
rich_textbox(9.73, 4.34, 0.45, 0.20, ["Nacos"], size=8, title_size=8.8, color="#4a148c")
rich_textbox(9.72, 4.66, 0.48, 0.30, ["服务注册 /", "配置中心"], size=6.5, title_size=6.5)
textbox(9.62, 5.05, 0.45, 0.16, "Port: 8848", size=6.5, color="#4a148c")

docker = box(8.95, 5.47, 1.70, 1.08, [""], "#ffffff", "#1d63b8")
textbox(9.18, 5.66, 0.45, 0.24, "▟", size=22, color="#0b71d9")
rich_textbox(9.65, 5.65, 0.70, 0.28, ["本地基础设施", "docker-compose up -d"], size=6.5, title_size=7.2, color="#123f99")
rich_textbox(9.30, 6.06, 1.05, 0.28, ["PostgreSQL / Redis / Nacos", "（本地开发环境）"], size=6.2, title_size=6.2)

# Dify layer
console = box(11.46, 1.35, 1.65, 1.60, [""], "#ffffff", "#8e44cc")
textbox(11.62, 1.55, 0.28, 0.25, "D", size=18, bold=True, color="#2e5eea")
rich_textbox(11.92, 1.53, 0.95, 0.34, ["Dify Console API", "（管理侧）"], size=6.8, title_size=8.0, color="#24106d")
for i, t in enumerate(["应用 CRUD", "API Key 管理", "Draft 同步 / Draft Run", "知识库管理等"]):
    textbox(11.70, 2.03 + i * 0.22, 1.12, 0.15, "• " + t, size=6.4, align=PP_ALIGN.LEFT)

line(11.56, 3.18, 12.92, 3.18, "#8e44cc", dashed=True)
pub = box(11.46, 3.38, 1.65, 1.60, [""], "#ffffff", "#8e44cc")
textbox(11.62, 3.58, 0.28, 0.25, "D", size=18, bold=True, color="#6236d9")
rich_textbox(11.92, 3.55, 0.96, 0.34, ["Dify Published API", "（运行侧）"], size=6.8, title_size=8.0, color="#24106d")
for i, t in enumerate(["Workflow Run", "阻塞 / 流式执行", "文件上传 / App Info", "运行状态 / 日志等"]):
    textbox(11.70, 4.05 + i * 0.22, 1.14, 0.15, "• " + t, size=6.4, align=PP_ALIGN.LEFT)

pool = box(11.46, 5.47, 1.65, 0.95, [""], "#ffffff", "#8e44cc")
textbox(11.58, 5.68, 0.32, 0.24, "♟", size=18, color="#4a148c")
rich_textbox(11.88, 5.67, 1.00, 0.22, ["Dify App Pool（应用池）"], size=7.2, title_size=7.2, color="#24106d")
textbox(11.80, 6.05, 0.95, 0.16, "动态分配 → 执行 → 释放", size=6.5)
for i, t in enumerate(["App-1", "App-2", "•••", "App-N"]):
    box(11.55 + i * 0.38, 6.26, 0.32, 0.16, [t], "#f8fbff", "#1d63b8", size=4.8, title=4.8)

# Cross-layer arrows and labels
arrow(1.88, 3.63, 2.46, 3.63, label="HTTP\n/SSE\n/api/**", label_x=2.05, label_y=3.22)
arrow(8.48, 1.75, 9.13, 1.75, label="读写数据", label_x=8.60, label_y=1.55)
arrow(8.48, 3.32, 9.13, 3.32, label="读写缓存 /\n分布式锁", label_x=8.55, label_y=3.05)
arrow(8.48, 4.72, 9.13, 4.72, label="注册服务 /\n获取配置", label_x=8.55, label_y=4.43)
arrow(7.38, 4.66, 8.95, 5.98, dashed=True, label="调用 Dify SDK", label_x=7.72, label_y=4.86)
arrow(10.72, 2.24, 11.30, 2.24, "#6a35bd", dashed=True, label="Console SDK\nCookie/CSRF\n调用", label_x=10.78, label_y=1.90)
arrow(10.72, 4.18, 11.30, 4.18, "#6a35bd", dashed=True, label="Published SDK\nAPI Key\n调用", label_x=10.72, label_y=3.86)
line(10.72, 5.98, 11.46, 5.98, "#0b71d9", dashed=True)
arrow(12.28, 4.98, 12.28, 5.47, "#6a35bd", dashed=True, label="分配 / 释放\nApp 实例", label_x=12.38, label_y=5.08)

# Bottom legend
legend = box(0.06, 7.02, 13.18, 0.42, [""], "#ffffff", "#111111", width=0.8)
arrow(0.30, 7.23, 0.80, 7.23)
textbox(0.88, 7.12, 0.70, 0.20, "直接调用", size=6.2)
arrow(1.82, 7.23, 2.32, 7.23, dashed=True)
textbox(2.40, 7.12, 1.05, 0.20, "服务注册 / 配置获取", size=6.2)
arrow(3.72, 7.23, 4.22, 7.23, "#6a35bd", dashed=True)
textbox(4.30, 7.12, 0.95, 0.20, "SDK 调用（外部 API）", size=6.2)
arrow(5.68, 7.23, 6.18, 7.23, "#0b71d9", dashed=True)
textbox(6.25, 7.12, 1.00, 0.20, "资源分配 / 状态交互", size=6.2)
textbox(8.88, 7.12, 3.82, 0.20, "说明：SSE（Server-Sent Events）用于实时日志与执行状态推送", size=6.2)

prs.save(OUT)
print(OUT)
