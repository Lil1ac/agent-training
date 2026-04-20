$ErrorActionPreference = 'Stop'
$OutDir = if ([string]::IsNullOrWhiteSpace($PSScriptRoot)) {
    Join-Path (Get-Location) 'docs/thesis/iodraw'
} else {
    $PSScriptRoot
}

function E([string]$s) {
    if ($null -eq $s) { return '' }
    return [System.Security.SecurityElement]::Escape($s)
}

$styleBox = 'rounded=1;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;spacing=8;arcSize=8;'
$styleSmall = 'rounded=1;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;spacing=6;arcSize=8;fontSize=12;'
$styleDecision = 'rhombus;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;spacing=6;'
$styleDb = 'shape=cylinder3;whiteSpace=wrap;html=1;boundedLbl=1;backgroundOutline=1;size=15;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;spacing=8;'
$styleActor = 'shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;'
$styleEllipse = 'ellipse;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#000000;fontColor=#000000;spacing=8;'
$styleEdge = 'edgeStyle=orthogonalEdgeStyle;rounded=1;orthogonalLoop=1;jettySize=auto;html=1;strokeColor=#000000;fontColor=#000000;endArrow=block;endFill=1;'
$styleDashed = $styleEdge + 'dashed=1;'

function Vertex($id, $value, $x, $y, $w, $h, $style) {
    "        <mxCell id=`"$(E $id)`" value=`"$(E $value)`" style=`"$(E $style)`" vertex=`"1`" parent=`"1`"><mxGeometry x=`"$x`" y=`"$y`" width=`"$w`" height=`"$h`" as=`"geometry`"/></mxCell>"
}

function Edge($id, $source, $target, $label = '', $style = $styleEdge) {
    "        <mxCell id=`"$(E $id)`" value=`"$(E $label)`" style=`"$(E $style)`" edge=`"1`" parent=`"1`" source=`"$(E $source)`" target=`"$(E $target)`"><mxGeometry relative=`"1`" as=`"geometry`"/></mxCell>"
}

function Diagram($fileName, $diagramName, [string[]]$cells, $width = 1200, $height = 760) {
    $id = [IO.Path]::GetFileNameWithoutExtension($fileName)
    $body = @()
    $body += '<?xml version="1.0" encoding="UTF-8"?>'
    $body += '<mxfile host="app.diagrams.net" type="device">'
    $body += "  <diagram id=`"$(E $id)`" name=`"$(E $diagramName)`">"
    $body += "    <mxGraphModel dx=`"$width`" dy=`"$height`" grid=`"1`" gridSize=`"10`" guides=`"1`" tooltips=`"1`" connect=`"1`" arrows=`"1`" fold=`"1`" page=`"1`" pageScale=`"1`" pageWidth=`"$width`" pageHeight=`"$height`" math=`"0`" shadow=`"0`">"
    $body += '      <root>'
    $body += '        <mxCell id="0"/>'
    $body += '        <mxCell id="1" parent="0"/>'
    $body += $cells
    $body += '      </root>'
    $body += '    </mxGraphModel>'
    $body += '  </diagram>'
    $body += '</mxfile>'
    [IO.File]::WriteAllText((Join-Path $OutDir $fileName), ($body -join "`n"), [Text.UTF8Encoding]::new($false))
}

Diagram -fileName 'fig-2-1-workflow-dag.drawio' -diagramName '图2-1 工作流 DAG 示例图' -cells @(
    Vertex 'start' 'Start<br/>输入主题、问题、文件' 40 220 140 70 $styleBox
    Vertex 'param' '参数提取<br/>整理输入变量' 230 220 150 70 $styleBox
    Vertex 'classify' '问题分类<br/>选择处理路径' 430 220 150 70 $styleDecision
    Vertex 'kb' '知识检索<br/>召回课程资料' 640 110 160 70 $styleBox
    Vertex 'tool' '工具调用<br/>外部接口或代码' 640 220 160 70 $styleBox
    Vertex 'llm' 'LLM 节点<br/>生成中间结果' 860 165 160 80 $styleBox
    Vertex 'answer' 'Answer / End<br/>输出结果' 1060 180 140 70 $styleBox
    Edge 'e1' 'start' 'param'
    Edge 'e2' 'param' 'classify'
    Edge 'e3' 'classify' 'kb' '需要资料'
    Edge 'e4' 'classify' 'tool' '需要工具'
    Edge 'e5' 'kb' 'llm'
    Edge 'e6' 'tool' 'llm'
    Edge 'e7' 'llm' 'answer'
)

Diagram -fileName 'fig-3-1-student-usecase.drawio' -diagramName '图3-1 学生用例图' -cells @(
    Vertex 'actor' '学生' 50 250 70 120 $styleActor
    Vertex 'u1' '浏览实训任务' 260 60 170 55 $styleEllipse
    Vertex 'u2' '进入标准演练' 260 145 170 55 $styleEllipse
    Vertex 'u3' '进入自由实验' 260 230 170 55 $styleEllipse
    Vertex 'u4' '编辑工作流' 520 145 170 55 $styleEllipse
    Vertex 'u5' '保存图数据' 520 230 170 55 $styleEllipse
    Vertex 'u6' '运行工作流' 780 145 170 55 $styleEllipse
    Vertex 'u7' '查看执行结果' 780 230 170 55 $styleEllipse
    Vertex 'u8' '查看执行轨迹' 780 315 170 55 $styleEllipse
    Edge 'e1' 'actor' 'u1' ''
    Edge 'e2' 'actor' 'u2' ''
    Edge 'e3' 'actor' 'u3' ''
    Edge 'e4' 'u2' 'u4' '步骤约束'
    Edge 'e5' 'u3' 'u4' '自由编辑'
    Edge 'e6' 'u4' 'u5' ''
    Edge 'e7' 'u5' 'u6' ''
    Edge 'e8' 'u6' 'u7' ''
    Edge 'e9' 'u7' 'u8' ''
)

Diagram -fileName 'fig-3-2-teacher-admin-usecase.drawio' -diagramName '图3-2 教师与管理员用例图' -cells @(
    Vertex 'teacher' '教师' 50 150 70 120 $styleActor
    Vertex 'admin' '管理员' 50 390 70 120 $styleActor
    Vertex 't1' '维护任务仓库' 270 60 180 55 $styleEllipse
    Vertex 't2' '配置模板工作流' 270 145 180 55 $styleEllipse
    Vertex 't3' '配置标准步骤协议' 270 230 180 55 $styleEllipse
    Vertex 't4' '查看学生进度' 530 145 180 55 $styleEllipse
    Vertex 't5' '查看执行统计' 530 230 180 55 $styleEllipse
    Vertex 'a1' '用户与角色管理' 270 360 180 55 $styleEllipse
    Vertex 'a2' 'Dify 应用维护' 270 445 180 55 $styleEllipse
    Vertex 'a3' '知识库与资源维护' 530 405 180 55 $styleEllipse
    Vertex 'a4' '审计日志查看' 530 490 180 55 $styleEllipse
    Edge 'e1' 'teacher' 't1'
    Edge 'e2' 'teacher' 't2'
    Edge 'e3' 'teacher' 't3'
    Edge 'e4' 'teacher' 't4'
    Edge 'e5' 'teacher' 't5'
    Edge 'e6' 'admin' 'a1'
    Edge 'e7' 'admin' 'a2'
    Edge 'e8' 'admin' 'a3'
    Edge 'e9' 'admin' 'a4'
)

Diagram -fileName 'fig-3-3-core-business-flow.drawio' -diagramName '图3-3 系统核心业务流程图' -cells @(
    Vertex 'teacher' '教师配置任务<br/>模板图、测试用例、Step Protocol' 60 120 220 80 $styleBox
    Vertex 'publish' '发布实训任务' 340 120 160 70 $styleBox
    Vertex 'student' '学生选择任务' 560 120 160 70 $styleBox
    Vertex 'mode' '选择实训模式' 780 120 150 80 $styleDecision
    Vertex 'standard' '标准演练<br/>按步骤推进' 1020 40 160 70 $styleBox
    Vertex 'experiment' '自由实验<br/>自主编辑' 1020 200 160 70 $styleBox
    Vertex 'edit' '编辑并保存 graph_data' 360 360 200 70 $styleBox
    Vertex 'run' '执行工作流' 620 360 160 70 $styleBox
    Vertex 'trace' '记录轨迹与快照' 840 360 180 70 $styleBox
    Vertex 'review' '结果复盘与教学分析' 1080 360 180 70 $styleBox
    Edge 'e1' 'teacher' 'publish'
    Edge 'e2' 'publish' 'student'
    Edge 'e3' 'student' 'mode'
    Edge 'e4' 'mode' 'standard' 'standard'
    Edge 'e5' 'mode' 'experiment' 'experiment'
    Edge 'e6' 'standard' 'edit'
    Edge 'e7' 'experiment' 'edit'
    Edge 'e8' 'edit' 'run'
    Edge 'e9' 'run' 'trace'
    Edge 'e10' 'trace' 'review'
)

Diagram -fileName 'fig-4-1-system-architecture.drawio' -diagramName '图4-1 系统总体架构图' -cells @(
    Vertex 'ui' '用户交互层<br/>学生端 / 教师端 / 管理端' 80 40 1040 60 $styleBox
    Vertex 'gateway' '统一接入层<br/>Gateway、JWT、路由转发、SSE 透传' 80 140 1040 60 $styleBox
    Vertex 'task' '任务管理服务<br/>任务仓库、模板图、测试用例' 80 260 190 80 $styleBox
    Vertex 'lab' '实训工作流服务<br/>标准演练、自由实验、App Pool' 300 260 210 80 $styleBox
    Vertex 'exec' '执行追踪服务<br/>轨迹、快照、统计查询' 540 260 190 80 $styleBox
    Vertex 'user' '用户服务<br/>认证、用户、审计' 760 260 170 80 $styleBox
    Vertex 'difyadmin' 'Dify 管理服务<br/>应用、知识库、密钥' 960 260 190 80 $styleBox
    Vertex 'sdk' '平台能力适配层<br/>Dify Console SDK / Published SDK' 80 400 1040 60 $styleBox
    Vertex 'pg' 'PostgreSQL<br/>业务持久化' 180 520 190 80 $styleDb
    Vertex 'redis' 'Redis<br/>锁、登记、队列、缓存' 430 520 200 80 $styleDb
    Vertex 'nacos' 'Nacos<br/>注册与配置' 690 520 170 80 $styleDb
    Vertex 'dify' 'Dify 平台<br/>工作流、知识库、模型能力' 920 520 220 80 $styleDb
    Edge 'e1' 'ui' 'gateway'
    Edge 'e2' 'gateway' 'task'
    Edge 'e3' 'gateway' 'lab'
    Edge 'e4' 'gateway' 'exec'
    Edge 'e5' 'gateway' 'user'
    Edge 'e6' 'gateway' 'difyadmin'
    Edge 'e7' 'lab' 'sdk'
    Edge 'e8' 'difyadmin' 'sdk'
    Edge 'e9' 'task' 'pg'
    Edge 'e10' 'lab' 'pg'
    Edge 'e11' 'exec' 'pg'
    Edge 'e12' 'user' 'pg'
    Edge 'e13' 'lab' 'redis'
    Edge 'e14' 'sdk' 'dify'
    Edge 'e15' 'gateway' 'nacos' '服务发现' $styleDashed
)

Diagram -fileName 'fig-4-2-system-modules.drawio' -diagramName '图4-2 系统模块图' -cells @(
    Vertex 'fe' 'agent-training-web<br/>Vue 3 / Vite / Pinia / Vue Flow' 70 60 250 70 $styleBox
    Vertex 'gw' 'service-gateway<br/>统一 API 入口' 420 60 230 70 $styleBox
    Vertex 'task' 'service-task<br/>任务管理' 70 210 190 70 $styleBox
    Vertex 'lab' 'service-lab<br/>工作流实训与 App Pool' 310 210 220 70 $styleBox
    Vertex 'exec' 'service-execution<br/>执行追踪' 580 210 200 70 $styleBox
    Vertex 'user' 'service-user<br/>用户与审计' 830 210 190 70 $styleBox
    Vertex 'admin' 'service-dify-admin<br/>Dify 管理封装' 1070 210 210 70 $styleBox
    Vertex 'api' 'agent-training-api<br/>Feign Client / DTO' 270 380 230 70 $styleBox
    Vertex 'common' 'agent-training-common<br/>通用实体、异常、分页' 560 380 230 70 $styleBox
    Vertex 'infra' 'agent-training-infrastructure<br/>Dify SDK' 850 380 240 70 $styleBox
    Edge 'e1' 'fe' 'gw' '/agent/api'
    Edge 'e2' 'gw' 'task'
    Edge 'e3' 'gw' 'lab'
    Edge 'e4' 'gw' 'exec'
    Edge 'e5' 'gw' 'user'
    Edge 'e6' 'gw' 'admin'
    Edge 'e7' 'lab' 'api'
    Edge 'e8' 'exec' 'api'
    Edge 'e9' 'task' 'common'
    Edge 'e10' 'lab' 'common'
    Edge 'e11' 'exec' 'common'
    Edge 'e12' 'user' 'common'
    Edge 'e13' 'lab' 'infra'
    Edge 'e14' 'admin' 'infra'
)

Diagram -fileName 'fig-4-3-database-er.drawio' -diagramName '图4-3 数据库 ER 图' -cells @(
    Vertex 'users' 'users<br/>用户与角色' 80 80 180 70 $styleDb
    Vertex 'audit' 'audit_log<br/>操作审计' 80 230 180 70 $styleDb
    Vertex 'task' 'task_repository<br/>任务仓库' 360 80 210 70 $styleDb
    Vertex 'workflow' 'student_workflow<br/>学生工作流' 360 230 210 70 $styleDb
    Vertex 'pool' 'workflow_app_pool<br/>应用池槽位' 680 80 220 70 $styleDb
    Vertex 'poolAudit' 'workflow_app_pool_audit<br/>应用池审计' 680 230 220 70 $styleDb
    Vertex 'trace' 'execution_trace<br/>执行轨迹' 980 80 200 70 $styleDb
    Vertex 'snapshot' 'execution_snapshot<br/>节点快照' 980 230 200 70 $styleDb
    Edge 'e1' 'users' 'audit' '1 : n'
    Edge 'e2' 'users' 'workflow' '1 : n'
    Edge 'e3' 'task' 'workflow' '1 : n'
    Edge 'e4' 'task' 'trace' '1 : n'
    Edge 'e5' 'workflow' 'trace' '1 : n'
    Edge 'e6' 'trace' 'snapshot' '1 : n'
    Edge 'e7' 'users' 'pool' '锁定人'
    Edge 'e8' 'pool' 'poolAudit' '1 : n'
)

Diagram -fileName 'fig-4-4-runtime-link.drawio' -diagramName '图4-4 关键运行链路图' -cells @(
    Vertex 'fe' '前端 Vue Flow<br/>编辑、保存、运行' 60 180 180 80 $styleBox
    Vertex 'gateway' 'Gateway<br/>认证与路由' 300 180 160 70 $styleBox
    Vertex 'lab' 'service-lab<br/>工作流编排' 520 180 180 80 $styleBox
    Vertex 'pg' 'PostgreSQL<br/>graph_data / 池表' 760 60 190 80 $styleDb
    Vertex 'redis' 'Redis<br/>运行锁 / 登记' 760 180 190 80 $styleDb
    Vertex 'dify' 'Dify<br/>草稿同步与运行' 760 310 190 80 $styleDb
    Vertex 'exec' 'service-execution<br/>轨迹与快照落库' 1010 180 200 80 $styleBox
    Edge 'e1' 'fe' 'gateway' '保存 / 运行请求'
    Edge 'e2' 'gateway' 'lab' '路由到实训服务'
    Edge 'e3' 'lab' 'pg' '保存 graph_data / 分配槽位'
    Edge 'e4' 'lab' 'redis' '获取运行锁 / 登记状态'
    Edge 'e5' 'lab' 'dify' '运行前同步 / 执行'
    Edge 'e6' 'dify' 'lab' 'SSE 事件' $styleDashed
    Edge 'e7' 'lab' 'exec' '解析并记录执行结果'
    Edge 'e8' 'exec' 'pg' 'execution_trace / snapshot'
)

Diagram -fileName 'fig-5-1-sync-before-run.drawio' -diagramName '图5-1 Sync-Before-Run 运行前同步链路时序图' -cells @(
    Vertex 'save' '保存阶段<br/>前端提交完整 graph_data' 80 60 220 70 $styleBox
    Vertex 'local' '本地事实源<br/>student_workflow.graph_data' 390 60 260 70 $styleDb
    Vertex 'run' '运行请求<br/>学生触发 execute/stream' 80 210 220 70 $styleBox
    Vertex 'pool' 'App Pool<br/>分配 Dify App 槽位' 390 210 260 70 $styleBox
    Vertex 'hash' '获取 Dify draft_hash' 730 130 220 70 $styleBox
    Vertex 'inject' '注入 hash<br/>生成可提交草稿' 730 260 220 70 $styleBox
    Vertex 'update' 'Console API<br/>更新 Dify 草稿' 1010 130 220 70 $styleBox
    Vertex 'execute' '执行 API<br/>返回 SSE 事件流' 1010 260 220 70 $styleBox
    Edge 'e1' 'save' 'local'
    Edge 'e2' 'run' 'pool'
    Edge 'e3' 'pool' 'hash'
    Edge 'e4' 'local' 'inject'
    Edge 'e5' 'hash' 'inject'
    Edge 'e6' 'inject' 'update'
    Edge 'e7' 'update' 'execute'
    Edge 'e8' 'execute' 'run' 'SSE' $styleDashed
)

Diagram -fileName 'fig-5-2-apppool-architecture.drawio' -diagramName '图5-2 App Pool 池化架构示意图' -cells @(
    Vertex 'student' '学生运行请求' 80 210 160 70 $styleBox
    Vertex 'lock' 'Redis 运行锁<br/>同一用户互斥' 320 90 210 70 $styleDb
    Vertex 'registry' 'Redis 运行登记<br/>userId / taskId / appId' 320 210 210 70 $styleDb
    Vertex 'queue' 'Redis 等待队列<br/>池耗尽通知' 320 330 210 70 $styleDb
    Vertex 'pool' 'workflow_app_pool<br/>idle / busy 槽位' 640 150 240 90 $styleDb
    Vertex 'dify1' 'Dify App A' 1010 70 160 60 $styleBox
    Vertex 'dify2' 'Dify App B' 1010 170 160 60 $styleBox
    Vertex 'dify3' 'Dify App N' 1010 270 160 60 $styleBox
    Edge 'e1' 'student' 'lock' 'tryAcquire'
    Edge 'e2' 'student' 'pool' 'allocate'
    Edge 'e3' 'pool' 'registry' 'register'
    Edge 'e4' 'pool' 'queue' 'exhausted'
    Edge 'e5' 'pool' 'dify1'
    Edge 'e6' 'pool' 'dify2'
    Edge 'e7' 'pool' 'dify3'
)

Diagram -fileName 'fig-5-3-apppool-atomic-allocation.drawio' -diagramName '图5-3 App Pool 原子分配流程图' -cells @(
    Vertex 'start' '触发运行' 70 240 130 60 $styleBox
    Vertex 'lock' '获取 Redis 运行锁' 260 240 170 60 $styleBox
    Vertex 'lockok' '获取成功?' 500 230 130 80 $styleDecision
    Vertex 'reject' '返回运行冲突' 500 380 150 60 $styleBox
    Vertex 'sql' '原子 SQL 分配 idle 槽位<br/>UPDATE ... RETURNING' 720 230 240 80 $styleBox
    Vertex 'allocok' '分配成功?' 1030 230 130 80 $styleDecision
    Vertex 'reclaim' '回收超时 busy 槽位' 1030 380 180 60 $styleBox
    Vertex 'register' '登记运行态<br/>绑定 userId 和 appId' 720 70 220 70 $styleBox
    Vertex 'run' '同步草稿并执行' 1010 70 180 70 $styleBox
    Vertex 'finally' 'finally 释放槽位、登记、锁' 1010 520 230 70 $styleBox
    Edge 'e1' 'start' 'lock'
    Edge 'e2' 'lock' 'lockok'
    Edge 'e3' 'lockok' 'reject' '否'
    Edge 'e4' 'lockok' 'sql' '是'
    Edge 'e5' 'sql' 'allocok'
    Edge 'e6' 'allocok' 'register' '是'
    Edge 'e7' 'register' 'run'
    Edge 'e8' 'run' 'finally'
    Edge 'e9' 'allocok' 'reclaim' '否'
    Edge 'e10' 'reclaim' 'sql' '重试'
)

Diagram -fileName 'fig-5-4-three-source-consistency.drawio' -diagramName '图5-4 三源一致性架构与补偿机制示意图' -cells @(
    Vertex 'pg' 'PostgreSQL 池表<br/>槽位真实占用状态' 120 80 240 80 $styleDb
    Vertex 'redis' 'Redis 运行登记<br/>运行中 userId-taskId-appId' 480 80 260 80 $styleDb
    Vertex 'lock' 'Redis 运行锁<br/>用户级互斥' 860 80 240 80 $styleDb
    Vertex 'normal' '正常结束<br/>release / unregister / unlock' 480 260 260 70 $styleBox
    Vertex 'stale' '异常或超时<br/>busy 槽位残留' 120 430 220 70 $styleBox
    Vertex 'scan' '扫描超时槽位<br/>listStaleBusyOccupantUserIds' 480 430 280 70 $styleBox
    Vertex 'reconcile' '补偿清理<br/>回收槽位、清登记、清锁' 860 430 260 70 $styleBox
    Edge 'e1' 'pg' 'redis' '分配后登记'
    Edge 'e2' 'redis' 'lock' '运行期间互斥'
    Edge 'e3' 'lock' 'normal'
    Edge 'e4' 'normal' 'pg' '释放'
    Edge 'e5' 'pg' 'stale' '超时检测' $styleDashed
    Edge 'e6' 'stale' 'scan'
    Edge 'e7' 'scan' 'reconcile'
    Edge 'e8' 'reconcile' 'pg'
    Edge 'e9' 'reconcile' 'redis'
    Edge 'e10' 'reconcile' 'lock'
)

Diagram -fileName 'fig-5-5-step-protocol-state-flow.drawio' -diagramName '图5-5 Step Protocol 校验与状态推进流程图' -cells @(
    Vertex 'enter' '进入标准演练任务' 60 220 170 60 $styleBox
    Vertex 'load' '读取 Step Protocol<br/>与当前进度' 290 220 210 70 $styleBox
    Vertex 'edit' '按当前步骤编辑工作流' 560 220 200 70 $styleBox
    Vertex 'validate' '提交步骤校验' 820 220 170 60 $styleBox
    Vertex 'ok' '校验通过?' 1050 210 140 80 $styleDecision
    Vertex 'hint' '返回错误提示<br/>保持当前步骤' 820 390 190 70 $styleBox
    Vertex 'advance' '记录 completed_steps<br/>推进 current_step_index' 1050 60 230 80 $styleBox
    Vertex 'done' '全部步骤完成?' 1050 390 150 80 $styleDecision
    Vertex 'run' '允许执行工作流' 760 60 180 70 $styleBox
    Edge 'e1' 'enter' 'load'
    Edge 'e2' 'load' 'edit'
    Edge 'e3' 'edit' 'validate'
    Edge 'e4' 'validate' 'ok'
    Edge 'e5' 'ok' 'hint' '否'
    Edge 'e6' 'hint' 'edit'
    Edge 'e7' 'ok' 'advance' '是'
    Edge 'e8' 'advance' 'done'
    Edge 'e9' 'done' 'edit' '否'
    Edge 'e10' 'done' 'run' '是'
)

Diagram -fileName 'fig-5-6-workflow-editor-architecture.drawio' -diagramName '图5-6 可视化编辑器架构图' -cells @(
    Vertex 'canvas' 'WorkflowCanvas<br/>Vue Flow 画布' 80 130 230 80 $styleBox
    Vertex 'nodes' '节点组件库<br/>LLM / RAG / Tool / Code / Loop' 80 300 230 80 $styleBox
    Vertex 'panel' 'PropertyPanel<br/>节点属性配置' 430 130 220 80 $styleBox
    Vertex 'var' 'VariableSelector<br/>前序变量选择' 430 300 220 80 $styleBox
    Vertex 'state' '前端状态<br/>nodes / edges / changedData' 760 130 260 80 $styleBox
    Vertex 'api' 'labApi<br/>保存、执行、预检' 760 300 260 80 $styleBox
    Vertex 'backend' 'service-lab<br/>graph_data 持久化与执行编排' 1080 210 240 90 $styleBox
    Edge 'e1' 'canvas' 'nodes'
    Edge 'e2' 'canvas' 'panel'
    Edge 'e3' 'panel' 'var'
    Edge 'e4' 'canvas' 'state'
    Edge 'e5' 'panel' 'state'
    Edge 'e6' 'var' 'state'
    Edge 'e7' 'state' 'api'
    Edge 'e8' 'api' 'backend'
)

Diagram -fileName 'fig-5-7-variable-context-analysis.drawio' -diagramName '图5-7 变量上下文分析示意图' -cells @(
    Vertex 'current' '当前节点 nodeId' 80 240 160 60 $styleBox
    Vertex 'queue' '初始化 BFS 队列' 300 240 180 60 $styleBox
    Vertex 'pop' '取出待分析节点' 540 240 180 60 $styleBox
    Vertex 'visited' '已访问?' 780 230 130 80 $styleDecision
    Vertex 'incoming' '查找入边<br/>target = 当前节点' 980 240 210 70 $styleBox
    Vertex 'source' '收集 source 节点输出变量' 980 90 230 70 $styleBox
    Vertex 'push' '加入队列继续向前追溯' 700 90 220 70 $styleBox
    Vertex 'output' '返回可用变量上下文' 420 90 220 70 $styleBox
    Edge 'e1' 'current' 'queue'
    Edge 'e2' 'queue' 'pop'
    Edge 'e3' 'pop' 'visited'
    Edge 'e4' 'visited' 'incoming' '否'
    Edge 'e5' 'incoming' 'source'
    Edge 'e6' 'source' 'push'
    Edge 'e7' 'push' 'pop'
    Edge 'e8' 'visited' 'output' '队列为空'
)

Diagram -fileName 'fig-5-8-execution-trace-er.drawio' -diagramName '图5-8 执行轨迹实体关系图' -cells @(
    Vertex 'trace' 'execution_trace<br/>run_id、status、inputs、outputs、parsed_logs、duration_ms' 140 140 360 100 $styleDb
    Vertex 'snapshot' 'execution_snapshot<br/>execution_trace_id、node_id、node_index、snapshot_data' 720 140 360 100 $styleDb
    Vertex 'workflow' 'student_workflow<br/>workflow_id / execution_mode' 140 360 300 80 $styleDb
    Vertex 'task' 'task_repository<br/>task_id' 500 360 240 80 $styleDb
    Vertex 'user' 'users<br/>user_id' 800 360 220 80 $styleDb
    Edge 'e1' 'trace' 'snapshot' '1 : n'
    Edge 'e2' 'workflow' 'trace' '1 : n'
    Edge 'e3' 'task' 'trace' '1 : n'
    Edge 'e4' 'user' 'trace' '1 : n'
    Edge 'e5' 'user' 'snapshot' '1 : n'
)

Diagram -fileName 'fig-5-9-execution-review-flow.drawio' -diagramName '图5-9 执行轨迹查询与复盘界面示意图' -cells @(
    Vertex 'query' '筛选执行记录<br/>任务、学生、模式、状态' 80 210 230 80 $styleBox
    Vertex 'list' '执行记录列表<br/>run_id、耗时、状态' 380 210 230 80 $styleBox
    Vertex 'detail' '轨迹详情<br/>输入、输出、日志解析' 680 100 230 80 $styleBox
    Vertex 'waterfall' '节点瀑布流<br/>按 node_index 展示快照' 680 320 230 80 $styleBox
    Vertex 'compare' '对比复盘<br/>多次运行差异分析' 980 100 230 80 $styleBox
    Vertex 'stats' '教学统计<br/>通过率、耗时、错误标签' 980 320 230 80 $styleBox
    Edge 'e1' 'query' 'list'
    Edge 'e2' 'list' 'detail'
    Edge 'e3' 'list' 'waterfall'
    Edge 'e4' 'detail' 'compare'
    Edge 'e5' 'waterfall' 'compare'
    Edge 'e6' 'list' 'stats'
)

Diagram -fileName 'fig-6-1-performance-optimization.drawio' -diagramName '图6-1 性能优化对比图' -cells @(
    Vertex 'before1' '优化前<br/>多次数据库往返' 80 80 230 70 $styleBox
    Vertex 'before2' '优化前<br/>分配路径夹杂统计查询' 80 210 230 70 $styleBox
    Vertex 'before3' '优化前<br/>锁持有范围偏大' 80 340 230 70 $styleBox
    Vertex 'after1' '优化后<br/>原子 SQL 完成分配' 460 80 240 70 $styleBox
    Vertex 'after2' '优化后<br/>减少高频统计查询' 460 210 240 70 $styleBox
    Vertex 'after3' '优化后<br/>缩短锁范围并支持回收' 460 340 240 70 $styleBox
    Vertex 'result1' '效果<br/>降低数据库往返次数' 840 80 240 70 $styleBox
    Vertex 'result2' '效果<br/>降低分配路径开销' 840 210 240 70 $styleBox
    Vertex 'result3' '效果<br/>提升并发恢复能力' 840 340 240 70 $styleBox
    Edge 'e1' 'before1' 'after1'
    Edge 'e2' 'after1' 'result1'
    Edge 'e3' 'before2' 'after2'
    Edge 'e4' 'after2' 'result2'
    Edge 'e5' 'before3' 'after3'
    Edge 'e6' 'after3' 'result3'
)
