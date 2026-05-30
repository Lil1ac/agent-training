<template>
  <div class="workflow-workbench">
    <!-- 标准模式：有 taskId 时用标准视图 -->
    <component :is="currentWorkbenchView" :task-id="taskId" :mode="currentMode" />
    <!-- 自由模式：有 taskId 时用自由实验视图 -->
  </div>
</template>

<script setup lang="ts">
/**
 * 工作台入口（两模式共用）
 * - 根据路由切换「标准演练」与「自由实验」视图；画布相关共用逻辑（布局、节点库、属性面板、执行条、运行记录等）在 WorkflowWorkbenchLayout 中实现。
 * - 除「校验本步」仅属于标准演练外，其余画布与运行相关能力两模式共用，通过本入口注入 workbenchTask、workbenchRunHistory 等供子视图使用。
 */
import { computed, defineAsyncComponent, ref, watch, provide } from 'vue'
import { useRoute } from 'vue-router'
import useAuth from '@/composables/useAuth'
import taskApi from '@/api/taskApi'
import executionTraceApi from '@/api/executionTraceApi'
import type { Task, ExecutionTrace } from '@/api/types'
import { useStandardTrainingTraceHistory } from '@/components/experiment-analysis/composables/useStandardTrainingTraceHistory'

const StandardTrainingAsync = defineAsyncComponent(() => import('@/components/workflow/WorkflowEditor.vue'))

const route = useRoute()
const { user } = useAuth()

const taskId = computed(() => (route.params.taskId as string) || '')
/** 根据路径区分标准演练 / 自由实验 */
const isStandardMode = computed(() => route.path.includes('/standard'))
const currentWorkbenchView = computed(() => StandardTrainingAsync)
const currentMode = computed(() => isStandardMode.value ? 'standard' : 'experiment')

const currentUserId = computed(() => user.value?.id || '')

/** 工作台级：当前任务（由 WorkflowWorkbench 统一加载，供标准演练 / 自由实验复用） */
const workbenchTask = ref<Task | null>(null)

watch(
  taskId,
  async (id) => {
    if (!id) {
      workbenchTask.value = null
      return
    }
    try {
      workbenchTask.value = await taskApi.getTaskById(id)
    } catch (e) {
      console.error('获取任务详情失败', e)
      workbenchTask.value = null
    }
  },
  { immediate: true }
)

/** 工作台级：运行记录列表、详情、对比、反馈（两模式复用） */
const runHistoryDrawerVisible = ref(false)
const {
  traceList,
  traceListLoading,
  traceTotal,
  tracePage,
  tracePageSize,
  selectedTraceForDetail,
  detailTrace,
  runDetailData,
  runDetailLoading,
  nodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace,
  loadTraceList,
  onTracePageChange,
  openRunDetail,
  clearDetailTrace,
  fillInputsFromTrace
} = useStandardTrainingTraceHistory(taskId, currentUserId)

const selectedTraceIdsForCompare = ref<Set<string>>(new Set())
const compareTraces = ref<[ExecutionTrace, ExecutionTrace] | null>(null)
const compareTracesLoading = ref(false)
const feedbackLoading = ref(false)

function toggleTraceForCompare(trace: ExecutionTrace, selected: boolean) {
  const set = new Set(selectedTraceIdsForCompare.value)
  if (selected) {
    if (set.size >= 2) return
    set.add(trace.id)
  } else {
    set.delete(trace.id)
  }
  selectedTraceIdsForCompare.value = set
  if (set.size === 2) openCompareFromHistory()
}

async function openCompareFromHistory() {
  const set = selectedTraceIdsForCompare.value
  if (set.size !== 2) return
  const [id1, id2] = Array.from(set)
  const t1 = traceList.value.find((t) => t.id === id1)
  const t2 = traceList.value.find((t) => t.id === id2)
  if (!t1 || !t2) return
  compareTraces.value = null
  compareTracesLoading.value = true
  try {
    const [full1, full2] = await Promise.all([
      executionTraceApi.getExecutionTraceById(t1.id),
      executionTraceApi.getExecutionTraceById(t2.id)
    ])
    compareTraces.value = [full1, full2]
  } catch {
    compareTraces.value = [t1, t2]
  } finally {
    compareTracesLoading.value = false
  }
}

async function onSetFeedback(traceId: string, feedback: 'satisfied' | 'unsatisfied') {
  feedbackLoading.value = true
  try {
    const next = detailTrace.value?.id === traceId && detailTrace.value?.feedback === feedback ? null : feedback
    await executionTraceApi.updateFeedback(traceId, next)
    if (detailTrace.value?.id === traceId) {
      detailTrace.value = { ...detailTrace.value, feedback: next ?? undefined }
    }
  } finally {
    feedbackLoading.value = false
  }
}

/** 供子视图“从历史回填并关闭抽屉”的便捷方法：子视图传入自己的 inputList ref */
function createFillInputsFromTraceAndCloseDrawer(
  inputListRef: import('vue').Ref<{ key: string; value: any }[]>
) {
  return (trace: ExecutionTrace) => {
    fillInputsFromTrace(trace, inputListRef)
    runHistoryDrawerVisible.value = false
  }
}

const workbenchRunHistory = {
  runHistoryDrawerVisible,
  setRunHistoryDrawerVisible: (v: boolean) => { runHistoryDrawerVisible.value = v },
  clearDetailTrace,
  traceList,
  traceListLoading,
  traceTotal,
  tracePage,
  tracePageSize,
  selectedTraceForDetail,
  detailTrace,
  runDetailData,
  runDetailLoading,
  nodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace,
  loadTraceList,
  onTracePageChange,
  openRunDetail,
  fillInputsFromTrace,
  createFillInputsFromTraceAndCloseDrawer,
  selectedTraceIdsForCompare,
  compareTraces,
  compareTracesLoading,
  feedbackLoading,
  toggleTraceForCompare,
  openCompareFromHistory,
  onSetFeedback
}

provide('workbenchTask', workbenchTask)
provide('workbenchTaskId', taskId)
provide('workbenchRunHistory', workbenchRunHistory)
</script>

<style scoped>
.workflow-workbench {
  height: 100%;
  width: 100%;
}
</style>
