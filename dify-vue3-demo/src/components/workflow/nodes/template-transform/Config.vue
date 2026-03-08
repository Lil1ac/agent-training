<template>
  <div class="tt-node-config">
    <div class="section">
      <h4>模板内容</h4>
      <el-input
        type="textarea"
        :rows="6"
        v-model="localTemplate"
        :disabled="!canEdit('data.template')"
        placeholder="在此编写模板，可使用 {{variable_A}} 形式占位符"
        @change="onTemplateChange"
      />
      <p class="form-tip">
        模板会以字符串形式传给 Dify 的模板转换节点，变量名需和下方变量映射中的 <code>variable</code> 一致。
      </p>
    </div>

    <div class="section">
      <div class="section-header">
        <h4>变量映射</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.variables')"
          @click="addVariable"
        >
          新增变量
        </el-button>
      </div>
      <div v-if="variables.length === 0" class="empty-variables">
        暂无变量，请点击「新增变量」添加。
      </div>
      <div v-else class="variables-list">
        <div
          v-for="(item, index) in variables"
          :key="item._id"
          class="variable-row"
        >
          <div class="field-inline">
            <span class="field-label">变量名</span>
            <el-input
              v-model="item.variable"
              :disabled="!canEdit('data.variables')"
              placeholder="例如 variable_A"
              @change="emitVariables"
            />
          </div>
          <div class="field-inline">
            <span class="field-label">来源</span>
            <VariableSelector
              v-model="item.value_selector"
              :source-nodes="sourceNodes"
              @change="(val, type) => onValueSelectorChange(index, val, type)"
            />
          </div>
          <div class="row-actions">
            <el-button
              type="danger"
              link
              size="small"
              :disabled="!canEdit('data.variables')"
              @click="removeVariable(index)"
            >
              删除
            </el-button>
          </div>
        </div>
      </div>
      <p class="form-tip">
        Dify DSL 约定：<code>value_selector</code> 为 <code>[nodeId, field]</code>，例如 <code>["1772174873924","result"]</code>。
      </p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import VariableSelector from '../../VariableSelector.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const localTemplate = ref<string>('')

type LocalVar = {
  _id: string
  variable: string
  value_type?: string
  value_selector: [string, string]
}

/** 将选择器展示的类型（如 String、Array[Number]）转为 Dify value_type（如 string、array[number]） */
function normalizeValueType(uiType: string | undefined): string {
  if (!uiType || !String(uiType).trim()) return 'string'
  const t = String(uiType).trim().toLowerCase().replace(/\s/g, '')
  if (t === 'number') return 'number'
  if (t === 'boolean') return 'boolean'
  if (t === 'object') return 'object'
  if (t.includes('array') && t.includes('file')) return 'array[file]'
  if (t === 'array[string]') return 'array[string]'
  if (t === 'array[number]') return 'array[number]'
  if (t === 'array[object]') return 'array[object]'
  if (t === 'array[boolean]') return 'array[boolean]'
  if (t.startsWith('array')) return 'array[string]'
  return 'string'
}

const variables = ref<LocalVar[]>([])

const formData = computed(() => props.formData ?? {})

watch(
  formData,
  (fd) => {
    localTemplate.value = String(fd.template ?? '')
    const rawList = Array.isArray(fd.variables) ? fd.variables : []
    variables.value = rawList.map((v: any, idx: number) => ({
      _id: v._id || `${idx}_${Date.now()}`,
      variable: String(v.variable ?? ''),
      value_type: v.value_type,
      value_selector: Array.isArray(v.value_selector) && v.value_selector.length >= 2
        ? [String(v.value_selector[0]), String(v.value_selector[1])]
        : ['', '']
    }))
  },
  { immediate: true, deep: true }
)

const canEdit = (path: string) => props.canEdit(path)

const onTemplateChange = (val: string) => {
  props.updateField('data.template', val ?? '')
}

const emitVariables = () => {
  const payload = variables.value.map(v => ({
    variable: v.variable,
    value_type: v.value_type ?? 'string',
    value_selector: v.value_selector
  }))
  props.updateField('data.variables', payload)
}

const addVariable = () => {
  if (!canEdit('data.variables')) return
  variables.value.push({
    _id: `${Date.now()}_${variables.value.length}`,
    variable: '',
    value_type: 'string',
    value_selector: ['', '']
  })
  emitVariables()
}

const removeVariable = (index: number) => {
  if (!canEdit('data.variables')) return
  variables.value.splice(index, 1)
  emitVariables()
}

const onValueSelectorChange = (index: number, val: [string, string], variableType?: string) => {
  if (variables.value[index]) {
    variables.value[index].value_selector = val
    if (variableType !== undefined) variables.value[index].value_type = normalizeValueType(variableType)
  }
  emitVariables()
}
</script>

<style scoped>
.tt-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}

.tt-node-config .section {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-lg);
}
.tt-node-config .section:last-child {
  margin-bottom: 0;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.section h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}

.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.5;
}

.variables-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-md);
}

.variable-row {
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  background: var(--config-section-bg);
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}

.field-inline {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
}

.field-label {
  flex-shrink: 0;
  width: 54px;
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}

.row-actions {
  display: flex;
  justify-content: flex-end;
}

.empty-variables {
  padding: var(--config-gap-md);
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  border-radius: var(--config-section-radius);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-empty-border);
}
</style>

