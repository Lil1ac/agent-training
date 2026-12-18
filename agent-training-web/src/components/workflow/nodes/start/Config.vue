<template>
  <div class="start-config">
    <template v-if="isChatWorkflow">
      <div class="section-header">
        <h4>系统变量</h4>
      </div>
      <p class="form-tip">对话框自动提供本轮问题，下游节点可以直接引用。</p>
      <div class="sys-var-readonly-list">
        <div v-for="sv in systemVariables" :key="sv.id" class="sys-var-readonly-item">
          <span class="sys-var-readonly__name">{{ sv.name }}</span>
          <code class="sys-var-readonly__ref">{{ sv.ref }}</code>
        </div>
      </div>
    </template>

    <div class="section-header">
      <h4>{{ isChatWorkflow ? '自定义输入变量' : '输入变量' }}</h4>
      <el-button link type="primary" size="small" :disabled="!canEdit('data.variables')" @click="openCreateDialog">
        <el-icon><Plus /></el-icon>
        添加
      </el-button>
    </div>
    <p v-if="practice" class="form-tip">自动评测按题面字段名传入文本或段落。更改变量名后，请核对样例和下游引用。</p>
    <p v-else class="form-tip">下游节点通过变量名引用输入值。</p>

    <div v-if="displayVariables.length === 0" class="empty-tip">暂无变量，请点击添加</div>
    <div v-else class="start-var-list">
      <div v-for="item in displayVariables" :key="`${item.index}-${item.variable.variable}`" class="start-var-item">
        <div class="start-var-main">
          <div class="start-var-title">
            <span class="start-var-name">{{ item.variable.variable }}</span>
            <span v-if="item.variable.label && item.variable.label !== item.variable.variable" class="start-var-label">
              {{ item.variable.label }}
            </span>
          </div>
          <div class="start-var-meta">
            <el-tag size="small" effect="plain">{{ variableTypeLabel(item.variable.type) }}</el-tag>
            <el-tag v-if="item.variable.required" size="small" type="danger" effect="plain">必填</el-tag>
            <span v-if="item.variable.default !== undefined && item.variable.default !== ''" class="start-var-default">
              默认值：{{ formatDefaultValue(item.variable.default) }}
            </span>
          </div>
        </div>
        <div class="start-var-actions">
          <el-button link size="small" :disabled="!canEdit('data.variables')" @click="openEditDialog(item.index)">
            <el-icon><EditPen /></el-icon>
          </el-button>
          <el-button link type="danger" size="small" :disabled="!canEdit('data.variables')" @click="removeVariable(item.index)">
            <el-icon><Delete /></el-icon>
          </el-button>
        </div>
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingIndex === -1 ? '添加输入变量' : '编辑输入变量'"
      width="min(560px, 92vw)"
      append-to-body
      destroy-on-close
    >
      <el-form label-position="top" class="start-var-dialog-form">
        <el-form-item label="字段类型" required>
          <el-select v-model="dialogForm.type" class="full-width" @change="onDialogTypeChange">
            <el-option v-for="option in VARIABLE_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value"
            :disabled="!!practice && !isTextLike(option.value)" />
          </el-select>
        </el-form-item>
        <el-form-item label="变量名" required>
          <el-input v-model="dialogForm.variable" placeholder="例如 user_id" @input="onVariableNameInput" />
        </el-form-item>
        <el-form-item label="展示标签" required>
          <el-input v-model="dialogForm.label" placeholder="例如 用户 ID" />
        </el-form-item>
        <el-form-item v-if="isTextLike(dialogForm.type)" label="最大长度">
          <el-input-number v-model="dialogForm.max_length" :min="1" :max="12000" class="full-width" controls-position="right" />
        </el-form-item>

        <template v-if="dialogForm.type === 'select'">
          <el-form-item label="选项" required>
            <div class="option-editor">
              <div v-for="(_opt, index) in dialogForm.options" :key="index" class="option-row">
                <el-input v-model="dialogForm.options[index]" placeholder="选项内容" />
                <el-button link type="danger" @click="removeOption(index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <el-button link type="primary" @click="addOption">
                <el-icon><Plus /></el-icon>
                添加选项
              </el-button>
            </div>
          </el-form-item>
        </template>

        <el-form-item v-if="dialogForm.type === 'file'" label="附件正文">
          <span>上传一个文件，下游节点直接引用提取出的文本，最多 12000 字符。</span>
        </el-form-item>
        <el-form-item v-if="showDefaultField" label="默认值">
          <el-select v-if="dialogForm.type === 'select'" v-model="dialogForm.default" class="full-width" clearable>
            <el-option v-for="opt in normalizedDialogOptions" :key="opt" :label="opt" :value="opt" />
          </el-select>
          <el-switch v-else-if="dialogForm.type === 'checkbox'" v-model="dialogForm.default" />
          <el-input-number v-else-if="dialogForm.type === 'number'" v-model="dialogForm.default" class="full-width" controls-position="right" />
          <el-input v-else-if="dialogForm.type === 'paragraph'" v-model="dialogForm.default" type="textarea" :rows="3" />
          <el-input v-else v-model="dialogForm.default" />
        </el-form-item>

        <div class="dialog-flags">
          <el-checkbox v-model="dialogForm.required">必填</el-checkbox>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmDialog">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { usePracticeContext } from '../../composables/usePracticeContext'
import { Delete, EditPen, Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import {
  defaultStartVariableValue as defaultValueForType,
  isStartTextLike as isTextLike,
  normalizeStartOptions as normalizeOptions,
  normalizeStartVariable as normalizeVariable,
  startField,
  type StartVariable,
  type StartVariableType
} from './startVariables'

const practice = usePracticeContext()
const VARIABLE_TYPE_OPTIONS: Array<{ label: string; value: StartVariableType }> = [
  { label: '文本', value: 'text-input' },
  { label: '段落', value: 'paragraph' },
  { label: '下拉选择', value: 'select' },
  { label: '数字', value: 'number' },
  { label: '布尔值', value: 'checkbox' },
  { label: '单文件', value: 'file' },
]

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  isChatWorkflow?: boolean
  nodeId?: string
}>()

const systemVariables = computed(() => [
  { id: 'query', name: '本轮问题', ref: '{{#' + props.nodeId + '.query#}}' }
])

const dialogVisible = ref(false)
const editingIndex = ref(-1)

const dialogForm = reactive<StartVariable>({
  variable: '',
  label: '',
  type: 'text-input',
  max_length: 256,
  required: true,
  options: [],
  default: '',
})

const displayVariables = computed(() => {
  const list = Array.isArray(props.formData?.variables) ? props.formData.variables : []
  return list
    .map((variable: any, index: number) => ({ variable: normalizeVariable(variable), index }))
})

const normalizedDialogOptions = computed(() => normalizeOptions(dialogForm.options))
const showDefaultField = computed(() => dialogForm.type !== 'file')
function variableTypeLabel(type: string): string {
  return VARIABLE_TYPE_OPTIONS.find(item => item.value === type)?.label ?? type
}

function formatDefaultValue(value: unknown): string {
  if (typeof value === 'boolean') return value ? 'true' : 'false'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function getVariables(): StartVariable[] {
  return props.formData.variables.map(normalizeVariable)
}

function writeVariables(list: StartVariable[]) {
  props.updateField('data.variables', list.map(startField))
}

function resetDialogForm(variable?: StartVariable) {
  const next = variable ?? makeNewVariable()
  Object.assign(dialogForm, normalizeVariable(next))
}

function makeNewVariable(): StartVariable {
  const existing = new Set(getVariables().map((item) => item.variable))
  let index = 1
  let variable = 'text'
  while (existing.has(variable)) {
    index += 1
    variable = `text_${index}`
  }
  return normalizeVariable({ variable, label: variable, type: 'text-input', required: true })
}

function openCreateDialog() {
  editingIndex.value = -1
  resetDialogForm()
  dialogVisible.value = true
}

function openEditDialog(index: number) {
  const list = getVariables()
  const variable = list[index]
  if (!variable) return
  editingIndex.value = index
  resetDialogForm(variable)
  dialogVisible.value = true
}

function onVariableNameInput(value: string) {
  const normalized = value.replace(/\s+/g, '_')
  if (normalized !== value) dialogForm.variable = normalized
  if (!dialogForm.label) dialogForm.label = normalized
}

function onDialogTypeChange() {
  const type = dialogForm.type
  dialogForm.default = defaultValueForType(type)
  if (type === 'select' && dialogForm.options.length === 0) dialogForm.options = ['选项1']
  if (isTextLike(type)) dialogForm.max_length = type === 'text-input' ? 256 : 4096
}

function addOption() {
  if (!Array.isArray(dialogForm.options)) dialogForm.options = []
  dialogForm.options.push(`选项${dialogForm.options.length + 1}`)
}

function removeOption(index: number) {
  if (!Array.isArray(dialogForm.options)) dialogForm.options = []
  dialogForm.options.splice(index, 1)
}

function validateDialog(): boolean {
  const variable = dialogForm.variable.trim()
  if (!variable) {
    ElMessage.warning('变量名不能为空')
    return false
  }
  if (!/^[A-Za-z_][A-Za-z0-9_-]{0,63}$/.test(variable) || ['constructor', 'prototype', '__proto__'].includes(variable)) {
    ElMessage.warning('变量名应以字母或下划线开头，最多 64 个字符，请避开保留名称')
    return false
  }
  if (props.isChatWorkflow && variable === 'query') {
    ElMessage.warning('query 用于本轮对话，请更换变量名')
    return false
  }
  if (!dialogForm.label.trim()) {
    ElMessage.warning('展示标签不能为空')
    return false
  }
  const list = getVariables()
  const duplicate = list.some((item, index) => index !== editingIndex.value && item.variable === variable)
  if (duplicate) {
    ElMessage.warning('变量名已存在')
    return false
  }
  if (dialogForm.type === 'select') {
    const rawOptions = Array.isArray(dialogForm.options) ? dialogForm.options : []
    const options = normalizeOptions(rawOptions)
    if (options.length === 0) {
      ElMessage.warning('下拉选择至少需要一个选项')
      return false
    }
    if (options.length !== rawOptions.length) {
      ElMessage.warning('选项不能为空或重复')
      return false
    }
  }
  if (dialogForm.type === 'file' && list.some((item, i) => i !== editingIndex.value && item.type === 'file')) {
    ElMessage.warning('每个工作流只允许一个单文件变量')
    return false
  }
  return true
}

function confirmDialog() {
  if (!validateDialog()) return
  const list = getVariables()
  const payload = normalizeVariable(dialogForm)
  if (editingIndex.value >= 0) list.splice(editingIndex.value, 1, payload)
  else list.push(payload)
  writeVariables(list)
  dialogVisible.value = false
}

function removeVariable(index: number) {
  const list = getVariables()
  if (index < 0 || index >= list.length) return
  list.splice(index, 1)
  writeVariables(list)
}
</script>

<style scoped>
.start-config {
  margin-top: var(--config-gap-md);
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: var(--config-gap-md);
}

.section-header h4 {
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

.empty-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  padding: var(--config-gap-md);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-section-border);
  border-radius: var(--config-section-radius);
}

.start-var-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}

.start-var-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--config-gap-md);
  padding: var(--config-gap-md);
  background: var(--config-section-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
}

.start-var-main {
  min-width: 0;
  flex: 1;
}

.start-var-title,
.start-var-meta,
.start-var-actions {
  display: flex;
  align-items: center;
}

.start-var-title {
  gap: var(--config-gap-sm);
  min-width: 0;
}

.start-var-meta {
  gap: var(--config-gap-sm);
  margin-top: var(--config-gap-xs);
  flex-wrap: wrap;
}

.start-var-name {
  font-family: ui-monospace, "SF Mono", monospace;
  font-size: 13px;
  font-weight: 600;
  color: var(--config-title-color);
  overflow: hidden;
  text-overflow: ellipsis;
}

.start-var-label,
.start-var-default {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  overflow: hidden;
  text-overflow: ellipsis;
}

.start-var-actions {
  flex-shrink: 0;
  gap: var(--config-gap-xs);
}

.sys-var-readonly-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-lg);
}

.sys-var-readonly-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--config-gap-sm);
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: var(--config-empty-bg);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
}

.sys-var-readonly__name {
  font-size: var(--config-title-size);
  color: var(--config-title-color);
}

.sys-var-readonly__ref {
  min-width: 0;
  overflow-wrap: anywhere;
  font-size: 11px;
  padding: 2px 6px;
  background: var(--config-panel-bg);
  border-radius: 4px;
  font-family: ui-monospace, "SF Mono", monospace;
  color: var(--config-tip-color);
}

.start-var-dialog-form {
  max-height: 62vh;
  overflow-y: auto;
  padding-right: 4px;
}

.full-width {
  width: 100%;
}

.option-editor {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}

.option-row {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
}

.dialog-flags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--config-gap-lg);
}
</style>
