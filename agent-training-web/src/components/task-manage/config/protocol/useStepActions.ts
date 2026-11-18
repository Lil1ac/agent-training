/**
 * 步骤列表操作：当前选中步骤、增删改、拖拽排序、步骤命令（复制/删除/上移/下移）。
 * 对应界面：右侧步骤列表的交互与步骤详情切换。
 */
import { computed, ref, watch } from 'vue'
import type { StandardStep, StandardStepProtocol } from '@/api/types'
import type { Ref } from 'vue'
import { deepClone } from '@/utils/workflowGraph'

export function useStepActions(
  localProtocol: Ref<StandardStepProtocol>,
  defaultPolicy: () => any,
  createId: () => string,
  options?: {
    showStepDetailView?: Ref<boolean>
    graphTab?: Ref<string>
    pickMode?: Ref<boolean>
  }
) {
  const activeIndex = ref(0)
  const dragIndex = ref<number | null>(null)

  watch(
    () => localProtocol.value.steps?.length ?? 0,
    () => {
      const len = localProtocol.value.steps?.length ?? 0
      if (len === 0) {
        activeIndex.value = 0
        return
      }
      if (activeIndex.value > len - 1) {
        activeIndex.value = len - 1
      }
    }
  )

  const activeStep = computed(() => localProtocol.value.steps[activeIndex.value])

  const addStep = () => {
    const next = [...localProtocol.value.steps]
    const nextIndex = next.length + 1
    const stepId = `step_${String(nextIndex).padStart(2, '0')}`
    next.push({
      stepId,
      index: nextIndex,
      title: '',
      guide: '',
      policy: defaultPolicy(),
      validators: []
    })
    localProtocol.value = { ...localProtocol.value, steps: next.map((s, idx) => ({ ...s, index: idx + 1 })) }
    activeIndex.value = next.length - 1
    if (options?.showStepDetailView) options.showStepDetailView.value = true
    if (options?.graphTab) options.graphTab.value = 'answer'
    if (options?.pickMode) options.pickMode.value = true
  }

  const removeStep = (idx: number) => {
    const next = localProtocol.value.steps.filter((_, i) => i !== idx)
    localProtocol.value = { ...localProtocol.value, steps: next.map((s, i) => ({ ...s, index: i + 1 })) }
    if (options?.showStepDetailView && activeIndex.value >= next.length) {
      activeIndex.value = Math.max(0, next.length - 1)
      if (next.length === 0) options.showStepDetailView.value = false
    }
  }

  const onDragStart = (idx: number) => {
    dragIndex.value = idx
  }

  const onDrop = (idx: number) => {
    if (dragIndex.value == null) return
    const from = dragIndex.value
    const to = idx
    dragIndex.value = null
    if (from === to) return
    const next = [...localProtocol.value.steps]
    const [moved] = next.splice(from, 1)
    next.splice(to, 0, moved)
    localProtocol.value = { ...localProtocol.value, steps: next.map((s, i) => ({ ...s, index: i + 1 })) }
    activeIndex.value = to
  }

  const moveStep = (from: number, to: number) => {
    const next = [...localProtocol.value.steps]
    const [moved] = next.splice(from, 1)
    next.splice(to, 0, moved)
    localProtocol.value = { ...localProtocol.value, steps: next.map((s, i) => ({ ...s, index: i + 1 })) }
    activeIndex.value = to
  }

  const duplicateStep = (idx: number) => {
    const next = [...localProtocol.value.steps]
    const base = next[idx]
    if (!base) return
    const clone: StandardStep = deepClone(base)
    clone.stepId = `${base.stepId}_copy`
    next.splice(idx + 1, 0, clone)
    localProtocol.value = { ...localProtocol.value, steps: next.map((s, i) => ({ ...s, index: i + 1 })) }
    activeIndex.value = idx + 1
    if (options?.showStepDetailView) options.showStepDetailView.value = true
  }

  const syncIndex = () => {
    const steps = [...localProtocol.value.steps]
    steps.sort((a, b) => (a.index || 0) - (b.index || 0))
    localProtocol.value = { ...localProtocol.value, steps: steps.map((s, i) => ({ ...s, index: i + 1 })) }
    activeIndex.value = 0
  }

  const dedupeStepIds = () => {
    const steps = [...localProtocol.value.steps]
    const seen = new Map<string, number>()
    for (const s of steps) {
      const id = String(s.stepId || '').trim() || createId()
      const count = (seen.get(id) || 0) + 1
      seen.set(id, count)
      s.stepId = count === 1 ? id : `${id}_${count}`
    }
    localProtocol.value = { ...localProtocol.value, steps }
  }

  const handleStepCommand = (cmd: string, idx: number) => {
    if (cmd === 'remove') {
      removeStep(idx)
      return
    }
    if (cmd === 'duplicate') {
      duplicateStep(idx)
      return
    }
    if (cmd === 'moveUp' && idx > 0) {
      moveStep(idx, idx - 1)
    }
    if (cmd === 'moveDown' && idx < localProtocol.value.steps.length - 1) {
      moveStep(idx, idx + 1)
    }
  }

  const shortGuide = (text: string) => {
    const t = (text || '').trim().replace(/\s+/g, ' ')
    if (!t) return '暂无指引'
    return t.length > 40 ? `${t.slice(0, 40)}…` : t
  }

  return {
    activeIndex,
    activeStep,
    dragIndex,
    addStep,
    removeStep,
    onDragStart,
    onDrop,
    moveStep,
    duplicateStep,
    syncIndex,
    dedupeStepIds,
    handleStepCommand,
    shortGuide
  }
}
