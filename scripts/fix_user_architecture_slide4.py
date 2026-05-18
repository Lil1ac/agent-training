from pathlib import Path

from pptx import Presentation
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.util import Pt


SRC = Path(r"D:\学习\毕业设计\毕业论文\system-architecture-editable-polished.pptx")
OUT = Path(r"D:\prog\agent-training\tmp\system-architecture-editable-polished-fixed.pptx")


def set_shape_text(shape, text, title_size=13, body_size=11):
    tf = shape.text_frame
    tf.clear()
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    lines = text.split("\n")
    for idx, line in enumerate(lines):
        p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
        p.alignment = PP_ALIGN.CENTER
        r = p.add_run()
        r.text = line
        r.font.name = "Microsoft YaHei"
        r.font.size = Pt(title_size if idx == 0 else body_size)
        r.font.bold = idx == 0


prs = Presentation(SRC)
slide = prs.slides[3]

updates = {
    9: ("认证与权限控制\nJWT鉴权 / 身份映射 / 角色判断", 13, 10.5),
    14: ("service-lab\n实训编排 / 校验 / 运行", 12.5, 10.5),
    15: ("service-execution\n执行记录 / Trace / Snapshot\nError / 统计复盘", 12.0, 9.2),
    18: ("运行前检查\n任务状态 / 步骤条件 / 用户运行锁", 12.5, 10.2),
    19: ("草稿同步\ngraph_data → Dify Draft", 12.5, 10.5),
    20: ("App Pool应用池\n槽位分配 / 释放 / 状态维护", 12.5, 10.2),
    21: ("SSE事件解析\n节点事件 → 执行状态 / 日志", 12.5, 10.0),
    22: ("状态推送\n执行状态 / 日志 → 前端展示", 12.5, 10.0),
    24: ("Dify Console SDK\n应用管理 / API Key\n草稿同步 / Draft Run", 12.0, 9.6),
    25: ("Dify Published SDK\nWorkflow运行 / 流式响应\n文件上传 / App信息", 12.0, 9.6),
    26: ("Dify管理能力\n应用 / 知识库 / 模型配置 / 插件能力", 12.0, 10.0),
    29: ("Redis\n运行锁 / 认证缓存\nApp Pool状态 / 运行状态", 12.0, 9.8),
    40: ("说明：本图突出系统自身业务架构，Dify作为底层工作流与插件能力来源；学生侧运行通过“运行前同步 + App Pool应用池 + SSE事件解析 + 状态推送”形成闭环，执行记录由 service-execution 统一写入与复盘。", 9.0, 9.0),
}

for idx, (text, title_size, body_size) in updates.items():
    set_shape_text(slide.shapes[idx], text, title_size, body_size)

OUT.parent.mkdir(parents=True, exist_ok=True)
prs.save(OUT)
print(OUT)
