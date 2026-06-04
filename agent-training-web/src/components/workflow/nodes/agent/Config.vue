<template>
  <div class="agent-node-config">
    <el-form-item label="AGENT 策略" required>
      <el-select
        :model-value="agentStrategyOption"
        placeholder="选择策略"
        style="width: 100%"
        :disabled="!canEdit('data.agent_strategy_name')"
        clearable
        @update:model-value="onAgentStrategyChange"
      >
        <el-option label="Function Calling" value="function_calling" />
        <el-option label="ReAct" value="ReAct" />
      </el-select>
    </el-form-item>
    <div class="model-select-and-config">
      <ModelSelectAndConfig
        :model-id="agentModelName"
        :temperature="agentModelTemperature"
        :model-meta="MODEL_META"
        :completion-params="agentCompletionParams"
        :disabled="!canEdit('data.agent_parameters.model')"
        @update:model-id="onAgentModelChange"
        @update:temperature="onAgentModelTemperatureChange"
        @update:completion-params="onAgentCompletionParamsChange"
      />
      <div v-if="agentModelPersonalityText" class="model-personality-card">
        <span class="model-personality-label">💡 模型特点</span>
        <p class="model-personality-text">{{ agentModelPersonalityText }}</p>
      </div>
    </div>
    <el-form-item label="工具列表" required>
      <div class="agent-tools-section">
        <div class="section-header">
          <span class="section-hint">选择工具后添加，可添加多个</span>
          <el-select
            v-model="agentToolSelectValue"
            placeholder="选择要添加的工具"
            size="small"
            class="agent-tool-select"
            :disabled="!canEdit('data.agent_parameters.tools')"
            clearable
            @change="(v: string) => v && addAgentToolByType(v)"
          >
            <el-option v-for="t in workflowToolsList" :key="t.id" :label="t.label" :value="t.id" />
          </el-select>
        </div>
        <div v-if="agentToolsList.length === 0" class="empty-tip">暂无工具，请从上方下拉选择并添加</div>
        <div v-for="(tool, idx) in agentToolsList" :key="idx" class="agent-tool-card">
          <div class="agent-tool-item">
            <span class="agent-tool-name">{{ getAgentToolDisplayName(tool, Number(idx)) }}</span>
            <el-button type="danger" link size="small" :disabled="!canEdit('data.agent_parameters.tools')" @click="removeAgentTool(Number(idx))">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <div v-if="isTimeTool(tool)" class="agent-tool-settings">
            <el-form-item label="格式">
              <el-input
                :model-value="getTimeToolFormat(tool)"
                size="small"
                placeholder="strftime 格式，如 %Y-%m-%d %H:%M:%S"
                :disabled="!canEdit('data.agent_parameters.tools')"
                @update:model-value="(v: string) => setTimeToolFormat(Number(idx), v)"
              />
            </el-form-item>
            <el-form-item label="时区">
              <el-select
                :model-value="getTimeToolTimezone(tool)"
                size="small"
                placeholder="时区"
                style="width: 100%"
                :disabled="!canEdit('data.agent_parameters.tools')"
                clearable
                @update:model-value="(v: string) => setTimeToolTimezone(Number(idx), v)"
              >
                <el-option v-for="opt in TIMEZONE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
              </el-select>
            </el-form-item>
          </div>
        </div>
      </div>
    </el-form-item>
    <el-form-item label="指令" required>
      <div class="textarea-with-insert">
        <VariableChipInput
          ref="instructionChipRef"
          :model-value="agentInstructionValue"
          :variable-groups="variableGroups"
          placeholder="在这里写你的提示词，支持 {{#节点ID.变量名#}}"
          :disabled="!canEdit('data.agent_parameters.instruction')"
          :rows="3"
          @update:model-value="(v: string) => updateAgentParam('instruction', v)"
        />
        <el-popover v-model:visible="insertVarPopoverVisible.agent_instruction" placement="bottom-start" :width="300" trigger="manual" popper-class="prompt-variable-popover">
          <template #reference>
            <el-button link type="primary" size="small" class="btn-insert-var btn-insert-var--icon-only" :disabled="!canEdit('data.agent_parameters.instruction')" title="插入变量" @click="toggleInsertVarPopover('agent_instruction')">
              <el-icon><Operation /></el-icon>
            </el-button>
          </template>
          <InsertVariablePopover
            :variable-groups="variableGroups"
            @select="(nodeId, varKey) => insertVarIntoCurrentTarget('agent_instruction', nodeId, varKey)"
            @close="closeInsertVarPopover('agent_instruction')"
          />
        </el-popover>
      </div>
    </el-form-item>
    <el-form-item label="上下文">
      <el-button type="primary" link size="small" disabled>( 设置变量值 ) 待适配</el-button>
    </el-form-item>
    <el-form-item label="查询" required>
      <div class="textarea-with-insert">
        <VariableChipInput
          ref="queryChipRef"
          :model-value="agentQueryValue"
          :variable-groups="variableGroups"
          placeholder="用户查询或输入，支持 {{#节点ID.变量名#}}"
          :disabled="!canEdit('data.agent_parameters.query')"
          :rows="2"
          @update:model-value="(v: string) => updateAgentParam('query', v)"
        />
        <el-popover v-model:visible="insertVarPopoverVisible.agent_query" placement="bottom-start" :width="300" trigger="manual" popper-class="prompt-variable-popover">
          <template #reference>
            <el-button link type="primary" size="small" class="btn-insert-var btn-insert-var--icon-only" :disabled="!canEdit('data.agent_parameters.query')" title="插入变量" @click="toggleInsertVarPopover('agent_query')">
              <el-icon><Operation /></el-icon>
            </el-button>
          </template>
          <InsertVariablePopover
            :variable-groups="variableGroups"
            @select="(nodeId, varKey) => insertVarIntoCurrentTarget('agent_query', nodeId, varKey)"
            @close="closeInsertVarPopover('agent_query')"
          />
        </el-popover>
      </div>
    </el-form-item>
    <el-form-item label="最大迭代次数" required>
      <el-input-number
        v-model="agentMaxIterations"
        :min="1"
        :max="20"
        :disabled="!canEdit('data.agent_parameters.max_iterations')"
        @change="(val: number) => updateAgentParamNumber('max_iterations', val)"
      />
    </el-form-item>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed } from 'vue'
import { Delete, Operation } from '@element-plus/icons-vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import { MODEL_META, getDefaultAgentModelValue, DEFAULT_LLM_MODEL_NAME, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import { getWorkflowToolsList, getWorkflowToolById, toAgentToolItem, getToolDisplayLabel, TIMEZONE_OPTIONS } from '../../tools'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  variableGroups: VariableGroup[]
}>()

const workflowToolsList = getWorkflowToolsList()
const agentToolSelectValue = ref('')
const insertVarPopoverVisible = reactive<Record<string, boolean>>({ agent_instruction: false, agent_query: false })
const insertVarTarget = ref<'agent_instruction' | 'agent_query' | null>(null)

function ensureAgentModelValue() {
  const data = props.formData
  if (!data) return
  if (!data.agent_parameters) data.agent_parameters = {}
  let m = data.agent_parameters.model
  if (!m || typeof m.value !== 'object') {
    m = {
      type: 'constant',
      value: getDefaultAgentModelValue()
    }
    data.agent_parameters.model = m
  }
  const v = m?.value as any
  if (v && !v.completion_params) v.completion_params = { ...DEFAULT_COMPLETION_PARAMS }
}

const agentStrategyOption = computed({
  get: () => props.formData?.agent_strategy_name || 'function_calling',
  set: (v: string) => {
    const data = props.formData
    if (!data) return
    if (v === 'ReAct') {
      data.agent_strategy_name = 'ReAct'
      data.agent_strategy_label = 'ReAct'
      props.updateField('data.agent_strategy_name', 'ReAct')
      props.updateField('data.agent_strategy_label', 'ReAct')
    } else {
      data.agent_strategy_name = v
      data.agent_strategy_label = 'FunctionCalling'
      props.updateField('data.agent_strategy_name', v)
      props.updateField('data.agent_strategy_label', 'FunctionCalling')
    }
  }
})

const agentModelName = computed({
  get: () => {
    const p = props.formData?.agent_parameters?.model?.value
    return p?.model || DEFAULT_LLM_MODEL_NAME
  },
  set: (v: string) => {
    ensureAgentModelValue()
    const val = props.formData?.agent_parameters?.model?.value as any
    if (!val) return
    val.model = v
    props.updateField('data.agent_parameters.model', props.formData?.agent_parameters?.model)
  }
})

const agentModelTemperature = computed({
  get: () => {
    ensureAgentModelValue()
    const cp = props.formData?.agent_parameters?.model?.value?.completion_params
    return cp?.temperature ?? 0.7
  },
  set: (v: number) => {
    ensureAgentModelValue()
    const val = props.formData?.agent_parameters?.model?.value as any
    if (!val) return
    if (!val.completion_params) val.completion_params = {}
    val.completion_params.temperature = v
    props.updateField('data.agent_parameters.model', props.formData?.agent_parameters?.model)
  }
})

/** Agent 模型 completion_params，供配置弹窗绑定 */
const agentCompletionParams = computed(() => {
  ensureAgentModelValue()
  return props.formData?.agent_parameters?.model?.value?.completion_params ?? null
})

/** 模型性格卡片文案（与 LLM 节点一致，引导选型） */
const agentModelPersonalityText = computed(() => {
  const id = agentModelName.value || ''
  return (id && MODEL_META[id]?.personality) ? MODEL_META[id].personality! : ''
})

const agentToolsList = computed(() => {
  const p = props.formData?.agent_parameters?.tools
  if (!p?.value || !Array.isArray(p.value)) return []
  return p.value
})

const agentInstructionValue = computed({
  get: () => {
    const p = props.formData?.agent_parameters?.instruction
    return typeof p?.value === 'string' ? p.value : ''
  },
  set: (v: string) => {
    const data = props.formData
    if (!data) return
    if (!data.agent_parameters) data.agent_parameters = {}
    if (!data.agent_parameters.instruction) data.agent_parameters.instruction = { type: 'constant', value: '' }
    data.agent_parameters.instruction.value = v ?? ''
    props.updateField('data.agent_parameters.instruction', data.agent_parameters.instruction)
  }
})

const agentQueryValue = computed({
  get: () => {
    const p = props.formData?.agent_parameters?.query
    return typeof p?.value === 'string' ? p.value : ''
  },
  set: (v: string) => {
    const data = props.formData
    if (!data) return
    if (!data.agent_parameters) data.agent_parameters = {}
    if (!data.agent_parameters.query) data.agent_parameters.query = { type: 'constant', value: '' }
    data.agent_parameters.query.value = v ?? ''
    props.updateField('data.agent_parameters.query', data.agent_parameters.query)
  }
})

const agentMaxIterations = computed({
  get: () => {
    const p = props.formData?.agent_parameters?.max_iterations
    if (p?.value == null) return 3
    return typeof p.value === 'number' ? p.value : 3
  },
  set: (v: number) => updateAgentParamNumber('max_iterations', v)
})

function onAgentStrategyChange(value: string) {
  agentStrategyOption.value = value
}

function onAgentModelChange(val: string) {
  agentModelName.value = val
}

function onAgentModelTemperatureChange(val: number) {
  agentModelTemperature.value = val
}

function onAgentCompletionParamsChange(params: Record<string, number | boolean | undefined>) {
  ensureAgentModelValue()
  const val = props.formData?.agent_parameters?.model?.value as any
  if (!val) return
  if (!val.completion_params) val.completion_params = {}
  Object.assign(val.completion_params, params)
  props.updateField('data.agent_parameters.model', props.formData?.agent_parameters?.model)
}

function addAgentToolByType(toolId: string) {
  const def = getWorkflowToolById(toolId)
  if (!def) return
  const data = props.formData
  if (!data) return
  if (!data.agent_parameters) data.agent_parameters = {}
  if (!data.agent_parameters.tools) data.agent_parameters.tools = { type: 'constant', value: [] }
  const list = data.agent_parameters.tools.value as any[]
  list.push(toAgentToolItem(def))
  agentToolSelectValue.value = ''
  props.updateField('data.agent_parameters.tools', data.agent_parameters.tools)
}

function getAgentToolDisplayName(tool: any, idx?: number): string {
  if (!tool) return ''
  const name =
    getToolDisplayLabel(tool.provider_name ?? '', tool.tool_name ?? '') ||
    tool.tool_label ||
    tool.tool_name ||
    ''
  return name || `工具 ${Number(idx ?? 0) + 1}` 
}

function isTimeTool(tool: any) {
  return tool?.provider_name === 'time' && tool?.tool_name === 'current_time'
}

function getTimeToolFormat(tool: any) {
  return tool?.settings?.format?.value?.value ?? '%Y-%m-%d %H:%M:%S'
}

function setTimeToolFormat(index: number, value: string) {
  const list = props.formData?.agent_parameters?.tools?.value as any[]
  if (!list?.[index]) return
  const t = list[index]
  if (!t.settings) t.settings = {}
  if (!t.settings.format) t.settings.format = { value: { type: 'mixed', value: '%Y-%m-%d %H:%M:%S' } }
  t.settings.format.value.value = value ?? '%Y-%m-%d %H:%M:%S'
  props.updateField('data.agent_parameters.tools', props.formData?.agent_parameters?.tools)
}

function getTimeToolTimezone(tool: any) {
  return tool?.settings?.timezone?.value?.value ?? 'Asia/Shanghai'
}

function setTimeToolTimezone(index: number, value: string) {
  const list = props.formData?.agent_parameters?.tools?.value as any[]
  if (!list?.[index]) return
  const t = list[index]
  if (!t.settings) t.settings = {}
  if (!t.settings.timezone) t.settings.timezone = { value: { type: 'constant', value: 'Asia/Shanghai' } }
  t.settings.timezone.value.value = value ?? 'Asia/Shanghai'
  props.updateField('data.agent_parameters.tools', props.formData?.agent_parameters?.tools)
}

function removeAgentTool(index: number) {
  const list = (props.formData?.agent_parameters?.tools?.value as any[]) || []
  list.splice(index, 1)
  props.updateField('data.agent_parameters.tools', { type: 'constant', value: [...list] })
}

function updateAgentParamNumber(key: string, value: number) {
  const data = props.formData
  if (!data) return
  if (!data.agent_parameters) data.agent_parameters = {}
  const current = data.agent_parameters[key]
  const next = { type: (current?.type ?? 'constant'), value }
  data.agent_parameters[key] = next
  props.updateField(`data.agent_parameters.${key}`, next)
}

function updateAgentParam(key: string, value: string) {
  const data = props.formData
  const current = data?.agent_parameters?.[key]
  const next = { type: (current?.type ?? 'constant'), value: value ?? '' }
  if (data?.agent_parameters) data.agent_parameters[key] = next
  props.updateField(`data.agent_parameters.${key}`, next)
}

function toggleInsertVarPopover(target: 'agent_instruction' | 'agent_query') {
  const next = !insertVarPopoverVisible[target]
  insertVarPopoverVisible.agent_instruction = false
  insertVarPopoverVisible.agent_query = false
  if (next) {
    insertVarTarget.value = target
    insertVarPopoverVisible[target] = true
  } else {
    insertVarTarget.value = null
  }
}

function closeInsertVarPopover(target: 'agent_instruction' | 'agent_query') {
  insertVarPopoverVisible[target] = false
  insertVarTarget.value = null
}

const instructionChipRef = ref<InstanceType<typeof VariableChipInput> | null>(null)
const queryChipRef = ref<InstanceType<typeof VariableChipInput> | null>(null)

function insertVarIntoCurrentTarget(target: 'agent_instruction' | 'agent_query', nodeId: string, varKey: string) {
  const refStr = `{{#${nodeId}.${varKey}#}}`
  const chip = target === 'agent_instruction' ? instructionChipRef.value : queryChipRef.value
  if (chip?.insertAtCursor) {
    chip.insertAtCursor(refStr)
  } else if (target === 'agent_instruction') {
    agentInstructionValue.value = (agentInstructionValue.value || '') + refStr
    props.updateField('data.agent_parameters.instruction', props.formData?.agent_parameters?.instruction)
  } else if (target === 'agent_query') {
    agentQueryValue.value = (agentQueryValue.value || '') + refStr
    props.updateField('data.agent_parameters.query', props.formData?.agent_parameters?.query)
  }
  insertVarPopoverVisible.agent_instruction = false
  insertVarPopoverVisible.agent_query = false
  insertVarTarget.value = null
}

</script>

<style scoped>
.model-select-and-config {
  margin-bottom: var(--config-gap-md);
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
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-md);
}
.section-hint {
  flex: 1 1 140px;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
}
.agent-tool-select {
  flex: 1 1 160px;
  width: auto;
  min-width: 0;
}
.agent-tools-section {
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  padding: var(--config-section-padding);
  background: var(--config-section-bg);
}
.agent-tool-card {
  margin-top: var(--config-gap-sm);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  overflow: hidden;
  background: var(--config-panel-bg);
}
.agent-tool-card .agent-tool-item {
  margin-top: 0;
  border: none;
  border-radius: 0;
  border-bottom: 1px solid var(--config-section-border);
}
.agent-tool-card .agent-tool-settings {
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: var(--config-section-bg);
}
.agent-tool-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--config-gap-sm) var(--config-gap-sm);
  background: var(--config-panel-bg);
}
.agent-tool-name {
  font-size: var(--config-title-size);
  color: var(--config-title-color);
}
.empty-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  padding: var(--config-gap-sm) 0;
}
.textarea-with-insert {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-xs);
  width: 100%;
  min-width: 0;
}
.textarea-with-insert .btn-insert-var {
  align-self: flex-start;
}
.btn-insert-var--icon-only {
  padding: var(--config-gap-xs);
  min-width: auto;
}
.btn-insert-var--icon-only .el-icon {
  margin-right: 0;
}
.agent-node-config :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
.agent-node-config :deep(.el-form-item__content) {
  width: 100%;
}
.agent-node-config .section-header {
  margin-bottom: var(--config-gap-sm);
}
.agent-node-config .section-header h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
</style>
