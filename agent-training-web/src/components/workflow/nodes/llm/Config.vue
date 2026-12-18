<template>
  <div class="llm-node-config">
    <div class="model-select-and-config">
      <ModelSelectAndConfig
        :selection="{ provider: formData.model?.provider, model: formData.model?.name }"
        :completion-params="formData.model?.completion_params"
        :disabled="!canEdit('data.model.name')"
        @select="onModelChange"
        @update:temperature="onTemperatureChange"
        @update:completion-params="onCompletionParamsChange"
      />
    </div>
    <NativeChatWindow v-if="isChatWorkflow || practiceContext" :value="formData.history_turns"
      :disabled="!canEdit('data.history_turns')" @change="updateField('data.history_turns', $event)" />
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
        <h4>提示词</h4>
        <el-button link type="primary" size="small" @click="addPromptMessage" :disabled="!canAddPromptMessage">
          <el-icon><Plus /></el-icon> 添加消息
        </el-button>
      </div>
      <div class="form-tip" v-pre>用「插入变量」引用上游输出或已启用的上下文。</div>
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
import {usePracticeContext} from '../../composables/usePracticeContext'
const practiceContext=usePracticeContext()
import NativeChatWindow from '../shared/NativeChatWindow.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import { completionForModel, isEcnuChat } from '@/config/modelParameters'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import type { VariableGroup, VariableOption } from '../../composables/usePromptVariableGroups'
import { randomUUID } from '@/utils/uuid'

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    variableGroups: VariableGroup[]
    /** 是否为聊天工作流（chat），为 true 时显示记忆配置 */
    isChatWorkflow?: boolean
    /** 当前编辑的节点 id，用于上下文来源中排除自身，避免自引用 */
    nodeId?: string
  }>(),
  { isChatWorkflow: false, nodeId: '' }
)

const formData = computed(() => props.formData ?? {})

const contextEnabled = computed({
  get: () => Boolean(props.formData?.context?.enabled),
  set: () => {}
})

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

function onModelChange(selection: WorkflowModel) {
  props.updateField('data.model', {
    ...props.formData.model,
    provider: selection.provider,
    name: selection.model,
    mode: selection.mode,
    completion_params: completionForModel(selection.provider, selection.model, props.formData.model?.completion_params)
  })
}

function onTemperatureChange(val: number) {
  const data = props.formData
  if (data?.model?.completion_params) data.model.completion_params.temperature = val
  props.updateField('data.model.completion_params.temperature', val)
}

function onCompletionParamsChange(params: Record<string, number | boolean | undefined>) {
  const data = props.formData
  if (!data?.model) return
  // 切换校方配置后不再合并旧的 Top K、种子等字段。
  data.model.completion_params = isEcnuChat(data.model.provider, data.model.name)
    ? completionForModel(data.model.provider, data.model.name, params)
    : { ...data.model.completion_params, ...params }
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
.context-section {
  margin-bottom: var(--config-gap-lg);
  padding: var(--config-gap-md);
  background: var(--config-section-bg);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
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
