/**
 * 工作流运行输入组合逻辑：根据 Start 节点变量生成运行表单，并转换为 Dify inputs。
 * 供标准演练/自由实验共用，文件变量上传流程由调用方处理。
 */
import { computed } from 'vue'
import { useTaskStore } from '@/stores/taskStore'

export type InputParamControlType = 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'json_object'

export interface InputParamLike {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: InputParamControlType
  options?: string[]
}

export function toDifyInputValue(param: InputParamLike): any {
  if (param.controlType === 'number') {
    if (param.value === '' || param.value == null) return ''
    const n = Number(param.value)
    return Number.isNaN(n) ? param.value : n
  }
  if (param.controlType === 'checkbox') return Boolean(param.value)
  if (param.controlType === 'json_object') {
    if (param.value == null || param.value === '') return ''
    if (typeof param.value !== 'string') return param.value
    try {
      return JSON.parse(param.value)
    } catch {
      return param.value
    }
  }
  return param.value
}

export function buildInputsFromParams(params: InputParamLike[]): Record<string, any> {
  const inputs: Record<string, any> = {}
  params.forEach((param) => {
    const key = (param.key || '').trim()
    if (key) inputs[key] = toDifyInputValue(param)
  })
  return inputs
}

function normalizeOptions(raw: unknown): string[] | undefined {
  if (!Array.isArray(raw)) return undefined
  const seen = new Set<string>()
  const list: string[] = []
  for (const item of raw) {
    const value = typeof item === 'object' && item != null
      ? String((item as any).label ?? (item as any).value ?? '').trim()
      : String(item ?? '').trim()
    if (!value || seen.has(value)) continue
    seen.add(value)
    list.push(value)
  }
  return list.length > 0 ? list : undefined
}

function isStartNode(n: any): boolean {
  if (!n?.data) return false
  const t = (n.data.type ?? n.data.originalType ?? '').toString().toLowerCase()
  return t === 'start' || n.id === 'sys'
}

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

function findStartNodeInGraph(nodes: any[]): any {
  if (!Array.isArray(nodes)) return undefined
  return nodes.find((n: any) => isStartNode(n))
}

function isFileVariableType(type: string): boolean {
  return type === 'file-list' || type === 'file' || type === 'file[]' || type === 'files'
}

function normalizeControlType(type: string): InputParamControlType {
  const t = type.toLowerCase()
  if (t === 'paragraph') return 'paragraph'
  if (t === 'select') return 'select'
  if (t === 'number') return 'number'
  if (t === 'checkbox') return 'checkbox'
  if (t === 'json_object' || t === 'json' || t === 'object') return 'json_object'
  return 'text-input'
}

function defaultValueForControl(type: InputParamControlType): any {
  if (type === 'checkbox') return false
  return ''
}

function makeInputFromStartVariable(v: any, currentMap: Map<string, any>): InputParamLike | null {
  const t = (v?.type ?? '').toString().toLowerCase()
  if (isFileVariableType(t)) return null
  const key = (v?.variable ?? v?.label ?? '').trim()
  if (!key) return null
  const controlType = normalizeControlType(t)
  return {
    key,
    value: currentMap.has(key) ? currentMap.get(key) : (v.default ?? defaultValueForControl(controlType)),
    fixedKey: true,
    label: (v?.label ?? key).trim(),
    required: v?.required === true,
    controlType,
    options: normalizeOptions(v?.options)
  }
}

function filterChatSystemVariables(variables: any[], isChatWorkflow: boolean): any[] {
  if (!isChatWorkflow) return variables
  const chatOnly = new Set(['query', 'files', 'input'])
  return variables.filter((v: any) => !chatOnly.has((v?.variable ?? v?.label ?? '').toLowerCase().trim()))
}

export function useWorkbenchStartNodeInputs() {
  const startNodeHasFileVariable = computed(() => {
    const start = getStartNodeFromStore()
    if (!start?.data?.variables) return false
    return start.data.variables.some((v: any) => isFileVariableType((v?.type ?? '').toString().toLowerCase()))
  })

  const startNodeFileVariableName = computed(() => {
    const start = getStartNodeFromStore()
    if (!start?.data?.variables) return 'file'
    const fileVar = start.data.variables.find((v: any) => isFileVariableType((v?.type ?? '').toString().toLowerCase()))
    return (fileVar?.variable ?? fileVar?.label ?? 'file').trim() || 'file'
  })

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
    for (const v of start.data.variables) {
      const input = makeInputFromStartVariable(v, currentMap)
      if (!input || currentKeys.has(input.key)) continue
      inputList.value.push(input)
      currentKeys.add(input.key)
    }
  }

  function buildInputParamsFromStartNode(
    graphObj: { nodes?: any[] } | null,
    currentMap: Map<string, any>,
    isChatWorkflow: boolean
  ): InputParamLike[] {
    if (!graphObj?.nodes) return []
    const start = findStartNodeInGraph(graphObj.nodes)
    if (!start?.data?.variables || !Array.isArray(start.data.variables)) return []
    const variables = filterChatSystemVariables(start.data.variables, isChatWorkflow)
    return variables
      .map((v: any) => makeInputFromStartVariable(v, currentMap))
      .filter((v): v is InputParamLike => v != null)
  }

  function buildInputListFromStartNode(
    graphObj: { nodes?: any[] } | null,
    valueMap: Map<string, any>,
    isChatWorkflow: boolean
  ): InputParamLike[] {
    if (!graphObj?.nodes) return []
    const start = findStartNodeInGraph(graphObj.nodes)
    if (!start?.data?.variables || !Array.isArray(start.data.variables)) return []
    const variables = filterChatSystemVariables(start.data.variables, isChatWorkflow)
    return variables
      .map((v: any) => makeInputFromStartVariable(v, valueMap))
      .filter((v): v is InputParamLike => v != null)
  }

  return {
    startNodeHasFileVariable,
    startNodeFileVariableName,
    syncInputListFromStartNodeVariables,
    buildInputParamsFromStartNode,
    buildInputListFromStartNode
  }
}
