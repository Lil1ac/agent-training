<template>
  <div class="run-input-result-panel">
    <!-- 沉浸式输入盒：背景加深，与回答区拉开层次 -->
    <div class="panel-input-box">
      <div class="input-box-header">
        <h4 class="input-box-title">实验输入</h4>
        <el-button v-if="editableParams" link type="primary" size="small" @click="$emit('addParam')">
          <el-icon><Plus /></el-icon> 添加参数
        </el-button>
      </div>
      <div class="input-inner">
        <div class="params-container">
          <div v-for="(param, index) in inputList" :key="index" class="param-row">
            <el-input v-model="param.key" placeholder="Key" class="param-key" :disabled="!editableParams" />
            <span class="separator">:</span>
            <el-select v-if="param.controlType === 'select'" v-model="param.value" placeholder="请选择" class="param-value" clearable>
              <el-option v-for="opt in (param.options || [])" :key="opt" :label="opt" :value="opt" />
            </el-select>
            <el-input-number
              v-else-if="param.controlType === 'number'"
              v-model="param.value"
              class="param-value"
              controls-position="right"
            />
            <el-switch v-else-if="param.controlType === 'checkbox'" v-model="param.value" class="param-value-switch" />
            <el-input
              v-else-if="param.controlType === 'paragraph' || param.controlType === 'json_object'"
              v-model="param.value"
              type="textarea"
              :rows="2"
              placeholder="Value"
              class="param-value"
              clearable
            />
            <el-input v-else v-model="param.value" placeholder="Value" class="param-value" clearable />
            <el-button v-if="editableParams && !param.fixedKey" type="danger" link class="param-remove" @click="$emit('removeParam', index)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <div v-if="inputList.length === 0" class="empty-params">{{ editableParams ? '暂无参数，请点击添加' : '无需参数' }}</div>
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
      <el-button type="primary" :disabled="!canRun" :loading="runLoading" @click="$emit('run')">运行</el-button>
      <el-button v-if="showStop" type="warning" :disabled="!runLoading" :loading="stopLoading" @click="$emit('stop')">停止</el-button>
    </div>

    <div class="panel-section result-section" :class="{ 'result-just-finished': runJustFinished }">
      <h4 class="section-title">回答</h4>
      <div v-if="lastRunError" class="result-error">
        <el-alert type="error" :title="workflowErrorToChinese(lastRunError)" show-icon />
      </div>
      <div
        v-if="!lastRunError && (runLoading || (lastRunResultText && (hasDisplayableResult || lastRunThinkParts.length > 0)))"
        class="result-content markdown-body"
      >
        <ResultWithThinkSection
          :result-html="lastRunResultHtml"
          :think-parts="lastRunThinkParts"
          :loading="!lastRunThinkText && runLoading"
          think-hint="点击展开 · 理解模型推理逻辑"
        >
          <template #before-result>
            <div v-if="displayUserInput || retrievalContext" class="result-context-blocks">
              <div v-if="displayUserInput" class="result-context-block result-context-block--user">
                <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--user"></i> 用户输入</span>
                <div class="result-context-block__content">{{ displayUserInput }}</div>
              </div>
              <div v-if="retrievalContext" class="result-context-block result-context-block--knowledge">
                <span class="result-context-block__label"><i class="result-context-block__dot result-context-block__dot--knowledge"></i> 检索到的知识</span>
                <div class="result-context-block__content">{{ retrievalContext }}</div>
              </div>
              <p class="result-context-legend-desc">思考过程中模型会综合上述两类信息进行推理。</p>
            </div>
          </template>
        </ResultWithThinkSection>
      </div>
      <div v-else-if="!lastRunError" class="result-placeholder">执行完成后将在此展示结果</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete, Upload } from '@element-plus/icons-vue'
import { renderMarkdown } from '@/utils/markdown'
import ResultWithThinkSection from './ResultWithThinkSection.vue'
import WorkflowFileUpload from './WorkflowFileUpload.vue'
import { extractThinkBlock, extractAllThinkBlocks, getDisplayableResultText } from '@/utils/traceOutput'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

export interface InputParam {
  key: string
  value: any
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'json_object'
  options?: string[]
}

const props = withDefaults(
  defineProps<{
    inputList: InputParam[]
    lastRunResultText: string
    runLoading: boolean
    stopLoading?: boolean
    canRun?: boolean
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
    runLoading: false,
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

defineEmits<{
  (e: 'run'): void
  (e: 'stop'): void
  (e: 'addParam'): void
  (e: 'removeParam', index: number): void
  (e: 'file-upload', file: File): void
  (e: 'file-clear'): void
}>()

const displayableResultText = computed(() => getDisplayableResultText(props.lastRunResultText))

const lastRunResultHtml = computed(() => {
  const text = displayableResultText.value
  return text ? renderMarkdown(text) : ''
})

/** 是否有可展示的结果（有正文才显示结果区，否则显示占位，避免显示 raw JSON） */
const hasDisplayableResult = computed(() => displayableResultText.value.length > 0)

/** 用户输入展示：优先用 prop，否则从 inputList 取 query/expression 等主输入 */
const displayUserInput = computed(() => {
  if (props.userInputSummary && props.userInputSummary.trim()) return props.userInputSummary.trim()
  const list = props.inputList
  const queryKeys = ['query', 'expression', 'message', 'input', 'user_message', 'text']
  for (const key of queryKeys) {
    const p = list.find((x) => (x.key || '').toLowerCase() === key.toLowerCase())
    const value = stringifyInputValue(p?.value)
    if (value.trim()) return value.trim()
  }
  const firstValue = stringifyInputValue(list[0]?.value)
  return firstValue.trim() ? firstValue.trim() : ''
})

function stringifyInputValue(value: unknown): string {
  if (value == null) return ''
  if (typeof value === 'string') return value
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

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
  gap: 16px;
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
  border-radius: 8px;
  padding: 14px 16px;
}

.input-box-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.input-box-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--student-muted);
  margin: 0;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.param-remove {
  flex-shrink: 0;
}

.input-inner {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.params-container {
  max-height: 180px;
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
  width: 100px;
}

.param-value {
  flex: 1;
}

.param-value-switch {
  flex: 1;
  justify-content: flex-start;
}

.separator {
  color: var(--student-muted);
  font-weight: 500;
}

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

.panel-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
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
  border-radius: 8px;
  padding: 16px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.result-section.result-just-finished {
  animation: result-fly-in 0.5s ease-out;
}

@keyframes result-fly-in {
  0% {
    border-color: var(--student-accent);
    box-shadow: 0 0 0 2px rgba(12, 92, 84, 0.15);
  }
  100% {
    border-color: var(--student-border);
    box-shadow: none;
  }
}

.result-section .section-title {
  margin: 0 0 12px;
  font-size: 11px;
  font-weight: 600;
  color: var(--student-text);
  padding-bottom: 8px;
  border-bottom: 1px solid var(--student-border);
  letter-spacing: 0.04em;
  text-transform: uppercase;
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

.result-context-legend-desc {
  font-size: 11px;
  color: var(--student-muted);
  margin: 4px 0 0;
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
