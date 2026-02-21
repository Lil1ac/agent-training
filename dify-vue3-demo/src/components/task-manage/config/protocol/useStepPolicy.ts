/**
 * 本步动作与策略：动作类型/表单、策略开关、连线规则、可编辑字段、与校验的同步。
 * 对应界面：步骤详情里的「本步动作」折叠块及策略相关表单。
 */
import { computed, ref, watch } from 'vue'
import type { Ref, ComputedRef } from 'vue'
import type { StandardStepProtocol } from '@/api/types'
import { WORKFLOW_NODE_LABEL_MAP } from '@/utils/workflowNodeMeta'
import { collectLeafPathsWithPromptRoles, deepGet, unwrapDifyFieldValue } from '../utils/fieldPath'
import {
  getFieldOptionsForNodeType,
  getPathsForEdit,
  getLabelForPath,
  type FieldOption
} from './configurableFields'

type NodeItem = { id: string; type: string; title: string; data: any }
type NodeTypeOption = { value: string; label: string }
export type StepActionType = 'ADD_NODE' | 'CONNECT_EDGE' | 'CONFIGURE_FIELD'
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
    const options = getFieldOptionsForNodeType(nodeType, node.data)
    if (options.length > 0) return options
    const paths = collectLeafPathsWithPromptRoles(node.data, 'data')
    return paths.length > 0 ? paths.map((p) => ({ label: p, value: p })) : []
  })

  function syncFormFromValidators() {
    const step = activeStep.value
    if (!step?.validators?.length) {
      stepPolicySwitches.value = {
        allowMoveNode: (step?.policy as any)?.allowMoveNode !== false,
        allowDeleteNode: (step?.policy as any)?.allowDeleteNode !== false
      }
      return
    }
    const v = step.validators[0] as any
    if (v.type === 'NODE_EXISTS') {
      stepActionType.value = 'ADD_NODE'
      stepActionForm.value = {
        nodeId: v.nodeId || '',
        nodeType: v.nodeType || '',
        sourceNodeId: '',
        targetNodeId: '',
        fieldNodeId: '',
        fieldPath: '',
        equalsToText: ''
      }
    } else if (v.type === 'EDGE_EXISTS') {
      stepActionType.value = 'CONNECT_EDGE'
      stepActionForm.value = {
        nodeId: '',
        nodeType: '',
        sourceNodeId: v.sourceNodeId || '',
        targetNodeId: v.targetNodeId || '',
        fieldNodeId: '',
        fieldPath: '',
        equalsToText: ''
      }
    } else if (v.type === 'FIELD_EQUALS') {
      stepActionType.value = 'CONFIGURE_FIELD'
      const eq = v.equalsTo
      let equalsToText = ''
      if (typeof eq === 'number' || typeof eq === 'boolean') equalsToText = String(eq)
      else if (typeof eq === 'string') equalsToText = eq
      else if (eq != null) equalsToText = JSON.stringify(eq, null, 2)
      stepActionForm.value = {
        nodeId: '',
        nodeType: '',
        sourceNodeId: '',
        targetNodeId: '',
        fieldNodeId: v.nodeId || '',
        fieldPath: v.fieldPath || '',
        equalsToText
      }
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

  function buildValidatorAndPolicy(): { validator: any; policy: any } {
    const type = stepActionType.value
    const form = stepActionForm.value
    const policy: any = {
      ...defaultPolicy(),
      allowMoveNode: stepPolicySwitches.value.allowMoveNode,
      allowDeleteNode: stepPolicySwitches.value.allowDeleteNode
    }
    if (type === 'ADD_NODE') {
      if (!form.nodeId) return { validator: null, policy }
      const validator = {
        type: 'NODE_EXISTS',
        nodeId: form.nodeId,
        nodeType: form.nodeType || undefined,
        message: `请添加节点 ${form.nodeId}`
      }
      policy.targetNodeId = form.nodeId
      policy.allowConnect = []
      policy.allowEditNodeIds = []
      policy.editableFields = {}
      return { validator, policy }
    }
    if (type === 'CONNECT_EDGE') {
      if (!form.sourceNodeId || !form.targetNodeId) return { validator: null, policy }
      const validator = {
        type: 'EDGE_EXISTS',
        sourceNodeId: form.sourceNodeId,
        targetNodeId: form.targetNodeId,
        message: `请连接 ${form.sourceNodeId} → ${form.targetNodeId}`
      }
      policy.allowConnect = [{ sourceNodeId: form.sourceNodeId, targetNodeId: form.targetNodeId }]
      policy.targetNodeId = undefined
      policy.allowEditNodeIds = []
      policy.editableFields = {}
      return { validator, policy }
    }
    if (type === 'CONFIGURE_FIELD') {
      if (!form.fieldNodeId || !form.fieldPath) return { validator: null, policy }
      const node = selectedFieldNode.value
      const nodeType = node?.data?.type || node?.data?.originalType || ''
      const pathsForEdit = getPathsForEdit(form.fieldPath, nodeType)
      const fieldLabel = getLabelForPath(form.fieldPath, nodeType)
      const message = fieldLabel
        ? `请配置节点 ${form.fieldNodeId} 的「${fieldLabel}」`
        : `请配置节点 ${form.fieldNodeId} 的字段 ${form.fieldPath}`
      let equalsTo: any = undefined
      const raw = (form.equalsToText || '').trim()
      if (raw !== '') {
        if (raw === 'true') equalsTo = true
        else if (raw === 'false') equalsTo = false
        else {
          const n = Number(raw)
          if (raw !== '' && !Number.isNaN(n) && String(n) === raw.trim()) equalsTo = n
          else {
            try {
              equalsTo = JSON.parse(raw)
            } catch {
              equalsTo = raw
            }
          }
        }
      }
      const validator: any = {
        type: 'FIELD_EQUALS',
        nodeId: form.fieldNodeId,
        fieldPath: form.fieldPath,
        message
      }
      if (equalsTo !== undefined) validator.equalsTo = equalsTo
      policy.allowConnect = []
      policy.targetNodeId = undefined
      policy.allowEditNodeIds = [form.fieldNodeId]
      policy.editableFields = { [form.fieldNodeId]: pathsForEdit }
      return { validator, policy }
    }
    return { validator: null, policy }
  }

  function applyStepAction() {
    const step = activeStep.value
    if (!step) return
    const { validator, policy } = buildValidatorAndPolicy()
    step.validators = validator ? [validator] : []
    step.policy = policy
    emitIfChanged()
  }

  function onStepActionTypeChange() {
    stepActionForm.value = {
      nodeId: '',
      nodeType: '',
      sourceNodeId: '',
      targetNodeId: '',
      fieldNodeId: '',
      fieldPath: '',
      equalsToText: ''
    }
    applyStepAction()
  }

  function onAddNodeIdChange() {
    const id = stepActionForm.value.nodeId
    if (id) {
      const node = nodesForAddNode.value.find((n) => n.id === id)
      if (node?.type) stepActionForm.value.nodeType = node.type
    }
    applyStepAction()
  }

  function onConfigFieldNodeChange() {
    stepActionForm.value.fieldPath = ''
    stepActionForm.value.equalsToText = ''
    applyStepAction()
  }

  function onFieldPathChange() {
    fillExpectedFromCurrentNode()
    applyStepAction()
  }

  function fillExpectedFromCurrentNode() {
    const node = selectedFieldNode.value
    const path = stepActionForm.value.fieldPath
    if (!node || !path) return
    let value = deepGet(node, path)
    value = unwrapDifyFieldValue(value)
    if (value === undefined || value === null) {
      stepActionForm.value.equalsToText = ''
    } else if (typeof value === 'object') {
      stepActionForm.value.equalsToText = JSON.stringify(value, null, 2)
    } else {
      stepActionForm.value.equalsToText = String(value)
    }
    applyStepAction()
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
    stepPolicySwitches,
    nodeTypeOptions,
    fieldPathOptions,
    nodesForAddNode,
    nodesForSelect,
    selectedFieldNode,
    fieldPathOptionsForConfigStep,
    syncFormFromValidators,
    buildValidatorAndPolicy,
    applyStepAction,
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
