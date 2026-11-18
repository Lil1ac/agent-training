<template>
  <section aria-label="自动判题" class="grading-editor">
    <header class="grading-editor__header">
      <div>
        <h3>自动判题</h3>
        <p>会议纪要须保留主题、每条决定和待办，Markdown 排版可以自定。</p>
      </div>
      <el-switch
        :model-value="model?.enabled ?? false"
        :disabled="!model || disabled || (unavailable && !model.enabled)"
        aria-label="启用自动判题"
        @update:model-value="setEnabled(Boolean($event))"
      />
    </header>

    <div v-if="loadFailed" class="grading-editor__body">
      <div class="grading-editor__row" role="status">
        <span>判题配置暂时无法加载。</span>
        <el-button size="small" @click="$emit('reload')">重试</el-button>
      </div>
    </div>
    <p v-else-if="!model" class="grading-editor__body" role="status">正在加载判题配置…</p>
    <div v-else-if="model.enabled || model.cases.length" class="grading-editor__body">
      <p>正式用例只供教师查看。保存草稿并发布后生效。</p>
      <p v-if="unavailable && model.enabled" role="alert">请先恢复会议纪要参考工作流的输入和输出，或关闭自动判题。</p>

      <fieldset v-for="(item, index) in model.cases" :key="index" class="grading-case" :disabled="disabled">
        <legend>隐藏用例 {{ index + 1 }}</legend>
        <el-form label-position="top" size="small" class="grading-case__form">
          <el-form-item label="用例名称" :for="`minutes-case-name-${index}`">
            <el-input :id="`minutes-case-name-${index}`" :model-value="item.name" :disabled="disabled" maxlength="80"
              @update:model-value="updateCase(index, 'name', $event)" />
          </el-form-item>
          <el-form-item label="会议主题" :for="`minutes-case-topic-${index}`">
            <el-input :id="`minutes-case-topic-${index}`" :model-value="item.topic" :disabled="disabled" maxlength="120"
              @update:model-value="updateCase(index, 'topic', $event)" />
          </el-form-item>
          <el-form-item label="会议决定（每行一条）" :for="`minutes-case-decisions-${index}`">
            <el-input :id="`minutes-case-decisions-${index}`" :model-value="item.decisions" :disabled="disabled"
              type="textarea" :rows="2" maxlength="2000" @update:model-value="updateCase(index, 'decisions', $event)" />
          </el-form-item>
          <el-form-item label="后续待办（每行一条）" :for="`minutes-case-actions-${index}`">
            <el-input :id="`minutes-case-actions-${index}`" :model-value="item.actions" :disabled="disabled"
              type="textarea" :rows="2" maxlength="2000" @update:model-value="updateCase(index, 'actions', $event)" />
          </el-form-item>
        </el-form>
        <div class="grading-case__actions">
          <el-button size="small" plain :loading="previewIndex === index && previewLoading"
            :disabled="disabled || unavailable || previewLoading || Object.values(item).some(value => !value.trim())"
            @click="previewCase(index, item)">用参考工作流试判</el-button>
          <el-button type="danger" text size="small" :disabled="disabled" @click="removeCase(index)">删除此用例</el-button>
        </div>
        <div v-if="previewIndex === index && (preview || previewError)" class="grading-case__preview" aria-live="polite">
          <p v-if="previewError">{{ previewError }}</p>
          <template v-else-if="preview">
            <el-tag :type="evaluationTagType(preview.status)" size="small">{{ evaluationStatusLabels[preview.status] }}</el-tag>
            <p v-if="preview.reason">{{ preview.reason }}</p>
            <ul v-if="preview.checks?.length">
              <li v-for="check in preview.checks" :key="check.code">{{ check.message }}</li>
            </ul>
            <pre v-if="preview.output != null">{{ preview.output }}</pre>
          </template>
        </div>
      </fieldset>

      <div class="grading-editor__row">
        <el-button size="small" type="primary" plain :disabled="disabled || model.cases.length >= 6" @click="addCase">添加隐藏用例</el-button>
        <span>{{ model.cases.length }} / 6 个用例</span>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import type { MeetingNotesGradingCase, MeetingNotesGradingConfig } from '@/api/taskManageApi'
import labApi, { type EvaluationCaseResult } from '@/api/labApi'
import { evaluationStatusLabels, evaluationTagType } from '@/components/workflow/composables/useEvaluationResult'

const model = defineModel<MeetingNotesGradingConfig | null>({ required: true })
const props = defineProps<{
  disabled: boolean
  unavailable: boolean
  loadFailed: boolean
  referenceGraph: Record<string, unknown> | null
}>()
defineEmits<{ reload: [] }>()
const previewIndex = ref<number | null>(null)
const preview = ref<EvaluationCaseResult | null>(null)
const previewError = ref('')
const previewLoading = ref(false)
let previewRequest: AbortController | undefined

function resetPreview() {
  previewRequest?.abort()
  preview.value = null
  previewIndex.value = null
  previewLoading.value = false
  previewError.value = ''
}

watch([model, () => props.referenceGraph], resetPreview)
onBeforeUnmount(resetPreview)

async function previewCase(index: number, item: MeetingNotesGradingCase) {
  if (!props.referenceGraph || previewLoading.value) return
  resetPreview()
  const request = new AbortController()
  previewRequest = request
  previewIndex.value = index
  previewLoading.value = true
  try {
    const result = await labApi.previewMeetingNotesEvaluation(props.referenceGraph, item, request.signal)
    if (!request.signal.aborted) preview.value = result
  } catch (error) {
    if (!request.signal.aborted) previewError.value = error instanceof Error ? error.message : '试判失败'
  } finally {
    if (!request.signal.aborted) previewLoading.value = false
  }
}

function setEnabled(enabled: boolean) {
  if (model.value) model.value = { ...model.value, enabled }
}

function addCase() {
  if (!model.value || model.value.cases.length >= 6) return
  model.value = {
    ...model.value,
    cases: [...model.value.cases, { name: '', topic: '', decisions: '', actions: '' }]
  }
}

function removeCase(index: number) {
  if (model.value) model.value = { ...model.value, cases: model.value.cases.filter((_, current) => current !== index) }
}

function updateCase(index: number, field: keyof MeetingNotesGradingCase, value: string) {
  if (model.value) {
    const cases = model.value.cases.map((item, current) => current === index ? { ...item, [field]: value } : item)
    model.value = { ...model.value, cases }
  }
}
</script>

<style scoped>
.grading-editor {
  border: 1px solid var(--card-border);
  border-radius: 10px;
  background: var(--card-bg);
  overflow: hidden;
}

.grading-editor__header,
.grading-editor__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.grading-editor__header,
.grading-editor__body {
  padding: 10px 14px;
}

.grading-editor__body {
  border-top: 1px solid var(--card-border);
  display: grid;
  gap: 12px;
}

h3 {
  font-size: 13px;
  margin: 0;
}

p,
.grading-editor__row span {
  margin: 0;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.grading-case {
  min-width: 0;
  margin: 0;
  padding: 8px 12px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.grading-case legend {
  padding-inline: 4px;
  font-size: 12px;
  color: var(--text-color);
}

.grading-case__form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr));
  gap: 8px 12px;
}

.grading-case__form :deep(.el-form-item) {
  min-width: 0;
  margin: 0;
}

.grading-case__actions {
  display: flex;
  flex-wrap: wrap;
  margin-top: 8px;
}

.grading-case__preview {
  display: grid;
  justify-items: start;
  gap: 8px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--card-border);
}

.grading-case__preview ul {
  margin: 0;
  padding-left: 20px;
}

.grading-case__preview pre {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
