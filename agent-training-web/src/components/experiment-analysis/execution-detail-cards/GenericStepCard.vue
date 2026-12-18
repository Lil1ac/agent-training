<template>
  <StepCardFrame :step="step" :type-label="typeLabel" :title="title">
    <div class="node-box">
      <div v-if="meta?.reused_from_run_id" class="node-row">
        <span class="node-label">复用上次结果</span>
        <span>{{ String(meta.reused_from_run_id).slice(0, 8) }}</span>
      </div>
      <template v-if="action">
        <div v-if="action.type === 'tool'" class="node-row">
          <span class="node-label">调用工具 {{ action.name }}</span>
          <pre class="node-value">{{ formatValueFull(action.arguments) }}</pre>
        </div>
        <div v-else-if="action.type === 'read_observation'" class="node-row">
          <span class="node-label">回读第 {{ action.step }} 轮工具结果</span>
          <span>起始位置 {{ action.offset }}</span>
        </div>
        <div v-else class="node-row">
          <span class="node-label">最终回答</span>
          <pre class="node-value">{{ action.text }}</pre>
        </div>
      </template>
      <div v-for="field in fields" :key="field.name" class="node-row">
        <span class="node-key">{{ field.label }}</span>
        <pre class="node-value">{{ field.value }}</pre>
      </div>
      <span v-if="context" class="node-label">{{ context }}</span>
      <span v-if="usage" class="node-label">{{ usage }}</span>
      <span v-if="!fields.length && !action && !step.error" class="node-empty">
        {{ step.status === 'unknown' ? '结果未确认' : step.event === 'node_started' ? '执行中' : '无输出' }}
      </span>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getNodeTypeLabel } from '@/components/workflow/nodes'
import type { ParsedStep } from '@/api/types'
import { formatValueFull } from './shared'
import StepCardFrame from './StepCardFrame.vue'

const props = defineProps<{ step: ParsedStep }>()
const type = computed(() => props.step.node_type ?? '')
const typeLabel = computed(() => getNodeTypeLabel(type.value))
const meta = computed(() => props.step.execution_metadata)
const title = computed(() => props.step.title || typeLabel.value)
const output = computed(() => props.step.outputs ?? {})
const action = computed(() => type.value === 'agent' && meta.value?.agent_phase === 'model'
  ? output.value.action as { type: string; name?: string; arguments?: unknown; text?: string; step?: number; offset?: number } | undefined
  : undefined)

const context = computed(() => {
  if (!action.value) return ''
  const data = output.value.context as { full_bytes: number; bytes: number; compressed_steps: number[] } | undefined
  if (!data) return ''
  const size = data.full_bytes > data.bytes ? data.full_bytes + ' → ' + data.bytes : String(data.bytes)
  const steps = data.compressed_steps?.length ? ' · 已压缩第 ' + data.compressed_steps.join('、') + ' 轮观察' : ''
  return '上下文 ' + size + ' 字节' + steps
})

// 同名字段也可以是学员定义的变量。仅模型类节点将 usage 解释成用量。
const usage = computed(() => {
  if (!['agent', 'llm', 'parameter-extractor', 'question-classifier'].includes(type.value)) return ''
  const count = output.value.usage as Record<string, number> | undefined
  if (count?.prompt_tokens == null && count?.completion_tokens == null) return ''
  return '输入 ' + (count.prompt_tokens ?? '—') + ' · 输出 ' + (count.completion_tokens ?? '—') + ' tokens'
})
const labels: Record<string, Record<string, string>> = {
  agent: { steps: '决策轮数', tool_calls: '工具调用次数', observation_reads: '原文回读次数',
    text: '最终回答', name: '工具', result: '工具返回',
    read_step: '原文所在轮次', offset: '起始位置', next_offset: '后续位置' },
  'question-classifier': { class_id: '分类 ID', class_name: '分类名称', branch: '出口' },
  'if-else': { branch: '命中分支' },
  iteration: { output: '迭代结果' },
  loop: { loop_round: '执行轮数', exit: '退出原因' },
  'http-request': { status_code: '状态码', body: '响应内容' },
  'list-operator': { result: '列表', length: '项数' },
  'document-extractor': { text: '文档正文' },
  llm: { text: '模型回答' },
  answer: { answer: '回答' }
}
const exitReason: Record<string, string> = { break: '主动结束', condition: '满足退出条件', limit: '达到轮数上限' }
const fields = computed(() => Object.entries(output.value)
  .filter(([key]) => !((key === 'action' || key === 'context') && action.value) &&
    !(key === 'usage' && ['agent', 'llm', 'parameter-extractor', 'question-classifier'].includes(type.value)))
  .map(([name, value]) => ({
    name,
    label: type.value === 'agent' && meta.value?.observation_read && name === 'text'
      ? '原文片段' : labels[type.value]?.[name] ?? name,
    value: type.value === 'loop' && name === 'exit' ? exitReason[String(value)] ?? String(value) : formatValueFull(value)
  })))
</script>

<style scoped>
.node-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.node-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.node-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
}

.node-key {
  font-weight: 600;
  color: var(--panel-muted);
}

.node-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  border-radius: 6px;
  background: var(--panel-bg);
  padding: 8px 10px;
}

.node-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
