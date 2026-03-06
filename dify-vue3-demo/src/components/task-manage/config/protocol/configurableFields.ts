/**
 * 按节点类型定义「属性面板可配置项」：协议步骤「配置字段」仅展示这些项，用 label 展示、path 存校验与同步。
 * 与 workflow/nodes 下各 Node Config.vue 的 canEdit/updateField 一一对应，复用节点内已有字段。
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
    { label: '模型名称', path: 'data.model.name' },
    { label: '模型温度', path: 'data.model.completion_params.temperature' },
    { label: '记忆开关', path: 'data.memory.window.enabled' },
    { label: '记忆对话轮数', path: 'data.memory.window.size' },
    { label: '上下文开关', path: 'data.context.enabled' },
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
    { label: '查询文本来源', path: 'data.query_variable_selector' },
    { label: '检索模式', path: 'data.retrieval_mode' },
    { label: '多路 Top K', path: 'data.multiple_retrieval_config.top_k' },
    { label: '多路重排序', path: 'data.multiple_retrieval_config.reranking_enable' },
    { label: '多路重排模型', path: 'data.multiple_retrieval_config.reranking_model' },
    { label: '多路重排 Provider', path: 'data.multiple_retrieval_config.reranking_model.provider' },
    { label: '多路重排 Model', path: 'data.multiple_retrieval_config.reranking_model.model' },
    { label: '单路 Top K', path: 'data.single_retrieval_config.top_k' },
    { label: '单路 Score 阈值开关', path: 'data.single_retrieval_config.score_threshold_enabled' },
    { label: '单路 Score 阈值', path: 'data.single_retrieval_config.score_threshold' }
  ],
  'template-transform': [
    ...COMMON_FIELDS,
    { label: '模板内容', path: 'data.template' },
    { label: '变量映射', path: 'data.variables' }
  ],
  'if-else': [
    ...COMMON_FIELDS,
    { label: '分支条件', path: 'data.cases' }
  ],
  code: [
    ...COMMON_FIELDS,
    { label: '代码语言', path: 'data.code_language' },
    { label: '代码', path: 'data.code' },
    { label: '输入变量', path: 'data.variables' },
    { label: '输出变量', path: 'data.outputs' }
  ],
  'http-request': [
    ...COMMON_FIELDS,
    { label: '请求方法', path: 'data.method' },
    { label: '请求 URL', path: 'data.url' },
    { label: '请求头', path: 'data.headers' },
    { label: '查询参数', path: 'data.params' },
    { label: '请求体', path: 'data.body' }
  ],
  'question-classifier': [
    ...COMMON_FIELDS,
    { label: '模型', path: 'data.model' },
    { label: '分类类别', path: 'data.classes' },
    { label: '指令', path: 'data.instruction' },
    { label: '查询来源', path: 'data.query_variable_selector' }
  ],
  answer: [
    ...COMMON_FIELDS,
    { label: '答案', path: 'data.answer' }
  ],
  tool: [
    ...COMMON_FIELDS,
    { label: '工具名称', path: 'data.tool_name' },
    { label: '工具配置', path: 'data.tool_configurations' },
    { label: '工具参数', path: 'data.tool_parameters' },
    { label: 'Provider ID', path: 'data.provider_id' },
    { label: 'Provider 类型', path: 'data.provider_type' },
    { label: 'Provider 名称', path: 'data.provider_name' },
    { label: '工具标签', path: 'data.tool_label' },
    { label: '工具节点版本', path: 'data.tool_node_version' }
  ],
  'variable-aggregator': [
    ...COMMON_FIELDS,
    { label: '输出类型', path: 'data.output_type' },
    { label: '变量', path: 'data.variables' },
    { label: '高级设置', path: 'data.advanced_settings' }
  ],
  assigner: [
    ...COMMON_FIELDS,
    { label: '赋值项', path: 'data.items' }
  ],
  loop: [
    ...COMMON_FIELDS,
    { label: '循环变量', path: 'data.loop_variables' },
    { label: '逻辑运算符', path: 'data.logical_operator' },
    { label: '终止条件', path: 'data.break_conditions' },
    { label: '循环次数', path: 'data.loop_count' },
    { label: '错误处理模式', path: 'data.error_handle_mode' }
  ],
  'loop-start': [...COMMON_FIELDS],
  'loop-end': [...COMMON_FIELDS],
  iteration: [
    ...COMMON_FIELDS,
    { label: '是否并行', path: 'data.is_parallel' },
    { label: '并行数', path: 'data.parallel_nums' },
    { label: '错误处理模式', path: 'data.error_handle_mode' },
    { label: '扁平化输出', path: 'data.flatten_output' },
    { label: '迭代器来源', path: 'data.iterator_selector' },
    { label: '迭代器输入类型', path: 'data.iterator_input_type' },
    { label: '输出选择器', path: 'data.output_selector' },
    { label: '输出类型', path: 'data.output_type' }
  ],
  'iteration-start': [...COMMON_FIELDS],
  'parameter-extractor': [
    ...COMMON_FIELDS,
    { label: '模型', path: 'data.model' },
    { label: '参数', path: 'data.parameters' },
    { label: '指令', path: 'data.instruction' },
    { label: '推理模式', path: 'data.reasoning_mode' },
    { label: '查询', path: 'data.query' }
  ],
  'document-extractor': [
    ...COMMON_FIELDS,
    { label: '文档来源', path: 'data.variable_selector' },
    { label: '多文件', path: 'data.is_array_file' },
    { label: '提取模式', path: 'data.extract_mode' },
    { label: '预览模式', path: 'data.preview_mode' }
  ],
  'list-operator': [
    ...COMMON_FIELDS,
    { label: '操作', path: 'data.operation' },
    { label: '索引', path: 'data.index' },
    { label: '列表来源', path: 'data.list' }
  ],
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
