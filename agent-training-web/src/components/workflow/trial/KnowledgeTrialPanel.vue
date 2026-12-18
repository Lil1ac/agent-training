<template>
  <details class="trial">
    <summary>检索对照试验</summary>
    <div class="trial__body" :aria-busy="busy">
      <slot>
        <p>使用上方知识库、测试问题和评分模型生成试答。试验参数不随任务发布，也不计入成绩。</p>
      </slot>
      <div class="trial__controls">
        <label v-for="field in fields" :key="field.key">
          {{ field.label }}
          <el-input-number
            v-model="settings[field.key]" :min="field.min" :max="field.max" :precision="0"
            :aria-label="field.label" controls-position="right" size="small"
            :disabled="disabled || busy || (field.key === 'vectorWeight' && !dual)"
          />
        </label>
      </div>
      <p>召回数设为 0 可关闭一路检索。两路都启用时，按权重合并排名。</p>
      <el-input
        v-model="settings.instruction" type="textarea" :rows="2" maxlength="2000" resize="vertical"
        aria-label="试验提示词" placeholder="填写试验提示词" :disabled="disabled || busy"
      />
      <div class="trial__actions">
        <el-button type="primary" size="small" :disabled="!ready || busy" :loading="pending === 'run'"
          @click="start(true)">{{ current ? '复用并运行' : '运行试验' }}</el-button>
        <el-button v-if="current" size="small" :disabled="!ready || busy" @click="start(false)">全量重跑</el-button>
        <el-button v-if="uncertain" size="small" :disabled="disabled || busy" :loading="pending === 'lookup'"
          @click="send(uncertain, 'lookup')">查询本次结果</el-button>
        <el-button v-if="uncertain" size="small" :disabled="disabled || busy" :loading="pending === 'resume'"
          @click="send(uncertain, 'resume')">继续原试验</el-button>
        <span v-if="!ready">请选择资源、填写问题和提示词，并开启至少一路检索。</span>
        <span v-else-if="current && !uncertain">30 分钟内可复用未改动的检索结果，答案每次重新生成。</span>
      </div>
      <p v-if="error" role="alert">{{ error }}</p>
      <template v-if="current && !uncertain">
        <ol class="trial__steps" aria-label="节点执行情况">
          <li v-for="step in steps" :key="step.id">
            <span>{{ step.title }}</span>
            <strong :class="{ reused: step.status === 'REUSED' }">{{ step.label }}</strong>
          </li>
        </ol>
        <p v-if="unknown" role="status">部分调用的结果未确认。再次运行会发起新调用，可能产生额外费用。</p>
        <div class="trial__answers" aria-live="polite">
          <article v-for="entry in comparison" :key="entry.result.runId">
            <strong>{{ entry === current ? '本次试答' : '上次试答' }}</strong>
            <p>{{ entry.result.answer || '未生成答案，请查看节点状态。' }}</p>
            <details>
              <summary>试验参数</summary>
              <p>全文 {{ entry.input.textTopK }} 条，向量 {{ entry.input.vectorTopK }} 条，保留 {{ entry.input.keep }} 条<span
                v-if="entry.input.textTopK && entry.input.vectorTopK">，向量权重 {{ entry.input.vectorWeight }}%</span></p>
              <p>{{ entry.input.instruction }}</p>
            </details>
          </article>
        </div>
        <details class="trial__evidence" open>
          <summary>本次入选片段（{{ current.result.evidence.length }}）</summary>
          <p v-if="!current.result.evidence.length">没有可用片段。</p>
          <ol v-else>
            <li v-for="hit in current.result.evidence" :key="hit.passage.documentId + hit.passage.segmentId">
              <span>全文 {{ rank(hit.textRank) }} · 向量 {{ rank(hit.vectorRank) }}</span>
              <p>{{ hit.passage.text }}</p>
            </li>
          </ol>
        </details>
      </template>
    </div>
  </details>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, shallowRef, watch } from 'vue'
import { isAxiosError } from 'axios'
import labApi, { type ExperimentTrial, type KnowledgeTrialRequest, type KnowledgeTrialResult, type TrialStep, type TrialStepStatus } from '@/api/labApi'
import { randomUUID } from '@/utils/uuid'

const props = defineProps<{
  datasetId: string | null; modelId: string | null; question: string; disabled: boolean; experiment?: ExperimentTrial
}>()
const fields = [
  { key: 'textTopK', label: '全文召回数', min: 0, max: 10 },
  { key: 'vectorTopK', label: '向量召回数', min: 0, max: 10 },
  { key: 'vectorWeight', label: '向量权重 (%)', min: 1, max: 99 },
  { key: 'keep', label: '保留片段数', min: 1, max: 6 }
] as const
const settings = reactive({
  textTopK: 3, vectorTopK: 3, vectorWeight: 50, keep: 3,
  instruction: '仅根据检索材料回答问题，注明条款编号。资料不足时请明确说明。'
})
const dual = computed(() => settings.textTopK > 0 && settings.vectorTopK > 0)
const ready = computed(() => !props.disabled && props.datasetId && props.modelId && props.question?.trim()
  && settings.instruction.trim() && (settings.textTopK > 0 || settings.vectorTopK > 0)
  && fields.every(({ key, min, max }) => Number.isInteger(settings[key]) && settings[key] >= min && settings[key] <= max))

type Trial = { input: KnowledgeTrialRequest; result: KnowledgeTrialResult }
const previous = shallowRef<Trial>()
const current = shallowRef<Trial>()
const uncertain = shallowRef<KnowledgeTrialRequest>()
const error = ref('')
type Action = 'run' | 'lookup' | 'resume'
const pending = ref<Action>()
const busy = computed(() => !!pending.value)
let controller: AbortController | undefined

const comparison = computed(() => [previous.value, current.value].filter((t): t is Trial => !!t))
const titles: Record<TrialStep, string> = { fullText: '全文检索', semantic: '向量检索', fusion: '合并排序', answer: '生成答案' }
const labels: Record<TrialStepStatus, string> = {
  EXECUTED: '完成', REUSED: '已复用', FAILED: '失败', UNSUPPORTED: '需高质量索引',
  BUSY: '容量已满', UNKNOWN: '结果未确认', BLOCKED: '未执行'
}
const steps = computed(() => (Object.keys(titles) as TrialStep[]).flatMap(id => {
  const trace = current.value?.result.steps[id]
  if (!trace) return []
  const label = trace.status === 'EXECUTED' ? `${trace.elapsedMillis} ms` : labels[trace.status]
  return [{ id, title: titles[id], status: trace.status, label }]
}))
const unknown = computed(() => steps.value.some(step => step.status === 'UNKNOWN'))
const rank = (value?: number | null) => value ? `第 ${value} 名` : '未命中'

function reset() {
  controller?.abort()
  current.value = previous.value = undefined
  uncertain.value = undefined
  error.value = ''
  pending.value = undefined
}
watch([() => props.datasetId, () => props.modelId, () => props.question,
  () => props.experiment?.taskId, () => props.experiment?.versionId], reset, { flush: 'sync' })
onBeforeUnmount(reset)

function start(reuse: boolean) {
  if (!ready.value || !props.datasetId || !props.modelId) return
  void send({
    ...settings, requestId: randomUUID(), baseRunId: reuse ? current.value?.result.runId : undefined,
    datasetId: props.datasetId, modelId: props.modelId, question: props.question
  }, 'run')
}

async function send(input: KnowledgeTrialRequest, action: Action) {
  if (busy.value || props.disabled) return
  controller = new AbortController()
  const { signal } = controller
  pending.value = action
  error.value = ''
  if (action === 'run') uncertain.value = undefined
  try {
    const method = { run: labApi.runKnowledgeTrial, lookup: labApi.lookupKnowledgeTrial, resume: labApi.resumeKnowledgeTrial }[action]
    const result = await method(input, signal, props.experiment)
    if (signal.aborted) return
    if (result.runId !== input.requestId) throw new Error('运行编号不匹配')
    previous.value = current.value
    current.value = { input, result }
    uncertain.value = undefined
  } catch (failure) {
    if (signal.aborted) return
    const response = isAxiosError(failure) ? failure.response : undefined
    if (response && response.status >= 400 && response.status < 500) {
      error.value = response.data?.error?.message || response.data?.message || '试验不可用，请核对资源和参数。'
      if (response.status === 403) current.value = previous.value = undefined
    } else {
      // 查询和恢复都携带原请求。断开连接不能证明模型没有执行，暂时隐藏上一轮结果。
      uncertain.value = input
      error.value = '请先查询结果。原试验中断满 2 分钟后可尝试继续，重新运行可能产生额外费用。'
    }
  } finally {
    if (!signal.aborted) pending.value = undefined
  }
}
</script>

<style scoped>
.trial {
  margin-top: 12px;
  border-top: 1px solid var(--card-border);
  color: var(--text-color);
  font-size: 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
summary { cursor: pointer; padding-block: 6px; font-weight: 500; }
.trial > summary { color: var(--student-accent); font-size: 13px; padding-top: 10px; }
.trial__body { display: grid; grid-template-columns: minmax(0, 1fr); gap: 10px; }
p, ol { margin: 0; }
p, .trial__actions, .trial__evidence span, article details { color: var(--text-color-secondary); }
.trial__body p[role] { color: var(--status-fail-color); }
.trial__controls, .trial__steps, .trial__answers {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 120px), 1fr));
  gap: 8px;
}
.trial__controls label { display: grid; gap: 4px; }
.trial__controls .el-input-number { width: 100%; }
.trial__actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.trial__actions .el-button { margin: 0; }
.trial__steps { list-style: none; padding: 0; }
.trial__steps li { display: flex; flex-direction: column; padding: 6px 10px; background: var(--bg-color); border-radius: 6px; }
.trial__steps span { color: var(--text-color-secondary); }
.trial__steps strong { font-variant-numeric: tabular-nums; }
.reused { color: var(--status-success-color); }
.trial__answers { grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr)); }
article { padding: 10px 12px; border: 1px solid var(--card-border); border-radius: 6px; }
article:last-child { border-color: var(--primary-border); }
article > p, .trial__evidence li p {
  max-height: 180px;
  overflow: auto;
  margin-top: 4px;
  color: var(--text-color);
  white-space: pre-wrap;
  font-size: 13px;
}
.trial__evidence ol { max-height: 300px; overflow: auto; padding-left: 22px; }
.trial__evidence li + li { margin-top: 8px; }
</style>
