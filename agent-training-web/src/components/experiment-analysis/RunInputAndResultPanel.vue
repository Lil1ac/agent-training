<template>
  <div class="run-input-result-panel" @keydown="runShortcut">
    <!-- 字段标题与值分行，保持键名完整，也给长文本和枚举留足宽度。 -->
    <div class="panel-input-box">
      <div class="input-box-header">
        <h4 class="input-box-title">实验输入</h4>
        <small v-if="practice">Ctrl + Enter 试运行</small>
        <el-button v-if="editableParams" link type="primary" size="small" @click="$emit('addParam')">
          <el-icon><Plus /></el-icon> 添加参数
        </el-button>
      </div>
      <div class="input-inner">
        <div class="params-container">
          <div v-for="(param, index) in inputList" :key="index" class="param-row">
            <div class="param-heading">
              <el-input v-if="editableParams" v-model="param.key" placeholder="参数名" :aria-label="`参数名 ${index + 1}`" class="param-key" />
              <span v-else>{{ param.label || param.key }}</span>
              <code v-if="!editableParams && param.label && param.label !== param.key">{{ param.key }}</code>
              <span v-if="param.required" class="param-required">必填</span>
              <ImportDocumentText v-if="param.controlType==='paragraph'" :limit="param.maxLength" :disabled="!!runLoading" @apply="param.value=$event" />
              <el-button v-if="editableParams && !param.fixedKey" type="danger" link class="param-remove"
                :aria-label="`删除参数 ${param.key || index + 1}`" @click="$emit('removeParam', index)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <el-select v-if="param.controlType === 'select'" v-model="param.value" :aria-label="param.label || param.key" placeholder="请选择" class="param-value" clearable>
              <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
            </el-select>
            <el-input-number
              v-else-if="param.controlType === 'number'"
              v-model="param.value"
              :aria-label="param.label || param.key"
              class="param-value"
              controls-position="right"
            />
            <el-switch v-else-if="param.controlType === 'checkbox'" v-model="param.value" :aria-label="param.label || param.key" class="param-value-switch" />
            <el-input
              v-else-if="param.controlType === 'paragraph'"
              v-model="param.value"
              type="textarea"
              :rows="2"
              :aria-label="param.label || param.key"
              placeholder="请输入内容"
              class="param-value"
              clearable
            />
            <el-input v-else v-model="param.value" :aria-label="param.label || param.key" placeholder="请输入内容" class="param-value" clearable />
          </div>
          <div v-if="inputList.length === 0 && !hasFileUpload" class="empty-params">{{ editableParams ? '暂无参数，请点击添加' : '无需参数' }}</div>
        </div>
        <div v-if="hasFileUpload" class="file-upload-section">
          <div class="file-upload-header">
            <el-icon class="file-upload-icon"><Upload /></el-icon>
            <span class="file-upload-label">文件上传</span>
          </div>
          <WorkflowFileUpload
            :uploaded-file-name="uploadedFileName"
            :loading="fileUploadLoading"
            @upload="$emit('file-upload', $event)"
            @clear="$emit('file-clear')"
          />
        </div>
      </div>
    </div>

    <div class="panel-actions">
      <el-button type="primary" :icon="VideoPlay" :disabled="!canRun" :loading="runLoading" @click="$emit('run')">运行</el-button>
      <el-tooltip v-if="allowReplay" :content="replayHint" placement="top">
        <el-button :disabled="!canRun || runLoading" @click="$emit('replay')">增量试跑</el-button>
      </el-tooltip>
      <el-button v-if="showStop" type="warning" plain :icon="VideoPause" :disabled="!runLoading" :loading="stopLoading" @click="$emit('stop')">停止</el-button>
    </div>

    <div class="panel-section result-section" :class="{ 'result-just-finished': runJustFinished }">
      <h4 class="section-title">回答</h4>
      <p v-if="reusedCount != null && !runLoading" class="replay-summary" role="status">
        本次试跑复用 {{ reusedCount }} 个节点实例。<template v-if="requireFullRun">交卷前请点击「运行」。</template>
      </p>
      <div v-if="lastRunError" class="result-error">
        <el-alert type="error" :title="workflowErrorToChinese(lastRunError)" show-icon />
      </div>
      <div
        v-if="!lastRunError && (runLoading || outputFields.length || (lastRunResultText && (hasDisplayableResult || lastRunThinkParts.length > 0)))"
        class="result-content markdown-body"
      >
        <ResultWithThinkSection
          :result-html="lastRunResultHtml"
          :think-parts="lastRunThinkParts"
          :loading="!lastRunThinkText && runLoading"
          :loading-label="runQueued ? '排队中，等待开始…' : '运行中…'"
          think-hint="点击展开 · 理解模型推理逻辑"
        >
          <template v-if="outputFields.length" #output>
            <dl class="output-fields">
              <div v-for="field in outputFields" :key="field.name">
                <dt>{{ field.name }}</dt>
                <dd>{{ field.value }}</dd>
              </div>
            </dl>
          </template>
          <template #before-result>
            <div v-if="userInputSummary || retrievalContext" class="result-context-blocks">
              <div v-if="userInputSummary" class="result-context-block result-context-block--user">
                <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--user"></i> 本次运行输入</span>
                <div class="result-context-block__content">{{ userInputSummary }}</div>
              </div>
              <div v-if="retrievalContext" class="result-context-block result-context-block--knowledge">
                <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--knowledge"></i> 检索到的知识</span>
                <div class="result-context-block__content">{{ retrievalContext }}</div>
              </div>
            </div>
          </template>
        </ResultWithThinkSection>
      </div>
      <div v-else-if="!lastRunError" class="result-placeholder">{{ runHint || '运行后查看结果' }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { WorkflowOutputField } from '@/utils/workflowEvents'
import { Plus, Delete, Upload, VideoPause, VideoPlay } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import ResultWithThinkSection from './ResultWithThinkSection.vue'
import ImportDocumentText from '@/components/workflow/ImportDocumentText.vue'
import WorkflowFileUpload from './WorkflowFileUpload.vue'
import { extractThinkBlock, extractAllThinkBlocks, getDisplayableResultText } from '@/utils/traceOutput'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

interface InputParam {
  key: string
  value: any
  fixedKey?: boolean
  maxLength?: number
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox'
  options?: string[]
}

const props = withDefaults(
  defineProps<{
    inputList: InputParam[]
    lastRunResultText: string
    outputFields?: WorkflowOutputField[]
    practice?: boolean
    runLoading: boolean
    /** 入队不等于引擎开始执行，等待期间显示独立文案。 */
    runQueued?: boolean
    allowReplay?: boolean
    reusedCount?: number
    requireFullRun?: boolean
    stopLoading?: boolean
    canRun?: boolean
    runHint?: string
    /** 自由模式：可编辑 Key、添加/删除参数 */
    editableParams?: boolean
    /** 是否显示停止（标准模式 true，自由模式可精简） */
    showStop?: boolean
    hasFileUpload?: boolean
    uploadedFileName?: string
    /** 文件上传中状态，用于公共文件上传组件 */
    fileUploadLoading?: boolean
    runJustFinished?: boolean
    userInputSummary?: string
    retrievalContext?: string
    /** 本次运行失败时的错误信息（工作流 status 为 failed 时由上层设置） */
    lastRunError?: string
  }>(),
  {
    inputList: () => [],
    lastRunResultText: '',
    outputFields: () => [],
    runLoading: false,
    runQueued: false,
    stopLoading: false,
    canRun: true,
    editableParams: false,
    showStop: true,
    hasFileUpload: false,
    uploadedFileName: '',
    fileUploadLoading: false,
    runJustFinished: false,
    userInputSummary: '',
    retrievalContext: '',
    lastRunError: ''
  }
)

const emit = defineEmits<{
  (e: 'run'): void
  (e: 'replay'): void
  (e: 'stop'): void
  (e: 'addParam'): void
  (e: 'removeParam', index: number): void
  (e: 'file-upload', file: File): void
  (e: 'file-clear'): void
}>()

// 仅当焦点在本题试运行区时响应，避免在提示词、笔记或确认框里误触发模型调用。
function runShortcut(event: KeyboardEvent) {
  if (!props.practice || !props.canRun || props.runLoading || event.isComposing || event.defaultPrevented ||
      event.repeat || event.key !== 'Enter' || !(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return
  event.preventDefault()
  emit('run')
}

const replayHint = computed(() => '复用上次成功运行中未变更的结果，包括模型回答。' +
  (props.requireFullRun ? '交卷前须完整运行。' : ''))
const displayableResultText = computed(() => getDisplayableResultText(props.lastRunResultText))

const lastRunResultHtml = computed(() => {
  const text = displayableResultText.value
  return text ? renderMarkdown(text) : ''
})

/** 是否有可展示的结果（有正文才显示结果区，否则显示占位，避免显示 raw JSON） */
const hasDisplayableResult = computed(() => displayableResultText.value.length > 0)

const lastRunThinkText = computed(() => extractThinkBlock(props.lastRunResultText))

/** 仅在明确存在 <think> 块时展示思考链，避免把正文重复渲染为思考链 */
const lastRunThinkParts = computed(() => {
  const blocks = extractAllThinkBlocks(props.lastRunResultText)
  return blocks.length > 0 ? blocks.map((t) => renderMarkdown(t)) : []
})
</script>

<style scoped>
.run-input-result-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  padding: 0;
  overflow-x: hidden;
  max-width: 100%;
  box-sizing: border-box;
}

.panel-input-box {
  flex-shrink: 0;
  background: var(--student-surface);
  border: 1px solid var(--student-border);
  border-radius: 12px;
  padding: 14px;
}

.input-box-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.input-box-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--student-text);
  margin: 0;
}

.input-inner, .params-container, .param-row {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}
.params-container {
  max-height: clamp(150px, 28vh, 320px);
  overflow-y: auto;
  padding: 3px;
  margin: -3px;
}
.param-row { gap: 6px; }
.param-heading {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--portal-secondary);
  overflow-wrap: anywhere;
}
.param-heading code { color: var(--student-muted); font-size: 12px; }
.param-key { min-width: 90px; flex: 1; }
.param-value { width: 100%; }
.param-value-switch { align-self: flex-start; }
.param-required { margin-left: auto; color: var(--status-fail-color); font-size: 12px; }
.param-remove { flex: none; }

.empty-params {
  color: var(--student-muted);
  font-size: 12px;
  padding: 6px 0;
}

.input-label {
  font-size: 11px;
  font-weight: 500;
  color: var(--student-muted);
  margin-bottom: 4px;
  display: block;
}

.file-upload-section {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--student-border);
  background: var(--panel-bg);
  border-radius: 6px;
  padding: 12px 14px;
}

.file-upload-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.file-upload-icon {
  font-size: 16px;
  color: var(--student-accent);
}

.file-upload-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--student-text);
  letter-spacing: 0.02em;
}

.replay-summary {
  color: var(--text-color-secondary);
  font-size: 12px;
  margin: 0 0 8px;
}

.panel-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.panel-actions .el-button { margin: 0; min-height: 34px; }
.panel-actions .el-button--primary { flex: 1; }
.panel-actions .el-button--warning.is-disabled {
  color: var(--portal-subtle);
  border-color: var(--student-border);
  background: var(--student-shell-bg);
}
.result-section {
  flex: 1;
  min-height: 120px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--student-surface);
  border: 1px solid var(--student-border);
  border-radius: 12px;
  padding: 14px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.result-section.result-just-finished {
  animation: result-fly-in 0.5s ease-out;
}

@keyframes result-fly-in {
  0% {
    border-color: var(--student-accent);
    box-shadow: 0 0 0 2px var(--portal-focus);
  }
  100% {
    border-color: var(--student-border);
    box-shadow: none;
  }
}

.result-section .section-title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 650;
  color: var(--student-text);
  padding-bottom: 10px;
  border-bottom: 1px solid var(--portal-line);
}

.result-content {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  font-size: 14.5px;
  line-height: 1.72;
  max-width: 100%;
  word-break: break-word;
  overflow-wrap: break-word;
}

.result-content :deep(.markdown-body) {
  line-height: 1.72;
}

.result-content :deep(.markdown-body p),
.result-content :deep(.markdown-body li) {
  line-height: 1.72;
  margin-bottom: 0.6em;
}

.result-content :deep(.markdown-body *),
.result-content :deep(.result-with-think__body *) {
  max-width: 100%;
  box-sizing: border-box;
}

.result-content :deep(img) {
  display: block;
  max-width: 100% !important;
  height: auto !important;
  object-fit: contain;
}

.result-content :deep(table) {
  display: block;
  width: 100%;
  max-width: 100%;
  overflow-x: auto;
}

.result-content :deep(pre) {
  max-width: 100%;
  overflow-x: auto;
}

.think-placeholder {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-color-secondary);
  font-size: 12px;
  margin-bottom: 12px;
}

.result-context-blocks {
  margin-bottom: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.result-context-block {
  padding: 10px 12px;
  border-radius: 6px;
  border-left: 3px solid transparent;
}

.result-context-block--user {
  background: var(--student-accent-soft);
  border-left-color: var(--student-accent);
}

.result-context-block--knowledge {
  background: var(--panel-bg);
  border-left-color: var(--student-muted);
}

.result-context-block__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 10px;
  font-weight: 600;
  color: var(--student-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 6px;
}

.result-context-block__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

.result-context-block__dot--user {
  background: var(--student-accent);
}

.result-context-block__dot--knowledge {
  background: var(--student-muted);
}

.result-context-block__content {
  font-size: 13px;
  line-height: 1.5;
  color: var(--student-text);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

/* 逻辑演进：思考过程独立区块，置于回答上方 */
.logic-evolution-section {
  margin-bottom: 16px;
  max-width: 100%;
  overflow: hidden;
}

.think-collapse {
  border: none;
  max-width: 100%;
  overflow: hidden;
}

.think-collapse--evolution :deep(.el-collapse-item__header) {
  background: var(--student-accent-soft);
  border: 1px solid var(--student-border);
  border-radius: 6px;
  padding: 10px 14px;
  font-size: 13px;
  height: auto;
  line-height: 1.4;
}

.think-collapse--evolution :deep(.el-collapse-item__wrap) {
  border: 1px solid var(--student-border);
  border-top: none;
  border-radius: 0 0 6px 6px;
  background: var(--panel-bg);
}

.think-collapse--evolution :deep(.el-collapse-item__content) {
  padding: 14px 16px;
  overflow: hidden;
  max-width: 100%;
}

.think-collapse--evolution :deep(.el-collapse-item__header) {
  overflow: hidden;
}

.think-content :deep(pre) {
  overflow-x: auto;
  max-width: 100%;
}

.think-content :deep(code) {
  word-break: break-all;
}

.think-evolution-title {
  font-weight: 600;
  color: var(--student-accent);
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.think-evolution-icon {
  font-size: 16px;
}

.think-collapse-hint {
  margin-left: 10px;
  font-size: 11px;
  color: var(--student-muted);
  font-weight: 400;
}

.think-evolution-legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 20px;
  margin-bottom: 12px;
  padding: 8px 12px;
  background: var(--student-surface);
  border-radius: 6px;
  border: 1px solid var(--student-border);
  font-size: 11px;
  color: var(--student-muted);
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-item i {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.legend-item--user i {
  background: var(--student-accent);
}

.legend-item--knowledge i {
  background: var(--student-muted);
}

.legend-desc {
  width: 100%;
  margin-top: 2px;
  color: var(--text-color-secondary);
}

.think-content {
  font-size: 12px;
  line-height: 1.55;
  color: var(--text-color-secondary);
  overflow-x: hidden;
  word-break: break-word;
  overflow-wrap: break-word;
}

.think-content + .think-content {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--card-border);
}

.result-body-wrap {
  margin-top: 4px;
}

.result-body-label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.result-body {
  line-height: 1.72;
  overflow-x: hidden;
  word-break: break-word;
  overflow-wrap: break-word;
}

.result-body :deep(pre) {
  padding: 12px 14px;
  background: var(--panel-bg);
  border-radius: 4px;
  overflow-x: auto;
  font-size: 13px;
  border-left: 3px solid var(--student-accent);
  max-width: 100%;
  box-sizing: border-box;
}

.result-body :deep(code) {
  font-size: 13px;
  background: var(--panel-bg);
  padding: 2px 6px;
  border-radius: 4px;
}

.output-fields {
  margin: 0;
  overflow-wrap: anywhere;
}
.output-fields > div + div {
  border-top: 1px solid var(--card-border);
  margin-top: 10px;
  padding-top: 10px;
}
.output-fields dt {
  color: var(--text-color-secondary);
  font-size: 12px;
  font-weight: 600;
}
.output-fields dd {
  margin: 3px 0 0;
  line-height: 1.6;
  white-space: pre-wrap;
}

.result-error {
  margin-bottom: 12px;
}

.result-error :deep(.el-alert__title) {
  white-space: pre-wrap;
  word-break: break-word;
}

.result-placeholder {
  color: var(--student-muted);
  font-size: 13px;
  padding: 12px 0;
}
</style>
