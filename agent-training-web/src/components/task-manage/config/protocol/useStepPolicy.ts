/**
 * 本步动作与策略：动作类型/表单、策略开关、连线规则、可编辑字段、与校验的同步。
 * 对应界面：步骤详情里的「本步动作」折叠块及策略相关表单。
 */
import { computed, ref, watch } from 'vue'
import { workflowExits } from '@/utils/workflowGraphSpec'
import type { Ref, ComputedRef } from 'vue'
import type { StandardStepProtocol } from '@/api/types'
import { WORKFLOW_NODE_LABEL_MAP } from '@/utils/workflowNodeMeta'
import { deepGet } from '../utils/fieldPath'
import {
  getFieldOptionsForNodeType,
  getPathsForEdit,
  getLabelForPath,
  type FieldOption
} from './configurableFields'

type NodeItem = { id: string; type: string; title: string; data: any }
type NodeTypeOption = { value: string; label: string }
export type StepActionType = 'ADD_NODE' | 'CONNECT_EDGE' | 'CONFIGURE_FIELD'
export type StepAction = {
  id: string
  type: StepActionType
  nodeId?: string
  nodeType?: string
  sourceNodeId?: string
  sourceHandle?: string
  targetNodeId?: string
  fieldNodeId?: string
  fieldPath?: string
  equalsToText?: string
}
export type EditableRow = { key: string; nodeId: string; fieldPaths: string[] }

export function useStepPolicy(
  templateNodes: () => NodeItem[],
  answerNodes: () => NodeItem[],
  localProtocol: Ref<StandardStepProtocol>,
  activeStep: ComputedRef<any>,
  activeIndex: Ref<number>,
  emitIfChanged: () => void,
  defaultPolicy: () => any,
  createId: () => string
) {
  const stepActionType = ref<StepActionType>('ADD_NODE')
  const stepActionForm = ref<{
    nodeId: string
    nodeType: string
    sourceNodeId: string
    sourceHandle?: string
    targetNodeId: string
    fieldNodeId: string
    fieldPath: string
    equalsToText: string
  }>({
    nodeId: '',
    nodeType: '',
    sourceNodeId: '',
    targetNodeId: '',
    fieldNodeId: '',
    fieldPath: '',
    equalsToText: ''
  })
  /** 当前步骤的动作列表：一步可以包含多个原子动作 */
  const stepActions = ref<StepAction[]>([])
  /** 当前在表单中编辑的动作 ID；为空则表示正在创建新动作 */
  const editingActionId = ref<string | null>(null)
  const stepPolicySwitches = ref({ allowMoveNode: true, allowDeleteNode: true })

  const nodeTypeOptions = computed<NodeTypeOption[]>(() => {
    const set = new Set<string>(['start', 'end'])
    const template = templateNodes()
    const answer = answerNodes()
    ;[...template, ...answer].forEach((n) => {
      const t = String(n?.type || '').trim()
      if (t) set.add(t)
    })
    const steps = Array.isArray(localProtocol.value.steps) ? localProtocol.value.steps : []
    for (const s of steps) {
      const validators: any[] = Array.isArray((s as any).validators) ? (s as any).validators : []
      for (const v of validators) {
        if (v?.nodeType) set.add(String(v.nodeType))
      }
    }
    return Array.from(set)
      .map((v) => v.trim())
      .filter(Boolean)
      .sort((a, b) => a.localeCompare(b))
      .map((v) => ({ value: v, label: WORKFLOW_NODE_LABEL_MAP[v] || v }))
  })

  const fieldPathOptions = computed<string[]>(() => {
    const set = new Set<string>()
    const max = 220
    const pushPath = (p: string) => {
      const t = String(p || '').trim()
      if (!t) return
      if (set.size >= max) return
      set.add(t)
    }
    const collect = (obj: any, prefix: string, depth: number) => {
      if (set.size >= max) return
      if (!obj || typeof obj !== 'object') return
      if (Array.isArray(obj)) return
      for (const k of Object.keys(obj)) {
        if (set.size >= max) return
        const key = String(k)
        if (!key) continue
        const nextPrefix = prefix ? `${prefix}.${key}` : key
        pushPath(nextPrefix)
        if (depth > 0) {
          const v = obj[key]
          if (v && typeof v === 'object' && !Array.isArray(v)) collect(v, nextPrefix, depth - 1)
        }
      }
    }
    const nodes = templateNodes()
    for (const n of nodes) {
      const data = n?.data
      if (data && typeof data === 'object') collect(data, 'data', 1)
    }
    const steps = Array.isArray(localProtocol.value.steps) ? localProtocol.value.steps : []
    for (const s of steps) {
      const pol: any = (s as any).policy
      const ef = pol?.editableFields
      if (ef && typeof ef === 'object') {
        for (const k of Object.keys(ef)) {
          const list = Array.isArray(ef[k]) ? ef[k] : []
          list.forEach((p: any) => pushPath(String(p)))
        }
      }
      const validators: any[] = Array.isArray((s as any).validators) ? (s as any).validators : []
      validators.forEach((v) => {
        if (v?.fieldPath) pushPath(String(v.fieldPath))
      })
    }
    return Array.from(set)
      .map((v) => v.trim())
      .filter(Boolean)
      .sort((a, b) => a.localeCompare(b))
  })

  const nodesForAddNode = computed(() => {
    const answer = answerNodes()
    if (answer.length > 0) return answer
    return templateNodes()
  })

  const nodesForSelect = computed(() => {
    const map = new Map<string, NodeItem>()
    templateNodes().forEach((n) => map.set(n.id, n))
    answerNodes().forEach((n) => map.set(n.id, n))
    return Array.from(map.values())
  })

  const selectedFieldNode = computed(() => {
    const id = stepActionForm.value.fieldNodeId
    if (!id) return null
    return nodesForSelect.value.find((n) => n.id === id) ?? null
  })

  const fieldPathOptionsForConfigStep = computed<FieldOption[]>(() => {
    const node = selectedFieldNode.value
    if (!node?.data) return []
    const nodeType = node.data.type || node.data.originalType || ''
    return getFieldOptionsForNodeType(nodeType)
  })

  function syncFormFromValidators() {
    const step = activeStep.value
    const actions: StepAction[] = []
    if (step?.validators?.length) {
      for (const raw of step.validators as any[]) {
        if (!raw || !raw.type) continue
        if (raw.type === 'NODE_EXISTS') {
          actions.push({
            id: createId(),
            type: 'ADD_NODE',
            nodeId: raw.nodeId || '',
            nodeType: raw.nodeType || ''
          })
        } else if (raw.type === 'EDGE_EXISTS') {
          actions.push({
            id: createId(),
            type: 'CONNECT_EDGE',
            sourceNodeId: raw.sourceNodeId || '',
          sourceHandle: raw.sourceHandle || undefined,
            targetNodeId: raw.targetNodeId || ''
          })
        } else if (raw.type === 'FIELD_EQUALS') {
          const eq = raw.equalsTo
          let equalsToText = ''
          if (typeof eq === 'number' || typeof eq === 'boolean') equalsToText = String(eq)
          else if (typeof eq === 'string') equalsToText = eq
          else if (eq != null) equalsToText = JSON.stringify(eq, null, 2)
          actions.push({
            id: createId(),
            type: 'CONFIGURE_FIELD',
            fieldNodeId: raw.nodeId || '',
            fieldPath: raw.fieldPath || '',
            equalsToText
          })
        }
      }
    }
    stepActions.value = actions

    const first = actions[0]
    if (first) {
      stepActionType.value = first.type
      if (first.type === 'ADD_NODE') {
        stepActionForm.value = {
          nodeId: first.nodeId || '',
          nodeType: first.nodeType || '',
          sourceNodeId: '',
          targetNodeId: '',
          fieldNodeId: '',
          fieldPath: '',
          equalsToText: ''
        }
      } else if (first.type === 'CONNECT_EDGE') {
        stepActionForm.value = {
          nodeId: '',
          nodeType: '',
          sourceNodeId: first.sourceNodeId || '',
          sourceHandle: first.sourceHandle || undefined,
          targetNodeId: first.targetNodeId || '',
          fieldNodeId: '',
          fieldPath: '',
          equalsToText: ''
        }
      } else if (first.type === 'CONFIGURE_FIELD') {
        stepActionForm.value = {
          nodeId: '',
          nodeType: '',
          sourceNodeId: '',
          targetNodeId: '',
          fieldNodeId: first.fieldNodeId || '',
          fieldPath: first.fieldPath || '',
          equalsToText: first.equalsToText || ''
        }
      }
      editingActionId.value = first.id
    } else {
      stepActionType.value = 'ADD_NODE'
      stepActionForm.value = {
        nodeId: '',
        nodeType: '',
        sourceNodeId: '',
        targetNodeId: '',
        fieldNodeId: '',
        fieldPath: '',
        equalsToText: ''
      }
      editingActionId.value = null
    }
    stepPolicySwitches.value = {
      allowMoveNode: (step?.policy as any)?.allowMoveNode !== false,
      allowDeleteNode: (step?.policy as any)?.allowDeleteNode !== false
    }
  }

  watch(
    () => [activeIndex.value, activeStep.value?.stepId, activeStep.value?.validators],
    () => syncFormFromValidators(),
    { immediate: true, deep: true }
  )

  function parseEqualsTo(rawText: string): any | undefined {
    const raw = (rawText || '').trim()
    if (raw === '') return undefined
    if (raw === 'true') return true
    if (raw === 'false') return false
    const n = Number(raw)
    if (!Number.isNaN(n) && String(n) === raw.trim()) return n
    try {
      return JSON.parse(raw)
    } catch {
      return raw
    }
  }

  function buildValidatorsAndPolicy(): { validators: any[]; policy: any } {
    const policy: any = {
      ...defaultPolicy(),
      allowMoveNode: stepPolicySwitches.value.allowMoveNode,
      allowDeleteNode: stepPolicySwitches.value.allowDeleteNode
    }
    policy.allowConnect = []
    policy.allowEditNodeIds = []
    policy.editableFields = {}

    const validators: any[] = []
    let targetNodeId: string | undefined

    const normType = (t: string | undefined) => (t || '').toLowerCase().replace(/_/g, '-')
    for (const action of stepActions.value) {
      if (action.type === 'ADD_NODE') {
        const nodeId = action.nodeId || ''
        if (!nodeId) continue
        const addNode = nodesForSelect.value.find((n) => n.id === nodeId)
        const addNodeName =
          addNode?.title ||
          addNode?.data?.title ||
          WORKFLOW_NODE_LABEL_MAP[normType(action.nodeType)] ||
          '本步要求的节点'
        validators.push({
          type: 'NODE_EXISTS',
          nodeId,
          nodeType: action.nodeType || undefined,
          message: `请添加节点「${addNodeName}」`
        })
        if (!targetNodeId) {
          targetNodeId = nodeId
        }
      } else if (action.type === 'CONNECT_EDGE') {
        const sourceNodeId = action.sourceNodeId || ''
        const targetNodeIdForEdge = action.targetNodeId || ''
        if (!sourceNodeId || !targetNodeIdForEdge) continue
        const sourceNode = nodesForSelect.value.find((n) => n.id === sourceNodeId)
        const targetNode = nodesForSelect.value.find((n) => n.id === targetNodeIdForEdge)
        const sourceName =
          sourceNode?.title ||
          sourceNode?.data?.title ||
          WORKFLOW_NODE_LABEL_MAP[normType(sourceNode?.data?.type)] ||
          '源节点'
        const targetName =
          targetNode?.title ||
          targetNode?.data?.title ||
          WORKFLOW_NODE_LABEL_MAP[normType(targetNode?.data?.type)] ||
          '目标节点'
        validators.push({
          type: 'EDGE_EXISTS',
          sourceNodeId,
          targetNodeId: targetNodeIdForEdge,
          sourceHandle: action.sourceHandle,
          sourceNodeType: normType(sourceNode?.data?.type) || undefined,
          targetNodeType: normType(targetNode?.data?.type) || undefined,
          message: `请连接「${sourceName}」→「${targetName}」`
        })
        policy.allowConnect.push({ sourceNodeId, targetNodeId: targetNodeIdForEdge, sourceHandle: action.sourceHandle })
      } else if (action.type === 'CONFIGURE_FIELD') {
        const fieldNodeId = action.fieldNodeId || ''
        const fieldPath = action.fieldPath || ''
        if (!fieldNodeId || !fieldPath) continue
        const node = nodesForSelect.value.find((n) => n.id === fieldNodeId) || null
        const nodeType = node?.data?.type || node?.data?.originalType || ''
        const pathsForEdit = getPathsForEdit(fieldPath, nodeType)
        const fieldLabel = getLabelForPath(fieldPath, nodeType)
        const nodeDisplayName =
          node?.title ||
          node?.data?.title ||
          WORKFLOW_NODE_LABEL_MAP[normType(nodeType)] ||
          '该节点'
        const message = fieldLabel
          ? `请配置节点「${nodeDisplayName}」的「${fieldLabel}」`
          : `请配置节点「${nodeDisplayName}」的字段 ${fieldPath}`
        const equalsTo = parseEqualsTo(action.equalsToText || '')
        const validator: any = {
          type: 'FIELD_EQUALS',
          nodeId: fieldNodeId,
          fieldPath,
          nodeType: normType(nodeType) || undefined,
          message
        }
        if (equalsTo !== undefined) validator.equalsTo = equalsTo
        validators.push(validator)

        if (!policy.allowEditNodeIds.includes(fieldNodeId)) {
          policy.allowEditNodeIds.push(fieldNodeId)
        }
        if (!policy.editableFields[fieldNodeId]) {
          policy.editableFields[fieldNodeId] = []
        }
        for (const p of pathsForEdit) {
          if (!policy.editableFields[fieldNodeId].includes(p)) {
            policy.editableFields[fieldNodeId].push(p)
          }
        }
      }
    }

    if (targetNodeId) {
      policy.targetNodeId = targetNodeId
    } else {
      policy.targetNodeId = undefined
    }

    return { validators, policy }
  }

  function applyStepActions() {
    const step = activeStep.value
    if (!step) return
    const { validators, policy } = buildValidatorsAndPolicy()
    ;(step as any).validators = validators
    ;(step as any).policy = policy
    emitIfChanged()
  }

  function resetStepActionForm() {
    stepActionForm.value = {
      nodeId: '',
      nodeType: '',
      sourceNodeId: '',
      targetNodeId: '',
      fieldNodeId: '',
      fieldPath: '',
      equalsToText: ''
    }
  }

  function saveCurrentAction(): boolean {
    const type = stepActionType.value
    const form = stepActionForm.value
    let action: StepAction | null = null
    if (type === 'ADD_NODE') {
      if (!form.nodeId) return false
      action = {
        id: editingActionId.value || createId(),
        type,
        nodeId: form.nodeId,
        nodeType: form.nodeType
      }
    } else if (type === 'CONNECT_EDGE') {
      if (!form.sourceNodeId || !form.targetNodeId) return false
      const exits = workflowExits(nodesForSelect.value.find(n => n.id === form.sourceNodeId))
      if (exits.length && !exits.some(exit => exit.id === form.sourceHandle)) return false
      action = {
        id: editingActionId.value || createId(),
        type,
        sourceNodeId: form.sourceNodeId,
        sourceHandle: form.sourceHandle || undefined,
        targetNodeId: form.targetNodeId
      }
    } else if (type === 'CONFIGURE_FIELD') {
      if (!form.fieldNodeId || !form.fieldPath) return false
      action = {
        id: editingActionId.value || createId(),
        type,
        fieldNodeId: form.fieldNodeId,
        fieldPath: form.fieldPath,
        equalsToText: form.equalsToText
      }
    }
    if (!action) return false

    const idx = stepActions.value.findIndex((a) => a.id === action!.id)
    if (idx >= 0) {
      stepActions.value.splice(idx, 1, action)
    } else {
      stepActions.value.push(action)
    }
    // 保存后默认视为「新增完成」，下次再点保存应追加新动作而不是覆盖上一条
    editingActionId.value = null
    resetStepActionForm()
    applyStepActions()
    return true
  }

  function cancelEdit() {
    editingActionId.value = null
    resetStepActionForm()
  }

  function editStepAction(index: number) {
    const action = stepActions.value[index]
    if (!action) return
    editingActionId.value = action.id
    stepActionType.value = action.type
    if (action.type === 'ADD_NODE') {
      stepActionForm.value = {
        nodeId: action.nodeId || '',
        nodeType: action.nodeType || '',
        sourceNodeId: '',
        targetNodeId: '',
        fieldNodeId: '',
        fieldPath: '',
        equalsToText: ''
      }
    } else if (action.type === 'CONNECT_EDGE') {
      stepActionForm.value = {
        nodeId: '',
        nodeType: '',
        sourceNodeId: action.sourceNodeId || '',
        sourceHandle: action.sourceHandle || undefined,
        targetNodeId: action.targetNodeId || '',
        fieldNodeId: '',
        fieldPath: '',
        equalsToText: ''
      }
    } else if (action.type === 'CONFIGURE_FIELD') {
      stepActionForm.value = {
        nodeId: '',
        nodeType: '',
        sourceNodeId: '',
        targetNodeId: '',
        fieldNodeId: action.fieldNodeId || '',
        fieldPath: action.fieldPath || '',
        equalsToText: action.equalsToText || ''
      }
    }
  }

  function removeStepAction(index: number) {
    if (index < 0 || index >= stepActions.value.length) return
    const removed = stepActions.value.splice(index, 1)[0]
    if (removed && removed.id === editingActionId.value) {
      editingActionId.value = null
      resetStepActionForm()
    }
    applyStepActions()
  }

  function clearStepActions() {
    stepActions.value = []
    editingActionId.value = null
    resetStepActionForm()
    applyStepActions()
  }

  function onStepActionTypeChange() {
    resetStepActionForm()
    editingActionId.value = null
  }

  function onAddNodeIdChange() {
    const id = stepActionForm.value.nodeId
    if (id) {
      const node = nodesForAddNode.value.find((n) => n.id === id)
      const nodeType = node?.type || (node as any)?.data?.type || (node as any)?.data?.originalType || ''
      if (nodeType) stepActionForm.value.nodeType = nodeType
    } else {
      stepActionForm.value.nodeType = ''
    }
  }

  function onConfigFieldNodeChange() {
    stepActionForm.value.fieldPath = ''
    stepActionForm.value.equalsToText = ''
  }

  function onFieldPathChange() {
    // fillExpectedFromCurrentNode()
    // 参数配置默认留空不校验，不再随字段路径自动填充期望值；用户可点击「使用该节点当前值」手动填充
  }

  function fillExpectedFromCurrentNode() {
    const node = selectedFieldNode.value
    const path = stepActionForm.value.fieldPath
    if (!node || !path) return
    const value = deepGet(node, path)
    if (value === undefined || value === null) {
      stepActionForm.value.equalsToText = ''
    } else if (typeof value === 'object') {
      stepActionForm.value.equalsToText = JSON.stringify(value, null, 2)
    } else {
      stepActionForm.value.equalsToText = String(value)
    }
  }

  function applyStepPolicySwitches() {
    const step = activeStep.value
    if (!step?.policy) return
    ;(step.policy as any).allowMoveNode = stepPolicySwitches.value.allowMoveNode
    ;(step.policy as any).allowDeleteNode = stepPolicySwitches.value.allowDeleteNode
    emitIfChanged()
  }

  const ensureActivePolicy = () => {
    if (!activeStep.value) return
    if (!activeStep.value.policy || typeof activeStep.value.policy !== 'object') {
      activeStep.value.policy = defaultPolicy()
    } else {
      const pol = activeStep.value.policy as any
      if (!Array.isArray(pol.allowConnect)) pol.allowConnect = []
      if (!Array.isArray(pol.allowEditNodeIds)) pol.allowEditNodeIds = []
      if (!pol.editableFields || typeof pol.editableFields !== 'object') pol.editableFields = {}
      if (typeof pol.allowMoveNode !== 'boolean') pol.allowMoveNode = true
      if (typeof pol.allowDeleteNode !== 'boolean') pol.allowDeleteNode = true
    }
  }

  const activePolicy = computed(() => {
    ensureActivePolicy()
    return (activeStep.value?.policy as any) || defaultPolicy()
  })

  const editableRows = ref<EditableRow[]>([])

  const addConnectRule = () => {
    ensureActivePolicy()
    ;(activePolicy.value.allowConnect as any[]).push({ sourceNodeId: '', targetNodeId: '' })
    emitIfChanged()
  }

  const removeConnectRule = (idx: number) => {
    ensureActivePolicy()
    const list = activePolicy.value.allowConnect as any[]
    list.splice(idx, 1)
    emitIfChanged()
  }

  const clearConnectRules = () => {
    ensureActivePolicy()
    ;(activePolicy.value.allowConnect as any[]) = []
    emitIfChanged()
  }

  const addEditableRow = () => {
    editableRows.value.push({ key: createId(), nodeId: '', fieldPaths: [] })
    applyEditableRows()
  }

  const removeEditableRow = (idx: number) => {
    editableRows.value.splice(idx, 1)
    applyEditableRows()
  }

  const updateEditableRow = (_idx: number) => {
    applyEditableRows()
  }

  const clearEditableFields = () => {
    editableRows.value = []
    applyEditableRows()
  }

  function applyEditableRows() {
    ensureActivePolicy()
    const out: Record<string, string[]> = {}
    for (const r of editableRows.value) {
      const key = String(r.nodeId || '').trim()
      if (!key) continue
      const paths = (r.fieldPaths || []).map((s) => String(s).trim()).filter(Boolean)
      out[key] = paths
    }
    ;(activePolicy.value as any).editableFields = out
    emitIfChanged()
  }

  return {
    stepActionType,
    stepActionForm,
    stepActions,
    editingActionId,
    stepPolicySwitches,
    nodeTypeOptions,
    fieldPathOptions,
    nodesForAddNode,
    nodesForSelect,
    selectedFieldNode,
    fieldPathOptionsForConfigStep,
    saveCurrentAction,
    cancelEdit,
    editStepAction,
    removeStepAction,
    clearStepActions,
    syncFormFromValidators,
    onStepActionTypeChange,
    onAddNodeIdChange,
    onConfigFieldNodeChange,
    onFieldPathChange,
    fillExpectedFromCurrentNode,
    applyStepPolicySwitches,
    ensureActivePolicy,
    activePolicy,
    editableRows,
    addConnectRule,
    removeConnectRule,
    clearConnectRules,
    addEditableRow,
    removeEditableRow,
    updateEditableRow,
    clearEditableFields,
    applyEditableRows
  }
}
