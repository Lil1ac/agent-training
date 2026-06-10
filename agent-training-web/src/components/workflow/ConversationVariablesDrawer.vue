<template>
  <el-drawer
    v-model="drawerVisible"
    title="应用设置"
    size="520"
    direction="rtl"
    class="conversation-variables-drawer"
    :close-on-click-modal="true"
    destroy-on-close
    @close="emit('close')"
  >
    <template #header>
      <div class="drawer-header">
        <h3 class="drawer-title">应用设置</h3>
        <p class="drawer-subtitle">按 Dify DSL 保存应用功能、环境变量与对话会话变量。</p>
      </div>
    </template>

    <el-tabs v-model="activeTab" class="app-config-tabs">
      <el-tab-pane label="环境变量" name="environment">
        <section class="config-section">
          <div class="section-title-row">
            <div>
              <h4 class="section-title">环境变量</h4>
              <p class="section-desc">普通 workflow 与 advanced-chat 均可通过 <code>env.NAME</code> 引用。</p>
            </div>
            <el-button type="primary" size="small" @click="emit('add-environment')">
              <el-icon><Plus /></el-icon>
              添加
            </el-button>
          </div>

          <div v-if="!environmentVariables.length" class="empty-state">
            <el-icon class="empty-state__icon" :size="28"><FolderOpened /></el-icon>
            <p class="empty-state__text">暂无环境变量</p>
            <p class="empty-state__hint">适合保存 API Key、域名、默认阈值等应用级配置</p>
          </div>

          <div v-else class="variables-list">
            <div v-for="(env, idx) in environmentVariables" :key="env.id ?? idx" class="variable-card">
              <div class="variable-card__row variable-card__row--main">
                <el-input
                  v-model="env.name"
                  placeholder="变量名，例如 API_KEY"
                  size="small"
                  class="variable-card__name"
                  :class="{ 'is-duplicate': duplicatedEnvironmentNames.has(env.name) }"
                  @update:model-value="notifyEnvironmentChange"
                />
                <el-select
                  v-model="env.value_type"
                  placeholder="类型"
                  size="small"
                  class="variable-card__type"
                  @update:model-value="notifyEnvironmentChange"
                >
                  <el-option label="string" value="string" />
                  <el-option label="number" value="number" />
                  <el-option label="secret" value="secret" />
                </el-select>
                <el-button type="default" link size="small" class="variable-card__remove" @click="emit('remove-environment', idx)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <p v-if="duplicatedEnvironmentNames.has(env.name)" class="field-warning">变量名重复，保存时只会保留第一个。</p>
              <form class="variable-card__row" @submit.prevent>
                <el-input
                  v-model="env.value"
                  :type="env.value_type === 'secret' ? 'password' : 'text'"
                  show-password
                  placeholder="默认值"
                  size="small"
                  class="variable-card__value"
                  @update:model-value="notifyEnvironmentChange"
                />
              </form>
              <div class="variable-card__row">
                <el-input
                  v-model="env.description"
                  placeholder="描述（可选）"
                  size="small"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 2 }"
                  class="variable-card__desc"
                  @update:model-value="notifyEnvironmentChange"
                />
              </div>
            </div>
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane v-if="isChatWorkflow" label="会话变量" name="conversation">
        <section class="config-section">
          <div class="sys-vars-section">
            <h4 class="section-title">系统变量</h4>
            <p class="section-desc">对话运行时自动传入，保存时不会混入 Start 节点入参。</p>
            <div class="sys-vars-list">
              <div v-for="sv in CHAT_SYSTEM_VARIABLES" :key="sv.id" class="sys-var-card">
                <div class="sys-var-card__row">
                  <span class="sys-var-card__name">{{ sv.name }}</span>
                  <span class="sys-var-card__type">{{ sv.type }}</span>
                </div>
                <div class="sys-var-card__ref">
                  <code class="sys-var-card__code">{{ sv.ref }}</code>
                  <el-button type="primary" link size="small" class="sys-var-card__copy" @click="copyRef(sv.ref)">复制</el-button>
                </div>
                <p class="sys-var-card__desc">{{ sv.description }}</p>
              </div>
            </div>
          </div>

          <div class="section-title-row section-title-row--spaced">
            <div>
              <h4 class="section-title">会话变量</h4>
              <p class="section-desc">通过 <code>conversation.NAME</code> 引用，可被变量赋值节点写入。</p>
            </div>
            <el-button type="primary" size="small" @click="emit('add-conversation')">
              <el-icon><Plus /></el-icon>
              添加
            </el-button>
          </div>

          <div v-if="!conversationVariables.length" class="empty-state">
            <el-icon class="empty-state__icon" :size="28"><FolderOpened /></el-icon>
            <p class="empty-state__text">暂无会话变量</p>
            <p class="empty-state__hint">适合保存用户画像、阶段状态、累计结果等对话上下文</p>
          </div>

          <div v-else class="variables-list">
            <div v-for="(cv, idx) in conversationVariables" :key="cv.id ?? idx" class="variable-card">
              <div class="variable-card__row variable-card__row--main">
                <el-input
                  v-model="cv.name"
                  placeholder="变量名"
                  size="small"
                  class="variable-card__name"
                  :class="{ 'is-duplicate': duplicatedConversationNames.has(cv.name) }"
                  @update:model-value="notifyConversationChange"
                />
                <el-select
                  v-model="cv.value_type"
                  placeholder="类型"
                  size="small"
                  class="variable-card__type variable-card__type--wide"
                  @update:model-value="notifyConversationChange"
                >
                  <el-option label="string" value="string" />
                  <el-option label="number" value="number" />
                  <el-option label="boolean" value="boolean" />
                  <el-option label="object" value="object" />
                  <el-option label="array[string]" value="array[string]" />
                  <el-option label="array[number]" value="array[number]" />
                  <el-option label="array[boolean]" value="array[boolean]" />
                  <el-option label="array[object]" value="array[object]" />
                </el-select>
                <el-button type="default" link size="small" class="variable-card__remove" @click="emit('remove-conversation', idx)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <p v-if="duplicatedConversationNames.has(cv.name)" class="field-warning">变量名重复，保存时只会保留第一个。</p>
              <div class="variable-card__row">
                <el-input
                  v-model="cv.value"
                  placeholder="默认值；object/array 请填写 JSON"
                  size="small"
                  class="variable-card__value"
                  @update:model-value="notifyConversationChange"
                />
              </div>
              <div class="variable-card__row">
                <el-input
                  v-model="cv.description"
                  placeholder="描述（可选）"
                  size="small"
                  type="textarea"
                  :autosize="{ minRows: 1, maxRows: 2 }"
                  class="variable-card__desc"
                  @update:model-value="notifyConversationChange"
                />
              </div>
            </div>
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane label="应用功能" name="features">
        <section class="config-section">
          <h4 class="section-title">欢迎语与建议问题</h4>
          <el-input
            v-model="features.opening_statement"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 4 }"
            placeholder="开场白"
            @update:model-value="notifyFeaturesChange"
          />
          <div class="question-list">
            <div v-for="(_, idx) in suggestedQuestions" :key="idx" class="question-row">
              <el-input v-model="suggestedQuestions[idx]" size="small" placeholder="建议问题" @update:model-value="notifyFeaturesChange" />
              <el-button link type="default" @click="removeSuggestedQuestion(idx)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <el-button plain size="small" @click="addSuggestedQuestion">
              <el-icon><Plus /></el-icon>
              添加建议问题
            </el-button>
          </div>
          <el-checkbox v-model="suggestAfterAnswer.enabled" @change="notifyFeaturesChange">回答后生成建议问题</el-checkbox>
        </section>

        <section class="config-section">
          <h4 class="section-title">语音与引用</h4>
          <el-checkbox v-model="speechToText.enabled" @change="notifyFeaturesChange">语音转文字</el-checkbox>
          <el-checkbox v-model="textToSpeech.enabled" @change="notifyFeaturesChange">文字转语音</el-checkbox>
          <div v-if="textToSpeech.enabled" class="inline-grid">
            <el-input v-model="textToSpeech.voice" size="small" placeholder="声音，例如 default" @update:model-value="notifyFeaturesChange" />
            <el-input v-model="textToSpeech.language" size="small" placeholder="语言，例如 zh-Hans" @update:model-value="notifyFeaturesChange" />
          </div>
          <el-checkbox v-model="retrieverResource.enabled" @change="notifyFeaturesChange">显示引用来源</el-checkbox>
        </section>

        <section class="config-section">
          <h4 class="section-title">敏感词与文件上传</h4>
          <el-checkbox v-model="sensitiveAvoidance.enabled" @change="notifyFeaturesChange">启用敏感词规避</el-checkbox>
          <el-input
            v-if="sensitiveAvoidance.enabled"
            v-model="sensitiveAvoidance.config"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 4 }"
            placeholder="敏感词配置或说明"
            @update:model-value="notifyFeaturesChange"
          />

          <el-checkbox v-model="fileUpload.enabled" @change="notifyFeaturesChange">允许文件上传</el-checkbox>
          <div v-if="fileUpload.enabled" class="feature-grid">
            <el-select v-model="fileUpload.allowed_file_types" multiple collapse-tags size="small" placeholder="文件类型" @change="notifyFeaturesChange">
              <el-option label="image" value="image" />
              <el-option label="document" value="document" />
              <el-option label="audio" value="audio" />
              <el-option label="video" value="video" />
              <el-option label="custom" value="custom" />
            </el-select>
            <el-select v-model="fileUpload.allowed_file_upload_methods" multiple collapse-tags size="small" placeholder="上传方式" @change="notifyFeaturesChange">
              <el-option label="local_file" value="local_file" />
              <el-option label="remote_url" value="remote_url" />
            </el-select>
            <el-input-number v-model="fileUpload.number_limits" :min="1" :max="20" size="small" controls-position="right" @change="notifyFeaturesChange" />
            <el-input v-model="extensionText" size="small" placeholder=".pdf,.docx" @change="applyExtensions" />
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Plus, Delete, FolderOpened } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { CHAT_SYSTEM_VARIABLES } from '@/utils/workflowChatUtils'
import type { ConversationVariableItem, EnvironmentVariableItem, WorkflowFeatures } from '@/utils/workflowDifyNormalize'

type EditableEnvironmentVariableItem = Omit<EnvironmentVariableItem, 'value'> & { value?: any }
type EditableConversationVariableItem = Omit<ConversationVariableItem, 'value'> & { value?: any }

const props = withDefaults(
  defineProps<{
    visible?: boolean
    isChatWorkflow?: boolean
    environmentVariables: EditableEnvironmentVariableItem[]
    conversationVariables: EditableConversationVariableItem[]
    features: WorkflowFeatures
  }>(),
  { visible: false, isChatWorkflow: false }
)

const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'add-environment'): void
  (e: 'remove-environment', index: number): void
  (e: 'environment-change'): void
  (e: 'add-conversation'): void
  (e: 'remove-conversation', index: number): void
  (e: 'conversation-change'): void
  (e: 'features-change', value: WorkflowFeatures): void
  (e: 'close'): void
}>()

const activeTab = ref('environment')
const extensionText = ref('')

const drawerVisible = computed({
  get: () => props.visible,
  set: (v) => emit('update:visible', v)
})

const features = computed(() => props.features || {})
const suggestedQuestions = computed<string[]>(() => {
  if (!Array.isArray(features.value.suggested_questions)) features.value.suggested_questions = []
  return features.value.suggested_questions as string[]
})
const suggestAfterAnswer = computed<Record<string, any>>(() => ensureFeatureObject('suggested_questions_after_answer'))
const speechToText = computed<Record<string, any>>(() => ensureFeatureObject('speech_to_text'))
const textToSpeech = computed<Record<string, any>>(() => ensureFeatureObject('text_to_speech'))
const retrieverResource = computed<Record<string, any>>(() => ensureFeatureObject('retriever_resource'))
const sensitiveAvoidance = computed<Record<string, any>>(() => ensureFeatureObject('sensitive_word_avoidance'))
const fileUpload = computed<Record<string, any>>(() => ensureFeatureObject('file_upload'))

watch(
  () => fileUpload.value.allowed_file_extensions,
  (list) => {
    extensionText.value = Array.isArray(list) ? list.join(',') : ''
  },
  { immediate: true }
)

watch(
  () => props.isChatWorkflow,
  (isChat) => {
    if (!isChat && activeTab.value === 'conversation') activeTab.value = 'environment'
  }
)

function duplicatedNames(list: Array<{ name?: string }>) {
  const count = new Map<string, number>()
  for (const item of list) {
    const name = (item.name || '').trim()
    if (!name) continue
    count.set(name, (count.get(name) || 0) + 1)
  }
  return new Set([...count.entries()].filter(([, n]) => n > 1).map(([name]) => name))
}

const duplicatedEnvironmentNames = computed(() => duplicatedNames(props.environmentVariables))
const duplicatedConversationNames = computed(() => duplicatedNames(props.conversationVariables))

function ensureFeatureObject(key: keyof WorkflowFeatures) {
  const current = features.value[key]
  if (!current || typeof current !== 'object' || Array.isArray(current)) {
    features.value[key] = { enabled: false }
  }
  return features.value[key] as Record<string, any>
}

function notifyEnvironmentChange() {
  emit('environment-change')
}

function notifyConversationChange() {
  emit('conversation-change')
}

function notifyFeaturesChange() {
  emit('features-change', { ...features.value })
}

function addSuggestedQuestion() {
  suggestedQuestions.value.push('')
  notifyFeaturesChange()
}

function removeSuggestedQuestion(index: number) {
  suggestedQuestions.value.splice(index, 1)
  notifyFeaturesChange()
}

function applyExtensions() {
  fileUpload.value.allowed_file_extensions = extensionText.value
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
    .map((s) => (s.startsWith('.') ? s : `.${s}`))
  notifyFeaturesChange()
}

async function copyRef(ref: string) {
  try {
    await navigator.clipboard.writeText(ref)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('复制失败')
  }
}
</script>

<style scoped>
.conversation-variables-drawer {
  --cv-bg: var(--el-bg-color-page);
  --cv-surface: var(--el-bg-color);
  --cv-border: var(--el-border-color);
  --cv-text: var(--el-text-color-primary);
  --cv-muted: var(--el-text-color-regular);
  --cv-space: 16px;
}

.conversation-variables-drawer :deep(.el-drawer__header) {
  margin-bottom: 0;
  padding: var(--cv-space) 20px;
  border-bottom: 1px solid var(--cv-border);
}

.conversation-variables-drawer :deep(.el-drawer__body) {
  background: var(--cv-bg);
  padding: var(--cv-space);
}

.drawer-title {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 600;
  color: var(--cv-text);
}

.drawer-subtitle {
  margin: 0;
  font-size: 12px;
  color: var(--cv-muted);
  line-height: 1.4;
}

.app-config-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--config-gap-md);
}

.config-section {
  background: var(--cv-surface);
  border: 1px solid var(--cv-border);
  border-radius: var(--config-section-radius, 8px);
  padding: var(--config-gap-lg, 16px);
  margin-bottom: var(--config-gap-md, 12px);
}

.section-title-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--config-gap-md, 12px);
  margin-bottom: var(--config-gap-md, 12px);
}

.section-title-row--spaced {
  margin-top: var(--config-gap-lg, 16px);
}

.section-title {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--cv-text);
}

.section-desc {
  margin: 0;
  font-size: 12px;
  color: var(--cv-muted);
  line-height: 1.4;
}

.variables-list,
.sys-vars-list,
.question-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sys-var-card,
.variable-card {
  background: var(--cv-surface);
  border: 1px solid var(--cv-border);
  border-radius: 8px;
  padding: 12px;
}

.sys-var-card__row,
.variable-card__row,
.question-row,
.inline-grid,
.feature-grid {
  display: flex;
  align-items: center;
  gap: 10px;
}

.variable-card__row {
  margin-bottom: 10px;
}

.variable-card__row:last-child {
  margin-bottom: 0;
}

.variable-card__name,
.variable-card__value,
.variable-card__desc,
.question-row .el-input {
  flex: 1;
  min-width: 0;
}

.variable-card__type {
  width: 104px;
  flex-shrink: 0;
}

.variable-card__type--wide {
  width: 132px;
}

.variable-card__remove {
  flex-shrink: 0;
}

.sys-var-card__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--cv-text);
}

.sys-var-card__type,
.sys-var-card__desc,
.field-warning {
  font-size: 12px;
  color: var(--cv-muted);
}

.sys-var-card__ref {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 8px 0;
}

.sys-var-card__code {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  padding: 4px 8px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--cv-border);
  border-radius: 4px;
  font-family: ui-monospace, monospace;
}

.sys-var-card__desc,
.field-warning {
  margin: 0 0 8px;
  line-height: 1.45;
}

.field-warning {
  color: var(--el-color-warning);
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  text-align: center;
  background: var(--cv-surface);
  border-radius: 8px;
  border: 1px dashed var(--cv-border);
}

.empty-state__icon {
  color: var(--cv-muted);
  margin-bottom: 10px;
}

.empty-state__text {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 500;
  color: var(--cv-text);
}

.empty-state__hint {
  margin: 0;
  font-size: 12px;
  color: var(--cv-muted);
}

.inline-grid,
.feature-grid {
  margin: 8px 0;
  flex-wrap: wrap;
}

.feature-grid > * {
  flex: 1 1 160px;
  min-width: 0;
}

.is-duplicate :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-warning) inset;
}
</style>
