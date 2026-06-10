import { toDifyValueType } from './valueTypes'

const BASE_DIFY_FIELDS = [
  'title',
  'desc',
  'type',
  'version',
  'error_strategy',
  'default_value',
  'retry_config'
]

const NODE_DIFY_FIELDS: Record<string, string[]> = {
  start: ['variables'],
  end: ['outputs', 'end_dependencies', 'end_stream_variable_selector_mapping'],
  answer: ['answer', 'answer_dependencies', 'answer_generate_route'],
  llm: [
    'model',
    'prompt_template',
    'prompt_config',
    'memory',
    'context',
    'vision',
    'structured_output',
    'structured_output_enabled',
    'reasoning_format'
  ],
  agent: [
    'agent_strategy_provider_name',
    'agent_strategy_name',
    'agent_strategy_label',
    'agent_parameters',
    'memory',
    'tool_node_version'
  ],
  'knowledge-retrieval': [
    'query_variable_selector',
    'query_attachment_selector',
    'dataset_ids',
    'retrieval_mode',
    'multiple_retrieval_config',
    'single_retrieval_config',
    'metadata_filtering_mode',
    'metadata_model_config',
    'metadata_filtering_conditions',
    'vision'
  ],
  'if-else': ['logical_operator', 'conditions', 'cases'],
  code: ['variables', 'code_language', 'code', 'outputs', 'dependencies'],
  'template-transform': ['variables', 'template'],
  'question-classifier': ['query_variable_selector', 'model', 'classes', 'instruction', 'memory', 'vision'],
  'http-request': ['method', 'url', 'authorization', 'headers', 'params', 'body', 'timeout', 'ssl_verify'],
  tool: [
    'provider_id',
    'provider_type',
    'provider_name',
    'tool_name',
    'tool_label',
    'tool_configurations',
    'credential_id',
    'plugin_unique_identifier',
    'tool_parameters',
    'tool_node_version'
  ],
  'variable-aggregator': ['output_type', 'variables', 'advanced_settings'],
  assigner: ['items'],
  'parameter-extractor': ['model', 'query', 'parameters', 'instruction', 'memory', 'reasoning_mode', 'vision'],
  'document-extractor': ['variable_selector', 'is_array_file'],
  'list-operator': ['variable', 'filter_by', 'order_by', 'limit', 'extract_by'],
  loop: ['start_node_id', 'loop_count', 'break_conditions', 'logical_operator', 'loop_variables', 'outputs'],
  'loop-start': [],
  'loop-end': ['outputs', 'current_output'],
  iteration: [
    'start_node_id',
    'parent_loop_id',
    'iterator_selector',
    'output_selector',
    'is_parallel',
    'parallel_nums',
    'error_handle_mode',
    'flatten_output'
  ],
  'iteration-start': ['outputs', 'current_output']
}

const normalizeType = (type: string | undefined): string => (type || '').toLowerCase().replace(/_/g, '-')

const selector = (raw: unknown): string[] =>
  Array.isArray(raw) ? raw.map(item => String(item ?? '')).filter(Boolean) : []

const objectOr = (raw: unknown, fallback: Record<string, any>): Record<string, any> =>
  raw && typeof raw === 'object' && !Array.isArray(raw) ? raw as Record<string, any> : { ...fallback }

const arrayOr = <T = any>(raw: unknown): T[] => Array.isArray(raw) ? raw as T[] : []

const cleanVariableSelectors = (raw: unknown) =>
  arrayOr<any>(raw)
    .map(item => ({
      variable: String(item?.variable ?? '').trim(),
      value_selector: selector(item?.value_selector)
    }))
    .filter(item => item.variable && item.value_selector.length > 0)

const cleanOutputVariables = (raw: unknown) =>
  arrayOr<any>(raw)
    .map(item => ({
      variable: String(item?.variable ?? item?.value_variable ?? '').trim(),
      value_selector: selector(item?.value_selector),
      value_type: toDifyValueType(item?.value_type ?? item?.type ?? 'string', 'string')
    }))
    .filter(item => item.variable && item.value_selector.length > 0)

const cleanCodeOutputs = (raw: unknown) => {
  const outputs = objectOr(raw, {})
  return Object.fromEntries(
    Object.entries(outputs)
      .map(([name, value]: [string, any]) => [
        String(name).trim(),
        {
          type: toDifyValueType(value?.type ?? value, 'string'),
          children: value?.children && typeof value.children === 'object' ? value.children : null
        }
      ] as const)
      .filter(([name]) => Boolean(name))
  )
}

const cleanToolInput = (raw: any) => {
  if (!raw || typeof raw !== 'object') return { type: 'constant', value: raw }
  const type = ['variable', 'mixed', 'constant'].includes(raw.type) ? raw.type : 'constant'
  return { type, value: raw.value }
}

const cleanToolInputs = (raw: unknown) => {
  const inputs = objectOr(raw, {})
  return Object.fromEntries(
    Object.entries(inputs)
      .map(([key, value]) => [key, cleanToolInput(value)] as const)
      .filter(([key, value]) => key && value.value != null)
  )
}

const cleanIfElseCases = (raw: unknown) => {
  const cases = arrayOr<any>(raw)
  if (cases.length === 0) return []
  return cases.map((item, index) => ({
    ...(index === 0 ? { id: 'true' } : {}),
    case_id: index === 0 ? 'true' : String(item?.case_id ?? item?.id ?? '').trim(),
    logical_operator: item?.logical_operator === 'or' ? 'or' : 'and',
    conditions: arrayOr<any>(item?.conditions).map(condition => ({
      id: String(condition?.id ?? condition?._id ?? '').trim(),
      varType: toDifyValueType(condition?.varType ?? condition?.variable_type ?? 'string', 'string'),
      variable_selector: selector(condition?.variable_selector),
      comparison_operator: String(condition?.comparison_operator ?? 'is'),
      value: condition?.value
    })).filter(condition => condition.variable_selector.length > 0)
  })).filter((item, index) => index === 0 || item.case_id)
}

const cleanAssignerItems = (raw: unknown) =>
  arrayOr<any>(raw)
    .map(item => ({
      variable_selector: selector(item?.variable_selector),
      input_type: ['variable', 'constant'].includes(item?.input_type) ? item.input_type : 'constant',
      operation: String(item?.operation ?? item?.write_mode ?? 'set'),
      value: item?.value
    }))
    .filter(item => item.variable_selector.length > 0)

const cleanParameterDefinitions = (raw: unknown) =>
  arrayOr<any>(raw)
    .map(item => ({
      name: String(item?.name ?? '').trim(),
      type: toDifyValueType(item?.type ?? 'string', 'string'),
      options: arrayOr<any>(item?.options).map(option => String(option ?? '').trim()).filter(Boolean),
      description: String(item?.description ?? ''),
      required: Boolean(item?.required)
    }))
    .filter(item => item.name)
    .map(item => item.options.length > 0 ? item : { ...item, options: undefined })

const normalizeByNodeType: Record<string, (data: Record<string, any>) => Record<string, any>> = {
  end(data) {
    data.outputs = cleanOutputVariables(data.outputs)
    return data
  },
  answer(data) {
    data.answer = String(data.answer ?? data.text ?? '')
    return data
  },
  llm(data) {
    data.prompt_template = Array.isArray(data.prompt_template) || (data.prompt_template && typeof data.prompt_template === 'object')
      ? data.prompt_template
      : [{ role: 'system', text: '' }]
    data.context = objectOr(data.context, { enabled: false, variable_selector: [] })
    data.vision = objectOr(data.vision, { enabled: false })
    if (data.memory && !data.memory?.window?.enabled) delete data.memory
    return data
  },
  agent(data) {
    data.agent_parameters = objectOr(data.agent_parameters, {})
    if (!data.tool_node_version) data.tool_node_version = '2'
    return data
  },
  'knowledge-retrieval'(data) {
    data.query_variable_selector = selector(data.query_variable_selector)
    data.query_attachment_selector = selector(data.query_attachment_selector)
    data.dataset_ids = arrayOr<any>(data.dataset_ids).map(id => String(id)).filter(Boolean)
    data.retrieval_mode = data.retrieval_mode === 'single' ? 'single' : 'multiple'
    data.vision = objectOr(data.vision, { enabled: false })
    return data
  },
  'if-else'(data) {
    data.cases = cleanIfElseCases(data.cases)
    if (!data.logical_operator) data.logical_operator = 'and'
    return data
  },
  code(data) {
    data.variables = cleanVariableSelectors(data.variables)
    data.outputs = cleanCodeOutputs(data.outputs)
    data.code_language = data.code_language === 'javascript' ? 'javascript' : 'python3'
    data.code = String(data.code ?? '')
    return data
  },
  'template-transform'(data) {
    data.variables = cleanVariableSelectors(data.variables)
    data.template = String(data.template ?? '')
    return data
  },
  'question-classifier'(data) {
    data.query_variable_selector = selector(data.query_variable_selector)
    data.classes = arrayOr<any>(data.classes)
      .map(item => ({ id: String(item?.id ?? '').trim(), name: String(item?.name ?? '').trim() }))
      .filter(item => item.id)
    data.vision = objectOr(data.vision, { enabled: false })
    return data
  },
  'http-request'(data) {
    data.method = String(data.method ?? 'get').toLowerCase()
    data.url = String(data.url ?? '')
    data.authorization = objectOr(data.authorization, { type: 'no-auth', config: null })
    data.headers = typeof data.headers === 'string' ? data.headers : ''
    data.params = typeof data.params === 'string' ? data.params : ''
    data.body = objectOr(data.body, { type: 'none', data: [] })
    data.timeout = objectOr(data.timeout, { max_connect_timeout: 0, max_read_timeout: 0, max_write_timeout: 0 })
    if (data.ssl_verify == null) data.ssl_verify = true
    return data
  },
  tool(data) {
    data.tool_configurations = objectOr(data.tool_configurations, {})
    data.tool_parameters = cleanToolInputs(data.tool_parameters)
    if (!data.tool_node_version) data.tool_node_version = '2'
    return data
  },
  'variable-aggregator'(data) {
    data.output_type = toDifyValueType(data.output_type ?? 'string', 'string')
    data.variables = arrayOr<any>(data.variables).map(selector).filter(item => item.length > 0)
    data.advanced_settings = objectOr(data.advanced_settings, { group_enabled: false, groups: [] })
    if (!Array.isArray(data.advanced_settings.groups)) data.advanced_settings.groups = []
    return data
  },
  assigner(data) {
    data.version = '2'
    data.items = cleanAssignerItems(data.items ?? data.variables)
    return data
  },
  'parameter-extractor'(data) {
    data.query = selector(data.query)
    data.parameters = cleanParameterDefinitions(data.parameters)
    data.reasoning_mode = data.reasoning_mode === 'prompt' ? 'prompt' : 'function_call'
    data.vision = objectOr(data.vision, { enabled: false })
    if (data.instruction == null) data.instruction = ''
    return data
  },
  'document-extractor'(data) {
    data.variable_selector = selector(data.variable_selector)
    data.is_array_file = Boolean(data.is_array_file)
    return data
  },
  'list-operator'(data) {
    const legacyVariable = data.variable ?? data.list ?? data.list_variable_selector
    data.variable = selector(legacyVariable)
    data.filter_by = objectOr(data.filter_by, { enabled: false, conditions: [] })
    if (!Array.isArray(data.filter_by.conditions)) data.filter_by.conditions = []
    data.order_by = objectOr(data.order_by, { enabled: false, key: '', value: 'asc' })
    data.order_by.value = data.order_by.value === 'desc' ? 'desc' : 'asc'
    data.limit = objectOr(data.limit, { enabled: false, size: -1 })
    if (data.limit.size == null) data.limit.size = -1
    data.extract_by = objectOr(data.extract_by, { enabled: false, serial: '1' })
    return data
  },
  loop(data) {
    data.loop_count = Number(data.loop_count ?? 10)
    data.break_conditions = arrayOr(data.break_conditions)
    data.logical_operator = data.logical_operator === 'or' ? 'or' : 'and'
    data.loop_variables = arrayOr<any>(data.loop_variables)
    data.outputs = objectOr(data.outputs, {})
    return data
  },
  'loop-end'(data) {
    data.outputs = arrayOr(data.outputs)
    if (!('current_output' in data)) data.current_output = null
    return data
  },
  iteration(data) {
    data.iterator_selector = selector(data.iterator_selector)
    data.output_selector = selector(data.output_selector)
    data.is_parallel = Boolean(data.is_parallel)
    data.parallel_nums = Number(data.parallel_nums ?? 10)
    data.error_handle_mode = data.error_handle_mode || 'terminated'
    data.flatten_output = data.flatten_output !== false
    return data
  },
  'iteration-start'(data) {
    data.outputs = arrayOr(data.outputs)
    if (!('current_output' in data)) data.current_output = null
    return data
  }
}

/**
 * 保存到 Dify 前只保留节点实体字段，避免配置页缓存、画布状态和教学 UI 字段污染 DSL。
 */
export function normalizeDifyNodeData(type: string | undefined, data: Record<string, any>): Record<string, any> {
  const normalizedType = normalizeType(type || data?.type || data?.originalType)
  const allowed = new Set([...BASE_DIFY_FIELDS, ...(NODE_DIFY_FIELDS[normalizedType] || [])])
  const cleaned: Record<string, any> = {}

  for (const [key, value] of Object.entries(data || {})) {
    if (allowed.has(key)) cleaned[key] = value
  }

  cleaned.type = normalizedType || data?.type
  if (!cleaned.title && data?.label) cleaned.title = data.label
  if (!cleaned.title) cleaned.title = String(data?.title ?? normalizedType)
  return normalizeByNodeType[normalizedType]?.(cleaned) ?? cleaned
}
