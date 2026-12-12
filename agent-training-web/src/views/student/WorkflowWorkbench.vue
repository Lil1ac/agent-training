<template>
  <div class="workflow-workbench">
    <!-- 标准模式：有 taskId 时用标准视图 -->
    <component :is="currentWorkbenchView" :key="route.fullPath" :task-id="taskId" :exam-id="examId" :mode="currentMode" />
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
import type { Task } from '@/api/types'
import { useStandardTrainingTraceHistory } from '@/components/experiment-analysis/composables/useStandardTrainingTraceHistory'

const StandardTrainingAsync = defineAsyncComponent(() => import('@/components/workflow/WorkflowEditor.vue'))

const route = useRoute()
const { user } = useAuth()

const taskId = computed(() => (route.params.taskId as string) || '')
/** 根据路径区分标准演练 / 自由实验 */
const examId = computed(() => route.params.examId as string | undefined)
const isStandardMode = computed(() => route.path.includes('/standard'))
const currentWorkbenchView = computed(() => StandardTrainingAsync)
const currentMode = computed(() => isStandardMode.value ? 'standard' : 'experiment')

const currentUserId = computed(() => user.value?.id || '')

/** 工作台级：当前任务（由 WorkflowWorkbench 统一加载，供标准演练 / 自由实验复用） */
const workbenchTask = ref<Task | null>(null)

watch(
  [taskId, examId],
  async ([id, exam]) => {
    if (!id) {
      workbenchTask.value = null
      return
    }
    try {
      workbenchTask.value = await taskApi.getTaskById(id, exam)
    } catch (e) {
      console.error('获取任务详情失败', e)
      workbenchTask.value = null
    }
  },
  { immediate: true }
)

/** 工作台级：运行记录列表与详情（两模式复用） */
const runHistoryDrawerVisible = ref(false)
const {
  traceList,
  traceListLoading,
  traceTotal,
  tracePage,
  tracePageSize,
  selectedTraceForDetail,
  detailTrace,
  nodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace,
  loadTraceList,
  onTracePageChange,
  openRunDetail,
  clearDetailTrace
} = useStandardTrainingTraceHistory(taskId, currentUserId)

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
  nodeExecutionByNodeIdFromTrace,
  logEntriesFromTrace,
  loadTraceList,
  onTracePageChange,
  openRunDetail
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
