<template>
  <div class="llm-node-config">
    <div class="model-select-and-config">
      <ModelSelectAndConfig
        :model-id="formData.model?.name || ''"
        :temperature="formData.model?.completion_params?.temperature ?? 0.7"
        :model-meta="MODEL_META"
        :open-keys="modelConfigOpenKeys"
        :disabled="!canEdit('data.model.name')"
        @update:model-id="onModelIdChange"
        @update:temperature="onTemperatureChange"
        @update:open-keys="setModelConfigOpenKeys"
      />
    </div>
    <div class="prompt-section">
      <div class="section-header">
        <h4>上下文 (Prompt)</h4>
        <el-button link type="primary" size="small" @click="addPromptMessage" :disabled="!canAddPromptMessage">
          <el-icon><Plus /></el-icon> 添加消息
        </el-button>
      </div>
      <div class="form-tip" v-pre>支持变量引用，例如: {{#节点ID.变量名#}}</div>
      <div v-for="(msg, idx) in (formData.prompt_template || [])" :key="msg.id || idx" class="prompt-message-item">
        <div class="prompt-message-header">
          <el-select
            v-model="msg.role"
            size="small"
            placeholder="角色"
            style="width: 120px"
            :disabled="!canAddPromptMessage"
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
import { ref, reactive, computed } from 'vue'
import { Plus, Delete, CopyDocument, Operation } from '@element-plus/icons-vue'
import ModelSelectAndConfig from './ModelSelectAndConfig.vue'
import InsertVariablePopover from './InsertVariablePopover.vue'
import VariableChipInput from './VariableChipInput.vue'
import { MODEL_META } from './constants'
import type { VariableGroup } from '../composables/usePromptVariableGroups'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  variableGroups: VariableGroup[]
}>()

const formData = computed(() => props.formData ?? {})

const modelConfigOpenKeys = ref<string[]>([])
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
      id: item.id && typeof item.id === 'string' ? item.id : crypto.randomUUID()
    }
  }
  return { role: 'system', text: '', id: crypto.randomUUID() }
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
    id: crypto.randomUUID()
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
  const copy = { ...list[index], id: crypto.randomUUID() }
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

function insertPromptVariable(nodeId: string, varKey: string) {
  const idx = activeVariablePopoverIdx.value
  const data = props.formData
  if (idx == null || !data?.prompt_template?.[idx]) return
  const refStr = `{{#${nodeId}.${varKey}#}}`
  const msg = data.prompt_template[idx]
  msg.text = (msg.text || '') + refStr
  props.updateField('data.prompt_template', data.prompt_template)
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

function setModelConfigOpenKeys(v: string[]) {
  modelConfigOpenKeys.value = v
}
</script>

<style scoped>
.model-select-and-config {
  margin-bottom: 8px;
}
.prompt-section {
  margin-top: 10px;
}
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}
.section-header h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #606266;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 8px;
}
.prompt-message-item {
  background: #f8fafc;
  padding: 10px;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
  margin-bottom: 8px;
}
.llm-node-config :deep(.el-form-item__content) {
  width: 100%;
}
.prompt-message-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.prompt-message-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
.insert-var-trigger {
  display: inline-block;
}
.insert-var-trigger .btn-insert-var {
  margin-right: 4px;
}
.btn-insert-var--icon-only {
  padding: 4px;
  min-width: auto;
}
.btn-insert-var--icon-only .el-icon {
  margin-right: 0;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
</style>
