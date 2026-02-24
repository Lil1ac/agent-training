<template>
  <div class="experiment-analysis-panel">
    <div class="panel-left">
      <div class="left-block input-block">
        <h4 class="block-title">
          <span class="block-title-icon">◇</span>
          实验输入（变量）
        </h4>
        <div class="input-inner">
          <div class="params-container">
            <div v-for="(param, index) in inputList" :key="index" class="param-row">
              <el-input v-model="param.key" placeholder="Key" class="param-key" disabled />
              <span class="separator">:</span>
              <el-select v-if="param.controlType === 'select'" v-model="param.value" placeholder="请选择" class="param-value">
                <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
              </el-select>
              <el-input v-else v-model="param.value" placeholder="Value" class="param-value" />
            </div>
            <div v-if="inputList.length === 0" class="empty-params">无需参数</div>
          </div>
          <div v-if="hasFileUpload" class="file-upload-section">
            <span class="input-label">文件上传</span>
            <slot name="file-upload" />
          </div>
        </div>
      </div>
      <div class="left-block log-block">
        <h4 class="block-title">
          <span class="block-title-icon">◇</span>
          执行日志
        </h4>
        <div v-if="stepProgressSteps.length > 0" class="step-progress-bar">
          <template v-for="(step, idx) in stepProgressSteps" :key="idx">
            <div class="step-node" :class="{ active: step.active, done: step.done }">
              <span class="step-node-label">{{ step.label }}</span>
            </div>
            <div v-if="idx < stepProgressSteps.length - 1" class="step-arrow">→</div>
          </template>
        </div>
        <div class="console-box" ref="consoleRef">
          <div v-for="(log, index) in logs" :key="index" class="log-line">
            <span class="log-time">[{{ log.time }}]</span>
            <span :class="['log-text', log.type]">{{ log.message }}</span>
          </div>
          <div v-if="logs.length === 0" class="log-empty">等待执行...</div>
        </div>
      </div>
    </div>
    <div class="panel-right">
      <div class="right-block result-block">
        <div class="block-header">
          <h4 class="block-title">
            <span class="block-title-icon">◇</span>
            结果展示
          </h4>
          <el-button link type="primary" size="small" class="prompt-btn" @click="$emit('show-prompt')">查看本次运行 Prompt</el-button>
        </div>
        <div v-if="lastRunResultText" class="result-content markdown-body">
          <div v-if="!lastRunThinkText && runLoading" class="think-embed think-placeholder">
            <el-icon class="is-loading"><Loading /></el-icon>
            <span>思考中...</span>
          </div>
          <div v-else-if="lastRunThinkText" class="think-embed think-content-wrap">
            <div class="think-embed-label">模型推理</div>
            <div class="think-content markdown-body" v-html="lastRunThinkHtml"></div>
          </div>
          <div class="result-body" v-html="lastRunResultHtml"></div>
        </div>
        <div v-else class="result-placeholder">执行完成后将在此展示结果</div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { Loading } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import { stripThinkFromText, extractThinkBlock } from '@/utils/traceOutput'

export interface InputParam {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select'
  options?: string[]
}

export interface Log {
  time: string
  message: string
  type: 'info' | 'success' | 'error' | 'warning'
  isStream?: boolean
}

export interface StepProgressStep {
  label: string
  active: boolean
  done: boolean
}

const props = withDefaults(
  defineProps<{
    inputList: InputParam[]
    logs: Log[]
    lastRunResultText: string
    runLoading: boolean
    stepProgressSteps: StepProgressStep[]
    hasFileUpload?: boolean
    uploadedFileName?: string
  }>(),
  { hasFileUpload: false, uploadedFileName: '' }
)

defineEmits<{ (e: 'show-prompt'): void }>()

const consoleRef = ref<HTMLElement | null>(null)

const lastRunResultHtml = computed(() => {
  const text = stripThinkFromText(props.lastRunResultText)
  return text ? renderMarkdown(text) : ''
})

const lastRunThinkText = computed(() => extractThinkBlock(props.lastRunResultText))

const lastRunThinkHtml = computed(() => {
  if (!lastRunThinkText.value) return ''
  return renderMarkdown(lastRunThinkText.value)
})

watch(
  () => props.logs,
  () => {
    nextTick(() => {
      if (consoleRef.value) {
        consoleRef.value.scrollTop = consoleRef.value.scrollHeight
      }
    })
  },
  { deep: true }
)
</script>

<style scoped>
.experiment-analysis-panel {
  --eap-bg: #fafbfc;
  --eap-card: #ffffff;
  --eap-border: #e5e9f0;
  --eap-muted: #64748b;
  --eap-text: #1e293b;
  --eap-accent: #0ea5e9;
  --eap-accent-soft: #e0f2fe;
  --eap-console-bg: #0f172a;
  --eap-console-fg: #e2e8f0;
  --eap-radius: 10px;
  --eap-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  display: grid;
  grid-template-columns: 40% 1fr;
  gap: 14px;
  min-height: 0;
  height: 55vh;
  background: var(--eap-bg);
  padding: 2px;
}

.panel-left,
.panel-right {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 0;
}

.left-block {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--eap-card);
  border: 1px solid var(--eap-border);
  border-radius: var(--eap-radius);
  box-shadow: var(--eap-shadow);
  padding: 12px 14px;
}

.left-block.input-block {
  flex-shrink: 0;
}

.left-block.log-block {
  flex: 1;
  min-height: 200px;
}

.block-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--eap-text);
  margin: 0 0 10px;
  letter-spacing: 0.02em;
  display: flex;
  align-items: center;
  gap: 6px;
}

.block-title-icon {
  color: var(--eap-accent);
  font-size: 10px;
  opacity: 0.9;
}

.input-inner {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.params-container {
  max-height: 160px;
  overflow-y: auto;
}

.param-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.param-row:last-child {
  margin-bottom: 0;
}

.param-key {
  width: 118px;
}

.param-value {
  flex: 1;
}

.separator {
  color: var(--eap-muted);
  font-weight: 500;
}

.empty-params {
  color: var(--eap-muted);
  font-size: 12px;
  padding: 6px 0;
}

.input-label {
  font-size: 11px;
  font-weight: 500;
  color: var(--eap-muted);
  margin-bottom: 4px;
  display: block;
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.file-upload-section {
  padding-top: 10px;
  margin-top: 4px;
  border-top: 1px solid var(--eap-border);
}

.uploaded-name {
  font-size: 12px;
  color: var(--eap-muted);
}

.step-progress-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 10px;
}

.step-node {
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 500;
  background: #f1f5f9;
  color: var(--eap-muted);
}

.step-node.active {
  background: var(--eap-accent-soft);
  color: var(--eap-accent);
}

.step-node.done {
  background: #dcfce7;
  color: #15803d;
}

.step-arrow {
  color: var(--eap-muted);
  font-size: 11px;
  opacity: 0.7;
}

.console-box {
  height: 320px;
  flex-shrink: 0;
  overflow-y: auto;
  background: var(--eap-console-bg);
  color: var(--eap-console-fg);
  padding: 12px;
  border-radius: 8px;
  font-family: ui-monospace, 'SF Mono', Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.45;
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.log-line {
  display: flex;
  gap: 8px;
  margin-bottom: 4px;
}

.log-time {
  color: #94a3b8;
  flex-shrink: 0;
  font-size: 11px;
}

.log-text.info { color: #e2e8f0; }
.log-text.success { color: #4ade80; }
.log-text.error { color: #f87171; }
.log-text.warning { color: #fbbf24; }

.log-empty {
  color: #64748b;
  font-size: 12px;
}

.panel-right {
  min-height: 0;
}

.right-block {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--eap-card);
  border: 1px solid var(--eap-border);
  border-radius: var(--eap-radius);
  box-shadow: var(--eap-shadow);
  padding: 12px 14px;
}

.result-block {
  flex: 1;
  min-height: 0;
}

.block-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  flex-wrap: wrap;
  gap: 8px;
}

.block-header .block-title {
  margin: 0;
}

.prompt-btn {
  font-size: 12px;
}

.result-content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
  background: #fefefe;
  border: 1px solid var(--eap-border);
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.55;
  color: var(--eap-text);
}

.result-content :deep(p) { margin: 6px 0; }
.result-content :deep(pre) { padding: 10px; background: #f1f5f9; border-radius: 6px; overflow-x: auto; font-size: 12px; }
.result-content :deep(code) { font-size: 12px; }

.think-embed {
  margin-bottom: 12px;
  border-radius: 8px;
}

.think-embed-label {
  font-size: 10px;
  font-weight: 600;
  color: #0284c7;
  text-transform: uppercase;
  letter-spacing: 0.06em;
  margin-bottom: 6px;
}

.think-embed.think-placeholder {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  font-size: 12px;
  color: var(--eap-muted);
  background: var(--eap-accent-soft);
  border: 1px solid #7dd3fc;
}

.think-embed.think-content-wrap {
  padding: 12px;
  background: var(--eap-accent-soft);
  border: 1px solid #7dd3fc;
}

.think-embed .think-content {
  padding: 0;
  max-height: 280px;
  overflow-y: auto;
  background: transparent;
  border: none;
}

.result-body {
  padding-top: 6px;
}

.result-body:empty {
  display: none;
}

.result-placeholder {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
  text-align: center;
  color: var(--eap-muted);
  font-size: 12px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px dashed var(--eap-border);
}

.think-content :deep(p) { margin: 4px 0; }
.think-content :deep(pre) { padding: 6px; background: #bae6fd; border-radius: 4px; }
</style>
