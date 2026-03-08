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
      <el-button v-if="showDebug" type="warning" plain :disabled="!canRun" :loading="debugRunLoading" @click="$emit('debug-run')">调试</el-button>
      <el-button v-if="showStop" type="warning" :disabled="!runLoading" :loading="stopLoading" @click="$emit('stop')">停止</el-button>
      <el-button v-if="showViewResult && lastWorkflowRunId && !runLoading" plain @click="$emit('show-run-result', lastWorkflowRunId)">查看结果</el-button>
      <el-button v-if="showDebug" link type="primary" size="small" class="breakpoints-link" @click="$emit('open-breakpoints')">选择断点</el-button>
    </div>

    <div class="panel-section result-section" :class="{ 'result-just-finished': runJustFinished }">
      <h4 class="section-title">回答</h4>
      <div v-if="lastRunError" class="result-error">
        <el-alert type="error" :title="workflowErrorToChinese(lastRunError)" show-icon />
      </div>
      <div v-if="lastRunResultText && hasDisplayableResult" class="result-content markdown-body">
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
import { extractThinkBlock, extractAllThinkBlocks, getDisplayableResultText, stripThinkFromText, splitReasoningAndStructuredOutput } from '@/utils/traceOutput'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

export interface InputParam {
  key: string
  value: string
  fixedKey?: boolean
  label?: string
  required?: boolean
  controlType?: 'text-input' | 'paragraph' | 'select'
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
    /** 是否显示停止、查看结果（标准模式 true，自由模式可精简） */
    showStop?: boolean
    showViewResult?: boolean
    /** 标准演练：是否显示「选择断点」「调试」按钮 */
    showDebug?: boolean
    /** 标准演练调试运行中时由上层传入，用于调试按钮 loading */
    debugRunLoading?: boolean
    hasFileUpload?: boolean
    uploadedFileName?: string
    /** 文件上传中状态，用于公共文件上传组件 */
    fileUploadLoading?: boolean
    lastWorkflowRunId?: string | null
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
    showViewResult: true,
    showDebug: false,
    debugRunLoading: false,
    hasFileUpload: false,
    uploadedFileName: '',
    fileUploadLoading: false,
    lastWorkflowRunId: null,
    runJustFinished: false,
    userInputSummary: '',
    retrievalContext: '',
    lastRunError: ''
  }
)

defineEmits<{
  (e: 'run'): void
  (e: 'stop'): void
  (e: 'show-run-result', runId: string): void
  (e: 'open-breakpoints'): void
  (e: 'debug-run'): void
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
    if (p?.value?.trim()) return p.value.trim()
  }
  return list.length > 0 && list[0].value?.trim() ? list[0].value.trim() : ''
})

const lastRunThinkText = computed(() => extractThinkBlock(props.lastRunResultText))

/** 支持嵌套 think；无 <think> 时若有「推理正文 + 尾部 JSON」则推理作为思考链 */
const lastRunThinkParts = computed(() => {
  const blocks = extractAllThinkBlocks(props.lastRunResultText)
  if (blocks.length > 0) return blocks.map((t) => renderMarkdown(t))
  const stripped = stripThinkFromText(props.lastRunResultText).trim()
  if (!stripped) return []
  const { reasoning } = splitReasoningAndStructuredOutput(stripped)
  return reasoning ? [renderMarkdown(reasoning)] : []
})
</script>

<style scoped>
.run-input-result-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 0;
  padding: 12px;
  overflow-x: hidden;
  max-width: 100%;
  box-sizing: border-box;
}

/* 沉浸式输入盒：背景加深，与回答区拉开距离 */
.panel-input-box {
  flex-shrink: 0;
  background: linear-gradient(145deg, #e8ecf4 0%, #dde3ed 100%);
  border: 1px solid #c8d0df;
  border-radius: 12px;
  padding: 14px 16px;
  box-shadow: inset 0 1px 3px rgba(0, 0, 0, 0.05);
}

.input-box-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.input-box-title {
  font-size: 11px;
  font-weight: 700;
  color: #475569;
  margin: 0;
  letter-spacing: 0.05em;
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

.separator {
  color: #64748b;
  font-weight: 500;
}

.empty-params {
  color: #64748b;
  font-size: 12px;
  padding: 6px 0;
}

.input-label {
  font-size: 11px;
  font-weight: 500;
  color: #64748b;
  margin-bottom: 4px;
  display: block;
}

.file-upload-section {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid rgba(148, 163, 184, 0.4);
  background: rgba(255, 255, 255, 0.6);
  border-radius: 10px;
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
  color: var(--el-color-primary);
}

.file-upload-label {
  font-size: 12px;
  font-weight: 600;
  color: #475569;
  letter-spacing: 0.02em;
}

.panel-actions {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.breakpoints-link {
  margin-left: auto;
}

.result-section {
  flex: 1;
  min-height: 120px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--result-section-bg);
  border: 1px solid var(--result-section-border);
  border-radius: var(--result-section-radius);
  padding: 14px 16px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  transition: box-shadow 0.5s ease, border-color 0.5s ease;
}

.result-section.result-just-finished {
  animation: result-fly-in 0.6s ease-out;
}

@keyframes result-fly-in {
  0% {
    box-shadow: 0 0 0 4px rgba(16, 185, 129, 0.3);
    border-color: #6ee7b7;
    transform: translateY(4px);
  }
  50% {
    transform: translateY(-1px);
  }
  100% {
    box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
    border-color: var(--result-section-border);
    transform: translateY(0);
  }
}

.result-section .section-title {
  margin: 0 0 12px;
  font-size: var(--section-title-font-size);
  font-weight: 700;
  color: var(--section-title-color);
  padding-bottom: 8px;
  border-bottom: 2px solid var(--section-title-border);
  letter-spacing: -0.01em;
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

.think-placeholder {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #64748b;
  font-size: 12px;
  margin-bottom: 12px;
}

/* 用户输入 / 检索到的知识：与 legend 对应，有内容才展示 */
.result-context-blocks {
  margin-bottom: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.result-context-block {
  padding: 10px 12px;
  border-radius: 8px;
  border-left: 4px solid transparent;
}

.result-context-block--user {
  background: var(--context-user-bg);
  border-left-color: var(--context-user-border);
}

.result-context-block--knowledge {
  background: var(--context-knowledge-bg);
  border-left-color: var(--context-knowledge-border);
}

.result-context-block__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  font-weight: 700;
  color: #475569;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 6px;
}

.result-context-block__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.result-context-block__dot--user {
  background: var(--context-user-border);
}

.result-context-block__dot--knowledge {
  background: var(--context-knowledge-border);
}

.result-context-block__content {
  font-size: 13px;
  line-height: 1.5;
  color: #1e293b;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

.result-context-legend-desc {
  font-size: 11px;
  color: #64748b;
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
  background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%);
  border: 1px solid #ddd6fe;
  border-radius: 10px;
  padding: 10px 14px;
  font-size: 13px;
  height: auto;
  line-height: 1.4;
}

.think-collapse--evolution :deep(.el-collapse-item__wrap) {
  border: 1px solid #e9d5ff;
  border-top: none;
  border-radius: 0 0 10px 10px;
  background: #faf5ff;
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
  font-weight: 700;
  color: #5b21b6;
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
  color: #7c3aed;
  font-weight: 400;
}

.think-evolution-legend {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 20px;
  margin-bottom: 12px;
  padding: 8px 12px;
  background: #fff;
  border-radius: 8px;
  border: 1px solid #e9d5ff;
  font-size: 11px;
  color: #6b7280;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-item i {
  width: 10px;
  height: 10px;
  border-radius: 3px;
}

.legend-item--user i {
  background: #10b981;
}

.legend-item--knowledge i {
  background: #0ea5e9;
}

.legend-desc {
  width: 100%;
  margin-top: 2px;
  color: #9ca3af;
}

.think-content {
  font-size: 12px;
  line-height: 1.55;
  color: #475569;
  overflow-x: hidden;
  word-break: break-word;
  overflow-wrap: break-word;
}

.think-content + .think-content {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid #e2e8f0;
}

.result-body-wrap {
  margin-top: 4px;
}

.result-body-label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: #64748b;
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
  background: var(--markdown-code-bg);
  border-radius: var(--markdown-code-radius);
  overflow-x: auto;
  font-size: 13px;
  border-left: 3px solid var(--context-user-border);
  max-width: 100%;
  box-sizing: border-box;
}

.result-body :deep(code) {
  font-size: 13px;
  background: var(--markdown-code-bg);
  padding: 2px 6px;
  border-radius: var(--markdown-code-radius);
}

.result-error {
  margin-bottom: 12px;
}

.result-error :deep(.el-alert__title) {
  white-space: pre-wrap;
  word-break: break-word;
}

.result-placeholder {
  color: var(--result-placeholder-color);
  font-size: var(--placeholder-font-size);
  padding: 12px 0;
}
</style>
