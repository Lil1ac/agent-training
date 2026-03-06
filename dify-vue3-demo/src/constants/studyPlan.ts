/**
 * 学习计划专题配置（LeetCode 风格首页）
 * 首页专题按任务类型 taskType 分组；任务标签 tags 为多选（如：循环、对话、工具调用）供展示用。
 */

/** 首页专题按 taskType 展示顺序（与教师端任务类型选项一致） */
export const TASK_TYPE_ORDER = ['基础功能', '知识问答', '插件工具','智能对话', '流程编排', '其他'] as const

/** Tag 展示顺序（教师端多选标签用） */
export const TAG_ORDER = [
  '变量', '参数', '提示词', '分支', '循环', '代码', '知识库', '对话', 'Agent', '工具调用',
  '条件判断', 'API 调用', '多轮对话', 'RAG', '工作流', '节点', '输入输出', '模板', '上下文', '检索',
  '推理', '流式输出', '结构化输出', '错误处理', '其他'
] as const

/** 教师端可选的 tag（多选） */
export const TAG_OPTIONS: { value: string; label: string }[] = [
  { value: '变量', label: '变量' },
  { value: '参数', label: '参数' },
  { value: '提示词', label: '提示词' },
  { value: '分支', label: '分支' },
  { value: '循环', label: '循环' },
  { value: '代码', label: '代码' },
  { value: '知识库', label: '知识库' },
  { value: '对话', label: '对话' },
  { value: 'Agent', label: 'Agent' },
  { value: '工具调用', label: '工具调用' },
  { value: '条件判断', label: '条件判断' },
  { value: 'API 调用', label: 'API 调用' },
  { value: '多轮对话', label: '多轮对话' },
  { value: 'RAG', label: 'RAG' },
  { value: '工作流', label: '工作流' },
  { value: '节点', label: '节点' },
  { value: '输入输出', label: '输入输出' },
  { value: '模板', label: '模板' },
  { value: '上下文', label: '上下文' },
  { value: '检索', label: '检索' },
  { value: '推理', label: '推理' },
  { value: '流式输出', label: '流式输出' },
  { value: '结构化输出', label: '结构化输出' },
  { value: '错误处理', label: '错误处理' },
  { value: '其他', label: '其他' }
]

/** 难度展示选项（统一命名，无转换） */
export const DIFFICULTY_OPTIONS: { value: string; label: string }[] = [
  { value: '简单', label: '简单' },
  { value: '中等', label: '中等' },
  { value: '困难', label: '困难' }
]

/** 任务是否包含某 tag */
export function taskHasTag(task: { tags?: string[] | null }, tagId: string): boolean {
  const t = task.tags
  if (!t || !Array.isArray(t)) return false
  return t.some(tag => String(tag).trim() === tagId)
}

/**
 * 首页按 taskType 分组的专题列表（仅含当前有任务的类型，按 TASK_TYPE_ORDER 排序）
 */
export function getTopicsByTaskType<T extends { taskType?: string | null }>(tasks: T[]): { id: string; title: string }[] {
  const typeSet = new Set<string>()
  tasks.forEach(task => {
    const tt = (task.taskType || '').trim()
    typeSet.add(tt || '其他')
  })
  const list: { id: string; title: string }[] = []
  for (const label of TASK_TYPE_ORDER) {
    if (typeSet.has(label)) {
      list.push({ id: label, title: label })
      typeSet.delete(label)
    }
  }
  typeSet.forEach(label => list.push({ id: label, title: label }))
  return list
}

/** 任务是否属于某 taskType 专题（空 type 视为「其他」） */
export function taskBelongsToTaskType(task: { taskType?: string | null }, typeId: string): boolean {
  const tt = (task.taskType || '').trim() || '其他'
  return tt === typeId
}

/**
 * 难度展示：直接使用数据库存的值（简单/中等/困难），无转换
 */
export function getDifficultyLabel(difficulty: string | undefined): string {
  if (difficulty === '简单' || difficulty === '中等' || difficulty === '困难') return difficulty
  return '中等'
}

/**
 * 难度对应的 CSS 类名（用于颜色）
 */
export function getDifficultyClass(difficulty: string | undefined): 'easy' | 'medium' | 'hard' {
  if (difficulty === '简单') return 'easy'
  if (difficulty === '困难') return 'hard'
  return 'medium'
}
