<template>
  <div class="experiment-analysis-window">
    <el-dialog
      :model-value="visible"
      title="实验分析"
      width="80%"
      class="eaw-main-dialog"
      append-to-body
      @update:model-value="$emit('update:visible', $event)"
    >
      <el-tabs :model-value="activeTab" class="eaw-tabs" @update:model-value="$emit('update:activeTab', $event)">
        <el-tab-pane label="参数与日志" name="params">
          <ExperimentAnalysisPanel
            :input-list="inputList"
            :logs="logs"
            :last-run-result-text="lastRunResultText"
            :run-loading="runLoading"
            :step-progress-steps="stepProgressSteps"
            :has-file-upload="hasFileUpload"
            :uploaded-file-name="uploadedFileName"
            @show-prompt="$emit('showPrompt')"
          >
            <template #file-upload>
              <slot name="file-upload"></slot>
            </template>
          </ExperimentAnalysisPanel>
        </el-tab-pane>
        <el-tab-pane label="运行记录" name="history">
          <div v-loading="traceListLoading" class="eaw-history-layout">
            <div class="eaw-history-left">
              <div v-if="!traceListLoading && traceList.length === 0" class="eaw-empty-state">
                <div class="eaw-empty-icon">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
                  </svg>
                </div>
                <p class="eaw-empty-title">暂无运行记录</p>
                <p class="eaw-empty-desc">执行实验后，运行记录将显示在此处</p>
              </div>
              <div v-else class="eaw-trace-list-compact">
                <div
                  v-for="(t, idx) in traceList"
                  :key="t.id"
                  class="eaw-trace-row"
                  :class="[
                    { selected: selectedTraceId === t.id },
                    { 'compare-selected': selectedTraceIdsForCompare.has(t.id) },
                    `eaw-trace-status--${(t.status || '').toLowerCase()}`
                  ]"
                  @click="$emit('openRunDetail', t)"
                >
                  <el-checkbox
                    :model-value="selectedTraceIdsForCompare.has(t.id)"
                    :disabled="!selectedTraceIdsForCompare.has(t.id) && selectedTraceIdsForCompare.size >= 2"
                    @update:model-value="$emit('toggleCompare', t, $event)"
                    @click.stop
                  />
                  <span class="eaw-trace-index">#{{ (tracePage - 1) * tracePageSize + idx + 1 }}</span>
                  <span class="eaw-trace-dot" :class="`eaw-dot--${(t.status || '').toLowerCase()}`" :title="traceStatusLabel(t.status)"></span>
                  <span class="eaw-trace-preview" :title="inputPreviewFull(t)">{{ inputPreview(t) }}</span>
                  <span class="eaw-trace-duration">{{ t.durationMs ?? 0 }} ms</span>
                </div>
              </div>
              <div v-if="traceTotal > 0" class="eaw-history-footer">
                <el-pagination
                  small
                  layout="prev, pager, next, jumper"
                  :total="traceTotal"
                  :page-size="tracePageSize"
                  :current-page="tracePage"
                  class="eaw-pagination"
                  @current-change="$emit('tracePageChange', $event)"
                />
                <span class="eaw-pagination-info">共 {{ traceTotal }} 条</span>
              </div>
              <transition name="eaw-compare-slide">
                <div v-if="selectedTraceIdsForCompare.size === 2" class="eaw-compare-bar">
                  <span class="eaw-compare-hint">已选 2 条，右侧为对比视图</span>
                </div>
              </transition>
            </div>
            <div class="eaw-history-right" v-loading="selectedTraceIdsForCompare.size === 2 && compareTracesLoading">
              <template v-if="selectedTraceIdsForCompare.size === 2 && compareTraces && compareTraces.length === 2">
                <TraceComparePanels
                  :traces="compareTraces"
                  :show-export-button="false"
                  class="eaw-compare-panels-wrap"
                />
              </template>
              <template v-else-if="detailTrace">
                <!-- 单条详情：瀑布流 -->
                <div class="eaw-detail-board">
                  <div class="eaw-detail-board-header">
                    <div class="eaw-detail-stats">
                      <span class="eaw-detail-stat">Token: {{ detailTokenCount ?? '—' }}</span>
                      <span class="eaw-detail-stat">成本: {{ detailCost ?? '—' }}</span>
                      <span class="eaw-trace-dot eaw-dot--inline" :class="`eaw-dot--${(detailTrace.status || '').toLowerCase()}`" :title="traceStatusLabel(detailTrace.status)"></span>
                    </div>
                    <div class="eaw-detail-actions">
                      <el-button type="primary" link size="small" @click="$emit('fillInputsFromTrace', detailTrace)">以此重试</el-button>
                      <el-button v-if="detailTrace.id" type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', detailTrace.id, 'satisfied')">满意</el-button>
                      <el-button v-if="detailTrace.id" type="primary" link size="small" :disabled="feedbackLoading" @click="$emit('setFeedback', detailTrace.id, 'unsatisfied')">不满意</el-button>
                    </div>
                  </div>
                  <div class="eaw-waterfall">
                    <section class="eaw-waterfall-block eaw-waterfall-input">
                      <h4 class="eaw-waterfall-title">输入</h4>
                      <div class="eaw-detail-inputs">
                        <template v-for="(val, key) in (detailTrace.inputs || {})" :key="String(key)">
                          <div v-show="key !== 'system_prompt'" class="eaw-detail-var">
                            <span class="eaw-detail-var-key">{{ key }}</span>
                            <span class="eaw-detail-var-val">{{ typeof val === 'object' ? JSON.stringify(val) : String(val) }}</span>
                          </div>
                        </template>
                        <div v-if="systemPromptFromDetail" class="eaw-detail-var eaw-detail-var--block">
                          <span class="eaw-detail-var-key">system_prompt</span>
                          <span class="eaw-detail-var-val eaw-detail-var-block">{{ systemPromptFromDetail }}</span>
                        </div>
                        <div v-if="(!detailTrace.inputs || Object.keys(detailTrace.inputs).length === 0) && !systemPromptFromDetail" class="eaw-detail-empty">暂无输入</div>
                      </div>
                    </section>
                    <section v-if="detailThinkHtml" class="eaw-waterfall-block eaw-waterfall-think">
                      <h4 class="eaw-waterfall-title">
                        <span class="eaw-think-icon" title="模型推理">🧠</span>
                        推理链
                      </h4>
                      <div class="eaw-detail-think markdown-body" v-html="detailThinkHtml"></div>
                    </section>
                    <section class="eaw-waterfall-block eaw-waterfall-output">
                      <h4 class="eaw-waterfall-title">输出</h4>
                      <div class="eaw-detail-output markdown-body" v-html="detailOutputHtml"></div>
                    </section>
                  </div>
                </div>
              </template>
              <template v-else-if="runDetailData && !detailTrace">
                <div class="eaw-detail-board eaw-detail-board--run">
                  <div class="eaw-detail-board-header">
                    <span class="eaw-detail-stat">运行状态</span>
                  </div>
                  <p class="eaw-detail-meta">状态：{{ runDetailData.status }}</p>
                  <p v-if="runDetailData.elapsed_time != null" class="eaw-detail-meta">耗时：{{ runDetailData.elapsed_time }} s</p>
                  <p v-if="runDetailData.error" class="eaw-detail-error">{{ runDetailData.error }}</p>
                  <section v-if="runDetailData.outputs" class="eaw-waterfall-block">
                    <h4 class="eaw-waterfall-title">输出</h4>
                    <pre class="eaw-detail-pre">{{ formatRunDetailOutputs(runDetailData.outputs) }}</pre>
                  </section>
                </div>
              </template>
              <div v-else class="eaw-detail-placeholder">
                <p>点击左侧记录查看详情</p>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="$emit('update:visible', false)">关闭</el-button>
        <el-button type="warning" :disabled="!currentDifyTaskId" :loading="stopLoading" @click="$emit('stop')">停止</el-button>
        <el-button v-if="lastWorkflowRunId && !runLoading" plain @click="$emit('showRunResult', lastWorkflowRunId)">查看结果</el-button>
        <el-button type="primary" :disabled="!canRun" :loading="runLoading" @click="$emit('run')">运行</el-button>
      </template>
    </el-dialog>

    <el-dialog :model-value="showPromptDialog" title="本次运行 Prompt" width="480px" class="eaw-prompt-dialog" append-to-body @update:model-value="$emit('update:showPromptDialog', $event)">
      <div class="eaw-prompt-body">
        <div class="eaw-prompt-block">
          <span class="eaw-prompt-label">输入参数</span>
          <div class="eaw-prompt-params">
            <div v-for="(param, index) in inputList" :key="index" class="eaw-prompt-row">
              <span class="eaw-prompt-key">{{ param.key }}</span>
              <span class="eaw-prompt-sep">:</span>
              <span class="eaw-prompt-value">{{ param.value || '(空)' }}</span>
            </div>
            <div v-if="inputList.length === 0" class="eaw-prompt-empty">无需参数</div>
          </div>
        </div>
        <div v-if="uploadedFileId" class="eaw-prompt-block">
          <span class="eaw-prompt-label">已上传文件</span>
          <span class="eaw-prompt-value">{{ uploadedFileName || uploadedFileId }}</span>
        </div>
      </div>
    </el-dialog>

  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import {
  extractThinkBlock,
  getOutputText,
  getOutputTextWithoutThink
} from '@/utils/traceOutput'
import type { ExecutionTrace } from '@/api/types'
import ExperimentAnalysisPanel from './ExperimentAnalysisPanel.vue'
import TraceComparePanels from '@/components/execution-trace/TraceComparePanels.vue'
import type { InputParam, Log, StepProgressStep } from './ExperimentAnalysisPanel.vue'

const props = defineProps<{
  visible: boolean
  activeTab: 'params' | 'history'
  inputList: InputParam[]
  logs: Log[]
  lastRunResultText: string
  runLoading: boolean
  stepProgressSteps: StepProgressStep[]
  hasFileUpload: boolean
  uploadedFileName: string
  uploadedFileId: string | null
  traceList: ExecutionTrace[]
  traceListLoading: boolean
  traceTotal: number
  tracePage: number
  tracePageSize: number
  selectedTraceIdsForCompare: Set<string>
  compareDialogVisible: boolean
  compareTraces: [ExecutionTrace, ExecutionTrace] | null
  compareTracesLoading: boolean
  showPromptDialog: boolean
  runDetailLoading: boolean
  runDetailData: any
  detailTrace: ExecutionTrace | null
  currentDifyTaskId: string | null
  lastWorkflowRunId: string | null
  canRun: boolean
  stopLoading: boolean
  feedbackLoading?: boolean
}>()

defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'update:activeTab', v: 'params' | 'history'): void
  (e: 'update:showPromptDialog', v: boolean): void
  (e: 'update:compareDialogVisible', v: boolean): void
  (e: 'run'): void
  (e: 'stop'): void
  (e: 'showRunResult', runId: string): void
  (e: 'showPrompt'): void
  (e: 'tracePageChange', page: number): void
  (e: 'toggleCompare', trace: ExecutionTrace, selected: boolean): void
  (e: 'openCompare'): void
  (e: 'openRunDetail', trace: ExecutionTrace): void
  (e: 'fillInputsFromTrace', trace: ExecutionTrace): void
  (e: 'setFeedback', traceId: string, feedback: 'satisfied' | 'unsatisfied'): void
}>()

const selectedTraceId = computed(() => props.detailTrace?.id ?? null)

function traceStatusLabel(status: string): string {
  const s = (status || '').toUpperCase()
  if (s === 'SUCCEEDED') return '成功'
  if (s === 'FAILED' || s === 'STOPPED') return '失败'
  if (s === 'RUNNING') return '运行中'
  return status || '-'
}

const MAX_PREVIEW = 15
function inputPreview(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return '—'
  const parts: string[] = []
  for (const [k, v] of Object.entries(inp)) {
    if (k === 'system_prompt') continue
    const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
    parts.push(str)
  }
  const joined = parts.join(' ')
  const t = joined.replace(/\s+/g, ' ').trim()
  return t.length <= MAX_PREVIEW ? t || '—' : t.slice(0, MAX_PREVIEW) + '…'
}

function inputPreviewFull(trace: ExecutionTrace): string {
  return compareInputPreview(trace)
}

function compareInputPreview(trace: ExecutionTrace): string {
  const inp = trace.inputs
  if (!inp || typeof inp !== 'object') return '(无)'
  const parts: string[] = []
  for (const [k, v] of Object.entries(inp)) {
    if (k === 'system_prompt') continue
    const str = typeof v === 'object' ? JSON.stringify(v) : String(v ?? '')
    parts.push(str.length > 80 ? `${k}: ${str.slice(0, 80)}…` : `${k}: ${str}`)
  }
  return parts.length ? parts.join('\n') : '(无)'
}

function formatRunDetailOutputs(outputs: any): string {
  if (outputs == null) return ''
  const unescapeUnicode = (s: string) => String(s).replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)))
  const walk = (val: any): any => {
    if (typeof val === 'string') return unescapeUnicode(val)
    if (Array.isArray(val)) return val.map(walk)
    if (val && typeof val === 'object') {
      const out: Record<string, any> = {}
      for (const k of Object.keys(val)) out[k] = walk(val[k])
      return out
    }
    return val
  }
  try {
    return JSON.stringify(walk(outputs), null, 2)
  } catch {
    return JSON.stringify(outputs, null, 2)
  }
}

const systemPromptFromDetail = computed(() => {
  const t = props.detailTrace
  if (!t?.inputs || typeof t.inputs !== 'object') return ''
  const sp = (t.inputs as Record<string, unknown>).system_prompt
  if (typeof sp === 'string') return sp
  const raw = t.parsedLogs
  if (raw) {
    try {
      const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
      const steps = obj?.steps
      if (Array.isArray(steps)) {
        for (const s of steps) {
          if (s?.inputs?.system_prompt) return s.inputs.system_prompt
        }
      }
    } catch {
      /* ignore */
    }
  }
  return ''
})

const detailThinkHtml = computed(() => {
  const t = props.detailTrace
  if (!t) return ''
  const text = extractThinkBlock(getOutputText(t))
  return text ? renderMarkdown(text) : ''
})

const detailOutputHtml = computed(() => {
  const t = props.detailTrace
  if (!t) return ''
  const text = getOutputTextWithoutThink(t)
  return text ? renderMarkdown(text) : ''
})

function getSummaryFromParsedLogs(parsed: unknown): Record<string, unknown> | null {
  if (!parsed) return null
  try {
    const obj = typeof parsed === 'string' ? JSON.parse(parsed) : parsed
    return (obj?.summary && typeof obj.summary === 'object') ? obj.summary as Record<string, unknown> : null
  } catch {
    return null
  }
}

const detailTokenCount = computed(() => {
  const summary = getSummaryFromParsedLogs(props.detailTrace?.parsedLogs)
  if (!summary) return null
  const t = summary.total_tokens
  return t != null ? String(t) : null
})

const detailCost = computed(() => {
  const summary = getSummaryFromParsedLogs(props.detailTrace?.parsedLogs)
  if (!summary) return null
  const c = summary.cost ?? (summary as Record<string, unknown>).cost
  return c != null ? String(c) : null
})
</script>

<style scoped>
.experiment-analysis-window {
  --eaw-bg: #1e293b;
  --eaw-card: rgba(30, 41, 59, 0.85);
  --eaw-card-solid: #334155;
  --eaw-border: #475569;
  --eaw-text: #f1f5f9;
  --eaw-muted: #94a3b8;
  --eaw-accent: #38bdf8;
  --eaw-accent-light: rgba(56, 189, 248, 0.15);
  --eaw-radius: 12px;
  --eaw-radius-sm: 8px;
  --eaw-shadow: 0 1px 3px rgba(0, 0, 0, 0.2);
  --eaw-shadow-hover: 0 4px 12px rgba(56, 189, 248, 0.15);
  font-family: var(--el-font-family);
}

.eaw-main-dialog :deep(.el-dialog__body) {
  background: var(--eaw-bg);
  padding: 16px 20px;
  backdrop-filter: blur(8px);
}

.eaw-main-dialog :deep(.el-dialog) {
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.4);
}

.eaw-main-dialog :deep(.el-dialog__header),
.eaw-main-dialog :deep(.el-dialog__footer) {
  border-color: var(--eaw-border);
  color: var(--eaw-text);
}

.eaw-main-dialog :deep(.el-dialog__header .el-dialog__title),
.eaw-main-dialog :deep(.el-tabs__item) {
  color: var(--eaw-text);
}

.eaw-main-dialog :deep(.el-tabs__nav-wrap::after),
.eaw-main-dialog :deep(.el-tabs__active-bar) {
  background-color: var(--eaw-accent);
}

.eaw-main-dialog :deep(.el-tabs__item.is-active),
.eaw-main-dialog :deep(.el-tabs__item:hover) {
  color: var(--eaw-accent);
}

.eaw-main-dialog :deep(.el-tabs__ink-bar) {
  background: var(--eaw-accent);
}

.eaw-history-right .markdown-body,
.eaw-detail-board .markdown-body {
  color: var(--eaw-text);
}

.eaw-history-right .markdown-body :deep(pre),
.eaw-detail-board .markdown-body :deep(code) {
  background: rgba(0, 0, 0, 0.25);
  color: var(--eaw-text);
}

.eaw-tabs :deep(.el-tabs__header) {
  margin-bottom: 14px;
}

/* ---------- 运行记录：左列表 + 右看板 ---------- */
.eaw-history-layout {
  display: grid;
  grid-template-columns: 35% 1fr;
  grid-template-rows: minmax(0, 1fr);
  gap: 16px;
  height: 600px;
  overflow: hidden;
}

.eaw-history-left {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.eaw-trace-list-compact {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.eaw-trace-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  cursor: pointer;
  border-radius: 8px;
  transition: background 0.15s ease;
  font-size: 12px;
}

.eaw-trace-row:hover {
  background: rgba(255, 255, 255, 0.06);
}

.eaw-trace-row.selected {
  background: var(--eaw-accent-light);
}

.eaw-trace-row.compare-selected {
  outline: 1px solid rgba(3, 105, 161, 0.3);
}

.eaw-trace-row .eaw-trace-index {
  font-variant-numeric: tabular-nums;
  min-width: 28px;
  color: var(--eaw-muted);
  font-weight: 600;
}

.eaw-trace-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.eaw-trace-dot.eaw-dot--inline {
  margin-left: 4px;
}

.eaw-dot--succeeded {
  background: #4ade80;
  box-shadow: 0 0 8px rgba(74, 222, 128, 0.6);
  animation: eaw-dot-breathe 2s ease-in-out infinite;
}

.eaw-dot--failed,
.eaw-dot--stopped {
  background: #f87171;
  box-shadow: 0 0 8px rgba(248, 113, 113, 0.5);
}

.eaw-dot--running {
  background: #60a5fa;
  box-shadow: 0 0 8px rgba(96, 165, 250, 0.6);
  animation: eaw-dot-blink 1s ease-in-out infinite;
}

@keyframes eaw-dot-breathe {
  0%, 100% { opacity: 1; box-shadow: 0 0 8px rgba(74, 222, 128, 0.6); }
  50% { opacity: 0.75; box-shadow: 0 0 4px rgba(74, 222, 128, 0.4); }
}

@keyframes eaw-dot-blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.4; }
}

.eaw-trace-preview {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--eaw-text);
  font-size: 12px;
}

.eaw-trace-duration {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  color: var(--eaw-muted);
  font-size: 11px;
}

.eaw-empty-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  text-align: center;
}

.eaw-empty-icon {
  width: 48px;
  height: 48px;
  margin-bottom: 10px;
  color: var(--eaw-muted);
  opacity: 0.7;
}

.eaw-empty-icon svg {
  width: 100%;
  height: 100%;
}

.eaw-empty-title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--eaw-text);
}

.eaw-empty-desc {
  margin: 0;
  font-size: 12px;
  color: var(--eaw-muted);
}

.eaw-history-footer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 16px;
  padding-top: 8px;
  border-top: 1px solid var(--eaw-border);
}

.eaw-pagination {
  margin: 0;
}

.eaw-pagination-info {
  font-size: 12px;
  color: var(--eaw-muted);
  font-variant-numeric: tabular-nums;
}

.eaw-history-right {
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius);
  padding: 0;
}

.eaw-detail-board {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 16px;
}

.eaw-detail-board-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--eaw-border);
  margin-bottom: 12px;
}

.eaw-detail-stats {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-detail-stat {
  font-variant-numeric: tabular-nums;
}

.eaw-detail-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.eaw-waterfall {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-waterfall-block {
  padding: 12px 14px;
  background: var(--eaw-card-solid);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius-sm);
}

.eaw-waterfall-title {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.eaw-waterfall-think .eaw-detail-think {
  max-height: 200px;
  overflow-y: auto;
  padding: 12px 14px;
  background: rgba(56, 189, 248, 0.12);
  border-radius: var(--eaw-radius-sm);
  border-left: 4px solid var(--eaw-accent);
}

.eaw-think-icon {
  margin-right: 4px;
}

.eaw-detail-placeholder {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  color: var(--eaw-muted);
  font-size: 13px;
}

.eaw-compare-panels-wrap {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.eaw-compare-inline-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-compare-diff-section {
  padding: 12px 14px;
  background: var(--eaw-card-solid);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius-sm);
}

.eaw-compare-diff-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 12px;
}

.eaw-compare-diff-row:last-child {
  margin-bottom: 0;
}

.eaw-compare-diff-key {
  font-size: 11px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
}

.eaw-compare-diff-cells {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.eaw-compare-diff-cell {
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

:deep(.eaw-diff-highlight) {
  background: #ca8a04;
  color: #1e293b;
  padding: 0 2px;
  border-radius: 2px;
}

.eaw-compare-inline {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  min-height: 0;
}

.eaw-compare-inline-panel {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.eaw-compare-inline-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  font-size: 13px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--eaw-border);
}

.eaw-compare-section {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.eaw-compare-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
}

.eaw-compare-content {
  font-size: 12px;
  line-height: 1.5;
  padding: 8px 10px;
  background: var(--eaw-card-solid);
  border-radius: 6px;
  border: 1px solid var(--eaw-border);
  max-height: 160px;
  overflow-y: auto;
  color: var(--eaw-text);
}

.eaw-compare-content.eaw-compare-think {
  max-height: 180px;
  background: rgba(56, 189, 248, 0.12);
  border-color: var(--eaw-accent);
}

.eaw-compare-pre {
  margin: 0;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
}

.eaw-compare-bar {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 16px;
  padding: 10px 12px;
  background: var(--eaw-accent-light);
  border: 1px solid rgba(56, 189, 248, 0.3);
  border-radius: var(--eaw-radius);
  margin-top: 8px;
}

.eaw-compare-hint {
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-compare-bar .el-button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.eaw-compare-slide-enter-active,
.eaw-compare-slide-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.eaw-compare-slide-enter-from,
.eaw-compare-slide-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

/* ---------- Prompt 弹窗 ---------- */
.eaw-prompt-dialog :deep(.el-dialog__body) {
  padding: 16px 20px;
}

.eaw-prompt-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.eaw-prompt-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.eaw-prompt-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.eaw-prompt-params {
  background: var(--eaw-bg);
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid var(--eaw-border);
  font-size: 13px;
}

.eaw-prompt-row {
  display: flex;
  gap: 8px;
  margin-bottom: 4px;
}

.eaw-prompt-key {
  color: #475569;
  min-width: 90px;
}

.eaw-prompt-sep {
  color: var(--eaw-muted);
}

.eaw-prompt-value {
  color: var(--eaw-text);
  word-break: break-all;
}

.eaw-prompt-empty {
  color: var(--eaw-muted);
}

/* ---------- 对比弹窗 ---------- */
.eaw-compare-dialog :deep(.el-dialog__body) {
  max-height: 72vh;
  overflow: auto;
  padding: 20px;
  background: var(--eaw-bg);
}

.eaw-compare-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  min-height: 240px;
}

.eaw-compare-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius);
  box-shadow: var(--eaw-shadow);
}

.eaw-compare-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--eaw-border);
  font-weight: 600;
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-compare-title {
  letter-spacing: 0.02em;
}

.eaw-compare-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.eaw-compare-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--eaw-muted);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.eaw-compare-content {
  font-size: 13px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 140px;
  overflow-y: auto;
  padding: 10px 12px;
  background: var(--eaw-card-solid);
  border-radius: 8px;
  border: 1px solid var(--eaw-border);
}

.eaw-compare-content.eaw-compare-think {
  max-height: 180px;
  background: rgba(56, 189, 248, 0.12);
  border-color: var(--eaw-accent);
}

.eaw-compare-think :deep(p) { margin: 4px 0; }
.eaw-compare-think :deep(pre) { padding: 6px; background: rgba(56, 189, 248, 0.2); border-radius: 4px; }

/* ---------- 运行详情弹窗 ---------- */
.eaw-detail-dialog :deep(.el-dialog__body) {
  max-height: 76vh;
  overflow-y: auto;
  padding: 24px;
  background: var(--eaw-bg);
}

.eaw-detail-body {
  max-height: 70vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.eaw-detail-section {
  padding: 18px 20px;
  background: var(--eaw-card);
  border: 1px solid var(--eaw-border);
  border-radius: var(--eaw-radius);
  box-shadow: var(--eaw-shadow);
}

.eaw-detail-section-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.eaw-detail-section-icon {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #fff;
  background: var(--eaw-muted);
  border-radius: 6px;
  letter-spacing: 0.02em;
}

.eaw-detail-section-icon--input { background: #64748b; }
.eaw-detail-section-icon--steps { background: #0ea5e9; }
.eaw-detail-section-icon--think { background: #8b5cf6; }
.eaw-detail-section-icon--output { background: #059669; }

.eaw-detail-head {
  font-size: 12px;
  font-weight: 700;
  color: var(--eaw-text);
  margin: 0;
  letter-spacing: 0.03em;
}

.eaw-detail-inputs {
  font-size: 13px;
  background: var(--eaw-card-solid);
  padding: 14px 16px;
  border-radius: var(--eaw-radius-sm);
  border: 1px solid var(--eaw-border);
}

.eaw-detail-var {
  margin-bottom: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
}

.eaw-detail-var:last-child {
  margin-bottom: 0;
}

.eaw-detail-var--block {
  flex-direction: column;
  align-items: stretch;
}

.eaw-detail-var-key {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--eaw-muted);
  font-family: ui-monospace, 'SF Mono', Menlo, monospace;
}

.eaw-detail-var-val {
  color: var(--eaw-text);
  word-break: break-word;
  font-size: 13px;
}

.eaw-detail-var-block {
  display: block;
  margin-top: 6px;
  white-space: pre-wrap;
  padding: 10px 12px;
  background: rgba(0, 0, 0, 0.2);
  border-radius: 6px;
  border: 1px solid var(--eaw-border);
  font-size: 12px;
  line-height: 1.5;
}

.eaw-detail-empty {
  color: var(--eaw-muted);
  font-size: 13px;
}

.eaw-detail-meta {
  margin: 0;
  font-size: 13px;
  color: var(--eaw-text);
}

.eaw-detail-meta + .eaw-detail-meta {
  margin-top: 6px;
}

.eaw-detail-timeline {
  position: relative;
  padding-left: 4px;
}

.eaw-detail-step {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  font-size: 13px;
  padding-bottom: 10px;
}

.eaw-detail-step:last-child {
  padding-bottom: 0;
}

.eaw-detail-step-dot {
  width: 10px;
  height: 10px;
  flex-shrink: 0;
  margin-top: 5px;
  border-radius: 50%;
  background: var(--eaw-accent);
  box-shadow: 0 0 0 3px rgba(3, 105, 161, 0.2);
  position: relative;
}

.eaw-detail-step-dot::after {
  content: '';
  position: absolute;
  left: 4px;
  top: 14px;
  width: 2px;
  height: calc(100% + 10px);
  background: var(--eaw-border);
}

.eaw-detail-step-dot.last::after {
  display: none;
}

.eaw-detail-step-content {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.eaw-detail-step-marker {
  color: var(--eaw-muted);
  min-width: 72px;
  font-size: 12px;
}

.eaw-detail-step-title {
  flex: 1;
  color: var(--eaw-text);
}

.eaw-detail-think {
  font-size: 13px;
  line-height: 1.6;
  padding: 16px 18px;
  background: rgba(56, 189, 248, 0.12);
  border-radius: var(--eaw-radius-sm);
  border-left: 4px solid var(--eaw-accent);
}

.eaw-detail-think :deep(p) { margin: 6px 0; }
.eaw-detail-think :deep(pre) { padding: 10px; background: rgba(56, 189, 248, 0.2); border-radius: 6px; }

.eaw-detail-output {
  font-size: 13px;
  line-height: 1.55;
  padding: 4px 0;
}

.eaw-detail-output :deep(p) { margin: 6px 0; }
.eaw-detail-output :deep(pre) { padding: 10px 14px; background: rgba(0, 0, 0, 0.2); border-radius: 6px; overflow-x: auto; }

.eaw-detail-error {
  margin: 8px 0 0;
  padding: 10px 12px;
  background: rgba(239, 68, 68, 0.08);
  border-radius: 6px;
  color: var(--el-color-danger);
  font-size: 13px;
}

.eaw-detail-pre {
  margin: 0;
  padding: 14px 16px;
  background: rgba(0, 0, 0, 0.2);
  border-radius: var(--eaw-radius-sm);
  font-size: 12px;
  line-height: 1.5;
  max-height: 300px;
  overflow: auto;
  border: 1px solid var(--eaw-border);
  font-family: ui-monospace, 'SF Mono', Menlo, Monaco, Consolas, monospace;
  color: var(--eaw-text);
}

.eaw-detail-empty-state {
  padding: 48px 24px;
  text-align: center;
}

.eaw-detail-empty-state-text {
  margin: 0;
  font-size: 14px;
  color: var(--eaw-muted);
}
</style>
