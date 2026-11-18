<template>
  <div class="parameter-extractor-config">
    <p class="form-tip">使用 LLM 从输入文本中提取结构化参数，输出为 result 对象。与 Dify 参数提取节点一致。</p>

    <div class="section">
      <h4>待提取输入</h4>
      <VariableSelector
        :model-value="queryVariableSelector"
        :source-nodes="sourceNodes"
        @update:model-value="onQueryVariableChange"
      />
    </div>

    <div class="section model-select-section">
      <ModelSelectAndConfig
        :selection="{ provider: formData.model?.provider, model: formData.model?.name }"
        :completion-params="formData.model?.completion_params"
        :disabled="!canEdit('data.model')"
        @select="onModelChange"
        @update:temperature="onTemperatureChange"
        @update:completion-params="onCompletionParamsChange"
      />
      <p class="form-tip form-tip--model">模型参数（含最大生成长度/token）可在「配置参数」中设置。</p>
      <div v-if="modelPersonalityText" class="model-personality-card">
        <span class="model-personality-label">💡 模型特点</span>
        <p class="model-personality-text">{{ modelPersonalityText }}</p>
      </div>
    </div>

    <div class="section">
      <div class="section-header">
        <h4>提取参数</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.parameters')"
          @click="addParameter"
        >
          <el-icon><Plus /></el-icon> 添加参数
        </el-button>
      </div>
      <p class="form-tip">定义要提取的字段名、类型及说明，供模型识别。</p>
      <div v-if="parametersList.length === 0" class="empty-tip">暂无参数，点击「添加参数」</div>
      <div v-else class="parameters-list">
        <div v-for="(p, idx) in parametersList" :key="idx" class="parameter-block">
          <div class="parameter-row">
            <el-input v-model="p.name" placeholder="参数名" size="small" :disabled="!canEdit('data.parameters')" class="param-name" @change="emitParameters" />
            <el-select v-model="p.type" placeholder="类型" size="small" :disabled="!canEdit('data.parameters')" class="param-type" @change="emitParameters">
              <el-option label="String" value="String" />
              <el-option label="Number" value="Number" />
              <el-option label="Boolean" value="Boolean" />
              <el-option label="Array[String]" value="Array[String]" />
              <el-option label="Array[Number]" value="Array[Number]" />
              <el-option label="Array[Object]" value="Array[Object]" />
              <el-option label="Array[Boolean]" value="Array[Boolean]" />
            </el-select>
            <el-button type="danger" link size="small" :disabled="!canEdit('data.parameters')" class="param-remove" title="删除参数" @click="removeParameter(idx)">
              <el-icon><Delete /></el-icon>
              删除
            </el-button>
          </div>
          <el-input v-model="p.description" placeholder="说明（可选）" size="small" :disabled="!canEdit('data.parameters')" type="textarea" :rows="2" class="param-desc" @change="emitParameters" />
        </div>
      </div>
    </div>

    <div class="section">
      <div class="section-header-row">
        <h4>提取说明（可选）</h4>
        <el-popover
          v-model:visible="insertVarPopoverVisible"
          placement="bottom-start"
          :width="300"
          trigger="manual"
          popper-class="prompt-variable-popover"
        >
          <template #reference>
            <el-button
              link
              type="primary"
              size="small"
              class="btn-insert-var"
              title="插入变量"
              :disabled="!canEdit('data.instruction')"
              @click="insertVarPopoverVisible = !insertVarPopoverVisible"
            >
              <el-icon><Operation /></el-icon>
              插入变量
            </el-button>
          </template>
          <InsertVariablePopover
            :variable-groups="variableGroups"
            @select="onInsertVariable"
            @close="insertVarPopoverVisible = false"
          />
        </el-popover>
      </div>
      <VariableChipInput
        ref="chipInputRef"
        :model-value="localInstruction"
        :variable-groups="variableGroups"
        placeholder="补充说明，帮助模型更准确提取；可插入上游节点变量"
        :disabled="!canEdit('data.instruction')"
        :rows="4"
        @update:model-value="onInstructionInput"
      />
    </div>

    <div class="section">
      <h4>推理模式</h4>
      <el-select
        :model-value="formData.reasoning_mode"
        placeholder="选择模式"
        style="width: 100%"
        :disabled="!canEdit('data.reasoning_mode')"
        @update:model-value="(v: string) => updateField('data.reasoning_mode', v)"
      >
        <el-option label="function_call" value="function_call" />
        <el-option label="prompt" value="prompt" />
      </el-select>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { Plus, Delete, Operation } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import VariableChipInput from '../shared/VariableChipInput.vue'
import InsertVariablePopover from '../shared/InsertVariablePopover.vue'
import { getModelPersonality, DEFAULT_COMPLETION_PARAMS } from '@/config/defaultModel'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import { normalizeParamType } from './meta'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
  variableGroups?: VariableGroup[]
}>()

const insertVarPopoverVisible = ref(false)
const variableGroups = computed(() => props.variableGroups ?? [])

const formData = computed(() => props.formData ?? {})

/** 模型性格卡片文案（与 LLM 节点一致） */
const modelPersonalityText = computed(() => {
  const model = props.formData?.model
  return getModelPersonality(model?.provider, model?.name)
})

const queryVariableSelector = computed<[string, string]>(() => {
  const q = formData.value.query
  if (Array.isArray(q) && q.length >= 2) {
    let nodeId = String(q[0]), varKey = String(q[1])
    if (nodeId === 'sys' && varKey.startsWith('sys.')) varKey = varKey.slice(4)
    return [nodeId, varKey]
  }
  const sel = formData.value.query_variable_selector
  if (Array.isArray(sel) && sel.length >= 2) {
    let nodeId = String(sel[0]), varKey = String(sel[1])
    if (nodeId === 'sys' && varKey.startsWith('sys.')) varKey = varKey.slice(4)
    return [nodeId, varKey]
  }
  return ['', '']
})

const localInstruction = ref('')

const parametersList = ref<{ name: string; type: string; description: string }[]>([])

watch(
  () => props.formData?.parameters,
  (params) => {
    if (!Array.isArray(params) || params.length === 0) {
      parametersList.value = []
      return
    }
    parametersList.value = params.map((p: any) => ({
      name: p.name ?? '',
      type: normalizeParamType(p.type ?? 'String'),
      description: p.description ?? ''
    }))
  },
  { immediate: true, deep: true }
)

watch(
  () => props.formData?.instruction,
  (v) => {
    localInstruction.value = v ?? ''
  },
  { immediate: true }
)

function onQueryVariableChange(val: [string, string]) {
  const arr = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : []
  props.updateField('data.query', arr)
}

function onModelChange(selection: WorkflowModel) {
  const m = { ...formData.value.model, provider: selection.provider, name: selection.model, mode: selection.mode }
  m.completion_params = { ...DEFAULT_COMPLETION_PARAMS, ...(m.completion_params || {}) }
  props.updateField('data.model', m)
}

function onTemperatureChange(t: number) {
  const m = { ...(formData.value.model || {}) }
  if (!m.completion_params) m.completion_params = {}
  m.completion_params = { ...m.completion_params, temperature: t }
  props.updateField('data.model', m)
}

function onCompletionParamsChange(params: Record<string, number | boolean | undefined>) {
  const m = { ...(formData.value.model || {}) }
  if (!m.completion_params) m.completion_params = {}
  Object.assign(m.completion_params, params)
  props.updateField('data.model', m)
}

function emitParameters() {
  const payload = parametersList.value.map((p) => ({ name: p.name, type: p.type, description: p.description }))
  props.updateField('data.parameters', payload)
}

function addParameter() {
  if (!props.canEdit('data.parameters')) return
  parametersList.value.push({ name: '', type: 'String', description: '' })
  emitParameters()
}

function removeParameter(idx: number) {
  if (!props.canEdit('data.parameters') || idx < 0 || idx >= parametersList.value.length) return
  parametersList.value.splice(idx, 1)
  emitParameters()
}

function onInstructionInput(v: string) {
  localInstruction.value = v
  props.updateField('data.instruction', v)
}

const chipInputRef = ref<InstanceType<typeof VariableChipInput> | null>(null)

function onInsertVariable(nodeId: string, varKey: string) {
  const refStr = `{{#${nodeId}.${varKey}#}}`
  if (chipInputRef.value?.insertAtCursor) {
    chipInputRef.value.insertAtCursor(refStr)
  } else {
    const current = localInstruction.value
    localInstruction.value = current + refStr
    props.updateField('data.instruction', localInstruction.value)
  }
  insertVarPopoverVisible.value = false
}
</script>

<style scoped>
.parameter-extractor-config {
  margin-top: 8px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 10px 0;
}
.form-tip--model {
  margin-top: 4px;
  margin-bottom: 8px;
}
.section {
  margin-bottom: 16px;
}
.section h4 {
  margin: 0 0 8px 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: 8px;
}
.section-header h4 {
  margin: 0;
}
.section-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}
.section-header-row h4 {
  margin: 0;
}
.model-select-section {
  margin-bottom: var(--config-gap-md, 12px);
}
.model-personality-card {
  margin-top: var(--config-gap-sm, 8px);
  padding: var(--config-gap-sm, 8px) var(--config-gap-md, 12px);
  background: color-mix(in srgb, var(--el-color-primary) 8%, transparent);
  border-radius: var(--config-section-radius, 8px);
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
.btn-insert-var {
  padding: 2px 6px;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
.parameters-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.parameter-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: var(--config-gap-md);
  background: var(--config-section-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
}
.parameter-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(112px, 0.75fr) auto;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.param-name {
  width: 100%;
  min-width: 0;
}
.param-type {
  width: 100%;
  min-width: 0;
}
.param-remove {
  justify-self: end;
  width: auto;
}
.param-desc {
  width: 100%;
}
.param-desc :deep(.el-textarea__inner) {
  min-height: 52px;
}
</style>
