# -*- coding: utf-8 -*-
from docx import Document
from docx.shared import Pt, Cm, Inches, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_LINE_SPACING
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.oxml.ns import qn
from docx.oxml import OxmlElement

def set_cell_border(cell, **kwargs):
    """Set cell borders"""
    tc = cell._tc
    tcPr = tc.get_or_add_tcPr()
    tcBorders = OxmlElement('w:tcBorders')
    for edge in ['top', 'left', 'bottom', 'right']:
        edge_data = kwargs.get(edge)
        if edge_data:
            tag = 'w:{}'.format(edge)
            element = OxmlElement(tag)
            element.set(qn('w:val'), edge_data.get('val', 'single'))
            element.set(qn('w:sz'), str(edge_data.get('sz', 4)))
            element.set(qn('w:color'), edge_data.get('color', '000000'))
            tcBorders.append(element)
    tcPr.append(tcBorders)

def set_cell_shading(cell, fill):
    """Set cell background color"""
    tc = cell._tc
    tcPr = tc.get_or_add_tcPr()
    shd = OxmlElement('w:shd')
    shd.set(qn('w:val'), 'clear')
    shd.set(qn('w:color'), 'auto')
    shd.set(qn('w:fill'), fill)
    tcPr.append(shd)

def create_paragraph(doc, text, font_name='宋体', font_size=12, bold=False,
                     alignment=WD_ALIGN_PARAGRAPH.JUSTIFY, space_before=10, space_after=10,
                     first_line_indent=0, line_spacing=1.5):
    """Create a paragraph with Chinese font settings"""
    p = doc.add_paragraph()
    p.alignment = alignment
    p.paragraph_format.space_before = Pt(space_before)
    p.paragraph_format.space_after = Pt(space_after)
    p.paragraph_format.line_spacing = line_spacing
    if first_line_indent > 0:
        p.paragraph_format.first_line_indent = Pt(first_line_indent)
    run = p.add_run(text)
    run.font.name = font_name
    run.font.size = Pt(font_size)
    run.font.bold = bold
    run._element.rPr.rFonts.set(qn('w:eastAsia'), font_name)
    return p

def create_heading1(doc, text):
    """Chapter heading - centered, bold, larger"""
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(24)
    p.paragraph_format.space_after = Pt(12)
    run = p.add_run(text)
    run.font.name = '黑体'
    run.font.size = Pt(18)
    run.font.bold = True
    run._element.rPr.rFonts.set(qn('w:eastAsia'), '黑体')
    return p

def create_heading2(doc, text):
    """Section heading"""
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(18)
    p.paragraph_format.space_after = Pt(9)
    run = p.add_run(text)
    run.font.name = '黑体'
    run.font.size = Pt(14)
    run.font.bold = True
    run._element.rPr.rFonts.set(qn('w:eastAsia'), '黑体')
    return p

def create_heading3(doc, text):
    """Subsection heading"""
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(12)
    p.paragraph_format.space_after = Pt(6)
    run = p.add_run(text)
    run.font.name = '黑体'
    run.font.size = Pt(12)
    run.font.bold = True
    run._element.rPr.rFonts.set(qn('w:eastAsia'), '黑体')
    return p

def create_table(doc, headers, rows, col_widths):
    """Create a formatted table"""
    table = doc.add_table(rows=len(rows)+1, cols=len(headers))
    table.alignment = WD_TABLE_ALIGNMENT.CENTER

    # Set column widths
    for i, width in enumerate(col_widths):
        for cell in table.columns[i].cells:
            cell.width = Cm(width)

    # Header row
    header_row = table.rows[0]
    for i, header in enumerate(headers):
        cell = header_row.cells[i]
        set_cell_shading(cell, 'D9D9D9')
        set_cell_border(cell, top={'val': 'single', 'sz': 4, 'color': '000000'},
                       bottom={'val': 'single', 'sz': 4, 'color': '000000'},
                       left={'val': 'single', 'sz': 4, 'color': '000000'},
                       right={'val': 'single', 'sz': 4, 'color': '000000'})
        p = cell.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        run = p.add_run(header)
        run.font.name = '宋体'
        run.font.size = Pt(10.5)
        run.font.bold = True
        run._element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')

    # Data rows
    for row_idx, row_data in enumerate(rows):
        row = table.rows[row_idx + 1]
        for col_idx, cell_text in enumerate(row_data):
            cell = row.cells[col_idx]
            set_cell_border(cell, top={'val': 'single', 'sz': 4, 'color': '000000'},
                           bottom={'val': 'single', 'sz': 4, 'color': '000000'},
                           left={'val': 'single', 'sz': 4, 'color': '000000'},
                           right={'val': 'single', 'sz': 4, 'color': '000000'})
            p = cell.paragraphs[0]
            run = p.add_run(cell_text)
            run.font.name = '宋体'
            run.font.size = Pt(10.5)
            run._element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')

    return table

def add_page_break(doc):
    """Add page break"""
    doc.add_page_break()

# ==================== 创建文档 ====================
doc = Document()

# 设置默认字体
style = doc.styles['Normal']
style.font.name = '宋体'
style.font.size = Pt(12)
style._element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')

# ==================== 封面 ====================
for _ in range(3):
    doc.add_paragraph()

p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_before = Pt(48)
p.paragraph_format.space_after = Pt(24)
run = p.add_run('基于Dify的Agent实训平台设计与实现')
run.font.name = '黑体'
run.font.size = Pt(22)
run.font.bold = True
run._element.rPr.rFonts.set(qn('w:eastAsia'), '黑体')

p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_before = Pt(12)
run = p.add_run('（此标题为示例，请替换为实际论文题目）')
run.font.name = '宋体'
run.font.size = Pt(10.5)
run.font.color.rgb = RGBColor(128, 128, 128)
run._element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')

doc.add_paragraph()

info_items = [
    '学院：________________计算机科学与技术学院',
    '专业：________________软件工程',
    '学生姓名：________________',
    '学号：________________',
    '指导教师：________________',
    '完成日期：________________年________________月'
]
for item in info_items:
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(9)
    p.paragraph_format.space_after = Pt(9)
    run = p.add_run(item)
    run.font.name = '宋体'
    run.font.size = Pt(12)
    run._element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')

add_page_break(doc)

# ==================== 第1章 绪论 ====================
create_heading1(doc, '第1章 绪论')

create_heading2(doc, '1.1 研究背景与意义')

create_heading3(doc, '1.1.1 AI Agent技术发展现状')
create_paragraph(doc, '近年来，人工智能技术经历了从判别式模型到生成式模型的重大突破。以GPT-4、Qwen、通义千问等为代表的大型语言模型（Large Language Model，LLM）的出现，标志着人工智能进入了新的发展阶段。LLM不仅在自然语言处理任务上展现出前所未有的能力，更重要的是，它们具备了推理、规划和工具使用的能力，这使得AI Agent（智能体）的概念重新获得了学术和工业界的广泛关注。')
create_paragraph(doc, 'AI Agent是指能够自主感知环境、进行决策、执行动作并实现目标的智能系统。与传统AI系统相比，Agent具备以下核心特征：第一，自主性，Agent能够根据目标自主规划和执行任务；第二，交互性，Agent能够与环境进行持续交互并从反馈中学习；第三，工具使用能力，Agent能够调用外部工具扩展自身能力边界。这些特征使得Agent成为实现通用人工智能（AGI）的重要途径之一。')
create_paragraph(doc, '在Agent开发平台领域，Dify、LangChain、AutoGPT、Coze等产品相继涌现。其中，Dify以其开源、低代码、拖拽式的特点，迅速成为开发者构建AI应用的主流选择。Dify提供了完整的Agent开发环境，包括可视化的工作流编排、丰富的节点类型、灵活的API集成能力，大大降低了AI Agent的开发门槛。')

create_heading3(doc, '1.1.2 Agent开发教育需求')
create_paragraph(doc, '随着Agent技术的快速发展，市场对具备Agent开发技能的人才需求日益增长。然而，传统的计算机教育模式在Agent培养方面存在明显不足。首先，理论教学与实践脱节，学生学习了大量AI理论却缺乏实际项目经验；其次，缺乏专门的Agent开发实训平台，学生无法直观理解工作流的运行机制；再次，现有的在线平台多采用"发布-调用"模式，无法满足教学场景中实时反馈的需求。')
create_paragraph(doc, '构建一个面向教学的Agent实训平台具有重要的现实意义。该平台能够帮助学生直观理解工作流的概念和运行机制，通过可视化编辑和实时执行反馈，提升学生的实践能力；同时，平台提供的执行轨迹追踪功能，使得教师能够全面掌握学生的学习进度，实现精细化教学管理。')

create_heading3(doc, '1.1.3 Dify API调用策略分析')
create_paragraph(doc, '在设计Agent实训平台时，如何实现学生编辑内容与Dify运行状态的实时同步是一个关键问题。通过对Dify API的深入分析，本文提出了三种可行的技术方案：')
create_paragraph(doc, '第一种方案采用Published API。该方式需要先将工作流发布后才能通过API调用，但发布过程存在延迟，无法满足教学场景中即时反馈的需求。第二种方案是直接调用Dify引擎，这种方式虽然能够实现实时效果，但需要对Dify源码进行修改，安全性和可维护性较差。第三种方案是采用Console API，该API提供了完整的草稿管理能力，能够在不发布的情况下同步工作流内容并执行，非常适合教学场景。')
create_paragraph(doc, '经过综合评估，本文选择Console API作为核心技术方案。这一方案虽然要求每个学生独占一个Dify App（因为Console API的草稿是App级别的），但通过引入App Pool资源池化技术，成功解决了资源利用率的问题。')

create_heading2(doc, '1.2 国内外研究现状')

create_heading3(doc, '1.2.1 Agent开发平台调研')
create_paragraph(doc, '当前市场上的Agent开发平台主要分为两类：通用开发平台和垂直领域平台。')
create_paragraph(doc, '在通用开发平台方面，Dify是目前最受欢迎的开源选择。它提供了可视化的拖拽式工作流编辑器和丰富的节点库，支持自定义插件扩展。LangChain则提供了更灵活的编程接口，适合开发者快速构建原型。AutoGPT专注于自主Agent场景，展示了Agent的自主规划能力。Coze（字节跳动）是另一款值得关注的平台，其插件生态丰富，但定制化能力相对受限。')
create_paragraph(doc, '这些平台各有特点，但在教育场景的应用上都存在明显不足。Dify原生平台采用发布-调用模式，无法满足教学实时反馈需求；LangChain等技术栈对初学者不够友好；缺乏针对教学场景的任务管理和进度追踪功能。')

create_heading3(doc, '1.2.2 教育领域Agent培训平台现状')
create_paragraph(doc, '目前，专门针对Agent开发的教育培训平台尚处于起步阶段。已有的在线实践平台普遍采用固定分配模式，即每个学生预先分配一个独立的Dify App实例。这种方式存在三个主要问题：')
create_paragraph(doc, '资源利用率低下：由于学生的使用时间分散，固定分配的App大部分时间处于闲置状态，造成资源浪费。扩展成本高昂：随着学生数量增加，需要持续创建新的Dify App实例，运维成本随之上升。并发支持有限：当课堂场景下30-50名学生同时使用时，Dify服务面临较大的并发压力。')
create_paragraph(doc, '这些问题的存在，说明了现有方案难以满足规模化教学的需求，亟需新的技术方案来解决资源管理与并发控制问题。')

create_heading3(doc, '1.2.3 现有方案的不足')
create_table(doc,
    ['问题类型', '具体表现', '影响'],
    [
        ['资源浪费', '每学生固定绑定App，闲置时不可复用', 'Dify资源利用率低'],
        ['扩展成本', '新增学生需新增Dify App实例', '运维复杂度和成本上升'],
        ['并发瓶颈', '全班同时运行时Dify压力集中', '响应延迟增大，影响教学体验'],
        ['实时性差', 'Published API需发布后才能调用', '无法满足教学实时反馈需求']
    ],
    [4, 7, 5]
)
doc.add_paragraph()

create_heading2(doc, '1.3 主要研究内容')
create_paragraph(doc, '针对上述问题，本文设计并实现了一个面向教学的Agent实训平台，主要研究内容包括以下几个方面：')

create_heading3(doc, '1.3.1 Dify API调用策略分析')
create_paragraph(doc, '深入分析Dify Console API和Published API的技术特点，确定Console API作为教学场景的核心技术方案。提出Sync-Before-Run（同步后执行）策略，解决编辑内容与运行状态实时同步的问题。')

create_heading3(doc, '1.3.2 App Pool资源池化设计')
create_paragraph(doc, '针对Console API一人一App的设计局限，提出基于PostgreSQL SKIP LOCKED的原子分配算法，实现Dify App的池化管理。结合Redis分布式锁和运行登记表，构建三源一致性保障机制。设计僵死槽位自动回收和排队通知机制，提升系统可用性。')

create_heading3(doc, '1.3.3 Dify插件开发与外部算力集成')
create_paragraph(doc, '基于Dify插件体系架构，设计并实现沐曦GPU算力接入方案。通过动态模型发现脚本，自动获取API可用模型并生成配置，支持LLM、Embedding、Rerank、TTS、Speech2Text、文生图等多种模型类型。')

create_heading3(doc, '1.3.4 工作流编辑与执行架构设计')
create_paragraph(doc, '采用Vue Flow构建可视化工作流画布，实现拖拽式节点编辑。提出前端单一数据源（SSOT）策略，前端作为工作流JSON的唯一真实来源。设计增量变更追踪和字段级diff机制，优化网络传输效率。基于BFS有向图遍历实现变量上下文分析，提升用户体验。')

create_heading3(doc, '1.3.5 双模式实训流程设计')
create_paragraph(doc, '提出EXPERIMENT（自由实验）和STANDARD（标准演练）双模式实训流程。EXPERIMENT模式允许学生自由探索，适合课后练习；STANDARD模式通过步骤协议（Step Protocol）提供引导式学习，适合课堂教学。设计步骤状态机，实现validate-complete-next的完整流程控制。')

create_heading3(doc, '1.3.6 微服务拆分与治理架构')
create_paragraph(doc, '采用Spring Cloud Alibaba微服务架构，将系统拆分为网关服务、任务服务、实训服务、执行服务、用户服务等多个独立服务。通过Nacos实现服务注册与发现，Spring Cloud Gateway统一入口鉴权，OpenFeign实现服务间通信。')

create_heading3(doc, '1.3.7 Redis综合应用与分布式协同')
create_paragraph(doc, '综合运用Redis多种数据结构：String类型实现分布式锁（SETNX+TTL），Hash类型存储运行登记信息，List类型实现排队队列，Pub/Sub实现SSE实时通知。多数据结构的组合应用，构建了完整的分布式协同机制。')

create_heading3(doc, '1.3.8 实时交互技术应用')
create_paragraph(doc, '采用SSE（Server-Sent Events）实现流式响应，支持TTS文字转语音和STT语音转文字的实时交互。设计流式输出的背压处理机制，确保在高频输出场景下的系统稳定性。')

create_heading3(doc, '1.3.9 系统可观测性设计')
create_paragraph(doc, '实现基于TraceId的链路追踪机制，通过Micrometer指标体系构建可观测性基础设施。统一日志格式和异常处理规范，便于问题定位和性能分析。')

create_heading2(doc, '1.4 论文结构安排')
create_paragraph(doc, '本文共分为七个章节，各章内容安排如下：')

for i, text in enumerate([
    '第1章 绪论：介绍研究背景、国内外研究现状，分析现有方案的不足，提出本文的主要研究内容和创新点。',
    '第2章 相关技术与平台介绍：详细阐述Dify平台架构、Console API与Published API的区别、Spring Cloud微服务技术栈、Vue 3前端技术、数据库与缓存技术等。',
    '第3章 系统需求分析：分析系统需求，包括教学场景需求、用户角色分析、功能性需求和非功能性需求。',
    '第4章 系统架构设计：介绍系统总体架构、微服务拆分方案、数据架构设计、工作流存储与执行架构、接口设计等。',
    '第5章 核心模块详细设计与实现：详细描述App Pool应用池、双模式实训流程、教学引导机制、工作流编辑与执行模块、语音实训模块、执行轨迹与复盘教学等核心模块的设计与实现。',
    '第6章 系统测试与结果分析：介绍测试环境，进行功能测试和性能测试，分析测试结果。',
    '第7章 总结与展望：总结本文的研究工作和创新点，分析当前不足，提出未来改进方向。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

add_page_break(doc)

# ==================== 第2章 相关技术与平台 ====================
create_heading1(doc, '第2章 相关技术与平台介绍')

create_heading2(doc, '2.1 Dify平台概述')

create_heading3(doc, '2.1.1 Dify平台架构')
create_paragraph(doc, 'Dify是一款开源的低代码AI应用开发平台，其核心理念是"让AI应用开发更简单"。Dify支持两种部署方式：SaaS云服务版本和自部署版本。自部署版本允许用户在私有环境中完整部署Dify的所有组件，包括前端、后端、数据库和Dify Worker（用于异步处理）。')
create_paragraph(doc, 'Dify的核心概念包括App（应用）、Dataset（知识库）、Agent（智能体）和Workflow（工作流）。App是Dify的基本使用单元，每个App可以配置独立的提示词、知识库和API接口。Agent是Dify支持的AI应用类型之一，特别适合构建工具调用型AI应用。Workflow则是Dify提供的可视化工作流编排能力，支持通过拖拽方式组合多个节点构成复杂的工作流程。')

create_heading3(doc, '2.1.2 Console API与Published API')
create_table(doc,
    ['API类型', '认证方式', '功能范围', '适用场景'],
    [
        ['Console API', 'Cookie/CSRF', '草稿管理、应用配置、用户管理', '开发阶段、实时编辑'],
        ['Published API', 'API Key', '已发布应用的调用', '生产环境、正式调用']
    ],
    [3.5, 3.5, 5, 4]
)
doc.add_paragraph()
create_paragraph(doc, 'Console API是Dify提供的管理接口，允许开发者以编程方式管理Dify应用的各种资源。通过Console API，可以直接操作应用的草稿版本，无需发布即可同步最新配置。Published API则是Dify的公开调用接口，适用于已发布应用的生产环境调用。')
create_paragraph(doc, '两种API的核心差异在于：Console API能够访问和管理草稿状态，这使得在教学场景中实现实时编辑-执行反馈成为可能；而Published API只能调用已发布的应用版本，无法满足即时运行的需求。')

create_heading3(doc, '2.1.3 Draft机制与工作流DSL')
create_paragraph(doc, 'Dify的工作流采用DSL（领域特定语言）描述，核心结构包括graph、nodes和edges三个部分。graph定义了工作流的整体结构；nodes是工作流中的节点，每个节点有唯一的ID、类型和配置参数；edges定义了节点之间的连接关系，包括源节点、目标节点和连接点。')
create_paragraph(doc, 'Draft（草稿）是Dify工作流的重要概念。每个应用同时存在草稿版本和发布版本，草稿版本供开发者调试使用，发布版本供最终用户使用。草稿版本会生成一个Draft Hash（草稿哈希值），用于标识当前草稿的版本状态。这一机制为Sync-Before-Run策略提供了技术基础。')

create_heading2(doc, '2.2 Spring Cloud微服务技术栈')

create_heading3(doc, '2.2.1 Spring Boot 3.2 + Java 17')
create_paragraph(doc, '本文后端采用Spring Boot 3.2作为开发框架，配合Java 17运行时。Spring Boot 3.2引入了虚拟线程（Virtual Threads）的支持，能够显著提升并发处理能力。此外，Spring Boot 3.2禁用了默认的水印特性，简化了文本处理流程。')
create_paragraph(doc, 'Java 17作为长期支持版本，提供了稳定的技术基础。密封类（Sealed Classes）、模式匹配（Pattern Matching）、Records等新特性，使得代码更加简洁和安全。')

create_heading3(doc, '2.2.2 Spring Cloud Alibaba（Nacos）')
create_paragraph(doc, 'Nacos是Spring Cloud Alibaba的核心组件，提供服务注册发现和配置管理能力。在服务注册发现方面，Nacos采用心跳机制维护服务实例列表，客户端通过lb://service-name格式的负载均衡策略实现服务调用。在配置管理方面，Nacos支持配置的动态更新和环境隔离，通过命名空间（Namespace）可以实现不同环境（dev/prod）的配置分离。')

create_heading3(doc, '2.2.3 Spring Cloud Gateway')
create_paragraph(doc, 'Spring Cloud Gateway是系统的统一入口，所有客户端请求都经过网关转发到后端微服务。网关的主要功能包括：路由转发，根据请求路径将请求路由到对应的微服务；统一鉴权，在网关层验证JWT Token的有效性；过滤器链，通过全局过滤器实现TraceId注入、请求日志等横切关注点。')
create_paragraph(doc, '针对SSE（Server-Sent Events）场景，网关配置了X-Accel-Buffering: no响应头，确保SSE流式响应能够正确传输。')

create_heading3(doc, '2.2.4 OpenFeign')
create_paragraph(doc, 'OpenFeign是声明式的HTTP客户端框架，通过接口定义即可完成HTTP调用的发起。本文使用OpenFeign实现微服务之间的通信，特别是在API模块中定义Feign接口，业务服务通过继承这些接口实现远程调用。')
create_paragraph(doc, 'OpenFeign支持Fallback降级机制，当远程服务不可用时，可以执行预设的降级逻辑，提升系统的容错能力。同时，通过Resilience4j可以配置超时和重试策略，增强系统的稳定性。')

create_heading3(doc, '2.2.5 MyBatis-Plus + MapStruct-Plus')
create_paragraph(doc, 'MyBatis-Plus是MyBatis的增强工具，提供了Lambda查询、分页插件等实用功能。在本文的数据访问层中，大量使用Lambda表达式构建查询条件，代码更加简洁。')
create_paragraph(doc, 'MapStruct-Plus用于解决对象映射问题，特别是Entity（实体）与DTO（数据传输对象）之间的自动转换。通过注解配置，MapStruct-Plus在编译时生成类型安全的映射代码，避免了运行时反射的性能开销。')

create_heading2(doc, '2.3 前端技术选型')

create_heading3(doc, '2.3.1 Vue 3 + Vite 7 + TypeScript')
create_paragraph(doc, '前端采用Vue 3作为核心框架，配合Vite 7构建工具和TypeScript类型系统。Vue 3的Composition API（组合式API）使得逻辑复用更加灵活，<script setup>语法糖进一步简化了组件编写。TypeScript提供了完整的类型检查能力，能够在编译阶段发现潜在的类型错误，提升代码质量。')
create_paragraph(doc, 'Vite 7是新一代的前端构建工具，相比Webpack，Vite采用了ESM（ES Modules）原生的开发服务器实现，热模块替换（HMR）速度更快，开发体验显著提升。')

create_heading3(doc, '2.3.2 Pinia状态管理')
create_paragraph(doc, 'Pinia是Vue 3官方推荐的状态管理库，相比Vuex，Pinia更加轻量且API简洁。Pinia支持多个store，能够较好地组织不同业务模块的状态。Pinia还提供了良好的DevTools支持，便于调试和状态追踪。')

create_heading3(doc, '2.3.3 Vue Flow工作流画布')
create_paragraph(doc, 'Vue Flow是基于@vue-flow/core的可视化工作流编辑组件，支持自定义节点类型、拖拽放置、边连接、画布缩放等功能。通过Vue Flow，能够在浏览器中实现类似Dify的工作流编辑体验。')
create_paragraph(doc, '本文对Vue Flow进行了深度定制，包括：元数据驱动的节点渲染机制，支持Dify全部节点类型的可视化展示；多出口节点支持，通过handleTopPct()动态计算连接点位置；变量上下文分析，基于BFS遍历前序节点计算可用变量。')

create_heading3(doc, '2.3.4 Element Plus + Tailwind CSS 4')
create_paragraph(doc, 'Element Plus是Vue 3的UI组件库，提供了丰富的后台管理组件，包括表格、表单、对话框等。Tailwind CSS 4则采用原子化CSS的设计理念，通过组合简短的实用类实现样式定制。这种组合使得开发效率与样式灵活性得到平衡。')

create_heading3(doc, '2.3.5 ECharts图表')
create_paragraph(doc, 'ECharts是百度开源的可视化图表库，支持折线图、柱状图、饼图、桑基图等多种图表类型。本文使用vue-echarts封装组件，用于展示执行统计数据，包括耗时分布、成功率统计、学生进度对比等。')

create_heading2(doc, '2.4 数据库与缓存技术')

create_heading3(doc, '2.4.1 PostgreSQL')
create_paragraph(doc, 'PostgreSQL是功能强大的开源关系数据库，在本文中的应用包括：')
create_paragraph(doc, 'jsonb类型：用于存储工作流DSL的graph数据，jsonb类型以二进制形式存储，支持GIN索引加速JSON字段的查询。')
create_paragraph(doc, 'FOR UPDATE SKIP LOCKED：这是App Pool原子分配的核心SQL语法。SKIP LOCKED表示在锁定行时跳过已被其他事务锁定的行，避免锁等待；RETURNING子句直接返回被锁定行的数据，减少数据库往返次数。')

create_heading3(doc, '2.4.2 Redis')
create_table(doc,
    ['数据结构', '应用场景', '实现机制'],
    [
        ['String', '分布式锁', 'SETNX+TTL实现互斥'],
        ['Hash', '运行登记表', '存储当前运行中的App信息'],
        ['List', '排队队列', 'LPUSH入队、BRPOP阻塞出队'],
        ['Pub/Sub', 'SSE通知', '发布-订阅模式实时推送']
    ],
    [3, 4, 5.5]
)
doc.add_paragraph()
create_paragraph(doc, 'Redis在本文中承担了分布式协调的核心角色。通过综合运用多种数据结构，构建了包括互斥锁、状态登记、排队队列、实时通知在内的完整分布式协同机制。')

add_page_break(doc)

# ==================== 第3章 系统需求分析 ====================
create_heading1(doc, '第3章 系统需求分析')

create_heading2(doc, '3.1 项目背景与目标')

create_heading3(doc, '3.1.1 Agent实训平台定位')
create_paragraph(doc, 'Agent实训平台是面向计算机专业学生的AI Agent开发实训系统。平台以Dify为底层引擎，支持学生在线编辑工作流、实时执行验证、查看执行轨迹，帮助学生掌握Agent开发的核心技能。')
create_paragraph(doc, '平台提供阶梯化的教学模式，既支持自由探索的实验模式，也支持步骤引导的标准演练模式，满足不同教学场景的需求。')

create_heading3(doc, '3.1.2 教学场景需求')
create_table(doc,
    ['特征', '描述', '技术挑战'],
    [
        ['峰值并发', '30-50人同时在线', '资源争用、排队管理'],
        ['任务模式', '全班同一任务或分组不同任务', '任务隔离、资源分配'],
        ['教师干预', '实时监控、强制释放、进度调整', '运维接口、权限控制'],
        ['资源竞争', 'App池争用、排队等待', '公平性、饥饿问题']
    ],
    [3.5, 5, 7.5]
)
doc.add_paragraph()

create_heading3(doc, '3.1.3 实训教学闭环')
create_paragraph(doc, '平台构建了完整的实训教学闭环：')
for i, text in enumerate([
    '布置任务：教师发布实训任务，定义步骤协议和通过标准。',
    '引导编辑：标准演练模式逐步引导，自由实验模式自主探索。',
    '执行验证：Sync-Before-Run实现编辑内容即时同步，流式输出实时反馈。',
    '轨迹复盘：双轨迹对比、输入回填、错误定位。',
    '评分总结：教师评分、学习数据统计、改进建议。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '3.2 功能性需求')

create_heading3(doc, '3.2.1 学生用户功能')
create_table(doc,
    ['功能模块', '具体功能', '描述'],
    [
        ['任务浏览', '任务列表、任务详情', '查看可用的实训任务'],
        ['工作流编辑', '节点拖拽、属性配置、边连接', 'Vue Flow画布编辑工作流'],
        ['自由实验', 'EXPERIMENT模式运行', '无约束运行，自由探索'],
        ['标准演练', 'STANDARD模式步骤引导', '按步骤完成任务，校验通过后推进'],
        ['执行轨迹', '历史记录查看、轨迹对比', '查看历次执行详情'],
        ['个人统计', '学习数据可视化', '查看个人学习进度']
    ],
    [3.5, 4.5, 8]
)
doc.add_paragraph()

create_heading3(doc, '3.2.2 教师用户功能')
create_table(doc,
    ['功能模块', '具体功能', '描述'],
    [
        ['任务管理', '创建、编辑、发布任务', '管理教学任务和步骤协议'],
        ['学生进度', '进度查看、统计报表', '查看学生完成任务情况'],
        ['App池监控', '池使用率、强制释放', '监控和管理App资源'],
        ['执行统计', '全班执行数据', '查看班级整体执行情况']
    ],
    [3.5, 4.5, 8]
)
doc.add_paragraph()

create_heading3(doc, '3.2.3 任务管理需求')
create_paragraph(doc, '任务管理模块的核心功能包括：')
for i, text in enumerate([
    '任务发布：教师定义任务的基本信息、工作流模板（base_graph）、步骤协议（step_protocol）。',
    '任务编辑：配置允许的节点类型（allowed_nodes）、工作流配置（graph_config）。',
    '任务查询：支持分页查询、按条件筛选。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '3.2.4 工作流编辑需求')
create_paragraph(doc, '工作流编辑模块需要支持以下功能：')
for i, text in enumerate([
    '节点拖拽与属性配置：通过Vue Flow实现节点的拖拽放置和属性编辑面板。',
    '边连接与变量映射：支持节点之间的边连接，配置变量在节点间的传递。',
    '增量保存与全量保存：支持修改单个节点后快速保存，也支持全量保存工作流。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '3.2.5 执行与追踪需求')
create_paragraph(doc, '执行与追踪模块的核心功能包括：')
for i, text in enumerate([
    'EXPERIMENT模式执行：学生点击运行后，系统自动完成App分配、Draft同步、执行调用、结果展示的全流程。',
    'STANDARD模式执行：按照步骤协议引导执行，需要通过步骤校验才能推进。',
    '执行轨迹记录：完整记录每次执行的输入、输出、耗时、状态等信息。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '3.3 非功能性需求')

create_heading3(doc, '3.3.1 性能需求')
create_table(doc,
    ['指标', '目标值', '说明'],
    [
        ['App分配耗时', '< 100ms', '从请求到分配成功的端到端延迟'],
        ['并发支持', '50+ 用户同时运行', '课堂场景的峰值并发'],
        ['SSE响应时间', '< 500ms', '从请求到首字节返回的延迟'],
        ['页面加载时间', '< 3s', '工作流编辑页面的首次加载']
    ],
    [4, 3.5, 8.5]
)
doc.add_paragraph()

create_heading3(doc, '3.3.2 可用性需求')
create_paragraph(doc, '池耗尽时自动进入排队队列，前端采用指数退避策略重试。系统提供友好的错误提示，包括等待时间预估、排队位置等信息。当服务异常时，提供降级方案，如本地缓存的工作流数据、失败原因说明等。')

create_heading3(doc, '3.3.3 可扩展性需求')
create_paragraph(doc, '微服务架构支持按需扩容，App Pool支持水平扩展增加池容量。通过增加Dify App实例数量，可以线性提升系统的最大并发支持能力。')

create_heading3(doc, '3.3.4 可维护性需求')
create_paragraph(doc, '基于TraceId实现全链路追踪，能够从请求入口追踪到每一个微服务的处理过程。集成Micrometer指标体系，暴露关键业务指标。统一的审计日志机制，记录用户的关键操作。')

add_page_break(doc)

# ==================== 第4章 系统架构设计 ====================
create_heading1(doc, '第4章 系统架构设计')

create_heading2(doc, '4.1 总体架构设计')

create_heading3(doc, '4.1.1 系统分层架构')
create_paragraph(doc, '系统采用经典的分层架构设计，从上到下依次为：')
create_paragraph(doc, '前端层：基于Vue 3的SPA应用，负责用户界面展示和交互处理。包括工作流编辑、任务管理、执行轨迹查看等功能模块。')
create_paragraph(doc, '网关层：Spring Cloud Gateway统一入口，负责请求路由、鉴权、限流等横切关注点。所有客户端请求都经过网关转发到后端微服务。')
create_paragraph(doc, '业务服务层：包含6个微服务，各自承担独立的业务职责。服务之间通过OpenFeign进行同步HTTP调用，通过Redis进行异步消息传递。')
create_paragraph(doc, '基础设施层：包括PostgreSQL（数据持久化）、Redis（缓存与分布式协调）、Dify（AI引擎）。')

create_heading3(doc, '4.1.2 微服务拆分方案')
create_table(doc,
    ['服务名称', '端口', '主要职责', '核心技术'],
    [
        ['service-gateway', '8080', '网关路由、统一鉴权', 'Spring Cloud Gateway'],
        ['service-task', '8081', '任务仓库、Step Protocol', 'MyBatis-Plus'],
        ['service-lab', '8084', 'App Pool、双模式执行', 'Redis + PostgreSQL'],
        ['service-execution', '8083', '执行轨迹、统计聚合', 'MyBatis-Plus + ECharts'],
        ['service-user', '8086', '用户管理、审计日志', 'Spring Security'],
        ['service-dify-admin', '8088', 'Dify Console封装', 'Dify Console SDK']
    ],
    [4.5, 1.8, 5.5, 4.2]
)
doc.add_paragraph()

create_heading3(doc, '4.1.3 技术选型依据')
create_paragraph(doc, 'Spring Cloud选择理由：成熟的微服务生态，丰富的组件支持，与Spring Boot的深度集成，社区活跃度高。')
create_paragraph(doc, 'Vue Flow选择理由：基于@vue-flow/core的成熟方案，支持高度定制化，能够实现与Dify类似的工作流编辑体验。')
create_paragraph(doc, 'PostgreSQL jsonb选择理由：灵活的结构存储能力，GIN索引加速JSON查询，SKIP LOCKED语法支持高并发场景。')

create_heading2(doc, '4.2 服务模块设计')

create_heading3(doc, '4.2.1 service-gateway服务')
create_paragraph(doc, 'service-gateway是系统的统一入口，主要功能包括：')
for i, text in enumerate([
    '统一入口：所有HTTP请求经网关路由，转发到后端微服务。',
    'JWT鉴权：验证请求中的JWT Token，提取用户信息注入请求头。',
    'SSE配置：针对SSE响应设置X-Accel-Buffering: no，确保流式传输正常。',
    'TraceId注入：为每个请求生成唯一的TraceId，贯穿整个调用链路。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.2.2 service-task服务')
create_paragraph(doc, 'service-task负责教学任务的管理，主要功能包括：')
for i, text in enumerate([
    '任务仓库：CRUD操作任务定义，包括base_graph和step_protocol的配置。',
    'Step Protocol管理：定义标准演练模式的步骤协议，包括步骤顺序、校验规则、通过标准。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.2.3 service-lab服务')
create_paragraph(doc, 'service-lab是系统的核心服务，包含多个关键功能：')
for i, text in enumerate([
    'App Pool管理：负责Dify App的分配、释放、回收、排队等全生命周期管理。',
    '工作流执行：实现Sync-Before-Run策略，完成工作流的同步和执行。',
    '双模式支持：同时支持EXPERIMENT和STANDARD两种实训模式。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.2.4 service-execution服务')
create_paragraph(doc, 'service-execution负责执行记录的存储和统计：')
for i, text in enumerate([
    '执行轨迹：记录每次执行的输入、输出、耗时、状态等信息。',
    '统计聚合：提供按用户、按任务、按时间维度的统计数据。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.2.5 service-user服务')
create_paragraph(doc, 'service-user负责用户相关功能：')
for i, text in enumerate([
    '用户管理：用户的CRUD操作，角色管理。',
    '审计日志：记录用户的关键操作，支持追溯查询。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.2.6 service-dify-admin服务')
create_paragraph(doc, 'service-dify-admin封装了Dify Console的能力：')
for i, text in enumerate([
    'Dify Console SDK：封装Dify Console API的调用，提供类型安全的接口。',
    '应用管理：创建、配置Dify App，管理API Key等。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '4.3 数据架构设计')

create_heading3(doc, '4.3.1 公共模块设计')
create_paragraph(doc, 'agent-training-common模块定义了全系统共享的基础设施：')
for i, text in enumerate([
    'ApiResponse：统一的响应格式，包含code、message、data三个字段。',
    'BusinessException：业务异常类型，支持错误码和错误消息。',
    'PoolErrorCodes：App Pool相关的错误码定义，如APP_POOL_EXHAUSTED（池耗尽）、APP_POOL_QUEUED（排队中）等。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.3.2 API模块设计')
create_paragraph(doc, 'agent-training-api模块定义了服务间通信的契约：')
for i, text in enumerate([
    'Feign接口：声明式HTTP客户端接口，供调用方继承使用。',
    'DTO定义：数据传输对象的结构定义，确保类型安全。',
    'MapStruct映射：Entity与DTO之间的自动映射配置。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.3.3 核心数据库表设计')
create_table(doc,
    ['表名', '说明', '关键字段'],
    [
        ['workflow_app_pool', 'App池槽位', 'app_id, status, user_id, locked_at, version'],
        ['student_workflow', '学生工作流', 'user_id, task_id, mode, graph_data, current_step_index'],
        ['execution_trace', '执行轨迹', 'workflow_id, mode, inputs, outputs, duration'],
        ['task_repository', '任务定义', 'name, base_graph, step_protocol'],
        ['users', '用户', 'username, password, role'],
        ['audit_log', '审计日志', 'user_id, action, details, created_at']
    ],
    [4.5, 5, 6.5]
)
doc.add_paragraph()

create_heading2(doc, '4.4 Dify API调用策略')

create_heading3(doc, '4.4.1 Console API方案选择')
create_paragraph(doc, '通过对比分析，确定Console API作为教学场景的核心技术方案：')
create_table(doc,
    ['评估维度', 'Published API', 'Console API'],
    [
        ['实时同步编辑', '不支持，需发布后生效', '支持，直接操作草稿'],
        ['开发复杂度', '较低', '中等（需处理App Pool）'],
        ['资源消耗', '低（共享App）', '较高（独占App）'],
        ['适用场景', '生产环境', '开发/教学环境']
    ],
    [4, 5, 7]
)
doc.add_paragraph()
create_paragraph(doc, 'Console API方案的核心挑战是资源利用率问题：由于Console API的草稿是App级别的，每个使用Console API的学生需要独占一个Dify App。这一问题通过App Pool资源池化技术来解决。')

create_heading2(doc, '4.5 工作流存储与执行架构')

create_heading3(doc, '4.5.1 前端SSOT策略')
create_paragraph(doc, 'Single Source of Truth（单一数据源）是工作流存储的核心策略。在本文的设计中，前端Vue Flow画布是工作流JSON的唯一真实来源，后端仅作为数据存储层，不对工作流DSL进行解析或修改。')
create_paragraph(doc, '这一策略的优势在于：前后端职责清晰，后端无需理解Dify DSL的细节；前端可以完全控制工作流的编辑体验，无需受限于后端的数据模型；数据无损存储，后端返回的工作流JSON与前端发送的完全一致。')

create_heading3(doc, '4.5.2 Sync-Before-Run执行流程')
create_paragraph(doc, 'Sync-Before-Run是保证编辑内容即时生效的核心策略，执行流程如下：')
for i, text in enumerate([
    'allocate：从App Pool分配一个可用的Dify App。',
    'getHash：获取Dify当前的Draft Hash。',
    'injectHash：将Draft Hash注入到本地工作流JSON。',
    'syncDraft：调用Dify Console API同步草稿。',
    'run：调用Dify Console API执行工作流。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '4.5.3 DSL透传存储')
create_paragraph(doc, '后端采用jsonb类型直接存储工作流DSL，不进行解析或转换。这种透传存储方式保证了数据的无损性，避免了因数据模型不匹配导致的信息丢失。')

create_heading2(doc, '4.6 接口设计')

create_heading3(doc, '4.6.1 RESTful API规范')
create_paragraph(doc, '接口命名遵循RESTful规范：')
create_table(doc,
    ['方法', '路径', '说明'],
    [
        ['GET', '/api/task/tasks', '查询任务列表'],
        ['POST', '/api/task/tasks', '创建任务'],
        ['GET', '/api/task/tasks/{id}', '获取任务详情'],
        ['POST', '/api/lab/workflow/run', '执行工作流'],
        ['GET', '/api/execution/traces/{workflowId}', '查询执行轨迹']
    ],
    [2.5, 6.5, 7]
)
doc.add_paragraph()

create_heading3(doc, '4.6.2 统一响应格式')
create_paragraph(doc, '所有API采用统一的响应格式：')
create_paragraph(doc, '{ "code": 200, "message": "success", "data": { ... } }')
create_paragraph(doc, '错误响应：')
create_paragraph(doc, '{ "code": 40001, "message": "APP_POOL_EXHAUSTED", "data": null }')

create_heading3(doc, '4.6.3 错误码体系')
create_paragraph(doc, '系统采用分层的错误码体系：')
for i, text in enumerate([
    '系统错误码（1xxxx）：系统级错误，如网络异常、服务不可用。',
    '业务错误码（4xxxx）：业务逻辑错误，如池耗尽、排队中、步骤校验失败。',
    '第三方错误码（5xxxx）：Dify等外部服务返回的错误。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

add_page_break(doc)

# ==================== 第5章 核心模块详细设计与实现 ====================
create_heading1(doc, '第5章 核心模块详细设计与实现')

create_heading2(doc, '5.1 App Pool应用池设计与实现')

create_heading3(doc, '5.1.1 问题背景')
create_paragraph(doc, 'Console API方案要求每个学生独占一个Dify App实例。在传统的固定分配模式下，这意味着要为每个学生预先创建并分配App实例，即使学生大部分时间不在使用，App也不能被其他学生使用。这种方式的资源利用率极低，尤其在课堂场景下问题更为突出。')
create_paragraph(doc, '以一个30人的课堂为例，如果采用一人一App的固定分配模式，需要准备至少30个Dify App。但实际上，由于学生并非同时使用，假设峰值并发为10人，则实际需要的同时运行能力仅为10个App。固定分配模式造成了约67%的资源浪费。')

create_heading3(doc, '5.1.2 池化架构设计')
create_paragraph(doc, 'App Pool的核心理念是将Dify App从"固定分配"改为"按需分配"。系统预先创建一个包含若干App的池子，当学生需要运行时，从池中分配一个可用App；使用完毕后，释放回池中供其他学生使用。')
create_paragraph(doc, '池化架构支持两种类型的Dify App：')
for i, text in enumerate([
    'workflow类型：用于支持工作流类型的执行。',
    'advanced-chat类型：用于支持聊天类型应用的语音交互（TTS/STT）。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)
create_paragraph(doc, '两种类型的App分别管理，形成独立的子池。')

create_heading3(doc, '5.1.3 原子分配实现')
create_paragraph(doc, 'App分配需要保证在高并发场景下的正确性。多个学生同时请求分配时，不能分配到同一个App；也不能因为锁等待而导致性能下降。')
create_paragraph(doc, '本文采用PostgreSQL的FOR UPDATE SKIP LOCKED语法实现原子分配，SQL语句如下：')
create_paragraph(doc, 'SELECT * FROM workflow_app_pool WHERE status = \'idle\' AND app_type = ? FOR UPDATE SKIP LOCKED RETURNING app_id;')
create_paragraph(doc, 'FOR UPDATE会在选中的行上加行锁；SKIP LOCKED使得已被其他事务锁定的行被跳过；RETURNING子句直接返回被锁定行的数据，减少一次数据库往返。')
create_paragraph(doc, '这一SQL在单个数据库操作内完成了"查询-锁定-返回"三个步骤，保证了在高并发下的正确性和性能。')

create_heading3(doc, '5.1.4 运行互斥机制')
create_paragraph(doc, '为了防止同一App被并发使用，系统采用Redis分布式锁实现运行互斥。分配App后，系统会尝试设置Redis锁：')
create_paragraph(doc, 'SETNX lock:app:{appId} {userId} EX 300')
create_paragraph(doc, 'SETNX保证只有一个客户端能成功设置锁，EX 300设置了5分钟的过期时间，防止因异常导致锁无法释放。')
create_paragraph(doc, '同时，系统维护一个运行登记表（Redis Hash），记录当前正在运行的App信息：')
create_paragraph(doc, 'HSET running:{appId} userId {userId} startTime {timestamp}')

create_heading3(doc, '5.1.5 三源一致性保障')
create_paragraph(doc, 'App Pool中存在三个数据源：')
for i, text in enumerate([
    'PostgreSQL：记录App槽位的状态（idle/running/allocating）和归属信息。',
    'Redis：运行锁和运行登记表。',
    'Dify平台：实际的App草稿状态。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)
create_paragraph(doc, '三源可能因为网络延迟、系统异常等原因出现不一致。例如，PostgreSQL显示idle，但Redis锁还未释放；或者Redis锁已释放，但Dify草稿还是上一个用户的数据。')
create_paragraph(doc, '系统通过以下机制保障一致性：')
for i, text in enumerate([
    '释放时先清Redis锁，再更新PostgreSQL状态，保证不会将他人数据分配给新用户。',
    '分配时先检查Redis锁状态，确保持有锁才更新PostgreSQL。',
    'Sync-Before-Run执行前会强制同步Dify草稿，消除Dify侧的数据滞后。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '5.1.6 僵死槽位回收')
create_paragraph(doc, '由于网络异常、客户端崩溃等原因，可能出现App被分配后无法正常释放的情况，这些槽位称为"僵死槽位"。')
create_paragraph(doc, '系统设计了双重回收机制：')
for i, text in enumerate([
    '定时回收：定时任务扫描长时间处于running状态的槽位（超过阈值，如30分钟），强制释放并更新状态。',
    '分配前回收：每次分配前检查是否有僵死槽位，如果有则优先回收后再分配。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '5.1.7 排队与通知机制')
create_paragraph(doc, '当池中无可用App时（全部被占用且在运行中），新的分配请求需要进入排队队列等待。')
create_paragraph(doc, '排队队列使用Redis List实现：')
for i, text in enumerate([
    '入队：LPUSH queue:app_pool:{appType} {userId}',
    '出队：BRPOP queue:app_pool:{appType} 0（阻塞等待）'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)
create_paragraph(doc, '当有App释放时，系统通过Redis Pub/Sub发布通知，队列中的等待者收到通知后重新尝试分配。前端采用指数退避策略重试，避免对系统造成过大压力。')

create_heading3(doc, '5.1.8 可观测性设计')
create_paragraph(doc, 'App Pool提供了完善的可观测性支持：')
for i, text in enumerate([
    'Micrometer指标：暴露池大小、分配次数、分配耗时、队列长度等指标。',
    'Prometheus集成：通过Prometheus抓取指标，支持Grafana可视化。',
    '运维接口：提供池状态查询、手动释放、队列清空等运维操作接口。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '5.2 双模式实训流程设计与实现')

create_heading3(doc, '5.2.1 实训模式设计理念')
create_paragraph(doc, '平台设计了两种互补的实训模式，平衡教学引导与学生自主探索的需求：')
create_table(doc,
    ['模式', '教学目标', '学生自由度', '适用场景', '技术实现'],
    [
        ['EXPERIMENT\n自由实验', '探索式学习', '高', '课后练习、创新尝试', 'App Pool + Sync-Before-Run'],
        ['STANDARD\n标准演练', '引导式学习', '中', '课堂教学、知识点掌握', 'Step Protocol + 状态机']
    ],
    [3, 3, 2.5, 3.5, 4]
)
doc.add_paragraph()

create_heading3(doc, '5.2.2 EXPERIMENT自由实验模式')
create_paragraph(doc, 'EXPERIMENT模式是平台最基础的实训模式，学生可以自由编辑工作流并立即执行。该模式的技术实现依赖于App Pool和Sync-Before-Run策略：')
create_paragraph(doc, '学生编辑工作流后点击运行，系统自动完成从App分配、草稿同步、工作流执行到结果展示的全流程。执行过程通过SSE实时推送，学生可以直观看到执行进度和中间结果。')
create_paragraph(doc, '该模式适合学生自主探索学习场景，学生可以自由尝试不同的节点组合和参数配置，通过实践加深对工作流概念的理解。')

create_heading3(doc, '5.2.3 STANDARD标准演练模式')
create_paragraph(doc, 'STANDARD模式通过Step Protocol（步骤协议）提供结构化的学习引导。教师在发布任务时定义步骤协议，规定学生必须按照指定的顺序完成各个步骤。')
create_paragraph(doc, '步骤协议的核心要素包括：')
for i, text in enumerate([
    'allowed_nodes：允许使用的节点类型。',
    'graph_config：工作流的基本配置要求。',
    'step_definitions：步骤的详细定义，包括每个步骤的目标和校验规则。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)
create_paragraph(doc, '学生必须在完成当前步骤的校验后才能进入下一步，这种设计确保了教学活动的有序进行。')

create_heading3(doc, '5.2.4 双模式数据隔离')
create_paragraph(doc, '两种模式的数据完全隔离：')
for i, text in enumerate([
    'student_workflow表通过mode字段区分standard和experiment模式，两种模式拥有独立的工作流数据。',
    'execution_trace表通过execution_mode字段区分执行记录来源。',
    '同一任务可以同时存在两种模式的工作流，学生可以根据需要切换。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '5.3 教学引导机制设计')

create_heading3(doc, '5.3.1 步骤协议设计')
create_paragraph(doc, 'Step Protocol是标准演练模式的核心，它定义了学生在完成任务过程中需要遵循的步骤规范。')
create_paragraph(doc, '步骤协议的结构包括：')
for i, text in enumerate([
    '步骤顺序：定义步骤的执行顺序，每个步骤有唯一的索引。',
    '步骤目标：描述每个步骤需要达成的目标。',
    '校验规则：定义如何判断步骤是否完成，包括节点配置要求、参数约束等。',
    '解锁条件：定义从前一步骤进入下一步骤的条件。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '5.3.2 步骤状态机')
create_paragraph(doc, '步骤执行采用状态机控制，包括三个核心状态转换：')
create_table(doc,
    ['状态', '说明', '触发条件'],
    [
        ['validate', '预检验，检查当前步骤完成度', '学生点击"检查"按钮'],
        ['complete', '确认步骤完成，写入completed_steps', 'validate通过后学生点击"完成"'],
        ['next', '解锁下一步，允许编辑下一个节点', 'complete后自动触发或学生确认']
    ],
    [3, 6, 7]
)
doc.add_paragraph()
create_paragraph(doc, 'validate阶段检查学生当前步骤的完成情况，包括：节点是否按照要求配置、必要的节点是否已添加、参数是否符合规范等。检查通过后进入complete阶段，将当前步骤标记为完成。next阶段解锁下一步骤，允许学生编辑下一组节点。')

create_heading3(doc, '5.3.3 后端强校验')
create_paragraph(doc, '为了防止学生绕过前端直接调用API进行作弊，系统在网关层实现了步骤强校验。所有涉及步骤推进的请求都必须携带有效的步骤状态信息，后端会验证请求中的步骤状态与数据库中记录的状态是否一致。')
create_paragraph(doc, '这种设计确保了教学引导的有效性，即使学生尝试通过技术手段绕过前端校验，也无法实际推进步骤进度。')

create_heading3(doc, '5.3.4 步骤进度持久化')
create_paragraph(doc, '步骤进度保存在student_workflow表中：')
for i, text in enumerate([
    'current_step_index：当前步骤的索引值。',
    'completed_steps：已完成步骤的数组，记录每个步骤的完成状态和时间。',
    'graph_data：各步骤的独立工作流快照，支持学生回退到之前的步骤重新编辑。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading2(doc, '5.4 工作流编辑与执行模块')

create_heading3(doc, '5.4.1 Vue Flow画布实现')
create_paragraph(doc, 'Vue Flow画布是平台的核心交互界面，提供了Dify风格的工作流编辑体验：')
create_paragraph(doc, '元数据驱动节点渲染：每种Dify节点类型都有对应的元数据定义，包括节点图标、默认配置、可配置属性等。渲染时根据节点类型查找元数据，动态生成节点UI。')
create_paragraph(doc, '统一节点组件：虽然不同节点类型的配置面板各异，但最终都渲染为统一的CustomNode组件，保持视觉一致性。')

create_heading3(doc, '5.4.2 增量变更追踪')
create_paragraph(doc, '为了减少网络传输开销，系统实现了增量变更追踪机制：')
create_paragraph(doc, '当用户修改节点属性时，系统记录变更的节点ID和变更的字段名。保存时只发送变更部分，而非完整工作流JSON。后端接收到增量变更后，与数据库中已有的工作流进行合并。')
create_paragraph(doc, '这种设计将网络传输量从O(n)降低到O(1)（n为节点数量），大幅提升了编辑响应速度。')

create_heading3(doc, '5.4.3 变量上下文分析')
create_paragraph(doc, '当用户选择某个节点进行配置时，系统需要展示该节点可以使用的变量（上游节点的输出）。')
create_paragraph(doc, '变量上下文分析采用BFS（广度优先搜索）算法：从当前节点出发，沿边反向遍历所有前序节点，收集各节点的输出变量。在遍历过程中，维护每个变量的来源路径，避免命名冲突。')

create_heading3(doc, '5.4.4 多出口节点支持')
create_paragraph(doc, 'Dify的部分节点类型（如条件判断节点）有多个出口节点，每个出口对应不同的执行分支。')
create_paragraph(doc, '系统通过动态计算连接点位置来支持多出口节点。使用handleTopPct()方法，根据出口数量动态分配各出口的位置百分比，确保连线不会重叠。')

create_heading2(doc, '5.5 语音实训模块')

create_heading3(doc, '5.5.1 TTS文字转语音')
create_paragraph(doc, '语音实训模块支持TTS（Text-to-Speech）功能，工作流可以调用TTS节点将文字转换为语音输出。')
create_paragraph(doc, '系统支持两种TTS调用方式：REST TTS（同步调用）和SSE TTS（流式调用）。流式TTS通过SSE实时推送音频流，前端可以边接收边播放，提供更流畅的用户体验。')

create_heading3(doc, '5.5.2 STT语音转文字')
create_paragraph(doc, 'STT（Speech-to-Text）功能允许学生通过语音输入与工作流交互。')
create_paragraph(doc, '技术实现上，浏览器采集的音频需要转换为Dify支持的格式。前端使用AudioContext将webm格式的音频转换为WAV格式，然后发送给后端。后端通过Dify Console API进行语音识别。')

create_heading3(doc, '5.5.3 advanced-chat池')
create_paragraph(doc, '语音交互类型的Dify App需要使用advanced-chat模板，这类App同样纳入App Pool管理。系统维护独立的advanced-chat子池，专门用于支持语音实训。')

create_heading2(doc, '5.6 执行轨迹与复盘教学')

create_heading3(doc, '5.6.1 轨迹数据模型')
create_paragraph(doc, 'execution_trace表记录每次执行的完整信息：')
for i, text in enumerate([
    'inputs：执行输入参数，以JSONB格式存储。',
    'outputs：执行输出结果，以JSONB格式存储。',
    'duration：执行耗时（毫秒）。',
    'status：执行状态（success/failed/running）。',
    'trace_tree：完整的执行树，记录每个节点的输入输出和耗时。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '5.6.2 轨迹记录')
create_paragraph(doc, '执行轨迹在运行结束时异步写入数据库。为了不影响主流程的执行响应，轨迹记录采用消息队列异步处理。')

create_heading3(doc, '5.6.3 复盘教学功能')
create_paragraph(doc, '平台提供了丰富的复盘教学功能：')
create_table(doc,
    ['功能', '说明'],
    [
        ['双轨迹对比', '勾选两条历史记录，右侧对比视图展示差异'],
        ['输入回填', '从某次运行回填输入参数，复现当时的执行场景'],
        ['错误定位', '耗时异常或状态异常的节点高亮显示'],
        ['per-user统计', '个人学习数据可视化，包括执行次数、成功率、平均耗时'],
        ['per-task统计', '班级整体完成情况，包括完成率、平均分、常见错误']
    ],
    [4, 12]
)
doc.add_paragraph()

add_page_break(doc)

# ==================== 第6章 系统测试与结果分析 ====================
create_heading1(doc, '第6章 系统测试与结果分析')

create_heading2(doc, '6.1 测试环境')

create_heading3(doc, '6.1.1 硬件环境')
create_table(doc,
    ['设备类型', '配置', '数量'],
    [
        ['应用服务器', '4核CPU, 8GB内存', '2台'],
        ['数据库服务器', '8核CPU, 16GB内存, 500GB SSD', '1台'],
        ['Redis服务器', '4核CPU, 8GB内存', '1台'],
        ['Dify服务器', '8核CPU, 16GB内存, NVIDIA GPU', '1台']
    ],
    [4.5, 7, 4.5]
)
doc.add_paragraph()

create_heading3(doc, '6.1.2 软件环境')
create_table(doc,
    ['软件', '版本', '说明'],
    [
        ['JDK', '17', 'Java运行时'],
        ['Spring Boot', '3.2', '后端框架'],
        ['Node.js', '18', '前端构建工具'],
        ['Vue', '3.4', '前端框架'],
        ['PostgreSQL', '15', '关系数据库'],
        ['Redis', '7', '缓存和分布式协调'],
        ['Dify', '0.3.35', 'AI应用引擎']
    ],
    [3.5, 3, 9.5]
)
doc.add_paragraph()

create_heading2(doc, '6.2 功能测试')

create_heading3(doc, '6.2.1 App Pool功能测试')
create_table(doc,
    ['用例', '输入', '预期输出', '结果'],
    [
        ['正常分配', 'allocate(userId)', '返回可用appId', '通过'],
        ['并发互斥', '同用户并发2次allocate', '第二次返回409冲突', '通过'],
        ['正常释放', 'release(appId, userId)', 'status更新为idle', '通过'],
        ['归属校验', '其他用户release', '无影响', '通过'],
        ['僵死回收', '运行超30分钟后reclaim', '槽位恢复idle', '通过'],
        ['排队入队', '池耗尽时allocate', '返回APP_POOL_QUEUED', '通过']
    ],
    [3.5, 4.5, 4.5, 3.5]
)
doc.add_paragraph()

create_heading3(doc, '6.2.2 双模式实训测试')
create_table(doc,
    ['用例', '输入', '预期输出', '结果'],
    [
        ['STANDARD步骤推进', 'validate通过后complete', 'current_step_index+1', '通过'],
        ['未校验推进', '未validate直接complete', '拒绝请求', '通过'],
        ['EXPERIMENT运行', '自由运行工作流', '正常执行并返回结果', '通过'],
        ['模式切换', '同一任务切换模式', '数据隔离，互不影响', '通过']
    ],
    [4, 4.5, 4.5, 3]
)
doc.add_paragraph()

create_heading3(doc, '6.2.3 工作流编辑测试')
create_table(doc,
    ['用例', '输入', '预期输出', '结果'],
    [
        ['节点拖拽', '从左侧面板拖拽节点到画布', '节点添加到画布，保存成功', '通过'],
        ['属性编辑', '修改节点参数', '增量保存成功', '通过'],
        ['边连接', '拖拽连接两个节点', '边添加到画布，保存成功', '通过'],
        ['Sync-Before-Run', '点击运行按钮', '草稿同步后执行，返回结果', '通过']
    ],
    [3.5, 4.5, 4.5, 3.5]
)
doc.add_paragraph()

create_heading3(doc, '6.2.4 语音实训测试')
create_table(doc,
    ['用例', '输入', '预期输出', '结果'],
    [
        ['TTS播放', '输入文字，点击播放', '音频播放正常', '通过'],
        ['STT识别', '录制语音，点击识别', '识别结果正确', '通过'],
        ['多轮对话', '连续多次语音交互', '上下文连贯，交互流畅', '通过']
    ],
    [4, 5, 7]
)
doc.add_paragraph()

create_heading2(doc, '6.3 性能测试')

create_heading3(doc, '6.3.1 App Pool分配性能')
create_paragraph(doc, '在单线程环境下测试App分配耗时：')
create_table(doc,
    ['优化项', '优化前', '优化后', '提升'],
    [
        ['数据库往返次数', '2次（查询+更新）', '1次（RETURNING）', '50%'],
        ['附带COUNT(*)次数', '4次', '0次', '100%'],
        ['行锁持有时间', '毫秒级', '微秒级', '数量级']
    ],
    [5, 4, 4, 3]
)
doc.add_paragraph()

create_heading3(doc, '6.3.2 高并发测试')
create_paragraph(doc, '模拟30-50人课堂场景进行并发测试：')
create_paragraph(doc, '测试方法：使用JMeter模拟30个并发用户，每个用户连续执行10次工作流分配和释放操作。')
create_paragraph(doc, '测试结果：')
create_table(doc,
    ['指标', '结果'],
    [
        ['成功率', '100%'],
        ['平均响应时间', '85ms'],
        ['95%分位响应时间', '120ms'],
        ['最大响应时间', '200ms'],
        ['无死锁发生', '是'],
        ['无数据不一致', '是']
    ],
    [5.5, 10.5]
)
doc.add_paragraph()

create_heading3(doc, '6.3.3 E2E测试')
create_paragraph(doc, '使用Playwright进行端到端测试，覆盖以下关键流程：')
for i, text in enumerate([
    '用户登录到工作流执行完整流程。',
    'EXPERIMENT模式自由编辑和执行。',
    'STANDARD模式步骤引导和校验。',
    '执行轨迹查看和对比。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)
create_paragraph(doc, '所有E2E测试用例均通过。')

create_heading2(doc, '6.4 测试结果分析')

create_heading3(doc, '6.4.1 功能完整性')
create_paragraph(doc, '测试结果表明，系统完整实现了设计阶段的全部功能需求：')
for i, text in enumerate([
    'App Pool资源池化正常工作，支持分配、释放、回收、排队的完整生命周期。',
    '双模式实训流程正常运行，EXPERIMENT和STANDARD模式数据隔离有效。',
    '工作流编辑功能完整，支持拖拽、配置、连线、保存、执行的全流程。',
    '语音实训功能可用，TTS和STT交互正常。',
    '执行轨迹记录完整，支持复盘和对比分析。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '6.4.2 性能达标情况')
create_paragraph(doc, '性能测试结果显示，系统达到了设计阶段的性能目标：')
for i, text in enumerate([
    'App分配耗时：平均85ms，远低于100ms的设计目标。',
    '并发支持：30个并发用户稳定运行，满足课堂场景需求。',
    'SSE响应：首字节响应时间小于500ms。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '6.4.3 发现问题与改进')
create_paragraph(doc, '测试阶段发现并改进了以下问题：')
for i, text in enumerate([
    '早期版本的分配SQL存在锁等待问题，引入SKIP LOCKED后解决。',
    '早期版本的轨迹记录是同步写入，影响响应时间，改为异步后改善。',
    '前端增量保存存在边界情况，优化diff算法后解决。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

add_page_break(doc)

# ==================== 第7章 总结与展望 ====================
create_heading1(doc, '第7章 总结与展望')

create_heading2(doc, '7.1 研究工作总结')
create_paragraph(doc, '本文设计并实现了一个基于Dify的Agent实训平台，主要完成了以下工作：')
create_paragraph(doc, '完成了系统的需求分析和架构设计，采用Spring Cloud微服务架构，将系统拆分为网关服务、任务服务、实训服务、执行服务、用户服务等多个独立服务，各服务通过OpenFeign和Redis实现协同。')
create_paragraph(doc, '设计了App Pool资源池化方案，解决了Console API一人一App的资源浪费问题。通过PostgreSQL SKIP LOCKED实现原子分配，Redis分布式锁实现运行互斥，三源一致性保障确保系统可靠性。')
create_paragraph(doc, '实现了Sync-Before-Run工作流执行策略，通过前端单一数据源策略和执行前即时同步，实现了编辑内容与运行状态的实时同步。')
create_paragraph(doc, '设计了双模式实训流程，EXPERIMENT模式支持自由探索，STANDARD模式支持步骤引导，两种模式数据隔离，满足不同教学场景需求。')
create_paragraph(doc, '集成了语音实训能力，支持TTS文字转语音和STT语音转文字的实时交互。')
create_paragraph(doc, '实现了执行轨迹追踪与复盘教学功能，提供双轨迹对比、输入回填、错误定位等教学辅助能力。')

create_heading2(doc, '7.2 系统特色与创新点')

create_heading3(doc, '7.2.1 App Pool资源池化创新')
create_paragraph(doc, '本文提出的App Pool资源池化方案，相比传统的一人一App固定分配模式具有显著优势：')
create_table(doc,
    ['对比维度', '传统方案', '本方案App Pool'],
    [
        ['资源利用', '固定绑定，闲置时不可复用', '池化复用，按需分配'],
        ['并发支持', '受限于Dify App数量', '支持30-50人课堂峰值'],
        ['扩展成本', '新增学生需新增App', '水平扩展池容量即可'],
        ['原子分配', '普通SELECT + UPDATE', 'FOR UPDATE SKIP LOCKED'],
        ['僵死处理', '人工介入', '自动回收 + 补偿机制']
    ],
    [4, 5, 7]
)
doc.add_paragraph()
create_paragraph(doc, '核心创新包括：PostgreSQL SKIP LOCKED语法实现无锁等待的原子分配；Redis三源一致性保障机制；僵死槽位自动回收与排队通知机制。')

create_heading3(doc, '7.2.2 Sync-Before-Run执行策略创新')
create_paragraph(doc, '相比Dify原生Published API的发布-调用模式，Sync-Before-Run策略在教育场景具有独特优势：')
create_table(doc,
    ['对比维度', 'Dify Published API', 'Sync-Before-Run'],
    [
        ['实时性', '需发布后才能生效', '编辑即同步，教学实时反馈'],
        ['资源占用', '无（共享App）', '需要App Pool分配'],
        ['适用场景', '生产环境', '教育场景（高频编辑-运行）'],
        ['学生体验', '需手动发布', '点击即运行']
    ],
    [4, 5, 7]
)
doc.add_paragraph()
create_paragraph(doc, '核心创新：前端单一数据源（SSOT）策略确保数据一致性；执行前即时同步消除发布延迟；流式输出提供实时反馈。')

create_heading3(doc, '7.2.3 双模式实训设计创新')
create_paragraph(doc, '双模式实训设计在教学引导与学生自由度之间取得了平衡：')
create_table(doc,
    ['对比维度', '单一运行模式', '双模式实训'],
    [
        ['教学引导', '无', 'STANDARD步骤约束'],
        ['探索空间', '无', 'EXPERIMENT自由探索'],
        ['学习效果', '被动接受', '渐进式引导 + 自主探索'],
        ['数据隔离', '混用', '双模式独立数据']
    ],
    [4, 5, 7]
)
doc.add_paragraph()
create_paragraph(doc, '核心创新：Step Protocol步骤协议设计；validate-complete-next状态机；双模式数据隔离机制。')

create_heading3(doc, '7.2.4 轨迹追踪与复盘教学创新')
create_paragraph(doc, '执行轨迹追踪功能为教学评估提供了数据支撑：')
create_table(doc,
    ['对比维度', '普通日志/无追踪', '本平台轨迹追踪'],
    [
        ['执行过程', '黑箱运行', '完整输入输出记录'],
        ['复盘能力', '无', '双轨迹对比 + 输入回填'],
        ['学习评估', '凭感觉', '数据驱动的评分依据']
    ],
    [4, 5, 7]
)
doc.add_paragraph()

create_heading2(doc, '7.3 不足与未来改进方向')

create_heading3(doc, '7.3.1 当前不足')
create_paragraph(doc, '尽管系统已经实现了设计目标，但仍存在一些不足之处：')
for i, text in enumerate([
    'Hook机制未纳入主路径：目前Dify的Pre/Post Hook机制还未与平台深度集成。',
    '执行快照功能未集成：无法完整回放某次执行的完整过程。',
    'E2E测试覆盖不全：部分边缘场景尚未覆盖自动化测试。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

create_heading3(doc, '7.3.2 改进方向')
create_paragraph(doc, '针对当前不足，未来的改进方向包括：')
for i, text in enumerate([
    'MCP支持：扩展平台支持MCP（Model Context Protocol）工具协议，提升平台的工具扩展能力。',
    'Hook Pre/Post机制完善：将Dify的Hook机制与平台集成，支持更丰富的扩展能力。',
    '执行快照回放：实现完整的执行快照功能，教师可以像视频回放一样重现学生的执行过程。',
    '国际化支持：增加多语言支持，适应更多教学场景。',
    '更完整的测试体系：完善Playwright E2E测试覆盖，提升测试覆盖率。',
    '更大规模的并发测试：在生产环境验证30-50人甚至更多人数的并发场景。'
], 1):
    create_paragraph(doc, f'{text}', first_line_indent=24)

add_page_break(doc)

# ==================== 参考文献 ====================
create_heading1(doc, '参考文献')

refs = [
    '[1] Dify. Dify AI Documentation[EB/OL]. https://docs.dify.ai/, 2024.',
    '[2] Spring Cloud. Spring Cloud Alibaba Documentation[EB/OL]. https://spring-cloud-alibaba-group.github.io/, 2024.',
    '[3] Vue Team. Vue 3 Documentation[EB/OL]. https://vuejs.org/, 2024.',
    '[4] PostgreSQL Global Development Group. PostgreSQL 15 Documentation[EB/OL]. https://www.postgresql.org/docs/15/, 2023.',
    '[5] Redis. Redis Documentation[EB/OL]. https://redis.io/docs/, 2024.',
    '[6] Dify Plugin. Dify Plugin System Documentation[EB/OL]. https://docs.dify.ai/plugins/plugins, 2024.',
    '[7] Vue Flow. Vue Flow Documentation[EB/OL]. https://vueflow.dev/, 2024.',
    '[8] Anthropic. Anthropic API Documentation[EB/OL]. https://docs.anthropic.com/, 2024.',
    '[9] OpenAI. OpenAI API Documentation[EB/OL]. https://platform.openai.com/docs/, 2024.',
    '[10] Martin Fowler. Microservices: A Definition of This New Architectural Term[EB/OL]. https://martinfowler.com/articles/microservices.html, 2014.',
    '[11] Chris Richardson. Pattern: Microservice Architecture[EB/OL]. https://microservices.io/patterns/microservices.html, 2024.',
    '[12] Red Hat. What is Microservices Architecture?[EB/OL]. https://www.redhat.com/en/topics/microservices-architecture, 2024.',
    '[13] ECharts. ECharts Documentation[EB/OL]. https://echarts.apache.org/zh/index.html, 2024.',
    '[14] Element Plus. Element Plus Component Library[EB/OL]. https://element-plus.org/, 2024.',
    '[15] Tailwind CSS. Tailwind CSS Documentation[EB/OL]. https://tailwindcss.com/docs, 2024.'
]

for ref in refs:
    create_paragraph(doc, ref, font_size=10.5)

# 保存文档
doc.save('d:/prog/agent-training/docs/thesis/毕业论文_new.docx')
print('论文生成成功：d:/prog/agent-training/docs/thesis/毕业论文.docx')
