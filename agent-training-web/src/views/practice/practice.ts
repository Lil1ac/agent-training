import type {
  PracticeAttempt,
  PracticeProblem,
  PracticeProgress,
  PracticeSample,
  StartFrom,
  Verdict
} from '../../types/Practice'
import type { TimelineItem } from '../../utils/executionTraceParse'
import type { Task } from '../../types/Task'

// 使用已有时间轴的真实轮号，按轮次阅读。并行迭代以列表顺序展示，无需再次执行。
export function walkthrough(items: TimelineItem[]) {
  const steps: { step: TimelineItem['step']; scope: string }[] = []
  for (const item of items) {
    const name = item.type === 'loop' ? '循环' : item.type === 'iteration' ? '迭代' : ''
    for (const round of item.rounds) {
      for (const step of round.steps) steps.push({ step, scope: name + '第 ' + (round.roundIndex + 1) + ' 轮' })
    }
    steps.push({ step: item.step, scope: name ? name + '结果' : '' })
  }
  return steps
}

export const verdict: Record<Verdict, string> = {
  PENDING: '排队中',
  RUNNING: '评测中',
  PASSED: '已通过',
  FAILED: '未通过',
  ERROR: '评测异常'
}
export const running = (value: Verdict) => value === 'PENDING' || value === 'RUNNING'
export const when = (date: string) => new Date(date).toLocaleString('zh-CN', { hour12: false })
export const actionNames: Record<string, string> = {
  'any-tool': '至少调用一次工具',
  'no-tool': '不调用工具',
  agent: '智能体',
  teamwork:'多智能体协作（后一个智能体引用前一个的回答）',
  'if-else': '条件分支',
  'knowledge-retrieval': '知识检索',
  'question-classifier': '意图识别',
  'parameter-extractor': '参数提取',
  iteration: '列表迭代',
  loop: '循环按条件退出',
  'tool:paper.title': '论文题名查询',
  'tool:sun.rise': '日出时间',
  'tool:sun.set': '日落时间',
  'tool:geo.locate': '地名定位',
  'tool:geo.weather': '坐标天气',
  'tools:geo.locate,geo.weather': '先定位，再根据坐标查询天气',
  'tool:library.stock': '馆藏查询',
  'tool:data.lookup': '数据查找',
  'tool:room.status': '会议室时段查询',
  'tool:room.book': '会议室预约',
  'tool:order.status': '订单状态查询',
  'tool:order.cancel': '取消订单',
  'tool:library.policy': '借阅规则检索',
  'tool:campus.rules': '校园规章检索',
  'tool:travel.weather': '城市天气',
  'tool:travel.hours': '场馆查询',
  'tools:travel.weather,travel.hours': '依次查询城市天气和场馆',
  'tool:writing.proofread': '逐处审校',
  'tool:survey.split': '问卷拆分',
  'tool:text.split': '文本拆分',
  'tool:text.join': '列表拼接',
  'tool:text.length': '文本长度',
  'tool:text.trim': '去除首尾空白',
  'tool:math.calculate': '数值计算'
}
export const nodeNames: Record<string, string> = {
  ...actionNames,
  start: '用户输入',
  end: '结束输出',
  answer: '直接回复',
  llm: '大语言模型',
  'template-transform': '模板转换',
  'variable-aggregator': '分支合并',
  assigner: '变量赋值',
  'loop:condition': '满足条件退出',
  'loop:break': '显式退出',
  'loop:limit': '达到轮数上限',
  'list-operator': '列表操作',
  code: '代码计算',
  'loop-end': '退出循环'
}
export function sampleRule(s: PracticeSample) {
  const labels = []
  // 指定次数已包含最少一次的要求，公开样例只显示更具体的次数。
  if (s.action && !(s.action === 'any-tool' && s.exactTools != null)) labels.push(actionNames[s.action] || s.action)
  if (s.exactTools != null) labels.push('工具调用 ' + s.exactTools + ' 次')
  return labels.join(' · ')
}
export function limits(problem: PracticeProblem) {
  const s = problem.settings
  return [
    [s.maxSteps, '执行步数'],
    [s.maxModels, '模型调用'],
    [s.maxTokens, '模型输入与输出 Token 总量'],
    [s.maxTools, '工具调用'],
    [s.maxMillis, '执行耗时（毫秒）']
  ]
    .filter(([value]) => value != null)
    .map(([value, label]) => label + ' ≤ ' + value)
}
export function problemRoute(taskId: string) {
  return { name: 'learning-problem', params: { taskId } }
}
export function solveRoute(taskId: string, source: StartFrom, extras: Record<string, string> = {}) {
  return { name: 'learning-training-experiment', params: { taskId }, query: { from: source, ...extras } }
}
export function reportRoute(runId: string) {
  return { name: 'learning-submission', params: { runId } }
}

// 搜索既支持题面术语，也支持画布节点中的通用英文缩写。
export function searchable(t: Task) {
  const text = [t.practiceCode, t.name, t.taskType, ...(t.tags || [])].join(' ').toLowerCase()
  const aliases = [
    [/智能体|agent/i, 'agent 智能体'],
    [/大语言模型|大模型|llm/i, 'llm 大语言模型 大模型'],
    [/结构化|json/i, 'json 结构化输出'],
    [/检索|引用溯源|rag/i, 'rag 检索 引用'],
    [/工具调用|工具选择|tool/i, 'tool 工具'],
    [/循环/, 'loop'],
    [/列表迭代|批量/, 'iteration 迭代'],
    [/提示词/, 'prompt'],
    [/意图识别|条件分支/, 'if else 分支'],
    [/信息抽取|参数提取/, '参数提取 信息抽取']
  ] as const
  return [text, ...aliases.filter(([re]) => re.test(text)).map(([, name]) => name)].join(' ')
}

// 题号在发布时才强制唯一。创建副本时给出可用建议，仍以发布接口校验为准。
export function suggestedCode(prefix: string, drafts: { code?: string; publishedCode?: string }[]) {
  const taken = new Set(drafts.flatMap((d) => [d.code?.toUpperCase(), d.publishedCode?.toUpperCase()]))
  let next = prefix
  let suffix = 2
  while (taken.has(next.toUpperCase())) {
    const tail = '-' + suffix++
    next = prefix.slice(0, 24 - tail.length) + tail
  }
  return next
}

export function skillsFor(tasks: Task[], progress: PracticeProgress[]) {
  const versions = new Map(progress.map((p) => [p.latest.versionId, p]))
  const labels = new Set(tasks.flatMap((t) => (t.tags?.length ? t.tags : [t.taskType || '综合练习'])))
  return [...labels].map((name) => {
    const list = tasks.filter((t) =>
      t.tags?.length ? t.tags.includes(name) : (t.taskType || '综合练习') === name
    )
    // 只看当前版本。未提交、排队和异常不当作零分。
    const scores = list
      .map((task) => versions.get(task.publishedVersionId || '')?.best)
      .filter((n): n is number => n != null)
    return {
      name,
      tasks: list,
      tried: scores.length,
      solved: scores.filter((s) => s === 100).length,
      average: scores.length ? Math.round(scores.reduce((a, b) => a + b, 0) / scores.length) : null
    }
  })
}
export function groupScores(attempts: PracticeAttempt[]) {
  const students = new Map<string, PracticeAttempt[]>()
  for (const row of attempts) {
    const rows = students.get(row.userId) ?? []
    rows.push(row)
    students.set(row.userId, rows)
  }
  return [...students].map(([userId, rows]) => {
    const scores = rows.map((a) => a.score).filter((score): score is number => score != null)
    return { userId, latest: rows[0]!, attempts: rows.length, best: scores.length ? Math.max(...scores) : null }
  })
}
export function csvCell(text: unknown) {
  const value = String(text ?? '')
  return '"' + (/^\s*[=+@-]/.test(value) ? "'" : '') + value.replace(/"/g, '""') + '"'
}
