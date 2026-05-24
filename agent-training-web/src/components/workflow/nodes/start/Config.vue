<template>
  <div class="start-config">
    <template v-if="isChatWorkflow">
      <div class="section-header">
        <h4>系统变量</h4>
      </div>
      <p class="form-tip">对话工作流由系统传入本轮输入和附件，下游节点可直接引用。</p>
      <div class="sys-var-readonly-list">
        <div v-for="sv in CHAT_SYSTEM_VARIABLES" :key="sv.id" class="sys-var-readonly-item">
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
    <p class="form-tip">变量名用于下游节点引用，保存时会转换为 Dify Start 节点 variables。</p>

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
      width="560px"
      append-to-body
      destroy-on-close
    >
      <el-form label-position="top" class="start-var-dialog-form">
        <el-form-item label="字段类型" required>
          <el-select v-model="dialogForm.type" class="full-width" @change="onDialogTypeChange">
            <el-option v-for="option in VARIABLE_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="变量名" required>
          <el-input v-model="dialogForm.variable" placeholder="例如 user_id" @input="onVariableNameInput" />
        </el-form-item>
        <el-form-item label="展示标签" required>
          <el-input v-model="dialogForm.label" placeholder="例如 用户 ID" />
        </el-form-item>
        <el-form-item v-if="isTextLike(dialogForm.type)" label="最大长度">
          <el-input-number v-model="dialogForm.max_length" :min="1" :max="100000" class="full-width" controls-position="right" />
        </el-form-item>
        <el-form-item v-if="dialogForm.type === 'number'" label="单位">
          <el-input v-model="dialogForm.unit" placeholder="可选，例如 次、元、%" />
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

        <template v-if="isFileLike(dialogForm.type)">
          <el-form-item label="允许的文件类型" required>
            <el-checkbox-group v-model="dialogForm.allowed_file_types">
              <el-checkbox v-for="type in FILE_TYPE_OPTIONS" :key="type" :label="type">{{ fileTypeLabel(type) }}</el-checkbox>
            </el-checkbox-group>
          </el-form-item>
          <el-form-item v-if="dialogAllowedFileTypes.includes('custom')" label="自定义扩展名" required>
            <el-input
              v-model="customExtensionsText"
              placeholder="例如 .txt,.md,.log"
              @input="syncCustomExtensions"
            />
          </el-form-item>
          <el-form-item label="上传方式" required>
            <el-checkbox-group v-model="dialogForm.allowed_file_upload_methods">
              <el-checkbox label="local_file">本地上传</el-checkbox>
              <el-checkbox label="remote_url">远程 URL</el-checkbox>
            </el-checkbox-group>
          </el-form-item>
          <el-form-item v-if="dialogForm.type === 'file-list'" label="最大文件数">
            <el-input-number v-model="dialogForm.max_length" :min="1" :max="20" class="full-width" controls-position="right" />
          </el-form-item>
        </template>

        <el-form-item v-if="dialogForm.type === 'json_object'" label="JSON Schema">
          <el-input
            v-model="dialogForm.json_schema"
            type="textarea"
            :rows="5"
            placeholder='{"type":"object","properties":{}}'
          />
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

        <el-form-item label="提示文案">
          <el-input v-model="dialogForm.placeholder" placeholder="输入框占位提示，可选" />
        </el-form-item>
        <el-form-item label="帮助说明">
          <el-input v-model="dialogForm.hint" placeholder="字段说明，可选" />
        </el-form-item>
        <div class="dialog-flags">
          <el-checkbox v-model="dialogForm.required">必填</el-checkbox>
          <el-checkbox v-model="dialogForm.hide" :disabled="dialogForm.required">隐藏</el-checkbox>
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
import { Delete, EditPen, Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { CHAT_SYS_FILES_VAR, CHAT_SYS_QUERY_VAR, CHAT_SYSTEM_VARIABLES } from '@/utils/workflowChatUtils'

type StartVariableType = 'text-input' | 'paragraph' | 'select' | 'number' | 'checkbox' | 'file' | 'file-list' | 'json_object'

interface StartVariable {
  variable: string
  label: string
  type: StartVariableType
  required: boolean
  default: any
  hint: string
  description: string
  placeholder: string
  max_length: number
  options: string[]
  unit: string
  json_schema: string
  allowed_file_types: string[]
  allowed_file_extensions: string[]
  allowed_file_upload_methods: string[]
  hide: boolean
}

const VARIABLE_TYPE_OPTIONS: Array<{ label: string; value: StartVariableType }> = [
  { label: '文本', value: 'text-input' },
  { label: '段落', value: 'paragraph' },
  { label: '下拉选择', value: 'select' },
  { label: '数字', value: 'number' },
  { label: '布尔值', value: 'checkbox' },
  { label: '单文件', value: 'file' },
  { label: '文件列表', value: 'file-list' },
  { label: 'JSON 对象', value: 'json_object' }
]

const FILE_TYPE_OPTIONS = ['document', 'image', 'audio', 'video', 'custom']
const DEFAULT_FILE_UPLOAD_METHODS = ['local_file', 'remote_url']

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  isChatWorkflow?: boolean
}>()

const dialogVisible = ref(false)
const editingIndex = ref(-1)
const customExtensionsText = ref('')

const dialogForm = reactive<StartVariable>({
  variable: '',
  label: '',
  type: 'text-input',
  max_length: 256,
  required: true,
  options: [],
  placeholder: '',
  default: '',
  hint: '',
  description: '',
  unit: '',
  json_schema: '',
  allowed_file_types: ['document'],
  allowed_file_extensions: [],
  allowed_file_upload_methods: [...DEFAULT_FILE_UPLOAD_METHODS],
  hide: false
})

const displayVariables = computed(() => {
  const list = Array.isArray(props.formData?.variables) ? props.formData.variables : []
  return list
    .map((variable: any, index: number) => ({ variable: normalizeVariable(variable), index }))
    .filter((item: { variable: StartVariable }) => {
      if (!props.isChatWorkflow) return true
      return !isChatSystemVariable(item.variable.variable)
    })
})

const normalizedDialogOptions = computed(() => normalizeOptions(dialogForm.options))
const showDefaultField = computed(() => !isFileLike(dialogForm.type) && dialogForm.type !== 'json_object')
const dialogAllowedFileTypes = computed(() => dialogForm.allowed_file_types ?? [])

function isChatSystemVariable(variable: string): boolean {
  return variable === CHAT_SYS_QUERY_VAR || variable === CHAT_SYS_FILES_VAR
}

function isTextLike(type: string): boolean {
  return type === 'text-input' || type === 'paragraph'
}

function isFileLike(type: string): boolean {
  return type === 'file' || type === 'file-list'
}

function normalizeType(raw: unknown): StartVariableType {
  const type = String(raw ?? 'text-input').toLowerCase()
  if (type === 'file[]' || type === 'files') return 'file-list'
  if (type === 'json' || type === 'object') return 'json_object'
  return VARIABLE_TYPE_OPTIONS.some((item) => item.value === type)
    ? (type as StartVariableType)
    : 'text-input'
}

function normalizeOptions(raw: unknown): string[] {
  if (!Array.isArray(raw)) return []
  const seen = new Set<string>()
  const list: string[] = []
  for (const item of raw) {
    const value = typeof item === 'object' && item != null
      ? String((item as any).label ?? (item as any).value ?? '').trim()
      : String(item ?? '').trim()
    if (!value || seen.has(value)) continue
    seen.add(value)
    list.push(value)
  }
  return list
}

function normalizeStringList(raw: unknown): string[] {
  if (!Array.isArray(raw)) return []
  return raw.map((item) => String(item ?? '').trim()).filter(Boolean)
}

function normalizeFileExtensions(raw: unknown): string[] {
  return normalizeStringList(raw).map((item) => item.startsWith('.') ? item : `.${item}`)
}

function normalizeVariable(raw: any): StartVariable {
  const type = normalizeType(raw?.type)
  const variable = String(raw?.variable ?? raw?.label ?? '').trim()
  const label = String(raw?.label ?? variable).trim()
  const base: StartVariable = {
    variable,
    label: label || variable,
    type,
    required: raw?.required !== false,
    default: raw?.default ?? defaultValueForType(type),
    hint: String(raw?.hint ?? raw?.description ?? ''),
    description: String(raw?.description ?? raw?.hint ?? ''),
    placeholder: String(raw?.placeholder ?? ''),
    max_length: Number(raw?.max_length ?? (type === 'file-list' ? 5 : type === 'text-input' ? 256 : 4096)),
    options: type === 'select' ? normalizeOptions(raw?.options) : [],
    unit: String(raw?.unit ?? ''),
    json_schema: String(raw?.json_schema ?? ''),
    allowed_file_types: [],
    allowed_file_extensions: [],
    allowed_file_upload_methods: [],
    hide: raw?.hide === true
  }
  if (isTextLike(type)) base.max_length = Number(raw?.max_length ?? (type === 'text-input' ? 256 : 4096))
  if (isFileLike(type)) {
    base.max_length = type === 'file-list' ? Number(raw?.max_length ?? 5) : 1
    base.allowed_file_types = normalizeStringList(raw?.allowed_file_types)
    if (base.allowed_file_types.length === 0) base.allowed_file_types = ['document']
    base.allowed_file_extensions = normalizeFileExtensions(raw?.allowed_file_extensions)
    base.allowed_file_upload_methods = normalizeStringList(raw?.allowed_file_upload_methods)
    if (base.allowed_file_upload_methods.length === 0) base.allowed_file_upload_methods = [...DEFAULT_FILE_UPLOAD_METHODS]
    base.default = raw?.default
  }
  return base
}

function toDifyVariable(raw: any): StartVariable {
  const normalized = normalizeVariable(raw)
  const variable = normalized.variable.trim()
  const label = normalized.label.trim() || variable
  const payload: StartVariable = {
    variable,
    label,
    type: normalized.type,
    required: normalized.required,
    default: normalized.default ?? defaultValueForType(normalized.type),
    hint: normalized.hint ?? '',
    description: normalized.description || normalized.hint || '',
    placeholder: normalized.placeholder ?? '',
    max_length: normalized.max_length ?? 0,
    options: [],
    unit: normalized.unit ?? '',
    json_schema: normalized.json_schema ?? '',
    allowed_file_types: [],
    allowed_file_extensions: [],
    allowed_file_upload_methods: [],
    hide: normalized.hide === true
  }
  if (isTextLike(normalized.type)) payload.max_length = normalized.max_length ?? (normalized.type === 'text-input' ? 256 : 4096)
  if (normalized.type === 'select') {
    payload.options = normalizeOptions(normalized.options)
    if (payload.default && !payload.options.includes(String(payload.default))) payload.default = undefined
  } else {
    payload.options = []
  }
  if (normalized.type === 'number') payload.unit = normalized.unit ?? ''
  if (normalized.type === 'checkbox') payload.default = Boolean(normalized.default)
  if (normalized.type === 'json_object') payload.json_schema = normalized.json_schema ?? ''
  if (isFileLike(normalized.type)) {
    payload.max_length = normalized.type === 'file-list' ? (normalized.max_length ?? 5) : 1
    payload.allowed_file_types = normalized.allowed_file_types?.length ? normalized.allowed_file_types : ['document']
    payload.allowed_file_extensions = normalizeFileExtensions(normalized.allowed_file_extensions)
    payload.allowed_file_upload_methods = normalized.allowed_file_upload_methods?.length
      ? normalized.allowed_file_upload_methods
      : [...DEFAULT_FILE_UPLOAD_METHODS]
  }
  return payload
}

function defaultValueForType(type: StartVariableType): any {
  if (type === 'checkbox') return false
  if (type === 'number') return undefined
  if (type === 'select') return undefined
  if (isFileLike(type)) return undefined
  return ''
}

function variableTypeLabel(type: string): string {
  return VARIABLE_TYPE_OPTIONS.find((item) => item.value === normalizeType(type))?.label ?? type
}

function fileTypeLabel(type: string): string {
  const labels: Record<string, string> = {
    document: '文档',
    image: '图片',
    audio: '音频',
    video: '视频',
    custom: '自定义'
  }
  return labels[type] ?? type
}

function formatDefaultValue(value: unknown): string {
  if (typeof value === 'boolean') return value ? 'true' : 'false'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function getVariables(): StartVariable[] {
  return Array.isArray(props.formData?.variables)
    ? props.formData.variables.map(toDifyVariable)
    : []
}

function writeVariables(list: StartVariable[]) {
  props.updateField('data.variables', list.map(toDifyVariable))
}

function resetDialogForm(variable?: StartVariable) {
  const next = variable ?? makeNewVariable()
  Object.assign(dialogForm, normalizeVariable(next))
  customExtensionsText.value = (dialogForm.allowed_file_extensions ?? []).join(',')
}

function makeNewVariable(): StartVariable {
  const existing = new Set(getVariables().map((item) => item.variable))
  let index = 1
  let variable = 'text'
  while (existing.has(variable)) {
    index += 1
    variable = `text_${index}`
  }
  return toDifyVariable({ variable, label: variable, type: 'text-input', required: true })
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
  const type = normalizeType(dialogForm.type)
  dialogForm.type = type
  dialogForm.default = defaultValueForType(type)
  if (type === 'select' && dialogForm.options.length === 0) dialogForm.options = ['选项1']
  if (isTextLike(type)) dialogForm.max_length = type === 'text-input' ? 256 : 4096
  if (isFileLike(type)) {
    dialogForm.max_length = type === 'file-list' ? 5 : 1
    dialogForm.allowed_file_types = ['document']
    dialogForm.allowed_file_upload_methods = [...DEFAULT_FILE_UPLOAD_METHODS]
  }
}

function addOption() {
  if (!Array.isArray(dialogForm.options)) dialogForm.options = []
  dialogForm.options.push(`选项${dialogForm.options.length + 1}`)
}

function removeOption(index: number) {
  if (!Array.isArray(dialogForm.options)) dialogForm.options = []
  dialogForm.options.splice(index, 1)
}

function syncCustomExtensions() {
  dialogForm.allowed_file_extensions = customExtensionsText.value
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
    .map((item) => item.startsWith('.') ? item : `.${item}`)
}

function validateDialog(): boolean {
  const variable = dialogForm.variable.trim()
  if (!variable) {
    ElMessage.warning('变量名不能为空')
    return false
  }
  if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(variable)) {
    ElMessage.warning('变量名只能包含字母、数字、下划线，且不能以数字开头')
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
    if (options.length !== rawOptions.filter((item) => String(item ?? '').trim()).length) {
      ElMessage.warning('选项不能为空或重复')
      return false
    }
  }
  if (isFileLike(dialogForm.type)) {
    const allowedFileTypes = dialogForm.allowed_file_types ?? []
    const uploadMethods = dialogForm.allowed_file_upload_methods ?? []
    if (!allowedFileTypes.length) {
      ElMessage.warning('请选择允许的文件类型')
      return false
    }
    if (allowedFileTypes.includes('custom') && !dialogForm.allowed_file_extensions?.length) {
      ElMessage.warning('自定义文件类型需要填写扩展名')
      return false
    }
    if (!uploadMethods.length) {
      ElMessage.warning('请选择上传方式')
      return false
    }
  }
  if (dialogForm.type === 'json_object' && dialogForm.json_schema?.trim()) {
    try {
      JSON.parse(dialogForm.json_schema)
    } catch {
      ElMessage.warning('JSON Schema 不是合法 JSON')
      return false
    }
  }
  return true
}

function confirmDialog() {
  if (!validateDialog()) return
  const list = getVariables()
  const payload = toDifyVariable(dialogForm)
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
  gap: var(--config-gap-lg);
}
</style>
