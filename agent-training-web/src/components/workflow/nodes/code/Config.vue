<template>
  <div class="code-node-config">
    <div class="section">
      <h4>代码语言</h4>
      <el-select
        v-model="localLanguage"
        :disabled="!canEdit('data.code_language')"
        placeholder="选择语言"
        style="width: 100%"
        @change="onLanguageChange"
      >
        <el-option label="Python 3" value="python3" />
        <el-option label="JavaScript" value="javascript" />
      </el-select>
    </div>

    <div class="section">
      <h4>代码</h4>
      <div class="code-editor-wrap">
        <codemirror
          :key="localLanguage"
          v-model="localCode"
          placeholder="输入代码片段，可通过 variables 使用上游变量"
          :style="{ minHeight: '280px' }"
          :disabled="!canEdit('data.code')"
          :indent-with-tab="true"
          :tab-size="4"
          :extensions="codeEditorExtensions"
          @update:model-value="onCodeChange"
        />
      </div>
      <p class="form-tip">
        代码中可通过变量名直接使用上方「输入变量」中的值；输出需符合 outputs 结构。
      </p>
    </div>

    <div class="section">
      <div class="section-header">
        <h4>输入变量</h4>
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
        暂无输入变量，可点击「新增变量」从上游节点选择。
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
              placeholder="例如 input_text"
              @change="emitVariables"
            />
          </div>
          <div class="field-inline">
            <span class="field-label">来源</span>
            <VariableSelector
              v-model="item.value_selector"
              :source-nodes="sourceNodes"
              @change="(val, variableType) => onValueSelectorChange(index, val, variableType)"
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
    </div>

    <div class="section">
      <div class="section-header">
        <h4>输出变量</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.outputs')"
          @click="addOutput"
        >
          新增输出变量
        </el-button>
      </div>
      <p class="form-tip">
        键名需与代码中 return 的 key 一致，同步到 Dify 后下游节点可引用这些变量。
      </p>
      <div v-if="outputsList.length === 0" class="empty-variables">
        暂无输出变量，可点击「新增输出变量」添加；至少配置一个（如 result）以便下游引用。
      </div>
      <div v-else class="variables-list">
        <div
          v-for="(item, index) in outputsList"
          :key="item._id"
          class="variable-row"
        >
          <div class="field-inline">
            <span class="field-label">变量名</span>
            <el-input
              v-model="item.name"
              :disabled="!canEdit('data.outputs')"
              placeholder="例如 result"
              @change="emitOutputs"
            />
          </div>
          <div class="field-inline">
            <span class="field-label">类型</span>
            <el-select
              v-model="item.type"
              :disabled="!canEdit('data.outputs')"
              placeholder="类型"
              style="flex: 1; min-width: 140px"
              @change="emitOutputs"
            >
              <el-option label="string" value="string" />
              <el-option label="number" value="number" />
              <el-option label="boolean" value="boolean" />
              <el-option label="object" value="object" />
              <el-option label="array[string]" value="array[string]" />
              <el-option label="array[number]" value="array[number]" />
              <el-option label="array[object]" value="array[object]" />
              <el-option label="array[boolean]" value="array[boolean]" />
            </el-select>
          </div>
          <div class="row-actions">
            <el-button
              type="danger"
              link
              size="small"
              :disabled="!canEdit('data.outputs')"
              @click="removeOutput(index)"
            >
              删除
            </el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { Codemirror } from 'vue-codemirror'
import { EditorView } from '@codemirror/view'
import { javascript } from '@codemirror/lang-javascript'
import { python } from '@codemirror/lang-python'
import { oneDark } from '@codemirror/theme-one-dark'
import VariableSelector from '../../VariableSelector.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const localCode = ref<string>('')
const localLanguage = ref<string>('python3')

type LocalVar = {
  _id: string
  variable: string
  value_selector: [string, string]
  value_type?: string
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

type LocalOutput = {
  _id: string
  name: string
  type: string
}

const variables = ref<LocalVar[]>([])
const outputsList = ref<LocalOutput[]>([])

const formData = computed(() => props.formData ?? {})

const codeEditorExtensions = computed(() => {
  const lang = localLanguage.value === 'javascript' ? javascript() : python()
  return [lang, oneDark, EditorView.lineWrapping]
})

watch(
  formData,
  (fd) => {
    localCode.value = String(fd.code ?? '')
    localLanguage.value = String(fd.code_language ?? 'python3')
    const rawList = Array.isArray(fd.variables) ? fd.variables : []
    variables.value = rawList.map((v: any, idx: number) => ({
      _id: v._id || `${idx}_${Date.now()}`,
      variable: String(v.variable ?? ''),
      value_selector: Array.isArray(v.value_selector) && v.value_selector.length >= 2
        ? [String(v.value_selector[0]), String(v.value_selector[1])]
        : ['', ''],
      value_type: v.value_type
    }))
    const out = fd.outputs
    if (out && typeof out === 'object' && !Array.isArray(out)) {
      outputsList.value = Object.entries(out).map(([name, val]: [string, any], idx: number) => ({
        _id: (val && val._id) || `${idx}_${Date.now()}`,
        name,
        type: (val && typeof val.type === 'string') ? val.type : 'string'
      }))
    } else {
      outputsList.value = []
    }
  },
  { immediate: true, deep: true }
)

const canEdit = (path: string) => props.canEdit(path)

const onCodeChange = (val: string) => {
  props.updateField('data.code', val ?? '')
}

const onLanguageChange = (val: string) => {
  props.updateField('data.code_language', val ?? 'python3')
}

const emitVariables = () => {
  const payload = variables.value.map(v => ({
    variable: v.variable,
    value_selector: Array.isArray(v.value_selector) ? v.value_selector : ['', ''],
    value_type: v.value_type ?? 'string'
  }))
  props.updateField('data.variables', payload)
}

const addVariable = () => {
  if (!canEdit('data.variables')) return
  variables.value.push({
    _id: `${Date.now()}_${variables.value.length}`,
    variable: '',
    value_selector: ['', ''],
    value_type: 'string'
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
    variables.value[index].value_selector = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : ['', '']
    if (variableType !== undefined) variables.value[index].value_type = normalizeValueType(variableType)
  }
  emitVariables()
}

function emitOutputs() {
  const obj: Record<string, { type: string; children: null }> = {}
  outputsList.value.forEach((item) => {
    const name = (item.name || '').trim()
    if (name) obj[name] = { type: item.type || 'string', children: null }
  })
  props.updateField('data.outputs', obj)
}

function addOutput() {
  if (!canEdit('data.outputs')) return
  const existingNames = new Set(outputsList.value.map((o) => (o.name || '').trim()).filter(Boolean))
  let name = 'result'
  for (let i = 2; existingNames.has(name); i++) {
    name = `result_${i}`
  }
  existingNames.add(name)
  outputsList.value.push({
    _id: `out_${Date.now()}_${outputsList.value.length}`,
    name,
    type: 'string'
  })
  emitOutputs()
}

function removeOutput(index: number) {
  if (!canEdit('data.outputs')) return
  outputsList.value.splice(index, 1)
  emitOutputs()
}
</script>

<style scoped>
.code-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}

.section {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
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
  margin: 0 0 var(--config-gap-sm) 0;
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

.code-editor-wrap {
  max-width: 520px;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  overflow: hidden;
  font-size: 13px;
}
.code-editor-wrap :deep(.cm-editor) {
  min-height: 278px;
  max-width: 100%;
}
.code-editor-wrap :deep(.cm-scroller) {
  font-family: ui-monospace, 'SF Mono', 'Cascadia Code', 'Consolas', monospace;
  line-height: 1.5;
  overflow-x: hidden !important;
}

.code-node-config :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
</style>
