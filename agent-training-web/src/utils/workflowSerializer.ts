/**
 * 工作流序列化为 Dify DSL 图结构（nodes + edges + viewport）。
 * 保存时由 StudentWorkflow / StandardTraining 将 generateDiff() 结果合并进 graph 或 workflow.graph。
 */
import { useTaskStore } from '@/stores/taskStore'
import { isDifyNodeType } from '@/constants/difyNodeTypes'
import { DEFAULT_LLM_PROVIDER } from '@/config/defaultModel'

export interface GenerateDiffResult {
  nodes: any[]
  edges: any[]
  viewport?: { x: number; y: number; zoom: number } | null
}

type StartVariableType =
  | 'text-input'
  | 'paragraph'
  | 'select'
  | 'number'
  | 'checkbox'
  | 'file'
  | 'file-list'
  | 'json_object'

const START_VARIABLE_TYPES = new Set<StartVariableType>([
  'text-input',
  'paragraph',
  'select',
  'number',
  'checkbox',
  'file',
  'file-list',
  'json_object'
])

function normalizeStartVariableType(raw: unknown): StartVariableType {
  const type = String(raw ?? 'text-input').toLowerCase()
  if (type === 'file[]' || type === 'files') return 'file-list'
  if (type === 'json' || type === 'object') return 'json_object'
  return START_VARIABLE_TYPES.has(type as StartVariableType) ? (type as StartVariableType) : 'text-input'
}

function normalizeStringList(raw: unknown): string[] {
  if (!Array.isArray(raw)) return []
  return raw.map((item) => String(item ?? '').trim()).filter(Boolean)
}

function normalizeFileExtensions(raw: unknown): string[] {
  return normalizeStringList(raw).map((item) => item.startsWith('.') ? item : `.${item}`)
}

function normalizeStartOptions(raw: unknown): string[] {
  const seen = new Set<string>()
  const options: string[] = []
  if (!Array.isArray(raw)) return options
  for (const item of raw) {
    const value = typeof item === 'object' && item != null
      ? String((item as any).label ?? (item as any).value ?? '').trim()
      : String(item ?? '').trim()
    if (!value || seen.has(value)) continue
    seen.add(value)
    options.push(value)
  }
  return options
}

function defaultStartVariableValue(type: StartVariableType): any {
  if (type === 'checkbox') return false
  if (type === 'number' || type === 'select' || type === 'file' || type === 'file-list') return undefined
  return ''
}

function normalizeStartNodeDataForDify(data: any) {
  if (!data || data.type !== 'start') return data
  const normalized = { ...data }
  const variables = Array.isArray(normalized.variables) ? normalized.variables : []
  normalized.variables = variables
    .map((raw: any) => {
      const type = normalizeStartVariableType(raw?.type)
      const variable = String(raw?.variable ?? raw?.label ?? '').trim()
      if (!variable) return null
      const payload: Record<string, any> = {
        variable,
        label: String(raw?.label ?? variable).trim() || variable,
        description: String(raw?.description ?? raw?.hint ?? ''),
        type,
        required: raw?.required !== false,
        default: raw?.default ?? defaultStartVariableValue(type),
        hint: String(raw?.hint ?? raw?.description ?? ''),
        placeholder: String(raw?.placeholder ?? '')
      }

      if (type === 'text-input' || type === 'paragraph') {
        payload.max_length = Number(raw?.max_length ?? (type === 'text-input' ? 256 : 4096))
        payload.options = []
      } else if (type === 'select') {
        payload.options = normalizeStartOptions(raw?.options)
        if (payload.default && !payload.options.includes(String(payload.default))) delete payload.default
      } else if (type === 'number') {
        if (raw?.unit != null) payload.unit = String(raw.unit)
      } else if (type === 'checkbox') {
        payload.default = Boolean(raw?.default)
      } else if (type === 'json_object') {
        const jsonSchema = String(raw?.json_schema ?? '').trim()
        if (jsonSchema) {
          try {
            JSON.parse(jsonSchema)
            payload.json_schema = jsonSchema
          } catch {
            payload.json_schema = ''
          }
        } else {
          payload.json_schema = ''
        }
      } else if (type === 'file' || type === 'file-list') {
        payload.max_length = type === 'file-list' ? Number(raw?.max_length ?? 5) : 1
        payload.allowed_file_types = normalizeStringList(raw?.allowed_file_types)
        if (payload.allowed_file_types.length === 0) payload.allowed_file_types = ['document']
        payload.allowed_file_extensions = normalizeFileExtensions(raw?.allowed_file_extensions)
        payload.allowed_file_upload_methods = normalizeStringList(raw?.allowed_file_upload_methods)
        if (payload.allowed_file_upload_methods.length === 0) payload.allowed_file_upload_methods = ['local_file', 'remote_url']
        delete payload.default
        delete payload.options
      }

      if (raw?.hide === true) payload.hide = true
      return payload
    })
    .filter(Boolean)
  return normalized
}

export const generateDiff = (): GenerateDiffResult => {
  const taskStore = useTaskStore()
  const changes = taskStore.changedData
  const originalNodes = taskStore.originalGraph?.nodes || []
  const addedNodes = taskStore.addedNodes || []
  const deletedNodes = taskStore.deletedNodes || []
  const currentEdges = taskStore.currentEdges || []

  let plainEdges: any[] = []
  try {
    plainEdges = JSON.parse(JSON.stringify(currentEdges))
  } catch (e) {
    console.error('[workflowSerializer] Failed to serialize edges:', e)
    plainEdges = []
  }

  const resultNodes: any[] = []

  /** 将参数类型转为 Dify DSL 小写格式，如 array[string]、array[number] */
  const toDifyParamType = (t: string): string => {
    const key = String(t ?? 'string').trim()
    const lower = key.toLowerCase()
    if (lower.startsWith('array[') && lower.endsWith(']')) return lower
    const fromPascal: Record<string, string> = {
      String: 'string',
      Number: 'number',
      Boolean: 'boolean',
      Object: 'object',
      'Array[String]': 'array[string]',
      'Array[Number]': 'array[number]',
      'Array[Object]': 'array[object]',
      'Array[Boolean]': 'array[boolean]'
    }
    return fromPascal[key] ?? lower
  }

  /** 参数提取器节点 data 规范为 Dify DSL 格式：query、vision、parameters（小写 type、required） */
  const normalizeParameterExtractorDataForDify = (data: any) => {
    if (!data || data.type !== 'parameter-extractor') return data
    const d = { ...data }
    d.query = Array.isArray(d.query) && d.query.length >= 2
      ? d.query
      : Array.isArray(d.query_variable_selector) && d.query_variable_selector.length >= 2
        ? d.query_variable_selector
        : ['sys', 'query']
    delete d.query_variable_selector
    d.vision = d.vision && typeof d.vision === 'object' ? d.vision : { enabled: false }
    if (Array.isArray(d.parameters)) {
      d.parameters = d.parameters.map((p: any) => ({
        name: p.name ?? '',
        type: toDifyParamType(p.type ?? 'string'),
        description: p.description ?? '',
        required: Boolean(p.required)
      }))
    }
    return d
  }

  /** 将节点数据中所有 model.provider 统一为当前供应商，消除旧模板残留的 tongyi 等旧值 */
  const normalizeModelProvider = (data: any) => {
    // LLM / parameter-extractor / question-classifier 等直接在 data.model 上
    if (data.model?.provider && typeof data.model.provider === 'string') {
      data.model.provider = DEFAULT_LLM_PROVIDER
    }
    // Agent 节点：data.agent_parameters.model.value.provider
    const agentModelVal = data.agent_parameters?.model?.value
    if (agentModelVal?.provider && typeof agentModelVal.provider === 'string') {
      agentModelVal.provider = DEFAULT_LLM_PROVIDER
    }
    // 知识检索节点：data.multiple_retrieval_config.reranking_model.provider
    const rerankModel = data.multiple_retrieval_config?.reranking_model
    if (rerankModel?.provider && typeof rerankModel.provider === 'string') {
      rerankModel.provider = DEFAULT_LLM_PROVIDER
    }
    const singleModel = data.single_retrieval_config?.model
    if (singleModel?.provider && typeof singleModel.provider === 'string') {
      singleModel.provider = DEFAULT_LLM_PROVIDER
    }
  }

  /** 兜底修正 completion_params，防止旧数据里 top_k=0 导致模型空输出 */
  const normalizeCompletionParams = (cp: any) => {
    if (!cp || typeof cp !== 'object') return
    if (cp.top_k == null || Number(cp.top_k) <= 0) cp.top_k = 50
    if (cp.top_p == null || Number(cp.top_p) <= 0) cp.top_p = 0.7
    if (cp.temperature == null) cp.temperature = 0.7
    if (cp.max_tokens == null || Number(cp.max_tokens) <= 0) cp.max_tokens = 4096
  }

  const cleanData = (data: any) => {
    const cleaned = { ...data }
    delete cleaned.selected
    delete cleaned.dragging
    delete cleaned.resizing
    delete cleaned.handleBounds
    delete cleaned.hovered
    delete cleaned.isNew
    delete cleaned.executionStep
    if (cleaned.originalType) {
      cleaned.type = cleaned.originalType
      delete cleaned.originalType
    }
    if (!cleaned.title && cleaned.label) {
      cleaned.title = cleaned.label
    }
    delete cleaned.label
    const isLlm = (cleaned.type || '').toString().toLowerCase() === 'llm'
    if (isLlm && cleaned.memory != null && !cleaned.memory?.window?.enabled) {
      delete cleaned.memory
    }
    normalizeModelProvider(cleaned)
    normalizeCompletionParams(cleaned.model?.completion_params)
    normalizeCompletionParams(cleaned.agent_parameters?.model?.value?.completion_params)
    if ((cleaned.type || '').toString() === 'start') {
      return normalizeStartNodeDataForDify(cleaned)
    }
    if ((cleaned.type || '').toString() === 'parameter-extractor') {
      return normalizeParameterExtractorDataForDify(cleaned)
    }
    return cleaned
  }

  const ensurePositionAbsolute = (payload: any) => {
    if (!payload.positionAbsolute && payload.position) {
      payload.positionAbsolute = { ...payload.position }
    }
  }

  // 原有节点（应用变更）
  for (const node of originalNodes) {
    if (deletedNodes.includes(node.id)) continue
    let nodePayload = JSON.parse(JSON.stringify(node))
    if (changes[node.id]) {
      const changedFields = changes[node.id]
      for (const [path, value] of Object.entries(changedFields)) {
        if (path.startsWith('data.')) {
          const key = path.substring(5)
          deepSet(nodePayload.data, key, value)
        } else {
          deepSet(nodePayload, path, value)
        }
      }
    }
    nodePayload.data = cleanData(nodePayload.data)
    // Vue Flow 的 type 转回 Dify DSL 格式
    const dataType = nodePayload.data?.type || ''
    if (dataType === 'loop-start' || nodePayload.type === 'custom-loop-start') {
      nodePayload.type = 'custom-loop-start'
    } else if (dataType === 'iteration-start' || nodePayload.type === 'custom-iteration-start') {
      nodePayload.type = 'custom-iteration-start'
    } else {
      nodePayload.type = 'custom'
    }
    // 确保 loop / iteration 节点有 width/height
    if (dataType === 'loop') {
      if (!nodePayload.width) nodePayload.width = nodePayload.data?.width || 800
      if (!nodePayload.height) nodePayload.height = nodePayload.data?.height || 300
    }
    if (dataType === 'iteration') {
      if (!nodePayload.width) nodePayload.width = nodePayload.data?.width || 386
      if (!nodePayload.height) nodePayload.height = nodePayload.data?.height || 175
    }
    // 清除 Vue Flow 特有的属性，转换为 Dify DSL
    if (nodePayload.parentNode) {
      nodePayload.parentId = nodePayload.parentNode
      delete nodePayload.parentNode
    }
    delete nodePayload.expandParent
    delete nodePayload.style
    ensurePositionAbsolute(nodePayload)
    resultNodes.push(nodePayload)
  }

  // 新增节点
  for (const node of addedNodes) {
    const dataType = node.data?.type || node.data?.originalType || ''
    const isLoop = dataType === 'loop'
    const isLoopStart = dataType === 'loop-start'
    const isIteration = dataType === 'iteration'
    const isIterationStart = dataType === 'iteration-start'

    const nodePayload: any = {
      id: node.id,
      type: isLoopStart ? 'custom-loop-start' : isIterationStart ? 'custom-iteration-start' : 'custom',
      position: { ...(node.position || { x: 0, y: 0 }) },
      data: JSON.parse(JSON.stringify(node.data)),
      width: node.width ?? (isLoop ? 800 : isIteration ? 386 : 244),
      height: node.height ?? (isLoop ? 300 : isIteration ? 175 : 97),
      targetPosition: node.targetPosition ?? 'left',
      sourcePosition: node.sourcePosition ?? 'right'
    }

    // 父子关系
    if (node.parentNode) {
      nodePayload.parentId = node.parentNode
    }
    if (node.zIndex != null) {
      nodePayload.zIndex = node.zIndex
    }
    if (isLoopStart || isIterationStart) {
      nodePayload.draggable = false
      nodePayload.selectable = false
    }

    if (changes[node.id]) {
      const changedFields = changes[node.id]
      for (const [path, value] of Object.entries(changedFields)) {
        if (path.startsWith('data.')) {
          const key = path.substring(5)
          deepSet(nodePayload.data, key, value)
        } else {
          deepSet(nodePayload, path, value)
        }
      }
    }
    nodePayload.data = cleanData(nodePayload.data)
    nodePayload.positionAbsolute = nodePayload.positionAbsolute ?? { ...nodePayload.position }
    delete nodePayload.style
    delete nodePayload.expandParent
    delete nodePayload.parentNode
    resultNodes.push(nodePayload)
  }

  // 确保循环节点有 start_node_id
  for (const n of resultNodes) {
    const t = n.data?.type || ''
    if (t !== 'loop') continue
    if (n.data?.start_node_id) continue
    const loopStart = resultNodes.find(
      (inner: any) => inner.parentId === n.id && inner.data?.type === 'loop-start'
    )
    if (loopStart) {
      n.data.start_node_id = loopStart.id
    }
  }

  // 确保迭代节点有 start_node_id
  for (const n of resultNodes) {
    const t = n.data?.type || ''
    if (t !== 'iteration') continue
    if (n.data?.start_node_id) continue
    const iterStart = resultNodes.find(
      (inner: any) => inner.parentId === n.id && inner.data?.type === 'iteration-start'
    )
    if (iterStart) {
      n.data.start_node_id = iterStart.id
    }
  }

  // 构建节点类型映射用于边处理
  const nodeTypeById = new Map<string, string>()
  const nodeParentById = new Map<string, string>()
  for (const n of resultNodes) {
    const t = n.data?.type || 'custom'
    nodeTypeById.set(String(n.id), t)
    if (n.parentId) nodeParentById.set(String(n.id), n.parentId)
  }

  const getLoopIdForNode = (nodeId: string): string | null => {
    const parentId = nodeParentById.get(String(nodeId))
    if (!parentId) return null
    const parentType = nodeTypeById.get(parentId)
    if (parentType === 'loop') return parentId
    return getLoopIdForNode(parentId)
  }

  const getIterationIdForNode = (nodeId: string): string | null => {
    const parentId = nodeParentById.get(String(nodeId))
    if (!parentId) return null
    const parentType = nodeTypeById.get(parentId)
    if (parentType === 'iteration') return parentId
    return getIterationIdForNode(parentId)
  }

  const viewport = taskStore.viewport ?? null
  return {
    nodes: resultNodes,
    edges: plainEdges.map((edge) => {
      const sourceHandle = edge.sourceHandle || 'source'
      const targetHandle = edge.targetHandle || 'target'
      const id = edge.id != null && String(edge.id).trim() !== '' ? edge.id : `${edge.source}-${sourceHandle}-${edge.target}-${targetHandle}`
      const sourceType = nodeTypeById.get(String(edge.source)) ?? edge.data?.sourceType ?? 'custom'
      const targetType = nodeTypeById.get(String(edge.target)) ?? edge.data?.targetType ?? 'custom'
      const sourceLoopId = getLoopIdForNode(String(edge.source))
      const targetLoopId = getLoopIdForNode(String(edge.target))
      const loopId = sourceLoopId && sourceLoopId === targetLoopId ? sourceLoopId : null
      const sourceIterationId = getIterationIdForNode(String(edge.source))
      const targetIterationId = getIterationIdForNode(String(edge.target))
      const iterationId = sourceIterationId && sourceIterationId === targetIterationId ? sourceIterationId : null
      return {
        id,
        source: edge.source,
        target: edge.target,
        sourceHandle,
        targetHandle,
        type: 'custom',
        data: {
          sourceType,
          targetType,
          isInIteration: iterationId != null || (edge.data?.isInIteration ?? false),
          isInLoop: loopId != null || (edge.data?.isInLoop ?? false),
          ...(loopId ? { loop_id: loopId } : {}),
          ...(iterationId ? { iteration_id: iterationId } : {})
        },
        zIndex: edge.zIndex || 0
      }
    }),
    viewport: viewport ?? undefined
  }
}

/**
 * 保存前轻量校验：确保 graph 符合 Dify DSL 基本结构
 */
export function validateDifyDSLGraph(graph: { nodes?: any[]; edges?: any[] }): boolean {
  if (!graph || typeof graph !== 'object') return false
  const nodes = graph.nodes
  if (!Array.isArray(nodes)) return true
  let ok = true
  for (let i = 0; i < nodes.length; i++) {
    const n = nodes[i]
    if (!n || typeof n !== 'object') {
      console.warn('[validateDifyDSLGraph] 节点非对象:', i, n)
      ok = false
      continue
    }
    if (n.id == null || String(n.id).trim() === '') {
      console.warn('[validateDifyDSLGraph] 节点缺少 id:', i, n)
      ok = false
    }
    const dtype = n.data?.type ?? n.data?.originalType
    if (dtype == null || String(dtype).trim() === '') {
      console.warn('[validateDifyDSLGraph] 节点缺少 data.type:', i, n.id)
      ok = false
    }
    if (!isDifyNodeType(String(dtype))) {
      console.warn('[validateDifyDSLGraph] 节点类型不在 Dify 清单:', dtype, n.id)
    }
    if (n.position == null || typeof n.position !== 'object') {
      console.warn('[validateDifyDSLGraph] 节点缺少 position:', i, n.id)
      ok = false
    }
  }
  return ok
}

function deepSet(obj: any, path: string, value: any) {
  const keys = path.split('.')
  let current = obj
  for (let i = 0; i < keys.length - 1; i++) {
    const key = keys[i]
    if (current[key] === undefined) current[key] = {}
    current = current[key]
  }
  current[keys[keys.length - 1]] = value
}

/**
 * 从 Dify/保存格式中取出 graph（nodes+edges），供 StandardTraining / StudentWorkflow / TaskManage 复用。
 */
export function processGraphData(data: any): { nodes?: any[]; edges?: any[] } | null {
  if (!data) return null
  const o = typeof data === 'string' ? JSON.parse(data) : data
  if (o?.workflow?.graph) return o.workflow.graph
  if (o?.graph) return o.graph
  return o
}

/**
 * 从任意 graph 数据得到节点数组，供运行记录详情等按 data.memory 区分聊天/普通 LLM。
 */
export function getWorkflowNodesFromGraphData(raw: any): any[] {
  const graph = processGraphData(raw)
  return Array.isArray(graph?.nodes) ? graph.nodes : []
}
