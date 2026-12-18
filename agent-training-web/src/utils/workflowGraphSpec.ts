import { toolLabel } from '../components/workflow/nodeGuide.ts'
import type { InjectionKey, Ref } from 'vue'
import type { DatasetItem } from '../api/knowledgeApi'
/** 资料集选择和检索参数是同一节点的两个页签，只在当前属性面板共享目录。 */
export const workflowDatasetsKey: InjectionKey<Ref<DatasetItem[]>> = Symbol('workflowDatasets')
export const FLOW_VERSION = 'training.flow/1'
// 导入图省略 max_steps 时沿用编译器的值。画布新建节点会显式写入 3。
export const DEFAULT_AGENT_STEPS = 4
export const DEFAULT_AGENT_CONTEXT_BYTES = 32768
export type WorkflowToolCatalog = ReadonlyMap<string, WorkflowCapabilities['tools'][number]>
export interface WorkflowCapabilities {
  scriptLanguages?: string[]
  tools: Array<{ name: string; description: string; inputs: Record<string, string>; outputs: Record<string, string> }>
  endpoints: Array<{ name: string; method: string; parameters: string[] }>
}

export function supportsWorkflowNode(nodeType: string) {
  return Object.prototype.hasOwnProperty.call(nodeFields, nodeType)
}

type Data = Record<string, any>

const nativeLabels: Record<string, string> = { code: '代码计算', answer: '回答', 'document-extractor': '读取文档' }

export function nodeLabel(type: string, fallback: string) {
  return Object.prototype.hasOwnProperty.call(nativeLabels, type)
    ? nativeLabels[type]! : fallback
}

/** 节点卡片只展示实际参与执行的参数。 */
export function nativeSummary(type: string, data: Data): string[] | undefined {
  switch (type) {
    case 'code': {
      if (data.language === 'training.expr/1') return [data.code || '待填写表达式']
      const language = data.language === 'python3' ? 'Python' : data.language === 'javascript' ? 'JavaScript' : '待选择语言'
      return [language + ' · ' + (data.outputs?.length ?? 0) + ' 个输出']
    }
    case 'answer': return [data.answer || '待填写回答']
    case 'document-extractor': return [data.dataset_id && data.document_id ? '已选择平台文档' : '待选择文档']
    case 'list-operator': {
      if (!data.selector?.length) return ['待选择列表']
      const order = data.order === 'asc' ? '升序' : data.order === 'desc' ? '降序' : '原序'
      return [[data.unique && '去重', order, '最多 ' + (data.limit ?? 32) + ' 项'].filter(Boolean).join(' · ')]
    }
    case 'http-request': return [data.endpoint || '待选择教学端点']
    case 'agent': return [(data.model?.name || '待选择模型') + ' · 最多 ' + (data.max_steps ?? DEFAULT_AGENT_STEPS) + ' 轮',
      Array.isArray(data.tools) && data.tools.length ? data.tools.map(toolLabel).join('、') : '待授权工具']
    case 'tool': return [data.tool ? toolLabel(data.tool) : '待选择平台工具']
  }
}

/** 只为新节点选择默认值，已保存的工作流始终保留原语义。 */
export function initialNodeData(type: string, defaults: Data): Data {
  const base = { type, title: nodeLabel(type, defaults.title) }
  switch (type) {
    case 'agent':
    case 'parameter-extractor':
    case 'question-classifier': {
      const model = { ...base, model: { provider: '', name: '', mode: 'chat', completion_params: {} },
        instruction: '', query: '' }
      if (type === 'agent') return { ...model, tools: [], max_steps: 3, context_bytes: DEFAULT_AGENT_CONTEXT_BYTES }
      if (type === 'parameter-extractor') return { ...model, parameters: [{ name: '', type: 'string' }] }
      return { ...model, classes: [{ id: 'class_1', name: '分类 1' }, { id: 'class_2', name: '分类 2' }] }
    }
    case 'list-operator':
      return { ...base, selector: [], input_type: 'array[string]', order: 'keep', unique: false, offset: 0, limit: 32 }
    case 'code':
      return { ...base, language: 'training.expr/1', code: '', variables: [] }
    case 'answer':
      return { ...base, answer: '' }
    case 'document-extractor':
      return { ...base, dataset_id: '', document_id: '' }
    case 'http-request':
      return { ...base, endpoint: '', arguments: {} }
    case 'tool':
      return { ...base, tool: '', arguments: {} }
    case 'iteration':
      return { ...defaults, parallel_nums: 2, limit: 8 }
    case 'assigner':
      return { ...base, items: [] }
    case 'knowledge-retrieval':
      return { ...base, query_variable_selector: [], dataset_id: '', retrieval: {
        top_k: 4, search_method: 'semantic_search', reranking_enable: false, reranking_model: null
      } }
    default: return defaults
  }
}

// 数据字段与 WorkflowCompiler 对齐。容器归属和布局只存在于节点本身。
const nodeFields: Record<string, string[]> = {
  start: ['variables'],
  end: ['outputs'],
  llm: ['model', 'prompt_template', 'context', 'history_turns'],
  'template-transform': ['template', 'variables'],
  'knowledge-retrieval': ['query_variable_selector', 'dataset_id', 'retrieval'],
  'if-else': ['cases'],
  'variable-aggregator': ['output_type', 'variables'],
  iteration: ['iterator_selector', 'output_selector', 'iterator_input_type', 'output_type',
    'is_parallel', 'parallel_nums', 'limit', 'start_node_id'],
  loop: ['loop_variables', 'break_conditions', 'logical_operator', 'loop_count', 'start_node_id'],
  assigner: ['items'],
  'iteration-start': [], 'loop-start': [], 'loop-end': [],
  'http-request': ['endpoint', 'arguments'],
  tool: ['tool', 'arguments'],
  agent: ['model', 'instruction', 'query', 'tools', 'max_steps', 'history_turns', 'context_bytes'],
  'question-classifier': ['model', 'instruction', 'query', 'classes'],
  'parameter-extractor': ['model', 'instruction', 'query', 'parameters'],
  'list-operator': ['selector', 'input_type', 'order', 'unique', 'offset', 'limit'],
  'document-extractor': ['dataset_id', 'document_id'],
  code: ['language', 'variables', 'code', 'outputs'],
  answer: ['answer']
}

/** 保存业务配置时过滤画布临时字段、上游凭据和服务地址。 */
export function nativeNodeData(data: Data): Data {
  if (!supportsWorkflowNode(data.type)) throw new Error('未支持的工作流节点')
  if (data.type === 'start' && Array.isArray(data.variables)) {
    // 图只持久化附件声明，文件内容和每次运行的引用均不属于教学模板。
    data = { ...data, variables: data.variables.map((field: Data) => field?.type === 'file'
      ? { variable: field.variable, type: field.type, label: field.label, required: field.required === true }
      : field) }
  }
  if (data.type === 'code' && data.language === 'training.expr/1' && 'outputs' in data) {
    // 表达式只产生固定的 result，切换语言后清除多余的脚本输出声明。
    data = { ...data }
    delete data.outputs
  }
  const keys = ['type', 'title', 'desc', ...nodeFields[data.type]!]
  return Object.fromEntries(keys.filter(key => Object.prototype.hasOwnProperty.call(data, key)).map(key => [key, data[key]]))
}

/** Vue Flow 使用 parentNode，写入教学图时转换为唯一的 parentId。 */
export function nativeNode(node: Data): Data {
  const parentId = node.parentNode ?? node.parentId
  const saved: Data = { id: node.id, position: { x: node.position.x, y: node.position.y },
    data: nativeNodeData(node.data) }
  if (parentId) saved.parentId = parentId
  for (const property of ['width', 'height', 'zIndex']) {
    if (Number.isFinite(node[property])) saved[property] = node[property]
  }
  return saved
}
/** 顺序决定优先级，稳定的出口 ID 同时用于画布、步骤校验和分支执行。 */
export function branchHandles(cases?: Array<{ case_id?: string }>) {
  const branches = Array.isArray(cases) && cases.length ? cases : [{}]
  return [
    ...branches.map((item, index) => ({
      id: item?.case_id || 'true',
      label: index === 0 ? 'IF' : `ELIF ${index}`
    })),
    { id: 'false', label: 'ELSE' }
  ]
}

/** 教师步骤编辑和连线断言必须使用画布保存的同一组出口。 */
export function workflowExits(source?: Data | null): Array<{ id: string; label: string }> {
  const type = source?.data?.type || source?.type
  if (type === 'if-else') return branchHandles(source?.data?.cases)
  if (type !== 'question-classifier' || !Array.isArray(source?.data?.classes)) return []
  return source.data.classes.filter((item: Data) => item?.id)
    .map((item: Data) => ({ id: item.id, label: item.name?.trim() || item.id }))
}

export function nativeEdge(edge: Data) {
  const port = edge.sourceHandle || edge.port || 'source'
  // Vue Flow 的 handle 仅用于展示。保存时以 port 作为唯一出口，避免重新连线后遗留旧 handle。
  return {
    id: edge.id || [edge.source, port, edge.target, 'target'].join('-'),
    source: edge.source, target: edge.target, port,
    ...(edge.zIndex ? { zIndex: edge.zIndex } : {})
  }
}

function displayKind(value?: string): string {
  const kind = (value || '').toLowerCase()
  if (kind.startsWith('array[')) return `Array[${displayKind(kind.slice(6, -1))}]`
  if (kind === 'number') return 'Number'
  if (kind === 'boolean' || kind === 'checkbox') return 'Boolean'
  if (kind === 'object') return 'Object'
  return 'String'
}

export function nativeSourceVariables(node: Data, editing?: Data, chat = false) {
  const parent = editing?.parentNode ?? editing?.parentId
  const data = node.data ?? {}
  return nativeOutputs({ ...data, type: data.type || data.originalType }, !!parent && parent === node.id, chat)
    .map(field => ({ label: field.name, value: field.name, type: field.type }))
}

/** 子图能读入参和当前下标，只有下游能读容器最终产物。界面不展示未声明的引擎字段。 */
export function nativeOutputs(data: Data, inside = false, chat = false): Array<{ name: string; type: string }> {
  const text = { name: 'text', type: 'String' }
  switch (data.type) {
    case 'start': {
      const fields = (data.variables ?? []).filter((item: Data) => item.variable && (!chat || item.variable !== 'query'))
        .map((item: Data) => ({ name: item.variable, type: displayKind(item.type) }))
      return chat ? [{ name: 'query', type: 'String' }, ...fields] : fields
    }
    case 'loop': {
      const state = (data.loop_variables ?? []).filter((item: Data) => item.label)
        .map((item: Data) => ({ name: item.label, type: displayKind(item.var_type) }))
      return inside
        ? [...state, { name: 'index', type: 'Number' }]
        : [...state, { name: 'loop_round', type: 'Number' }, { name: 'exit', type: 'String' }]
    }
    case 'iteration': {
      if (!inside) return [{ name: 'output', type: displayKind(data.output_type || 'array[string]') }]
      // 检索结果是片段对象数组，子图实际收到每个片段的 content。
      const element = displayKind(data.iterator_input_type?.slice(6, -1))
      return [{ name: 'item', type: element === 'Object' ? 'String' : element }, { name: 'index', type: 'Number' }]
    }
    case 'question-classifier': return [{ name: 'class_id', type: 'String' }, { name: 'class_name', type: 'String' }]
    case 'parameter-extractor': return (data.parameters ?? []).filter((item: Data) => item.name)
      .map((item: Data) => ({ name: item.name, type: displayKind(item.type) }))
    case 'list-operator': return [{ name: 'result', type: displayKind(data.input_type || 'array[string]') },
      { name: 'length', type: 'Number' }]
    case 'code': return data.language === 'training.expr/1' ? [{ name: 'result', type: 'Number' }]
      : (Array.isArray(data.outputs) ? data.outputs : []).filter((o: Data) => o.name)
        .map((o: Data) => ({ name: o.name, type: displayKind(o.type) }))
    case 'answer': return [{ name: 'answer', type: 'String' }]
    case 'document-extractor':
    case 'llm': return [text]
    case 'knowledge-retrieval': return [{ name: 'result', type: 'Array[Object]' }]
    case 'variable-aggregator': return [{ name: 'output', type: displayKind(data.output_type) }]
    case 'template-transform': return [{ name: 'output', type: 'String' }]
    case 'agent': return [text, { name: 'steps', type: 'Number' }, { name: 'tool_calls', type: 'Number' },
      { name: 'observation_reads', type: 'Number' }]
    case 'http-request': return [{ name: 'body', type: 'String' }, { name: 'status_code', type: 'Number' }]
    case 'tool':
      if (typeof data.tool === 'string' && data.tool.startsWith('mcp.')) return [text]
      switch (data.tool) {
        case 'writing.proofread': return [text, { name: 'done', type: 'Boolean' }]
        case 'survey.split':
        case 'text.split': return [{ name: 'items', type: 'Array[String]' }]
        case 'text.length':
        case 'math.calculate': return [{ name: 'value', type: 'Number' }]
        case 'text.join':
        case 'paper.title':
        case 'sun.rise':
        case 'sun.set':
        case 'geo.locate':
        case 'geo.weather':
        case 'library.stock':
        case 'data.lookup':
        case 'room.status':
        case 'room.book':
        case 'order.status':
        case 'order.cancel':
        case 'library.policy':
        case 'campus.rules':
        case 'travel.weather':
        case 'travel.hours':
        case 'text.trim': return [text]
      }
  }
  return []
}
