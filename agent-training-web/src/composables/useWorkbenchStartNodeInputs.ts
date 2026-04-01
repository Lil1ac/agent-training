/**
 * 工作台画布共用：从当前图的 Start 节点解析输入变量与文件变量。
 * 供标准演练 / 自由实验两模式共用，与 WorkflowWorkbenchLayout 的“画布相关两模式共用”一致。
 * 「校验本步」逻辑不在此处，保留在 StandardTraining 中。
 */
import { computed } from 'vue'
import { useTaskStore } from '@/stores/taskStore'

export type InputParamControlType = 'text-input' | 'paragraph' | 'select'

export interface InputParamLike {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: InputParamControlType
  options?: string[]
}

function normalizeOptions(raw: unknown): string[] | undefined {
  if (!Array.isArray(raw)) return undefined
  const list = raw
    .map((item) => {
      if (typeof item === 'string' || typeof item === 'number' || typeof item === 'boolean') {
        return String(item).trim()
      }
      if (item && typeof item === 'object') {
        const anyItem = item as Record<string, unknown>
        const fromLabel = anyItem.label
        const fromValue = anyItem.value
        if (fromLabel != null && String(fromLabel).trim()) return String(fromLabel).trim()
        if (fromValue != null && String(fromValue).trim()) return String(fromValue).trim()
      }
      return ''
    })
    .filter((x) => x.length > 0)
  return list.length > 0 ? list : undefined
}

/** 判断是否为 Start 节点（与 Dify 图中 type/originalType/id 多种写法兼容） */
function isStartNode(n: any): boolean {
  if (!n?.data) return false
  const t = (n.data.type ?? n.data.originalType ?? '').toString().toLowerCase()
  return t === 'start' || n.id === 'sys'
}

/** 从 taskStore 当前图（originalGraph + addedNodes - deletedNodes）取 Start 节点并应用 changedData */
function getStartNodeFromStore() {
  const taskStore = useTaskStore()
  const deleted = new Set(taskStore.deletedNodes || [])
  const orig = taskStore.originalGraph?.nodes ?? []
  const added = taskStore.addedNodes ?? []
  const start = [...orig, ...added].find((n: any) => !deleted.has(n.id) && isStartNode(n))
  if (!start?.data?.variables || !Array.isArray(start.data.variables)) return null
  const changes = taskStore.changedData[start.id] || {}
  let variables = start.data.variables
  if (changes['data.variables']) variables = changes['data.variables']
  return { ...start, data: { ...start.data, variables } }
}

/** 从节点数组中找到 Start 节点（与 Dify 图中 type/originalType/id 多种写法兼容） */
function findStartNodeInGraph(nodes: any[]): any {
  if (!Array.isArray(nodes)) return undefined
  return nodes.find((n: any) => isStartNode(n))
}

/**
 * 两模式共用：Start 节点是否包含 file/file-list 变量（用于展示文件上传区）
 */
export function useWorkbenchStartNodeInputs() {
  const startNodeHasFileVariable = computed(() => {
    const start = getStartNodeFromStore()
    if (!start?.data?.variables) return false
    return start.data.variables.some((v: any) => v?.type === 'file-list' || v?.type === 'file')
  })

  const startNodeFileVariableName = computed(() => {
    const start = getStartNodeFromStore()
    if (!start?.data?.variables) return 'file'
    const fileVar = start.data.variables.find((v: any) => v?.type === 'file-list' || v?.type === 'file')
    return (fileVar?.variable ?? fileVar?.label ?? 'file').trim() || 'file'
  })

  /**
   * 从图中 start 节点补充输入项（仅 text 类变量，不包含 file/file-list）。
   * 用于标准演练：在 parameters 同步后补充缺失的文本输入项。
   */
  function syncInputListFromStartNodeVariables(
    graphObj: { nodes?: any[] } | null,
    inputList: { value: InputParamLike[] },
    isChatWorkflow: boolean
  ) {
    if (!graphObj?.nodes || isChatWorkflow) return
    const start = findStartNodeInGraph(graphObj.nodes)
    if (!start?.data?.variables || !Array.isArray(start.data.variables)) return
    const currentKeys = new Set(inputList.value.map((i) => i.key))
    const currentMap = new Map(inputList.value.map((i) => [i.key, i.value]))
    const textTypes = ['text-input', 'paragraph', 'select']
    for (const v of start.data.variables) {
      const key = (v?.variable ?? v?.label ?? '').trim()
      if (!key || currentKeys.has(key)) continue
      const t = (v?.type ?? '').toString().toLowerCase()
      if (t === 'file-list' || t === 'file') continue
      const controlType = textTypes.includes(t) ? (t as 'text-input' | 'paragraph' | 'select') : 'text-input'
      inputList.value.push({
        key,
        value: currentMap.get(key) ?? (v.default ?? ''),
        fixedKey: true,
        label: (v?.label ?? key).trim(),
        required: v?.required === true,
        controlType,
        options: normalizeOptions(v?.options)
      })
      currentKeys.add(key)
    }
  }

  /**
   * 从图中 start 节点构建完整输入列表（仅文本变量，排除 file/file-list）。
   * 用于自由实验：整表替换 inputList，且不包含文件行。
   */
  function buildInputParamsFromStartNode(
    graphObj: { nodes?: any[] } | null,
    currentMap: Map<string, string>,
    isChatWorkflow: boolean
  ): InputParamLike[] {
    if (!graphObj?.nodes) return []
    const start = findStartNodeInGraph(graphObj.nodes)
    if (!start?.data?.variables || !Array.isArray(start.data.variables)) return []
    let variables = start.data.variables
    if (isChatWorkflow) {
      const chatOnly = new Set(['query', 'files', 'input'])
      variables = variables.filter((v: any) => !chatOnly.has((v?.variable || '').toLowerCase().trim()))
    }
    const textTypes = ['text-input', 'paragraph', 'select']
    const newInputs: InputParamLike[] = []
    for (const v of variables) {
      const t = (v?.type ?? '').toString().toLowerCase()
      if (t === 'file-list' || t === 'file') continue
      const key = (v?.variable ?? v?.label ?? '').trim()
      if (!key) continue
      const controlType = textTypes.includes(t) ? (t as InputParamControlType) : 'text-input'
      newInputs.push({
        key,
        value: currentMap.get(key) ?? (v.default ?? ''),
        fixedKey: true,
        label: (v?.label ?? key).trim(),
        required: v?.required === true,
        controlType,
        options: normalizeOptions(v?.options)
      })
    }
    return newInputs
  }

  /**
   * 从图的开始节点构建完整输入项列表（InputParamLike[]），作为实验输入的唯一数据源。
   * 用于标准演练：教师修改模板后，实验输入应完全以当前图的 start 节点为准，避免沿用旧的 parameters。
   * 聊天工作流时仍返回 Start 节点中非 query/files/input 的变量，以便 parameters 为空时实验输入有可填项。
   */
  function buildInputListFromStartNode(
    graphObj: { nodes?: any[] } | null,
    valueMap: Map<string, string>,
    isChatWorkflow: boolean
  ): InputParamLike[] {
    if (!graphObj?.nodes) return []
    const start = findStartNodeInGraph(graphObj.nodes)
    if (!start?.data?.variables || !Array.isArray(start.data.variables)) return []
    const chatOnly = new Set(['query', 'files', 'input'])
    let variables = start.data.variables
    if (isChatWorkflow) {
      variables = variables.filter((v: any) => !chatOnly.has((v?.variable ?? v?.label ?? '').toLowerCase().trim()))
    }
    const textTypes = ['text-input', 'paragraph', 'select']
    const list: InputParamLike[] = []
    for (const v of variables) {
      const t = (v?.type ?? '').toString().toLowerCase()
      if (t === 'file-list' || t === 'file') continue
      const key = (v?.variable ?? v?.label ?? '').trim()
      if (!key) continue
      const controlType = textTypes.includes(t) ? (t as 'text-input' | 'paragraph' | 'select') : 'text-input'
      list.push({
        key,
        value: valueMap.get(key) ?? (v.default ?? ''),
        fixedKey: true,
        label: (v?.label ?? key).trim(),
        required: v?.required === true,
        controlType,
        options: normalizeOptions(v?.options)
      })
    }
    return list
  }

  return {
    startNodeHasFileVariable,
    startNodeFileVariableName,
    syncInputListFromStartNodeVariables,
    buildInputParamsFromStartNode,
    buildInputListFromStartNode
  }
}
