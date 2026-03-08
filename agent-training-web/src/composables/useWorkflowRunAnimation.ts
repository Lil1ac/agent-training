import { computed, ref, type Ref } from 'vue'

export type LogEntry =
  | { type: 'log'; time: string; message: string; logType: 'info' | 'success' | 'error' | 'warning'; isStream?: boolean }
  | { type: 'step'; step: Record<string, unknown> }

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
      if (e.type !== 'step' || !(e as { step?: { node_id?: string } }).step?.node_id) continue
      map[String((e as { step: { node_id: string } }).step.node_id)] = (e as { step: Record<string, unknown> }).step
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
