/**
 * 校验规则：当前步骤的校验列表、弹窗状态、新增/编辑/删除/复制上一步。
 * 对应界面：步骤详情里的「校验规则」折叠块 + 校验规则编辑弹窗。
 */
import { computed, ref } from 'vue'
import { workflowExits } from '@/utils/workflowGraphSpec'
import { getFieldOptionsForNodeType } from './configurableFields'
import { ElMessage } from 'element-plus'
import type { Ref, ComputedRef } from 'vue'
import type { StandardStepProtocol } from '@/api/types'
import { deepClone } from '@/utils/workflowGraph'

type NodeItem = { id: string; type: string; title: string; data: any }
export type AnyValidator = Record<string, any> & { type: string; message?: string }

export function useValidators(
  localProtocol: Ref<StandardStepProtocol>,
  activeStep: ComputedRef<any>,
  activeIndex: Ref<number>,
  emitIfChanged: () => void,
  defaultPolicy: () => any,
  fieldPathOptions: ComputedRef<string[]>,
  nodesForSelect: ComputedRef<NodeItem[]>,
  syncFormFromValidators: () => void
) {
  const activeValidators = computed<AnyValidator[]>(() => {
    if (!activeStep.value) return []
    if (!Array.isArray((activeStep.value as any).validators)) (activeStep.value as any).validators = []
    return (activeStep.value as any).validators
  })

  const summarizeValidator = (v: AnyValidator) => {
    if (!v || !v.type) return '-'
    if (v.type === 'NODE_COUNT') return `nodeType=${v.nodeType || '-'} min=${v.min ?? '-'} max=${v.max ?? '-'}`
    if (v.type === 'EDGE_EXISTS') return `${v.sourceNodeId || v.fromType || '-'}${v.sourceHandle ? ` [${v.sourceHandle}]` : ''} → ${v.targetNodeId || v.toType || '-'}`
    if (v.type === 'FIELD_EQUALS') return `nodeType=${v.nodeType || '-'} field=${v.fieldPath || '-'}`
    return JSON.stringify(v)
  }

  const validatorDialogVisible = ref(false)
  const validatorEditingIndex = ref<number | null>(null)
  const validatorDialogTitle = computed(
    () => (validatorEditingIndex.value == null ? '新增校验规则' : '编辑校验规则')
  )
  const editingValidator = ref<AnyValidator>({
    type: 'NODE_COUNT',
    min: 1,
    max: 1,
    nodeType: '',
    message: ''
  })
  const editingEqualsText = ref('')
  const editingEqualsMode = ref<'none' | 'number' | 'string' | 'boolean' | 'json'>('none')
  const editingEqualsNumber = ref<number>(0)
  const editingEqualsString = ref<string>('')
  const editingEqualsBoolean = ref<boolean>(false)

  const editingValidatorFieldPathOptions = computed<string[]>(() => {
    const nodeId = editingValidator.value?.nodeId
    if (!nodeId) return fieldPathOptions.value
    const node = nodesForSelect.value.find((n) => n.id === nodeId)
    if (!node?.data) return fieldPathOptions.value
    return getFieldOptionsForNodeType(node.data.type ?? node.type).map(o => o.value)
  })

  function openValidatorDialog(index?: number) {
    validatorEditingIndex.value = typeof index === 'number' ? index : null
    const base = typeof index === 'number' ? (activeValidators.value[index] as any) : null
    const initial: AnyValidator = base
      ? deepClone(base)
      : { type: 'NODE_EXISTS', nodeId: '', nodeType: '', message: '' }
    editingValidator.value = initial
    if (initial.type === 'FIELD_EQUALS') {
      const eq = initial.equalsTo
      if (typeof eq === 'number') {
        editingEqualsMode.value = 'number'
        editingEqualsNumber.value = eq
        editingEqualsText.value = ''
      } else if (typeof eq === 'string') {
        editingEqualsMode.value = 'string'
        editingEqualsString.value = eq
        editingEqualsText.value = ''
      } else if (typeof eq === 'boolean') {
        editingEqualsMode.value = 'boolean'
        editingEqualsBoolean.value = eq
        editingEqualsText.value = ''
      } else if (eq != null) {
        editingEqualsMode.value = 'json'
        editingEqualsText.value = typeof eq === 'string' ? eq : JSON.stringify(eq, null, 2)
      } else {
        editingEqualsMode.value = 'none'
        editingEqualsText.value = ''
      }
    } else {
      editingEqualsMode.value = 'none'
      editingEqualsText.value = ''
    }
    validatorDialogVisible.value = true
  }

  function onValidatorTypeChange() {
    const type = String(editingValidator.value.type || '')
    if (type === 'NODE_EXISTS') {
      editingValidator.value = { type, nodeId: '', nodeType: '', message: editingValidator.value.message || '' }
    } else if (type === 'EDGE_EXISTS') {
      editingValidator.value = {
        type,
        sourceNodeId: '',
        targetNodeId: '',
        message: editingValidator.value.message || ''
      }
    } else if (type === 'FIELD_EQUALS') {
      editingValidator.value = { type, nodeId: '', fieldPath: '', message: editingValidator.value.message || '' }
      editingEqualsMode.value = 'none'
      editingEqualsNumber.value = 0
      editingEqualsString.value = ''
      editingEqualsBoolean.value = false
      editingEqualsText.value = ''
    }
  }

  function formatEqualsJson() {
    try {
      const parsed = JSON.parse((editingEqualsText.value || '').trim() || 'null')
      editingEqualsText.value = JSON.stringify(parsed, null, 2)
    } catch (e: any) {
      ElMessage.error(e?.message || 'equalsTo JSON 解析失败')
    }
  }

  function saveValidator() {
    const v = deepClone(editingValidator.value || {})
    if (!v.type) {
      ElMessage.error('请选择校验类型')
      return
    }
    if (v.type === 'NODE_EXISTS') {
      if (!v.nodeId) {
        ElMessage.error('NODE_EXISTS 缺少 nodeId')
        return
      }
    } else if (v.type === 'EDGE_EXISTS') {
      if (!v.sourceNodeId || !v.targetNodeId) {
        ElMessage.error('EDGE_EXISTS 缺少 sourceNodeId/targetNodeId')
        return
      }
      const exits = workflowExits(nodesForSelect.value.find(n => n.id === v.sourceNodeId))
      if (exits.length && !exits.some(exit => exit.id === v.sourceHandle)) {
        ElMessage.error('请选择要检查的分支出口')
        return
      }
    } else if (v.type === 'FIELD_EQUALS') {
      if (!v.nodeId || !v.fieldPath) {
        ElMessage.error('FIELD_EQUALS 缺少 nodeId/fieldPath')
        return
      }
      const mode = editingEqualsMode.value
      if (mode === 'number') v.equalsTo = editingEqualsNumber.value
      else if (mode === 'string') v.equalsTo = editingEqualsString.value
      else if (mode === 'boolean') v.equalsTo = editingEqualsBoolean.value
      else if (mode === 'json' && (editingEqualsText.value || '').trim()) {
        try {
          v.equalsTo = JSON.parse(editingEqualsText.value.trim())
        } catch (e: any) {
          ElMessage.error(e?.message || 'equalsTo JSON 解析失败')
          return
        }
      }
    }
    const list = [...activeValidators.value]
    if (validatorEditingIndex.value == null) list.push(v)
    else list.splice(validatorEditingIndex.value, 1, v)
    ;(activeStep.value as any).validators = list
    validatorDialogVisible.value = false
    emitIfChanged()
    ElMessage.success('已保存校验规则')
  }

  function removeValidator(idx: number) {
    const list = [...activeValidators.value]
    list.splice(idx, 1)
    ;(activeStep.value as any).validators = list
    emitIfChanged()
  }

  function clearValidators() {
    if (!activeStep.value) return
    ;(activeStep.value as any).validators = []
    emitIfChanged()
  }

  function copyValidatorsFromPrev() {
    if (!activeStep.value) return
    if (activeIndex.value <= 0) return
    const prev = localProtocol.value.steps[activeIndex.value - 1]
    const prevList = (prev as any)?.validators || []
    const first = prevList[0] ? deepClone(prevList[0]) : null
    ;(activeStep.value as any).validators = first ? [first] : []
    if (first) {
      const pol: any = {
        ...defaultPolicy(),
        allowMoveNode: (prev as any)?.policy?.allowMoveNode !== false,
        allowDeleteNode: (prev as any)?.policy?.allowDeleteNode !== false
      }
      if (first.type === 'NODE_EXISTS') {
        pol.targetNodeId = first.nodeId
        pol.allowConnect = []
        pol.allowEditNodeIds = []
        pol.editableFields = {}
      } else if (first.type === 'EDGE_EXISTS') {
        pol.allowConnect = [{ sourceNodeId: first.sourceNodeId, targetNodeId: first.targetNodeId, sourceHandle: first.sourceHandle }]
        pol.targetNodeId = undefined
        pol.allowEditNodeIds = []
        pol.editableFields = {}
      } else if (first.type === 'FIELD_EQUALS') {
        pol.allowConnect = []
        pol.targetNodeId = undefined
        pol.allowEditNodeIds = [first.nodeId]
        pol.editableFields = { [first.nodeId]: [first.fieldPath].filter(Boolean) }
      }
      ;(activeStep.value as any).policy = pol
    }
    syncFormFromValidators()
    emitIfChanged()
    ElMessage.success('已复制上一条步骤校验')
  }

  return {
    activeValidators,
    summarizeValidator,
    validatorDialogVisible,
    validatorEditingIndex,
    validatorDialogTitle,
    editingValidator,
    editingEqualsText,
    editingEqualsMode,
    editingEqualsNumber,
    editingEqualsString,
    editingEqualsBoolean,
    editingValidatorFieldPathOptions,
    openValidatorDialog,
    onValidatorTypeChange,
    formatEqualsJson,
    saveValidator,
    removeValidator,
    clearValidators,
    copyValidatorsFromPrev
  }
}
