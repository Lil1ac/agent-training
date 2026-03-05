/**
 * 按节点类型定义「属性面板可配置项」：协议步骤「配置字段」仅展示这些项，用 label 展示、path 存校验与同步。
 * 与 PropertyPanel + 各 NodeConfig 的 canEdit/updateField 一一对应。
 */
export interface ConfigurableFieldItem {
  label: string
  path: string
  /** 需要一起开放编辑的路径（如 Agent 策略同时写 name + label） */
  pathsForEdit?: string[]
}

const COMMON_FIELDS: ConfigurableFieldItem[] = [
  { label: '节点名称', path: 'data.title' }
]

const FIELDS_BY_NODE_TYPE: Record<string, ConfigurableFieldItem[]> = {
  start: [
    ...COMMON_FIELDS,
    { label: '输入变量', path: 'data.variables' }
  ],
  end: [
    ...COMMON_FIELDS,
    { label: '输出变量', path: 'data.outputs' }
  ],
  llm: [
    ...COMMON_FIELDS,
    { label: '模型', path: 'data.model' },
    { label: '上下文（引用）', path: 'data.context.enabled' },
    { label: '上下文来源', path: 'data.context.variable_selector' },
    { label: 'Prompt', path: 'data.prompt_template' },
    { label: 'Prompt - System', path: 'data.prompt_template.system' },
    { label: 'Prompt - User', path: 'data.prompt_template.user' },
    { label: 'Prompt - Assistant', path: 'data.prompt_template.assistant' }
  ],
  agent: [
    ...COMMON_FIELDS,
    {
      label: 'AGENT 策略',
      path: 'data.agent_strategy_name',
      pathsForEdit: ['data.agent_strategy_name', 'data.agent_strategy_label']
    },
    { label: '模型', path: 'data.agent_parameters.model' },
    { label: '工具列表', path: 'data.agent_parameters.tools' },
    { label: '指令', path: 'data.agent_parameters.instruction' },
    { label: '查询', path: 'data.agent_parameters.query' },
    { label: '最大迭代次数', path: 'data.agent_parameters.max_iterations' }
  ],
  'knowledge-retrieval': [
    ...COMMON_FIELDS,
    { label: '知识库', path: 'data.dataset_ids' },
    { label: '检索模式', path: 'data.retrieval_mode' },
    { label: '多路 Top K', path: 'data.multiple_retrieval_config.top_k' },
    { label: '多路重排序', path: 'data.multiple_retrieval_config.reranking_enable' },
    { label: '多路重排模型', path: 'data.multiple_retrieval_config.reranking_model' },
    { label: '单路 Top K', path: 'data.single_retrieval_config.top_k' },
    { label: '单路 Score Threshold 开关', path: 'data.single_retrieval_config.score_threshold_enabled' }
  ],
  'template-transform': [
    ...COMMON_FIELDS,
    { label: '模板内容', path: 'data.template' },
    { label: '变量映射', path: 'data.variables' }
  ],
  'if-else': [...COMMON_FIELDS],
  code: [...COMMON_FIELDS],
  'http-request': [...COMMON_FIELDS],
  'question-classifier': [...COMMON_FIELDS],
  answer: [...COMMON_FIELDS],
  tool: [...COMMON_FIELDS],
  'variable-aggregator': [...COMMON_FIELDS],
  assigner: [...COMMON_FIELDS],
  loop: [...COMMON_FIELDS],
  'loop-start': [...COMMON_FIELDS],
  'loop-end': [...COMMON_FIELDS],
  iteration: [...COMMON_FIELDS],
  'iteration-start': [...COMMON_FIELDS],
  'parameter-extractor': [...COMMON_FIELDS],
  'document-extractor': [
    ...COMMON_FIELDS,
    { label: '文档来源', path: 'data.variable_selector' },
    { label: '多文件', path: 'data.is_array_file' },
    { label: '提取模式', path: 'data.extract_mode' },
    { label: '预览模式', path: 'data.preview_mode' }
  ],
  'list-operator': [...COMMON_FIELDS],
  'human-input': [...COMMON_FIELDS]
}

export type FieldOption = { label: string; value: string }

/**
 * 从节点 data 的 prompt_template 数组中收集实际存在的 role（system/user/assistant）。
 */
function getPromptRolesInNodeData(nodeData: any): string[] {
  const pt = nodeData?.prompt_template
  if (!Array.isArray(pt)) return []
  const roles: string[] = []
  for (const item of pt) {
    if (item && typeof item === 'object' && item.role != null) {
      const r = String(item.role).toLowerCase()
      if (r === 'system' || r === 'user' || r === 'assistant') roles.push(r)
    }
  }
  return [...new Set(roles)]
}

/**
 * 按节点类型返回可配置项列表（用于协议步骤「配置字段」下拉）。
 */
function getConfigurableFieldsForNodeType(type: string): ConfigurableFieldItem[] {
  const t = String(type || '').trim().toLowerCase()
  return FIELDS_BY_NODE_TYPE[t] ?? COMMON_FIELDS
}

/**
 * 将可配置项转为下拉选项 { label, value }，value 为 path。
 * 若传入 nodeData（llm 节点），仅保留该节点 prompt 中实际存在的角色项（system/user/assistant），没有的就不显示。
 */
export function getFieldOptionsForNodeType(type: string, nodeData?: any): FieldOption[] {
  const items = getConfigurableFieldsForNodeType(type)
  const t = String(type || '').trim().toLowerCase()
  let list = items
  if (t === 'llm' && nodeData != null) {
    const rolesPresent = getPromptRolesInNodeData(nodeData)
    list = items.filter((item) => {
      if (item.path === 'data.prompt_template.system' || item.path === 'data.prompt_template.user' || item.path === 'data.prompt_template.assistant') {
        const role = item.path.replace('data.prompt_template.', '')
        return rolesPresent.includes(role)
      }
      return true
    })
  }
  return list.map((item) => ({ label: item.label, value: item.path }))
}

/**
 * 根据 path 反查 label（用于校验提示等）。
 */
export function getLabelForPath(path: string, nodeType?: string): string | null {
  const type = (nodeType || '').trim().toLowerCase()
  const list = type ? FIELDS_BY_NODE_TYPE[type] ?? COMMON_FIELDS : [...COMMON_FIELDS, ...Object.values(FIELDS_BY_NODE_TYPE).flat()]
  const found = list.find((item) => item.path === path)
  return found ? found.label : null
}

/**
 * 根据 path 取 pathsForEdit；若无则返回 [path]。
 * prompt_template.system / .user / .assistant 校验的是「某角色」内容，可编辑仍为整个 prompt_template。
 */
export function getPathsForEdit(path: string, nodeType: string): string[] {
  const list = getConfigurableFieldsForNodeType(nodeType)
  const item = list.find((i) => i.path === path)
  if (item?.pathsForEdit?.length) return item.pathsForEdit
  if (path === 'data.prompt_template.system' || path === 'data.prompt_template.user' || path === 'data.prompt_template.assistant') {
    return ['data.prompt_template']
  }
  return [path]
}
