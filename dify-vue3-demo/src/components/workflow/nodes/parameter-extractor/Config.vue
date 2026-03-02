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

    <div class="section">
      <ModelSelectAndConfig
        :model-id="formData.model?.name || ''"
        :temperature="formData.model?.completion_params?.temperature ?? 0.7"
        :model-meta="MODEL_META"
        :open-keys="modelOpenKeys"
        :disabled="!canEdit('data.model')"
        @update:model-id="onModelIdChange"
        @update:temperature="onTemperatureChange"
        @update:open-keys="modelOpenKeys = $event"
      />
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
        <div v-for="(p, idx) in parametersList" :key="idx" class="parameter-row">
          <el-input v-model="p.name" placeholder="参数名" size="small" :disabled="!canEdit('data.parameters')" class="param-name" @change="emitParameters" />
          <el-select v-model="p.type" placeholder="类型" size="small" :disabled="!canEdit('data.parameters')" style="width: 100px" @change="emitParameters">
            <el-option label="string" value="string" />
            <el-option label="number" value="number" />
            <el-option label="boolean" value="boolean" />
            <el-option label="array" value="array" />
            <el-option label="object" value="object" />
          </el-select>
          <el-input v-model="p.description" placeholder="说明（可选）" size="small" :disabled="!canEdit('data.parameters')" class="param-desc" @change="emitParameters" />
          <el-button type="danger" link size="small" :disabled="!canEdit('data.parameters')" @click="removeParameter(idx)">
            <el-icon><Delete /></el-icon>
          </el-button>
        </div>
      </div>
    </div>

    <div class="section">
      <h4>提取说明（可选）</h4>
      <el-input
        v-model="localInstruction"
        type="textarea"
        :rows="3"
        placeholder="补充说明，帮助模型更准确提取"
        :disabled="!canEdit('data.instruction')"
        @change="emitInstruction"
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
import { Plus, Delete } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import { MODEL_META } from '../shared/constants'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const modelOpenKeys = ref<string[]>([])

const formData = computed(() => props.formData ?? {})

const queryVariableSelector = computed(() => {
  const q = formData.value.query
  if (Array.isArray(q) && q.length >= 2) return [String(q[0]), String(q[1])]
  const sel = formData.value.query_variable_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])]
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
      type: p.type ?? 'string',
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

function onModelIdChange(id: string) {
  const m = { ...(formData.value.model || {}), name: id }
  if (!m.provider) m.provider = formData.value.model?.provider || ''
  if (!m.mode) m.mode = 'chat'
  if (!m.completion_params) m.completion_params = { temperature: 0.7 }
  props.updateField('data.model', m)
}

function onTemperatureChange(t: number) {
  const m = { ...(formData.value.model || {}) }
  if (!m.completion_params) m.completion_params = {}
  m.completion_params = { ...m.completion_params, temperature: t }
  props.updateField('data.model', m)
}

function emitParameters() {
  const payload = parametersList.value.map((p) => ({ name: p.name, type: p.type, description: p.description }))
  props.updateField('data.parameters', payload)
}

function addParameter() {
  if (!props.canEdit('data.parameters')) return
  parametersList.value.push({ name: '', type: 'string', description: '' })
  emitParameters()
}

function removeParameter(idx: number) {
  if (!props.canEdit('data.parameters') || idx < 0 || idx >= parametersList.value.length) return
  parametersList.value.splice(idx, 1)
  emitParameters()
}

function emitInstruction() {
  props.updateField('data.instruction', localInstruction.value)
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
  margin-bottom: 8px;
}
.section-header h4 {
  margin: 0;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
.parameters-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.parameter-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.param-name {
  width: 120px;
}
.param-desc {
  flex: 1;
}
</style>
