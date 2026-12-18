/**
 * 按节点类型定义「属性面板可配置项」：协议步骤「配置字段」仅展示这些项，用 label 展示、path 存校验与同步。
 * 与 workflow/nodes 下各 Node Config.vue 的 canEdit/updateField 一一对应，复用节点内已有字段。
 */
export interface ConfigurableFieldItem {
  label: string
  path: string
  /** 需要一起开放编辑的路径（如更换知识库时清空已选文档） */
  pathsForEdit?: string[]
}

const COMMON_FIELDS: ConfigurableFieldItem[] = [
  { label: '节点名称', path: 'data.title' }
]

const modelFields: ConfigurableFieldItem[] = [
  ...COMMON_FIELDS,
  { label: '模型', path: 'data.model' },
  { label: '指令', path: 'data.instruction' },
  { label: '问题', path: 'data.query' }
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
    { label: '上下文开关', path: 'data.context.enabled' },
    { label: '上下文来源', path: 'data.context.variable_selector' },
    { label: 'Prompt', path: 'data.prompt_template' },
  ],
  'knowledge-retrieval': [
    ...COMMON_FIELDS,
    { label: '知识库', path: 'data.dataset_id' },
    { label: '查询文本来源', path: 'data.query_variable_selector' },
    { label: 'Top K', path: 'data.retrieval.top_k' },
    { label: '重排序', path: 'data.retrieval.reranking_enable' },
    { label: '重排模型', path: 'data.retrieval.reranking_model' },
    { label: '检索方式', path: 'data.retrieval.search_method' },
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
  answer: [
    ...COMMON_FIELDS,
    { label: '答案', path: 'data.answer' }
  ],
  'variable-aggregator': [
    ...COMMON_FIELDS,
    { label: '输出类型', path: 'data.output_type' },
    { label: '变量', path: 'data.variables' },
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
  ],
  'loop-start': [...COMMON_FIELDS],
  'loop-end': [...COMMON_FIELDS],
  iteration: [
    ...COMMON_FIELDS,
    { label: '是否并行', path: 'data.is_parallel' },
    { label: '并行数', path: 'data.parallel_nums' },
    { label: '迭代器来源', path: 'data.iterator_selector' },
    { label: '输出选择器', path: 'data.output_selector' },
    { label: '最多处理项数', path: 'data.limit' }
  ],
  'iteration-start': [...COMMON_FIELDS],
  agent: [...modelFields, { label: '允许工具', path: 'data.tools' }, { label: '最大决策轮数', path: 'data.max_steps' },
    { label: '上下文上限', path: 'data.context_bytes' }],
  'question-classifier': [...modelFields, { label: '分类出口', path: 'data.classes' }],
  'parameter-extractor': [...modelFields, { label: '提取字段', path: 'data.parameters' }],
  'http-request': [...COMMON_FIELDS, { label: '教学端点', path: 'data.endpoint' }, { label: '端点参数', path: 'data.arguments' }],
  tool: [...COMMON_FIELDS, { label: '平台工具', path: 'data.tool' }, { label: '工具参数', path: 'data.arguments' }],
  'list-operator': [
    ...COMMON_FIELDS, { label: '输入列表', path: 'data.selector' }, { label: '排序', path: 'data.order' },
    { label: '移除重复项', path: 'data.unique' }, { label: '跳过条数', path: 'data.offset' },
    { label: '最多保留', path: 'data.limit' }
  ],
  code: [...COMMON_FIELDS,
    { label: '语言', path: 'data.language', pathsForEdit: ['data.language', 'data.outputs', 'data.code'] },
    { label: '代码或表达式', path: 'data.code' }, { label: '输入变量', path: 'data.variables' },
    { label: '输出字段', path: 'data.outputs' }],
  'document-extractor': [
    ...COMMON_FIELDS,
    { label: '知识库', path: 'data.dataset_id', pathsForEdit: ['data.dataset_id', 'data.document_id'] },
    { label: '文档', path: 'data.document_id' }
  ]
}

export type FieldOption = { label: string; value: string }

function getConfigurableFieldsForNodeType(type: string): ConfigurableFieldItem[] {
  return Object.prototype.hasOwnProperty.call(FIELDS_BY_NODE_TYPE, type) ? FIELDS_BY_NODE_TYPE[type]! : COMMON_FIELDS
}

export function getFieldOptionsForNodeType(type: string): FieldOption[] {
  return getConfigurableFieldsForNodeType(type).map(({ label, path }) => ({ label, value: path }))
}

/**
 * 根据 path 反查 label（用于校验提示等）。
 */
export function getLabelForPath(path: string, nodeType?: string): string | null {
  const type = (nodeType || '').trim().toLowerCase()
  const list = type ? getConfigurableFieldsForNodeType(type) : [...COMMON_FIELDS, ...Object.values(FIELDS_BY_NODE_TYPE).flat()]
  const found = list.find((item) => item.path === path)
  return found ? found.label : null
}

/**
 * 根据 path 取 pathsForEdit；若无则返回 [path]。
 */
export function getPathsForEdit(path: string, nodeType: string): string[] {
  const list = getConfigurableFieldsForNodeType(nodeType)
  const item = list.find((i) => i.path === path)
  if (item?.pathsForEdit?.length) return item.pathsForEdit
  return [path]
}
