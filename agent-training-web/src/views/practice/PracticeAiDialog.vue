<template>
  <el-dialog
    :model-value="true"
    title="AI 出题"
    width="min(600px, 94vw)"
    append-to-body
    :show-close="!busy"
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    @close="emit('close')"
  >
    <div class="ai-form">
      <p>AI 会生成题面、公开样例、隐藏用例和判题规则，再用参考工作流试评。</p>
      <div class="ai-field">
        <label for="practice-requirement">出题需求</label>
        <el-input
          id="practice-requirement"
          v-model="requirement"
          aria-label="出题需求"
          type="textarea"
          :rows="5"
          :maxlength="2000"
          show-word-limit
          :disabled="busy"
          placeholder="例如，出一道中等难度的馆藏查询题。让 Agent 使用内置馆藏工具，根据书名回答可借数量。要覆盖无库存和未收录两种情况。"
          @input="error = ''"
        />
        <small>可以写明难度、输出格式和考察的能力。多道题可按顺序列出主题。</small>
      </div>
      <div class="ai-options">
        <div class="ai-field">
          <label for="practice-count">题目数量</label>
          <el-input-number id="practice-count" v-model="count" :min="1" :max="5" :step="1" step-strictly
            aria-label="题目数量" :disabled="busy" @change="manualCount = true" />
        </div>
        <el-checkbox v-model="autoRepair" :disabled="busy">试评未通过时，自动修正参考图并复试一次</el-checkbox>
      </div>
      <p v-if="invalidCount" role="alert">一次可出 1 至 5 题，请调整需求或手动选择本批题数。</p>
      <details class="ai-advanced">
        <summary>选择出题模型或共享知识库（可选）</summary>
        <div class="ai-field">
          <label for="practice-model">出题模型（可选）</label>
          <el-select
            id="practice-model"
            v-model="modelId"
            aria-label="出题模型"
            :placeholder="defaultLabel"
            :loading="catalog.loading"
            :disabled="busy"
            filterable
            clearable
            :value-on-clear="''"
            no-data-text="暂无可选模型"
            @change="error = ''"
          >
            <el-option
              v-for="item in models"
              :key="item.id"
              :label="item.model + ' · ' + item.providerLabel"
              :value="item.id"
            />
          </el-select>
          <small v-if="catalog.error">模型目录暂时无法加载，请稍后重试。</small>
        </div>
        <div class="ai-field">
          <label for="practice-dataset">知识问答题的共享知识库</label>
          <el-select id="practice-dataset" v-model="datasetId" aria-label="知识问答题的共享知识库" clearable
            filterable :value-on-clear="''" :disabled="busy" placeholder="不使用知识库"
            no-data-text="没有索引就绪的教师共享知识库">
            <el-option v-for="item in datasets" :key="item.id" :value="item.id" :label="item.name" />
          </el-select>
          <small v-if="datasetError">共享知识库暂时无法加载。</small>
          <small v-else>选中后，会发送最多 6 段共享资料给出题模型，生成带知识检索的题目。</small>
        </div>
      </details>
      <p class="ai-note">
        <strong>提交后可关闭页面，试评通过后仍需教师审核发布。</strong>
        生成、试评和修正会消耗模型额度。开启自动修正时，生成格式有误也会重试一次。请勿输入个人隐私或密钥。
      </p>
      <p v-if="error" role="alert">{{ error }}</p>
      <p v-if="busy" role="status">正在提交到后台…</p>
    </div>
    <template #footer>
      <el-button :disabled="busy" @click="emit('close')">取消</el-button>
      <el-button type="primary" :disabled="busy || invalidCount || !requirement.trim()" :loading="busy" @click="generate">
        生成并试评
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import practice from '@/api/practiceApi'
import knowledge, { type DatasetItem } from '@/api/knowledgeApi'
import useAuth from '@/composables/useAuth'
import { randomUUID } from '@/utils/uuid'
import { requestedProblemCount, type PracticeJob } from './practiceJobs'
import { loadModelCatalog, useModelCatalog } from '@/composables/useModelCatalog'
import type { ApiResponse } from '@/utils/request'

const emit = defineEmits<{ close: []; created: [jobs: PracticeJob[]]; uncertain: [] }>()
const { user } = useAuth()
const catalog = useModelCatalog('llm')
const models = computed(() => (catalog.catalog?.models || [])
  .filter((item): item is WorkflowModel & { id: string } => !!item.id))
const defaultLabel = computed(() => {
  const model = catalog.catalog?.defaultModel
  return model ? '平台默认 · ' + model.model : '使用平台默认模型'
})
const requirement = ref('')
const count = ref(1)
const manualCount = ref(false)
const autoRepair = ref(true)
const datasetId = ref('')
const datasets = ref<DatasetItem[]>([])
const datasetError = ref(false)
const requestId = randomUUID()
const requestedCount = computed(() => requestedProblemCount(requirement.value))
const invalidCount = computed(() => !count.value || !manualCount.value && (requestedCount.value < 1 || requestedCount.value > 5))
watch(requestedCount, amount => {
  if (!manualCount.value) count.value = amount >= 1 && amount <= 5 ? amount : 1
})
const modelId = ref('')
const busy = ref(false)
const error = ref('')
const controller = new AbortController()
onMounted(async () => {
  void loadModelCatalog('llm')
  const userId = user.value?.id
  if (!userId) return
  try {
    datasets.value = (await knowledge.listStudentDatasets({ userId })).filter(item =>
      item.visibility === 'TEACHER_SHARED' && item.syncStatus === 'READY' && !item.rebuilding &&
      (item.readyDocuments ?? 0) > 0 && item.readyDocuments === item.totalDocuments)
  } catch {
    datasetError.value = true
  }
})
onBeforeUnmount(() => controller.abort())

async function generate() {
  const input = requirement.value.trim()
  if (!input || busy.value || invalidCount.value) return
  busy.value = true
  error.value = ''
  try {
    const jobs = await practice.startJobs({ requestId, requirement: input, modelId: modelId.value || undefined,
      datasetId: datasetId.value || undefined, count: count.value || 1, autoRepair: autoRepair.value }, controller.signal)
    if (controller.signal.aborted) return
    if (jobs?.length) emit('created', jobs)
    else emit('uncertain')
  } catch (cause) {
    if (controller.signal.aborted) return
    // 连接中断时服务端可能已经创建草稿。先回列表核对，不重放这次写入。
    if (isAxiosError<ApiResponse>(cause)) {
      if (!cause.response || [408, 502, 504].includes(cause.response.status)) {
        emit('uncertain')
        return
      }
      const data = cause.response.data
      error.value = data?.error?.message || data?.message || '出题请求失败，请稍后再试。'
    } else {
      error.value = cause instanceof Error ? cause.message : '未能生成题目，请调整出题需求后重试。'
    }
    busy.value = false
  }
}
</script>

<style scoped>
.ai-form, .ai-field {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.ai-form {
  gap: 18px;
  max-height: 65dvh;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 2px;
  line-height: 1.65;
  color: var(--portal-secondary);
}
.ai-field label {
  font-weight: 600;
  color: var(--student-text);
}
.ai-form p { margin: 0; }
.ai-field small { font-size: 13px; color: var(--student-muted); }
.ai-options { display: flex; flex-wrap: wrap; align-items: end; gap: 8px 20px; }
.ai-options :deep(.el-input-number) { width: 116px; }
.ai-options :deep(.el-checkbox__label) { white-space: normal; line-height: 1.5; }
.ai-advanced summary { color: var(--practice-deep); cursor: pointer; font-weight: 500; }
.ai-advanced .ai-field { margin-top: 12px; }
.ai-note {
  padding: 10px 14px;
  font-size: 13px;
  border-radius: 8px;
  background: var(--practice-soft);
}
.ai-note strong { display: block; color: var(--practice-deep); }
.ai-form [role=alert] { color: var(--status-fail-color); }
</style>
