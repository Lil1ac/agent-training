from pathlib import Path

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.dml import MSO_LINE_DASH_STYLE
from pptx.enum.shapes import MSO_CONNECTOR, MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Inches, Pt


OUT = Path(r"D:\prog\agent-training\docs\system-architecture-editable-polished.pptx")

prs = Presentation()
prs.slide_width = Inches(13.333333)
prs.slide_height = Inches(7.5)
slide = prs.slides.add_slide(prs.slide_layouts[6])
slide.background.fill.solid()
slide.background.fill.fore_color.rgb = RGBColor(248, 250, 252)


def C(hex_color: str) -> RGBColor:
    h = hex_color.strip("#")
    return RGBColor(int(h[:2], 16), int(h[2:4], 16), int(h[4:], 16))


def text_run(run, size=8, bold=False, color="#0f172a"):
    run.font.name = "Microsoft YaHei"
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = C(color)


def add_text(x, y, w, h, txt, size=8, bold=False, color="#0f172a", align=PP_ALIGN.CENTER):
    s = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = s.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    tf.margin_left = Inches(0.02)
    tf.margin_right = Inches(0.02)
    tf.margin_top = Inches(0.01)
    tf.margin_bottom = Inches(0.01)
    p = tf.paragraphs[0]
    p.alignment = align
    r = p.add_run()
    r.text = txt
    text_run(r, size, bold, color)
    return s


def add_multiline(x, y, w, h, lines, title_color="#0f172a", body_color="#334155", title_size=8.3, body_size=6.6, align=PP_ALIGN.CENTER):
    s = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = s.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    tf.margin_left = Inches(0.03)
    tf.margin_right = Inches(0.03)
    tf.margin_top = Inches(0.02)
    tf.margin_bottom = Inches(0.02)
    for i, line in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        r = p.add_run()
        r.text = line
        text_run(r, title_size if i == 0 else body_size, i == 0, title_color if i == 0 else body_color)
    return s


def shape(kind, x, y, w, h, fill="#ffffff", line="#cbd5e1", width=1.0):
    s = slide.shapes.add_shape(kind, Inches(x), Inches(y), Inches(w), Inches(h))
    s.fill.solid()
    s.fill.fore_color.rgb = C(fill)
    s.line.color.rgb = C(line)
    s.line.width = Pt(width)
    return s


def panel(x, y, w, h, title, accent, fill):
    p = shape(MSO_SHAPE.ROUNDED_RECTANGLE, x, y, w, h, fill, accent, 1.2)
    shape(MSO_SHAPE.RECTANGLE, x + 0.03, y + 0.03, 0.04, h - 0.06, accent, accent, 0)
    add_text(x + 0.12, y + 0.08, w - 0.24, 0.28, title, 10.8, True, accent)
    return p


def card(x, y, w, h, title, lines, accent="#2563eb", fill="#ffffff", body="#334155"):
    s = shape(MSO_SHAPE.ROUNDED_RECTANGLE, x, y, w, h, fill, accent, 0.9)
    add_multiline(x + 0.08, y + 0.08, w - 0.16, h - 0.14, [title] + lines, accent, body, 7.5, 6.2)
    return s


def dashed_box(x, y, w, h, color):
    s = shape(MSO_SHAPE.RECTANGLE, x, y, w, h, "#ffffff", color, 0.9)
    s.fill.transparency = 100000
    s.line.dash_style = MSO_LINE_DASH_STYLE.DASH
    return s


def connector(x1, y1, x2, y2, color="#0f172a", dashed=False, width=1.1, label=None, lx=None, ly=None):
    c = slide.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(x1), Inches(y1), Inches(x2), Inches(y2))
    c.line.color.rgb = C(color)
    c.line.width = Pt(width)
    c.line.end_arrowhead = True
    if dashed:
        c.line.dash_style = MSO_LINE_DASH_STYLE.DASH
    if label:
        add_text(lx if lx is not None else (x1 + x2) / 2 - 0.45, ly if ly is not None else (y1 + y2) / 2 - 0.14, 0.9, 0.25, label, 6.1, False, color)
    return c


def icon_user(x, y, color="#2563eb"):
    shape(MSO_SHAPE.OVAL, x + 0.12, y, 0.18, 0.18, color, color, 0)
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, x + 0.05, y + 0.20, 0.32, 0.22, color, color, 0)


def icon_cap(x, y):
    shape(MSO_SHAPE.ISOSCELES_TRIANGLE, x + 0.04, y, 0.36, 0.20, "#1d4ed8", "#1d4ed8", 0)
    shape(MSO_SHAPE.RECTANGLE, x + 0.14, y + 0.19, 0.16, 0.16, "#1d4ed8", "#1d4ed8", 0)
    connector(x + 0.36, y + 0.10, x + 0.44, y + 0.24, "#1d4ed8", False, 0.8)


def icon_vue(x, y):
    shape(MSO_SHAPE.ISOSCELES_TRIANGLE, x, y, 0.34, 0.30, "#41b883", "#41b883", 0)
    shape(MSO_SHAPE.ISOSCELES_TRIANGLE, x + 0.07, y + 0.02, 0.20, 0.20, "#35495e", "#35495e", 0)
    shape(MSO_SHAPE.ISOSCELES_TRIANGLE, x + 0.12, y + 0.03, 0.10, 0.11, "#ffffff", "#ffffff", 0)


def icon_cloud(x, y):
    shape(MSO_SHAPE.CLOUD, x, y, 0.48, 0.30, "#65a30d", "#65a30d", 0)
    add_text(x + 0.08, y + 0.04, 0.30, 0.16, "✓", 9, True, "#ffffff")


def icon_clipboard(x, y):
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, x + 0.05, y, 0.28, 0.38, "#eff6ff", "#0f6aa5", 1)
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, x + 0.13, y - 0.02, 0.12, 0.06, "#ffffff", "#0f6aa5", 0.8)
    for i in range(3):
        shape(MSO_SHAPE.RECTANGLE, x + 0.11, y + 0.11 + i * 0.08, 0.14, 0.015, "#0f6aa5", "#0f6aa5", 0)


def icon_flask(x, y):
    shape(MSO_SHAPE.TRAPEZOID, x + 0.08, y + 0.16, 0.28, 0.22, "#e0f2fe", "#0369a1", 1)
    shape(MSO_SHAPE.RECTANGLE, x + 0.18, y, 0.08, 0.18, "#ffffff", "#0369a1", 1)
    shape(MSO_SHAPE.RECTANGLE, x + 0.13, y + 0.27, 0.18, 0.05, "#0ea5e9", "#0ea5e9", 0)


def icon_monitor(x, y):
    shape(MSO_SHAPE.RECTANGLE, x + 0.03, y, 0.34, 0.24, "#eff6ff", "#075985", 1)
    shape(MSO_SHAPE.RECTANGLE, x + 0.17, y + 0.24, 0.06, 0.08, "#075985", "#075985", 0)
    shape(MSO_SHAPE.RECTANGLE, x + 0.10, y + 0.32, 0.20, 0.03, "#075985", "#075985", 0)


def icon_group(x, y):
    icon_user(x, y + 0.04, "#0f766e")
    icon_user(x + 0.18, y + 0.01, "#0f766e")


def icon_cube(x, y):
    shape(MSO_SHAPE.HEXAGON, x + 0.04, y + 0.02, 0.34, 0.34, "#e0f2fe", "#0369a1", 1)
    add_text(x + 0.12, y + 0.09, 0.18, 0.14, "◇", 8, True, "#0369a1")


def icon_db(x, y, color="#2563eb"):
    shape(MSO_SHAPE.CAN, x + 0.02, y, 0.38, 0.38, "#eff6ff", color, 1.0)
    for i in range(2):
        connector(x + 0.08, y + 0.14 + i * 0.09, x + 0.34, y + 0.14 + i * 0.09, color, False, 0.5)


def icon_redis(x, y):
    for i, yy in enumerate([0.22, 0.12, 0.02]):
        shape(MSO_SHAPE.PARALLELOGRAM, x + 0.04, y + yy, 0.36, 0.12, "#dc2626" if i == 2 else "#ef4444", "#b91c1c", 0.5)


def icon_docker(x, y):
    for row in range(2):
        for col in range(3 + row):
            shape(MSO_SHAPE.RECTANGLE, x + 0.05 + col * 0.085, y + 0.03 + row * 0.08, 0.065, 0.055, "#0ea5e9", "#0ea5e9", 0)
    shape(MSO_SHAPE.ARC, x + 0.03, y + 0.17, 0.42, 0.18, "#ffffff", "#0284c7", 1.2)


def icon_dify(x, y, color="#6d28d9"):
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, x + 0.02, y + 0.02, 0.18, 0.30, color, color, 0)
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, x + 0.17, y + 0.07, 0.18, 0.25, "#a78bfa", "#a78bfa", 0)


# Header
add_text(3.65, 0.07, 6.05, 0.38, "Agent 实训平台系统架构", 22, True, "#111827")

# Panels
panel(0.06, 0.60, 1.95, 5.98, "用户与前端层", "#1d4ed8", "#f8fbff")
panel(2.58, 0.60, 5.98, 4.40, "后端服务层：Spring Cloud 微服务", "#15803d", "#f7fff8")
panel(2.58, 5.12, 5.25, 1.50, "工作流执行策略", "#ea580c", "#fff7ed")
panel(8.90, 0.60, 1.82, 5.98, "数据与中间件层", "#1d4ed8", "#f8fbff")
panel(11.28, 0.60, 1.98, 5.98, "外部 AI 平台：Dify", "#7e22ce", "#fdfaff")

# Frontend
card(0.28, 1.07, 1.50, 0.62, "", [], "#93c5fd", "#ffffff")
icon_cap(0.42, 1.16)
icon_user(1.25, 1.14, "#16a34a")
add_text(0.30, 1.48, 0.65, 0.15, "学生端用户", 6.2)
add_text(1.13, 1.48, 0.65, 0.15, "教师端用户", 6.2)
connector(1.02, 1.68, 1.02, 2.12, label="访问", lx=1.07, ly=1.82)

front = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 0.19, 2.12, 1.70, 4.16, "#ffffff", "#2563eb", 1.0)
icon_vue(0.34, 2.28)
add_multiline(0.70, 2.22, 1.05, 0.45, ["agent-training-web", "Vue 3 / Vite / TypeScript"], "#0f172a", "#475569", 8, 6.2)
card(0.30, 2.80, 1.46, 1.44, "核心页面", ["任务管理", "工作流编辑器", "实验执行", "Trace 审计", "教师看板", "学生演练"], "#60a5fa", "#f8fbff", "#1e293b")
card(0.30, 4.60, 1.46, 1.36, "前端能力", ["Pinia", "Vue Router", "Element Plus", "Vue Flow", "Tailwind CSS", "ECharts"], "#60a5fa", "#f8fbff", "#1e293b")

# Backend
dashed_box(2.66, 0.98, 5.75, 3.88, "#15803d")
gateway = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 2.82, 1.13, 5.38, 0.58, "#fffdf5", "#f59e0b", 1.0)
icon_cloud(2.95, 1.27)
add_multiline(3.58, 1.18, 1.15, 0.36, ["service-gateway", "统一入口 / 路由 / 鉴权入口", "Port 8080"], "#111827", "#334155", 8, 5.8)
for i, label in enumerate(["路由转发", "统一鉴权", "限流熔断", "异常处理", "日志追踪"]):
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, 5.05 + i * 0.62, 1.30, 0.50, 0.20, "#fff7ed", "#f59e0b", 0.7)
    add_text(5.07 + i * 0.62, 1.315, 0.46, 0.12, label, 5.0, False, "#713f12")
add_text(5.36, 1.80, 0.45, 0.14, "路由分发", 5.8, False, "#334155")

service_data = [
    (2.76, 2.08, 0.92, icon_clipboard, "service-task", ["任务管理", "Dify App 管理"]),
    (3.86, 2.08, 1.02, icon_flask, "service-lab", ["学生工作流", "EXPERIMENT / STANDARD", "App Pool 分配"]),
    (5.07, 2.08, 1.02, icon_monitor, "service-execution", ["执行审计", "Trace 跟踪"]),
    (6.28, 2.08, 0.92, icon_group, "service-user", ["用户 / 权限", "审计日志"]),
    (7.35, 2.08, 0.96, icon_cube, "service-dify\n-admin", ["Dify Console 能力", "应用 / 知识库", "API Key 管理"]),
]
for x, y, w, fn, title, body in service_data:
    s = shape(MSO_SHAPE.ROUNDED_RECTANGLE, x, y, w, 1.23, "#ffffff", "#65a30d", 0.9)
    fn(x + 0.08, y + 0.16)
    add_text(x + 0.32, y + 0.17, w - 0.34, 0.30, title, 6.1, True, "#111827", PP_ALIGN.LEFT)
    for idx, b in enumerate(body):
        add_text(x + 0.12, y + 0.55 + idx * 0.22, w - 0.18, 0.15, "• " + b, 5.8, False, "#1f2937", PP_ALIGN.LEFT)

api = card(2.80, 3.50, 5.30, 0.30, "agent-training-api（Feign Client / DTO）", [], "#2563eb", "#eff6ff")
common = card(2.80, 3.96, 5.30, 0.30, "agent-training-common（实体 / 工具 / PageResult / MapStruct-Plus）", [], "#8b5cf6", "#faf5ff")
infra = card(2.80, 4.39, 4.60, 0.43, "agent-training-infrastructure", ["Dify SDK Client 封装；Console SDK：Cookie / CSRF；Published SDK：API Key"], "#64748b", "#ffffff", "#334155")

for x in [3.22, 4.37, 5.58, 6.74, 7.86]:
    connector(x, 1.88, x, 2.08)
    connector(x, 3.31, x, 3.50)
    connector(x, 3.80, x, 3.96)

# Workflow strategy
save = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 2.82, 5.50, 1.12, 0.88, "#f0fdf4", "#16a34a", 0.9)
shape(MSO_SHAPE.OVAL, 2.96, 5.62, 0.21, 0.21, "#16a34a", "#16a34a", 0)
add_text(2.995, 5.635, 0.14, 0.12, "1", 7, True, "#ffffff")
add_text(3.18, 5.62, 0.52, 0.15, "保存策略", 7.2, True, "#15803d")
add_multiline(2.98, 5.90, 0.78, 0.27, ["前端 graph_data", "直存 JSONB"], "#1f2937", "#1f2937", 6.0, 6.0)
icon_db(3.18, 6.17, "#15803d")

flow = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 4.10, 5.50, 2.10, 0.88, "#fff7ed", "#ea580c", 0.9)
shape(MSO_SHAPE.OVAL, 4.23, 5.62, 0.21, 0.21, "#ea580c", "#ea580c", 0)
add_text(4.265, 5.635, 0.14, 0.12, "2", 7, True, "#ffffff")
add_text(4.53, 5.62, 0.54, 0.15, "执行流程", 7.2, True, "#c2410c")
for i, t in enumerate(["① 取 Draft Hash", "② 注入本地 JSON（graph_data）", "③ 更新 Dify Draft", "④ Run（同步 / 流式执行）"]):
    add_text(4.22, 5.86 + i * 0.135, 1.66, 0.12, t, 5.35, False, "#1f2937", PP_ALIGN.LEFT)

lock = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 6.39, 5.50, 1.14, 0.88, "#fff7ed", "#ea580c", 0.9)
shape(MSO_SHAPE.ARC, 6.56, 5.63, 0.25, 0.23, "#ffffff", "#1d4ed8", 1.5)
shape(MSO_SHAPE.ROUNDED_RECTANGLE, 6.53, 5.76, 0.32, 0.28, "#1d4ed8", "#1d4ed8", 0)
add_text(6.83, 5.68, 0.48, 0.15, "并发控制", 7.2, True, "#1d4ed8")
add_multiline(6.56, 5.98, 0.75, 0.28, ["Redis 锁 +", "Running Registry"], "#1f2937", "#1f2937", 6.0, 6.0)
connector(4.38, 5.50, 4.38, 3.31)

# Data layer
pg = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 9.15, 1.27, 1.36, 1.02, "#ffffff", "#2563eb", 0.9)
icon_db(9.23, 1.47, "#2563eb")
add_text(9.61, 1.43, 0.72, 0.16, "PostgreSQL", 7.5, True, "#1d4ed8")
add_text(9.55, 1.72, 0.84, 0.28, "业务数据 /\ngraph_data JSONB", 5.7, False, "#1f2937")
add_text(9.62, 2.11, 0.70, 0.16, "Port: 5434", 5.8, False, "#1d4ed8")
rd = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 9.15, 2.78, 1.36, 1.02, "#fffafa", "#dc2626", 0.9)
icon_redis(9.25, 3.00)
add_text(9.70, 2.94, 0.48, 0.16, "Redis", 7.7, True, "#dc2626")
add_text(9.55, 3.24, 0.82, 0.28, "运行锁 / 认证缓存\nApp Pool 状态", 5.5, False, "#1f2937")
add_text(9.63, 3.62, 0.70, 0.16, "Port: 16379", 5.8, False, "#dc2626")
nacos = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 9.15, 4.18, 1.36, 1.02, "#ffffff", "#7c3aed", 0.9)
add_text(9.26, 4.46, 0.48, 0.18, "NACOS", 7.2, True, "#2563eb")
add_text(9.78, 4.36, 0.42, 0.16, "Nacos", 7.5, True, "#6d28d9")
add_text(9.68, 4.64, 0.62, 0.26, "服务注册 /\n配置中心", 5.7, False, "#1f2937")
add_text(9.63, 5.03, 0.70, 0.16, "Port: 8848", 5.8, False, "#6d28d9")
docker = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 8.98, 5.45, 1.66, 1.02, "#ffffff", "#2563eb", 0.9)
icon_docker(9.18, 5.66)
add_multiline(9.62, 5.64, 0.80, 0.62, ["本地基础设施", "docker-compose up -d", "PostgreSQL / Redis / Nacos"], "#1d4ed8", "#1f2937", 7.0, 5.8)

# Dify layer
console = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 11.47, 1.31, 1.62, 1.56, "#ffffff", "#7e22ce", 0.9)
icon_dify(11.62, 1.55, "#2563eb")
add_multiline(11.92, 1.52, 0.92, 0.32, ["Dify Console API", "（管理侧）"], "#312e81", "#312e81", 7.6, 6.2)
for i, t in enumerate(["应用 CRUD", "API Key 管理", "Draft 同步 / Draft Run", "知识库管理等"]):
    add_text(11.68, 2.00 + i * 0.21, 1.16, 0.14, "• " + t, 5.9, False, "#1f2937", PP_ALIGN.LEFT)
connector(11.62, 3.12, 12.96, 3.12, "#7e22ce", True, 1.0)
published = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 11.47, 3.32, 1.62, 1.56, "#ffffff", "#7e22ce", 0.9)
icon_dify(11.62, 3.56, "#7c3aed")
add_multiline(11.92, 3.53, 0.96, 0.32, ["Dify Published API", "（运行侧）"], "#312e81", "#312e81", 7.6, 6.2)
for i, t in enumerate(["Workflow Run", "阻塞 / 流式执行", "文件上传 / App Info", "运行状态 / 日志等"]):
    add_text(11.68, 4.00 + i * 0.21, 1.18, 0.14, "• " + t, 5.9, False, "#1f2937", PP_ALIGN.LEFT)
pool = shape(MSO_SHAPE.ROUNDED_RECTANGLE, 11.47, 5.42, 1.62, 0.95, "#ffffff", "#7e22ce", 0.9)
icon_group(11.60, 5.65)
add_text(11.93, 5.64, 0.95, 0.16, "Dify App Pool（应用池）", 6.8, True, "#312e81")
add_text(11.78, 5.98, 1.00, 0.14, "动态分配 → 执行 → 释放", 5.9, False, "#1f2937")
for i, t in enumerate(["App-1", "App-2", "•••", "App-N"]):
    shape(MSO_SHAPE.ROUNDED_RECTANGLE, 11.56 + i * 0.38, 6.20, 0.32, 0.16, "#f8fbff", "#2563eb", 0.6)
    add_text(11.57 + i * 0.38, 6.215, 0.30, 0.09, t, 4.5, False, "#1d4ed8")

# Main data flows
connector(1.90, 3.60, 2.54, 3.60, "#111827", False, 1.2, "HTTP\n/SSE\n/api/**", 2.05, 3.18)
connector(8.42, 1.75, 9.15, 1.75, "#111827", False, 1.0, "读写数据", 8.50, 1.52)
connector(8.42, 3.28, 9.15, 3.28, "#111827", False, 1.0, "读写缓存 /\n分布式锁", 8.47, 2.98)
connector(8.42, 4.70, 9.15, 4.70, "#111827", False, 1.0, "注册服务 /\n获取配置", 8.47, 4.40)
connector(7.40, 4.60, 8.98, 5.95, "#111827", True, 1.0, "调用 Dify SDK", 7.67, 4.78)
connector(10.72, 2.20, 11.47, 2.20, "#7e22ce", True, 1.2, "Console SDK\nCookie/CSRF\n调用", 10.75, 1.84)
connector(10.72, 4.15, 11.47, 4.15, "#7e22ce", True, 1.2, "Published SDK\nAPI Key\n调用", 10.72, 3.80)
connector(10.64, 5.96, 11.47, 5.96, "#2563eb", True, 1.2)
connector(12.28, 4.88, 12.28, 5.42, "#7e22ce", True, 1.1, "分配 / 释放\nApp 实例", 12.36, 5.02)

# Legend
shape(MSO_SHAPE.ROUNDED_RECTANGLE, 0.07, 6.94, 13.17, 0.43, "#ffffff", "#1f2937", 0.8)
connector(0.28, 7.16, 0.78, 7.16, "#111827")
add_text(0.87, 7.06, 0.72, 0.18, "直接调用", 5.8)
connector(1.82, 7.16, 2.32, 7.16, "#111827", True)
add_text(2.42, 7.06, 1.02, 0.18, "服务注册 / 配置获取", 5.8)
connector(3.72, 7.16, 4.22, 7.16, "#7e22ce", True)
add_text(4.32, 7.06, 1.02, 0.18, "SDK 调用（外部 API）", 5.8)
connector(5.70, 7.16, 6.20, 7.16, "#2563eb", True)
add_text(6.30, 7.06, 1.02, 0.18, "资源分配 / 状态交互", 5.8)
add_text(8.68, 7.06, 3.98, 0.18, "说明：SSE（Server-Sent Events）用于实时日志与执行状态推送", 5.8)

prs.save(OUT)
print(OUT)
