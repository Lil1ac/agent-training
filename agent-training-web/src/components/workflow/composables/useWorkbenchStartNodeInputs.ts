/**
 * 工作流运行输入组合逻辑：根据 Start 节点变量生成运行表单，并转换为运行输入。
 * 供标准演练/自由实验共用，文件变量上传流程由调用方处理。
 */
import { computed } from 'vue'
import { useTaskStore } from '@/stores/taskStore'

export type InputParamControlType = 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox'

export interface InputParamLike {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: InputParamControlType
  maxLength?: number
  options?: string[]
}

export function toInputValue(param: InputParamLike): any {
  if (param.controlType === 'number') {
    if (param.value === '' || param.value == null) return ''
    const n = Number(param.value)
    return Number.isNaN(n) ? param.value : n
  }
  if (param.controlType === 'checkbox') return Boolean(param.value)
  return param.value
}

export function buildInputsFromParams(params: InputParamLike[]): Record<string, any> {
  const inputs: Record<string, any> = {}
  params.forEach((param) => {
    const key = (param.key || '').trim()
    if (key) inputs[key] = toInputValue(param)
  })
  return inputs
}


function isStartNode(n: any): boolean {
  if (!n?.data) return false
  const t = (n.data.type ?? n.data.originalType ?? '').toString().toLowerCase()
  return t === 'start'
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
  return type === 'file'
}

function normalizeControlType(type: string): InputParamControlType {
  const t = type.toLowerCase()
  if (t === 'paragraph') return 'paragraph'
  if (t === 'select') return 'select'
  if (t === 'number') return 'number'
  if (t === 'checkbox') return 'checkbox'
  return 'text-input'
}

function defaultValueForControl(type: InputParamControlType): any {
  if (type === 'checkbox') return false
  return ''
}

function makeInputFromStartVariable(v: any, currentMap: Map<string, any>): InputParamLike | null {
  const t = (v?.type ?? '').toString().toLowerCase()
  if (isFileVariableType(t)) return null
  const key = v.variable.trim()
  const controlType = normalizeControlType(t)
  return {
    key,
    value: currentMap.has(key) ? currentMap.get(key) : (v.default ?? defaultValueForControl(controlType)),
    fixedKey: true,
    label: (v?.label ?? key).trim(),
    required: v?.required === true,
    controlType,
    maxLength: Number(v.max_length) > 0 ? Math.min(12000,Number(v.max_length)) : 12000,
    options: v.options
  }
}

function filterChatSystemVariables(variables: any[], isChatWorkflow: boolean): any[] {
  return isChatWorkflow ? variables.filter(field => field.variable !== 'query') : variables
}

export function useWorkbenchStartNodeInputs() {
  const startNodeFileVariable = computed(() => {
    const start = getStartNodeFromStore()
    const fileVar = start?.data?.variables?.find((v: any) =>
      isFileVariableType((v?.type ?? '').toString().toLowerCase()))
    if (!fileVar) return null
    return {
      name: (fileVar.variable ?? fileVar.label ?? 'file').trim() || 'file',
      required: fileVar.required === true,
    }
  })
  const startNodeHasFileVariable = computed(() => startNodeFileVariable.value !== null)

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
    startNodeFileVariable,
    syncInputListFromStartNodeVariables,
    buildInputParamsFromStartNode,
    buildInputListFromStartNode
  }
}
