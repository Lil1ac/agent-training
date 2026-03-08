import { ElMessage } from 'element-plus'
import { getOutputText, extractThinkBlock } from '@/utils/traceOutput'
import {
  formatDurationMs,
  formatDateTime,
  traceStatusLabel,
  traceInputPreviewFull
} from '@/utils/executionTraceFormat'
import type { ExecutionTrace } from '@/api/types'

/**
 * 生成实验报告 Markdown 并触发下载。
 * @param selectedTraces 选中的 trace 列表
 * @param runIdShort 用于显示 runId 短码
 */
export function buildReportMarkdown(
  selectedTraces: ExecutionTrace[],
  runIdShort: (t: ExecutionTrace) => string
): string {
  if (selectedTraces.length === 0) return ''
  const lines: string[] = [
    '# 实验报告',
    '',
    `导出时间：${new Date().toLocaleString()}`,
    `记录数：${selectedTraces.length}`,
    ''
  ]
  selectedTraces.forEach((t, i) => {
    const inp = traceInputPreviewFull(t)
    const outText = getOutputText(t)
    const think = extractThinkBlock(outText)
    const body = outText.replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
    lines.push(`## 记录 ${i + 1} #${runIdShort(t)}`, '')
    lines.push('### 输入', '', inp || '(无)', '')
    lines.push(
      '### 状态与耗时',
      '',
      `- 状态：${traceStatusLabel(t.status)}`,
      `- 耗时：${formatDurationMs(t.durationMs)}`,
      `- 执行时间：${formatDateTime(t.createdAt)}`,
      ''
    )
    if (think) {
      lines.push('### 思考过程', '', think, '')
    }
    lines.push('### 输出', '', body || '(无)', '')
    lines.push('---', '')
  })
  return lines.join('\n')
}

/**
 * 导出实验报告为 Markdown 文件并触发下载。
 */
export function exportReportToFile(
  selectedTraces: ExecutionTrace[],
  runIdShort: (t: ExecutionTrace) => string
) {
  if (selectedTraces.length === 0) return
  const md = buildReportMarkdown(selectedTraces, runIdShort)
  const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `实验报告_${new Date().toISOString().slice(0, 10)}.md`
  a.click()
  URL.revokeObjectURL(a.href)
  ElMessage.success('已导出实验报告')
}
