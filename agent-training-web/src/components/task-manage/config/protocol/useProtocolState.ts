/**
 * 协议状态与同步：维护 localProtocol、规范化、与父组件 v-model 同步。
 * 不对应具体 UI，被主组件和其他 protocol composables 使用。
 */
import { computed, ref, watch } from 'vue'
import type { StandardStep, StandardStepProtocol } from '@/api/types'

export function defaultPolicy() {
  return {
    allowConnect: [] as Array<{ sourceNodeId: string; targetNodeId: string }>,
    allowMoveNode: true,
    editableFields: {} as Record<string, string[]>,
    allowDeleteNode: true,
    allowEditNodeIds: [] as string[],
    targetNodeId: undefined as string | undefined
  }
}

export function createId(): string {
  try {
    return crypto.randomUUID()
  } catch {
    return `${Date.now()}-${Math.random().toString(16).slice(2)}`
  }
}

export function useProtocolState(
  taskId: string,
  modelValue: () => StandardStepProtocol | null | undefined,
  emitUpdate: (v: StandardStepProtocol) => void
) {
  const normalizeProtocol = (raw: any): StandardStepProtocol => {
    const base: StandardStepProtocol = { mode: 'STANDARD', taskId, version: '1.0.0', steps: [] }
    const merged: any = raw && typeof raw === 'object' ? { ...base, ...raw } : base
    const rawSteps: any[] = Array.isArray(merged.steps) ? merged.steps : []
    const steps: StandardStep[] = rawSteps.map((s: any, idx: number) => ({
      stepId: String(s?.stepId || `step_${String(idx + 1).padStart(2, '0')}`),
      index: typeof s?.index === 'number' ? s.index : idx + 1,
      title: String(s?.title || ''),
      guide: String(s?.guide || ''),
      policy: s?.policy && typeof s.policy === 'object' ? s.policy : defaultPolicy(),
      validators: Array.isArray(s?.validators) ? s.validators : []
    }))
    const out: StandardStepProtocol = {
      mode: 'STANDARD',
      taskId: String(merged.taskId || taskId),
      version: String(merged.version || '1.0.0'),
      steps
    }
    if (merged.hooks && typeof merged.hooks === 'object') out.hooks = merged.hooks
    return out
  }

  const normalizeForEmit = (p: StandardStepProtocol): StandardStepProtocol => {
    const steps = Array.isArray(p.steps) ? p.steps : []
    const normalizedSteps = steps.map((s, idx) => ({
      ...s,
      index: idx + 1,
      policy: s.policy && typeof s.policy === 'object' ? s.policy : defaultPolicy(),
      validators: Array.isArray(s.validators) ? s.validators : []
    }))
    const out: StandardStepProtocol = {
      mode: 'STANDARD',
      taskId: p.taskId || taskId,
      version: p.version || '1.0.0',
      steps: normalizedSteps
    }
    if (p.hooks && typeof p.hooks === 'object') out.hooks = p.hooks
    return out
  }

  const localProtocol = ref<StandardStepProtocol>(normalizeProtocol(modelValue()))

  const lastEmitted = ref('')
  const emitIfChanged = () => {
    const next = normalizeForEmit(localProtocol.value)
    const text = JSON.stringify(next)
    if (text === lastEmitted.value) return
    lastEmitted.value = text
    emitUpdate(next)
  }

  watch(
    modelValue,
    (v) => {
      localProtocol.value = normalizeProtocol(v)
    },
    { immediate: true, deep: true }
  )

  watch(
    localProtocol,
    () => {
      emitIfChanged()
    },
    { deep: true }
  )

  const issues = computed(() => {
    const result: string[] = []
    const p = localProtocol.value
    if (!p.version || !String(p.version).trim()) result.push('版本号为空')
    const steps = p.steps || []
    const idSet = new Set<string>()
    const dup = new Set<string>()
    for (const s of steps) {
      const id = String(s.stepId || '').trim()
      if (!id) result.push('存在 stepId 为空的步骤')
      if (idSet.has(id)) dup.add(id)
      idSet.add(id)
    }
    for (const d of dup) result.push(`stepId 重复：${d}`)
    return result
  })

  return {
    localProtocol,
    normalizeProtocol,
    normalizeForEmit,
    defaultPolicy,
    emitIfChanged,
    issues,
    createId
  }
}
