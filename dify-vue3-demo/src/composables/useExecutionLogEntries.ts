import { ref } from 'vue'

/**
 * 执行流日志条目类型，与 ExecutionLogStrip / useWorkflowRunAnimation 一致。
 * 标准演练与自由实验共用，供 workbench 的 effectiveLogEntries 数据源使用。
 */
export type LogEntry =
  | { type: 'log'; time: string; message: string; logType: 'info' | 'success' | 'error' | 'warning'; isStream?: boolean }
  | { type: 'step'; step: Record<string, unknown> }

/**
 * 执行流日志条目：可响应式追加，保证执行条实时刷新。
 * 两模式共用 workbench 时由本 composable 提供 logEntries + pushEntry/appendLog/clear，
 * 避免在各自视图里用 push 导致 ref 不触发更新的问题。
 */
export function useExecutionLogEntries() {
  const logEntries = ref<LogEntry[]>([])

  function clear() {
    logEntries.value = []
  }

  function pushEntry(entry: LogEntry) {
    logEntries.value = [...logEntries.value, entry]
  }

  function appendLog(message: string, logType: 'info' | 'success' | 'error' | 'warning' = 'info') {
    logEntries.value = [
      ...logEntries.value,
      { type: 'log', time: new Date().toLocaleTimeString(), message, logType }
    ]
  }

  return { logEntries, pushEntry, appendLog, clear }
}
