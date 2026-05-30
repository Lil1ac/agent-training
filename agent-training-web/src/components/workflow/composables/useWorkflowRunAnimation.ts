/**
 * 工作流运行动画组合逻辑：从执行日志推导节点实时状态、当前高亮节点和聚焦节点。
 * 供画布和执行条联动使用，不解析 SSE 原始事件。
 */
import { computed, ref, type Ref } from 'vue'
import type { LogEntry } from '@/components/experiment-analysis/composables/useExecutionLogEntries'

/**
 * 从 logEntries 推导节点执行状态，供画布与执行条联动（标准/自由模式共用）。
 * 返回 liveNodeExecutionByNodeId、activeNodeId、focusNodeId、onStripNodeClick、clearActiveOnFinish。
 */
export function useWorkflowRunAnimation(logEntries: Ref<LogEntry[]>) {
  const activeNodeId = ref<string | null>(null)
  const focusNodeId = ref<string | null>(null)

  const liveNodeExecutionByNodeId = computed<Record<string, any>>(() => {
    const entries = logEntries.value
    const map: Record<string, any> = {}
    for (const e of entries) {
      if (e.type !== 'step') continue
      const step = e.step as Record<string, unknown>
      const nodeId = step.node_id
      if (!nodeId) continue
      map[String(nodeId)] = step
    }
    return map
  })

  function onStripNodeClick(nodeId: string | null) {
    activeNodeId.value = nodeId
    focusNodeId.value = nodeId
  }

  function clearActiveOnFinish() {
    activeNodeId.value = null
  }

  return {
    liveNodeExecutionByNodeId,
    activeNodeId,
    focusNodeId,
    onStripNodeClick,
    clearActiveOnFinish
  }
}
