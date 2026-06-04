<template>
  <div class="llm-node-config">
    <div class="model-select-and-config">
      <ModelSelectAndConfig
        :model-id="formData.model?.name || ''"
        :temperature="formData.model?.completion_params?.temperature ?? 0.7"
        :model-meta="MODEL_META"
        :completion-params="formData.model?.completion_params"
        :disabled="!canEdit('data.model.name')"
        @update:model-id="onModelIdChange"
        @update:temperature="onTemperatureChange"
        @update:completion-params="onCompletionParamsChange"
      />
      <div v-if="modelPersonalityText" class="model-personality-card">
        <span class="model-personality-label">💡 模型特点</span>
        <p class="model-personality-text">{{ modelPersonalityText }}</p>
      </div>
    </div>
    <!-- 聊天工作流：记忆（仅开启/关闭 + 窗口大小） -->
    <div v-if="isChatWorkflow" class="memory-section">
      <div class="section-header">
        <h4>记忆</h4>
        <el-switch
          v-model="memoryWindowEnabled"
          :disabled="!canEdit('data.memory.window.enabled')"
          active-text="启用"
          @change="onMemoryWindowEnabledChange"
        />
      </div>
      <p class="form-tip">启用后保留最近 N 轮对话，供多轮上下文使用。</p>
      <template v-if="memoryWindowEnabled">
        <el-form-item label="对话轮数" class="memory-window-size-item">
          <el-input-number
            v-model="memoryWindowSize"
            :min="1"
            :max="100"
            :disabled="!canEdit('data.memory.window.size')"
            controls-position="right"
            @change="onMemoryWindowSizeChange"
          />
        </el-form-item>
      </template>
    </div>
    <div class="context-section">
      <div class="section-header">
        <span class="section-title-wrap">
          <h4>上下文</h4>
          <el-tooltip content="引用知识库/检索节点的结果，在 Prompt 中通过「插入变量」使用，供 LLM 参考。" placement="top">
            <el-icon class="inline-help-icon"><QuestionFilled /></el-icon>
          </el-tooltip>
        </span>
        <el-switch
          v-model="contextEnabled"
          :disabled="!canEdit('data.context.enabled')"
          active-text="启用"
          @change="onContextEnabledChange"
        />
      </div>
      <p class="form-tip">引用知识检索等节点的输出，在下方 Prompt 中通过「插入变量」使用 context/上下文。</p>
      <template v-if="contextEnabled">
        <el-form-item label="上下文来源" class="context-source-item">
          <el-select
            v-model="contextSourceKeyRef"
            placeholder="选择来源节点（如知识检索）"
            style="width: 100%"
            :disabled="!canEdit('data.context.variable_selector')"
            filterable
            clearable
            @change="onContextSourceChange"
          >
            <el-option
              v-for="opt in contextSourceOptions"
              :key="opt.key"
              :label="opt.label"
              :value="opt.key"
            />
          </el-select>
        </el-form-item>
      </template>
    </div>
    <div class="prompt-section">
      <div class="section-header">
        <h4>Prompt</h4>
        <el-button link type="primary" size="small" @click="addPromptMessage" :disabled="!canAddPromptMessage">
          <el-icon><Plus /></el-icon> 添加消息
        </el-button>
      </div>
      <div class="form-tip" v-pre>支持变量引用。启用 context/上下文 后，可在「插入变量」中选择「context/上下文」或具体节点输出（如 知识检索.result）。</div>
      <div v-for="(msg, idx) in (formData.prompt_template || [])" :key="msg.id || idx" class="prompt-message-item">
        <div class="prompt-message-header">
          <el-select
            v-model="msg.role"
            size="small"
            placeholder="角色"
            class="prompt-role-select"
            :disabled="!canAddPromptMessage"
            clearable
            @change="updatePromptTemplate"
          >
            <el-option label="SYSTEM" value="system" />
            <el-option label="USER" value="user" />
            <el-option label="ASSISTANT" value="assistant" />
          </el-select>
          <div class="prompt-message-actions">
            <el-popover
              v-model:visible="variablePopoverVisibleByIndex[Number(idx)]"
              placement="bottom-start"
              :width="300"
              trigger="manual"
              popper-class="prompt-variable-popover"
            >
              <template #reference>
                <span class="insert-var-trigger">
                  <el-button link type="primary" size="small" class="btn-insert-var btn-insert-var--icon-only" title="插入变量" @click="togglePromptVariablePopover(Number(idx))" :disabled="!canEditPromptRole(msg.role)">
                    <el-icon><Operation /></el-icon>
                  </el-button>
                </span>
              </template>
              <InsertVariablePopover
                :variable-groups="variableGroups"
                @select="(nodeId, varKey) => insertPromptVariable(nodeId, varKey)"
                @close="closePromptVariablePopover(Number(idx))"
              />
            </el-popover>
            <el-button link type="primary" size="small" @click="copyPromptMessage(Number(idx))" :disabled="!canEditPromptRole(msg.role)">
              <el-icon><CopyDocument /></el-icon>
            </el-button>
            <el-button link type="danger" size="small" @click="removePromptMessage(Number(idx))" :disabled="!canAddPromptMessage">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
        <VariableChipInput
          :ref="(el: any) => setPromptChipRef(Number(idx), el)"
          :model-value="msg.text || ''"
          :variable-groups="variableGroups"
          :placeholder="`${msg.role === 'system' ? '系统' : msg.role === 'user' ? '用户' : '助手'}消息内容... 支持 {{#节点ID.变量#}}`"
          :disabled="!canEditPromptRole(msg.role)"
          :rows="4"
          @update:model-value="onPromptChipInput(Number(idx), $event)"
        />
      </div>
      <div v-if="!(formData.prompt_template?.length)" class="empty-tip">暂无消息，点击「添加消息」添加 SYSTEM / USER / ASSISTANT</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch } from 'vue'
import { Plus, Delete, CopyDocument, Operation, QuestionFilled } from '@element-plus/icons-vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import { MODEL_META } from '@/config/defaultModel'
import type { VariableGroup, VariableOption } from '../../composables/usePromptVariableGroups'
import { randomUUID } from '@/utils/uuid'

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    variableGroups: VariableGroup[]
    /** 是否为聊天工作流（advanced-chat），为 true 时显示记忆配置 */
    isChatWorkflow?: boolean
    /** 当前编辑的节点 id，用于上下文来源中排除自身，避免自引用 */
    nodeId?: string
  }>(),
  { isChatWorkflow: false, nodeId: '' }
)

const formData = computed(() => props.formData ?? {})

/** 模型性格卡片文案（引导非专业学生选型） */
const modelPersonalityText = computed(() => {
  const id = props.formData?.model?.name || ''
  return (id && MODEL_META[id]?.personality) ? MODEL_META[id].personality : ''
})

const contextEnabled = computed({
  get: () => Boolean(props.formData?.context?.enabled),
  set: () => {}
})

// 记忆（仅聊天工作流）
function ensureMemory() {
  const d = props.formData
  if (!d.memory) d.memory = { window: { size: 50, enabled: false }, role_prefix: { user: '', assistant: '' }, query_prompt_template: '{{#sys.query#}}\n\n{{#sys.files#}}' }
  if (!d.memory.window) d.memory.window = { size: 50, enabled: false }
  if (!d.memory.role_prefix) d.memory.role_prefix = { user: '', assistant: '' }
  if (d.memory.query_prompt_template === undefined) d.memory.query_prompt_template = '{{#sys.query#}}\n\n{{#sys.files#}}'
}

/** 将完整 memory 对象同步到 store，确保保存/同步到 Dify 时包含完整配置 */
function syncFullMemoryToStore() {
  ensureMemory()
  const m = props.formData.memory
  const full = {
    window: { size: Number(m?.window?.size) || 50, enabled: Boolean(m?.window?.enabled) },
    role_prefix: m?.role_prefix ?? { user: '', assistant: '' },
    query_prompt_template: m?.query_prompt_template ?? '{{#sys.query#}}\n\n{{#sys.files#}}'
  }
  props.updateField('data.memory', full)
}

const memoryWindowEnabled = computed({
  get: () => Boolean(props.formData?.memory?.window?.enabled),
  set: (v: boolean) => {
    ensureMemory()
    props.formData.memory.window.enabled = v
    syncFullMemoryToStore()
  }
})
const memoryWindowSize = computed({
  get: () => Number(props.formData?.memory?.window?.size) || 50,
  set: (v: number) => {
    ensureMemory()
    props.formData.memory.window.size = v
    syncFullMemoryToStore()
  }
})
function onMemoryWindowEnabledChange(val: boolean) {
  ensureMemory()
  props.formData.memory.window.enabled = val
  syncFullMemoryToStore()
}
function onMemoryWindowSizeChange(val: number) {
  ensureMemory()
  props.formData.memory.window.size = val
  syncFullMemoryToStore()
}
const contextSourceOptions = computed(() => {
  const currentId = props.nodeId || ''
  const groups = (props.variableGroups || []).filter(
    (g: VariableGroup) =>
      g.id !== 'sys' &&
      g.id !== 'context' &&
      g.id !== currentId
  )
  const opts: { key: string; label: string }[] = []
  groups.forEach((g: VariableGroup) => {
    (g.options || []).forEach((o: VariableOption) => {
      opts.push({ key: `${g.id}|${o.value}`, label: `${g.label} (${o.value})` })
    })
  })
  return opts
})
function getContextSourceKeyFromForm(): string {
  const sel = props.formData?.context?.variable_selector
  if (!Array.isArray(sel) || sel.length < 2) return ''
  return `${String(sel[0])}|${String(sel[1])}`
}

const contextSourceKeyRef = ref('')
watch(
  () => getContextSourceKeyFromForm(),
  (key) => {
    contextSourceKeyRef.value = key
  },
  { immediate: true }
)

const variablePopoverVisibleByIndex = reactive<Record<number, boolean>>({})
const activeVariablePopoverIdx = ref<number | null>(null)

function canEditPromptRole(role: string) {
  if (!role) return props.canEdit('data.prompt_template')
  return props.canEdit('data.prompt_template.' + role) || props.canEdit('data.prompt_template')
}

const canAddPromptMessage = computed(() =>
  props.canEdit('data.prompt_template') ||
  canEditPromptRole('system') ||
  canEditPromptRole('user') ||
  canEditPromptRole('assistant')
)

function normalizePromptItem(item: any): { role: string; text: string; id: string } {
  if (item && typeof item === 'object' && item.role != null) {
    return {
      role: String(item.role),
      text: item.text != null ? String(item.text) : '',
      id: item.id && typeof item.id === 'string' ? item.id : randomUUID()
    }
  }
  return { role: 'system', text: '', id: randomUUID() }
}

function getDefaultNewPromptRole(): 'system' | 'user' | 'assistant' {
  if (canEditPromptRole('system')) return 'system'
  if (canEditPromptRole('user')) return 'user'
  if (canEditPromptRole('assistant')) return 'assistant'
  return 'user'
}

function addPromptMessage() {
  const data = props.formData
  if (!data) return
  if (!data.prompt_template) data.prompt_template = []
  data.prompt_template.push({
    role: getDefaultNewPromptRole(),
    text: '',
    id: randomUUID()
  })
  props.updateField('data.prompt_template', data.prompt_template)
}

function removePromptMessage(index: number) {
  const data = props.formData
  data?.prompt_template?.splice(index, 1)
  props.updateField('data.prompt_template', data?.prompt_template || [])
}

function copyPromptMessage(index: number) {
  const list = props.formData?.prompt_template
  if (!Array.isArray(list) || !list[index]) return
  const copy = { ...list[index], id: randomUUID() }
  list.splice(index + 1, 0, copy)
  props.updateField('data.prompt_template', list)
}

function updatePromptTemplate() {
  props.updateField('data.prompt_template', props.formData?.prompt_template || [])
}

function togglePromptVariablePopover(idx: number) {
  const next = !variablePopoverVisibleByIndex[idx]
  Object.keys(variablePopoverVisibleByIndex).forEach(k => {
    variablePopoverVisibleByIndex[Number(k)] = false
  })
  if (next) {
    activeVariablePopoverIdx.value = idx
    variablePopoverVisibleByIndex[idx] = true
  } else {
    activeVariablePopoverIdx.value = null
  }
}

function closePromptVariablePopover(idx: number) {
  variablePopoverVisibleByIndex[idx] = false
  if (activeVariablePopoverIdx.value === idx) activeVariablePopoverIdx.value = null
}

const promptChipRefs = ref<Record<number, InstanceType<typeof VariableChipInput> | null>>({})

function setPromptChipRef(idx: number, el: any) {
  if (el != null) promptChipRefs.value[idx] = el
}

function insertPromptVariable(nodeId: string, varKey: string) {
  const idx = activeVariablePopoverIdx.value
  const data = props.formData
  if (idx == null || !data?.prompt_template?.[idx]) return
  const refStr = (nodeId === 'context' && varKey === 'context') ? '{{#context#}}' : `{{#${nodeId}.${varKey}#}}`
  const chip = promptChipRefs.value[idx]
  if (chip?.insertAtCursor) {
    chip.insertAtCursor(refStr)
  } else {
    const msg = data.prompt_template[idx]
    msg.text = (msg.text || '') + refStr
    props.updateField('data.prompt_template', data.prompt_template)
  }
  variablePopoverVisibleByIndex[idx] = false
  activeVariablePopoverIdx.value = null
}

function onPromptChipInput(idx: number, value: string) {
  const msg = props.formData?.prompt_template?.[idx]
  if (msg) {
    msg.text = value
    props.updateField('data.prompt_template', props.formData?.prompt_template || [])
  }
}

function onModelIdChange(val: string) {
  const data = props.formData
  if (data?.model) data.model.name = val
  props.updateField('data.model.name', val)
}

function onTemperatureChange(val: number) {
  const data = props.formData
  if (data?.model?.completion_params) data.model.completion_params.temperature = val
  props.updateField('data.model.completion_params.temperature', val)
}

function onCompletionParamsChange(params: Record<string, number | boolean | undefined>) {
  const data = props.formData
  if (!data?.model) return
  if (!data.model.completion_params) data.model.completion_params = {}
  Object.assign(data.model.completion_params, params)
  props.updateField('data.model.completion_params', data.model.completion_params)
}

function onContextEnabledChange(val: boolean) {
  const data = props.formData
  if (!data.context) data.context = { enabled: false, variable_selector: [] }
  data.context.enabled = val
  props.updateField('data.context.enabled', val)
  if (val && (!data.context.variable_selector || data.context.variable_selector.length < 2) && contextSourceOptions.value.length > 0) {
    const first = contextSourceOptions.value[0]
    const [nodeId, varKey] = first.key.split('|')
    data.context.variable_selector = [nodeId, varKey]
    props.updateField('data.context.variable_selector', [nodeId, varKey])
  }
}

function onContextSourceChange(key: string | null) {
  contextSourceKeyRef.value = key ?? ''
  const data = props.formData
  if (!data.context) data.context = { enabled: true, variable_selector: [] }
  if (!key || !key.includes('|')) {
    data.context.variable_selector = []
    props.updateField('data.context.variable_selector', [])
    return
  }
  const [nodeId, varKey] = key.split('|')
  if (!nodeId || !varKey) return
  data.context.variable_selector = [nodeId, varKey]
  props.updateField('data.context.variable_selector', [nodeId, varKey])
}
</script>

<style scoped>
.llm-node-config .model-select-and-config {
  margin-bottom: var(--config-gap-md);
}
.memory-section,
.context-section {
  margin-bottom: var(--config-gap-lg);
  padding: var(--config-gap-md);
  background: var(--config-section-bg);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
}
.memory-section .section-header {
  margin-bottom: var(--config-gap-sm);
}
.memory-window-size-item {
  margin-bottom: var(--config-gap-sm);
}
.memory-section .form-tip {
  margin-top: var(--config-gap-xs);
}
.context-section .section-header {
  margin-bottom: var(--config-gap-sm);
}
.context-source-item {
  margin-bottom: 0;
}
.context-source-item :deep(.el-form-item__label) {
  font-size: var(--config-title-size);
  color: var(--config-label-color);
}
.prompt-section {
  margin-top: var(--config-gap-lg);
  padding-top: var(--config-gap-md);
  border-top: 1px solid var(--config-section-border);
}
.llm-node-config .section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: var(--config-gap-sm);
}
.llm-node-config .section-header h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.section-title-wrap {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.inline-help-icon {
  font-size: 14px;
  color: var(--config-tip-color);
  cursor: help;
}
.model-personality-card {
  margin-top: var(--config-gap-sm);
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: color-mix(in srgb, var(--el-color-primary) 8%, transparent);
  border-radius: var(--config-section-radius);
  border-left: 3px solid var(--el-color-primary);
}
.model-personality-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--config-tip-color);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}
.model-personality-text {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--config-title-color);
  line-height: 1.45;
}
.llm-node-config .form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin-bottom: var(--config-gap-sm);
  line-height: 1.5;
}
.prompt-message-item {
  background: var(--config-section-bg);
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  margin-bottom: var(--config-gap-sm);
}
.llm-node-config :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
.llm-node-config :deep(.el-form-item__content) {
  width: 100%;
}
.prompt-message-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-sm);
}
.prompt-role-select {
  flex: 1 1 120px;
  width: auto;
  min-width: 0;
  max-width: 160px;
}
.prompt-message-actions {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  gap: var(--config-gap-xs);
}
.insert-var-trigger {
  display: inline-block;
}
.insert-var-trigger .btn-insert-var {
  margin-right: var(--config-gap-xs);
}
.btn-insert-var--icon-only {
  padding: var(--config-gap-xs);
  min-width: auto;
}
.btn-insert-var--icon-only .el-icon {
  margin-right: 0;
}
.empty-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  padding: var(--config-gap-sm) 0;
}
</style>
