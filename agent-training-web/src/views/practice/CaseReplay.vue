<template>
  <section v-if="item.sample && usage" class="case-replay">
    <div class="oj-between">
      <small>
        {{ usage.steps }} 步 · {{ usage.millis }} ms · 模型 {{ usage.models }} 次 · 工具 {{ usage.tools }} 次
      </small>
      <small v-if="usage.models">{{ tokenText(usage) }}</small>
    </div>
    <details v-if="frames.length">
      <summary>回放本次样例 · {{ frames.length }} 条记录</summary>
      <div v-if="frame" class="oj-stack">
        <div class="control">
          <button class="oj-link" :disabled="index === 0" @click="index--">上一步</button>
          <select v-model="index" aria-label="选择回放节点">
            <option v-for="(f, i) in frames" :key="i" :value="i">
              {{ i + 1 }}. {{ title(f) }}{{ f.status === 'EXECUTED' ? '' : ' · ' + state(f) }}
            </option>
          </select>
          <button class="oj-link" :disabled="index + 1 >= frames.length" @click="index++">下一步</button>
        </div>
        <div class="oj-between">
          <small>
            {{ state(frame) }} · {{ frame.millis }} ms
            <template v-if="frame.inputTokens != null">
              · Token {{ frame.inputTokens }} 入 / {{ frame.outputTokens }} 出
            </template>
          </small>
          <button v-if="canFocus" class="oj-link" @click="emit('focus', frame.nodeId)">在画布定位</button>
        </div>
        <p v-if="frame.hint" class="oj-status is-FAILED">{{ frame.hint }}</p>
        <template v-if="frame.inputs && frame.inputs !== '{}'">
          <small>本步收到的上游数据</small>
          <PracticePayload :text="frame.inputs" />
        </template>
        <template v-if="frame.output">
          <small>本步输出</small>
          <PracticePayload :text="frame.output" />
        </template>
        <small v-if="usage.truncated">记录较长，仅展示保留的片段。</small>
        <small>只读本次记录，按完成顺序展示。回放不产生新的模型调用。</small>
      </div>
    </details>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { PracticeOutcome, PracticeFrame } from '@/types/Practice'
import { nodeNames } from './practice'
import PracticePayload from './PracticePayload.vue'
import { nodeTitle, tokenText, type SnapshotGraph } from './practiceReview'
const props = defineProps<{ item: PracticeOutcome; graph?: SnapshotGraph | null; canFocus?: boolean }>()
const emit = defineEmits<{ focus: [id: string] }>()
const usage = computed(() => props.item.usage)
const frames = computed(() => usage.value?.replay || [])
const index = ref(0)
watch(
  frames,
  () =>
    (index.value = Math.max(
      0,
      frames.value.findIndex((f) => f.status !== 'EXECUTED')
    )),
  { immediate: true }
)
const frame = computed(() => frames.value[index.value])
function title(f: PracticeFrame) {
  const name = nodeTitle(props.graph, f.nodeId)
  const type = nodeNames[f.type] || (f.type === 'tool' ? '工具调用' : f.type)
  return (
    (name === f.nodeId ? type + ' · ' + name : name) +
    (f.exchange ? ' · 对话 ' + f.exchange : '') +
    (f.index != null ? ' · 第 ' + (f.index + 1) + ' 轮' : '') +
    (f.phase ? ' · ' + (f.phase === 'model' ? '模型决策' : '工具观察') + ' ' + f.turn : '')
  )
}
function state(f: PracticeFrame) {
  const states: Record<string, string> = {
    EXECUTED: '成功',
    REUSED: '复用',
    LIMIT: '达到上限',
    BUSY: '资源繁忙',
    FAILED: '执行失败',
    UNKNOWN: '终态未确认'
  }
  return states[f.status] || f.status
}
</script>
<style scoped>
.case-replay {
  display: grid;
  gap: 10px;
  min-width: 0;
}
summary {
  cursor: pointer;
  color: var(--practice-deep);
  font-weight: 600;
}
details[open] summary {
  margin-bottom: 12px;
}
.control {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
}
.control select {
  width: 100%;
  height: 32px;
  border: 1px solid var(--student-border);
  border-radius: 6px;
  background: var(--student-surface);
  color: inherit;
}
.oj-output {
  margin: 0;
  max-height: 260px;
  overflow: auto;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}
</style>
