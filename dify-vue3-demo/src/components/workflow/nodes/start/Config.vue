<template>
  <div class="variables-section">
    <!-- 聊天工作流：系统变量只读展示 + 其他输入变量可编辑 -->
    <template v-if="isChatWorkflow">
      <div class="section-header">
        <h4>系统变量（只读）</h4>
      </div>
      <p class="form-tip">由实训系统在对话时自动传入，下游节点可直接引用。</p>
      <div class="sys-var-readonly-list">
        <div v-for="sv in CHAT_SYSTEM_VARIABLES" :key="sv.id" class="sys-var-readonly-item">
          <span class="sys-var-readonly__name">{{ sv.name }}</span>
          <code class="sys-var-readonly__ref">{{ sv.ref }}</code>
        </div>
      </div>
      <div v-if="userDefinedVariables.length > 0" class="section-header">
        <h4>其他输入变量</h4>
        <el-button link type="primary" size="small" @click="addVariable" :disabled="!canEdit('data.variables')">
          <el-icon><Plus /></el-icon> 添加
        </el-button>
      </div>
      <template v-else>
        <p class="form-tip">除系统变量外，可添加其他输入变量供下游引用。</p>
        <el-button link type="primary" size="small" @click="addVariable" :disabled="!canEdit('data.variables')">
          <el-icon><Plus /></el-icon> 添加变量
        </el-button>
      </template>
      <div v-for="(variable, index) in userDefinedVariables" :key="index" class="variable-item">
        <div class="variable-row">
          <el-input
            v-model="variable.variable"
            size="small"
            placeholder="变量名"
            @change="updateVariables"
            :disabled="!canEdit('data.variables')"
          >
            <template #prepend>变量名</template>
          </el-input>
          <el-button link type="danger" size="small" @click="removeVariable(resolvedIndex(index))" :disabled="!canEdit('data.variables')">
            <el-icon><Delete /></el-icon>
          </el-button>
        </div>
        <div class="variable-row mt-1">
          <el-input
            v-model="variable.label"
            size="small"
            placeholder="展示标签（可与变量名一致）"
            @change="updateVariables"
            :disabled="!canEdit('data.variables')"
          >
            <template #prepend>Label</template>
          </el-input>
        </div>
        <div class="variable-row mt-1">
          <span class="var-type-label">类型</span>
          <el-select
            :model-value="resolveVariableType(variable)"
            size="small"
            placeholder="类型"
            style="flex: 1; min-width: 120px"
            :disabled="!canEdit('data.variables')"
            @update:model-value="(v: string) => setVariableType(resolvedIndex(index), v)"
          >
            <el-option label="文本" value="text-input" />
            <el-option label="段落" value="paragraph" />
            <el-option label="文件列表" value="file-list" />
          </el-select>
        </div>
      </div>
    </template>
    <!-- 普通工作流：原有输入变量列表 -->
    <template v-else>
      <div class="section-header">
        <h4>输入变量</h4>
        <el-button link type="primary" size="small" @click="addVariable" :disabled="!canEdit('data.variables')">
          <el-icon><Plus /></el-icon> 添加
        </el-button>
      </div>
      <p class="form-tip">变量名（Key）供下游节点引用。</p>
      <div v-for="(variable, index) in (props.formData?.variables || [])" :key="index" class="variable-item">
        <div class="variable-row">
          <el-input
            v-model="variable.variable"
            size="small"
            placeholder="变量名，如 a、b"
            @change="updateVariables"
            :disabled="!canEdit('data.variables')"
          >
            <template #prepend>变量名</template>
          </el-input>
          <el-button link type="danger" size="small" @click="removeVariable(index)" :disabled="!canEdit('data.variables')">
            <el-icon><Delete /></el-icon>
          </el-button>
        </div>
        <div class="variable-row mt-1">
          <el-input
            v-model="variable.label"
            size="small"
            placeholder="展示标签（可与变量名一致）"
            @change="updateVariables"
            :disabled="!canEdit('data.variables')"
          >
            <template #prepend>Label</template>
          </el-input>
        </div>
        <div class="variable-row mt-1">
          <span class="var-type-label">类型</span>
          <el-select
            :model-value="resolveVariableType(variable)"
            size="small"
            placeholder="类型"
            style="flex: 1; min-width: 120px"
            :disabled="!canEdit('data.variables')"
            @update:model-value="(v: string) => setVariableType(index, v)"
          >
            <el-option label="文本" value="text-input" />
            <el-option label="段落" value="paragraph" />
            <el-option label="文件列表" value="file-list" />
          </el-select>
        </div>
      </div>
      <div v-if="!(props.formData?.variables?.length)" class="empty-tip">暂无变量，请添加</div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete } from '@element-plus/icons-vue'
import { CHAT_SYS_QUERY_VAR, CHAT_SYS_FILES_VAR, CHAT_SYSTEM_VARIABLES } from '@/utils/workflowChatUtils'

function toDifyVariable(raw: any): Record<string, unknown> {
  const variable = String(raw?.variable ?? '').trim() || 'text'
  const label = String(raw?.label ?? '').trim() || variable
  const rawType = (raw?.type ?? 'text-input').toString().toLowerCase()
  const isFile = variable === CHAT_SYS_FILES_VAR || rawType === 'file' || rawType === 'file-list' || rawType === 'file[]'
  const type = isFile ? (rawType === 'paragraph' ? 'text-input' : rawType === 'file-list' ? 'file-list' : 'file') : (rawType === 'paragraph' ? 'paragraph' : 'text-input')
  return {
    variable,
    label,
    type,
    max_length: type === 'file-list' || type === 'file' ? undefined : (raw?.max_length ?? 4096),
    required: raw?.required !== false,
    options: Array.isArray(raw?.options) ? raw.options : [],
    placeholder: '',
    default: '',
    hint: ''
  }
}

/** 用于下拉展示的变量类型 */
function resolveVariableType(variable: any): string {
  const t = (variable?.type ?? '').toString().toLowerCase()
  if (t === 'file-list' || t === 'file' || t === 'file[]') return 'file-list'
  if (t === 'paragraph') return 'paragraph'
  return 'text-input'
}

function setVariableType(index: number, value: string) {
  const list = props.formData?.variables || []
  if (index < 0 || index >= list.length) return
  const next = list.map((item: any, i: number) =>
    i === index ? toDifyVariable({ ...item, type: value }) : toDifyVariable(item)
  )
  props.updateField('data.variables', next)
}

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  /** 是否为聊天工作流（Start 的 query/files 为系统变量，不在此编辑） */
  isChatWorkflow?: boolean
}>()

/** 聊天工作流下排除系统变量后的“其他输入变量”列表（仅展示用，写回仍用完整 variables） */
const userDefinedVariables = computed(() => {
  const list = props.formData?.variables
  if (!Array.isArray(list) || !props.isChatWorkflow) return list || []
  return list.filter((v: any) => {
    const key = (v?.variable ?? '').trim()
    return key !== CHAT_SYS_QUERY_VAR && key !== CHAT_SYS_FILES_VAR
  })
})

/** 在完整 variables 数组中的下标（用于删除时 splice） */
function resolvedIndex(userDefinedIndex: number) {
  const list = props.formData?.variables || []
  if (!props.isChatWorkflow) return userDefinedIndex
  let idx = 0
  for (let i = 0; i < list.length; i++) {
    const key = (list[i]?.variable ?? '').trim()
    if (key === CHAT_SYS_QUERY_VAR || key === CHAT_SYS_FILES_VAR) continue
    if (idx === userDefinedIndex) return i
    idx++
  }
  return userDefinedIndex
}

function updateVariables() {
  const list = props.formData?.variables
  if (!Array.isArray(list)) return
  const normalized = list.map(toDifyVariable)
  props.updateField('data.variables', normalized)
}

function addVariable() {
  const data = props.formData
  if (!data) return
  if (!data.variables) data.variables = []
  data.variables.push(toDifyVariable({ variable: 'text', label: 'text' }) as any)
  updateVariables()
}

function removeVariable(index: number) {
  const list = props.formData?.variables
  if (!Array.isArray(list) || Number.isNaN(index) || index < 0 || index >= list.length) return
  list.splice(index, 1)
  updateVariables()
}
</script>

<style scoped>
.variables-section {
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
.variable-item {
  background: var(--config-section-bg);
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  margin-bottom: var(--config-gap-sm);
}
.variable-row {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
}
.mt-1 {
  margin-top: var(--config-gap-sm);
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
  padding: var(--config-gap-sm) 0;
}
.var-type-label {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
  min-width: 36px;
  flex-shrink: 0;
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
  font-family: ui-monospace, 'SF Mono', monospace;
  color: var(--config-tip-color);
}
</style>
