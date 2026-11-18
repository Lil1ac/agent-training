<template>
  <div class="variable-aggregator-config">
    <p class="form-tip">将多个上游变量聚合为单一输出，与 Dify 变量聚合器一致。关闭聚合分组时使用「变量赋值」；开启后使用「变量分组」。</p>

    <!-- 第一块：变量赋值（聚合分组关闭时显示列表与类型选择） -->
    <div class="section">
      <div class="section-header section-header-inline">
        <h4>变量赋值</h4>
        <template v-if="!groupEnabled">
          <el-select
            :model-value="formData.output_type"
            size="small"
            placeholder="类型"
            class="output-type-select"
            :disabled="!canEdit('data.output_type')"
            @update:model-value="(v: string) => updateField('data.output_type', v)"
          >
            <el-option v-for="opt in OUTPUT_TYPE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </template>
        <el-tag v-else size="small" class="data-type-tag">{{ outputTypeLabel }}</el-tag>
      </div>
      <template v-if="!groupEnabled">
        <div class="section-header">
          <span class="form-tip">从上游节点选择要聚合的变量</span>
          <el-button
            type="primary"
            link
            size="small"
            :disabled="!canEdit('data.variables')"
            @click="addVariable"
          >
            <el-icon><Plus /></el-icon> 添加
          </el-button>
        </div>
        <div v-if="variablesList.length === 0" class="empty-tip">暂无变量，点击「添加」从上游选择</div>
        <div v-else class="variables-list">
          <div v-for="(item, idx) in variablesList" :key="idx" class="variable-item">
            <div class="variable-row">
              <span class="variable-index">#{{ idx + 1 }}</span>
              <VariableSelector
                v-model="item.variable_selector"
                :source-nodes="sourceNodes"
                style="flex: 1"
                @change="(v: [string, string]) => onVariableSelectorChange(idx, v)"
              />
              <el-button
                type="danger"
                link
                size="small"
                :disabled="!canEdit('data.variables')"
                @click="removeVariable(idx)"
              >
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
          </div>
        </div>
      </template>
      <p v-else class="form-tip mode-tip">已使用分组模式，请在下方向量分组中配置。</p>
    </div>

    <!-- 第二块：聚合分组开关（与 Dify 同级） -->
    <div class="section">
      <div class="section-header section-header-inline">
        <h4>聚合分组</h4>
        <el-tooltip content="开启后可分多组聚合，每组可设置不同输出类型" placement="top">
          <el-icon class="help-icon"><QuestionFilled /></el-icon>
        </el-tooltip>
        <el-switch
          :model-value="groupEnabled"
          :disabled="!canEdit('data.advanced_settings')"
          @update:model-value="setGroupEnabled"
        />
      </div>

      <!-- 开启分组时：变量分组 Group1, Group2... -->
      <template v-if="groupEnabled">
        <div class="groups-list">
          <div v-for="(grp, gIdx) in groupsList" :key="gIdx" class="group-block">
            <div class="group-header">
              <span class="group-name">{{ grp.group_name || 'Group' + (gIdx + 1) }}</span>
              <el-tag size="small" class="group-type-tag">{{ groupOutputTypeLabel(grp.output_type) }}</el-tag>
              <el-select
                :model-value="grp.output_type"
                size="small"
                placeholder="类型"
                class="output-type-select"
                :disabled="!canEdit('data.advanced_settings')"
                @update:model-value="(v: string) => setGroupOutputType(gIdx, v)"
              >
                <el-option v-for="opt in OUTPUT_TYPE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
              </el-select>
              <el-button type="danger" link size="small" :disabled="!canEdit('data.advanced_settings')" @click="removeGroup(gIdx)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <div class="group-variables">
              <div v-for="(v, vIdx) in grp.variables" :key="vIdx" class="variable-row">
                <VariableSelector
                  :model-value="v.variable_selector"
                  :source-nodes="sourceNodes"
                  style="flex: 1"
                  @update:model-value="(val: [string, string]) => setGroupVariableSelector(Number(gIdx), Number(vIdx), val)"
                />
                <el-button type="danger" link size="small" @click="removeGroupVariable(Number(gIdx), Number(vIdx))">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <el-button type="primary" link size="small" @click="addGroupVariable(gIdx)">
                <el-icon><Plus /></el-icon>
                添加变量
              </el-button>
            </div>
          </div>
          <el-button type="primary" link size="small" class="add-group-btn" @click="addGroup">
            <el-icon><Plus /></el-icon>
            添加分组
          </el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { Plus, Delete, QuestionFilled } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import { randomUUID } from '@/utils/uuid'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const groupEnabled = computed(() => Boolean(props.formData?.advanced_settings?.group_enabled))

// 与 Dify DSL 一致：支持 output_type 如 array[object]、any 等
const OUTPUT_TYPE_OPTIONS = [
  { label: 'STRING', value: 'string' },
  { label: 'NUMBER', value: 'number' },
  { label: 'BOOLEAN', value: 'boolean' },
  { label: 'OBJECT', value: 'object' },
  { label: 'ARRAY', value: 'array' },
  { label: 'ARRAY[OBJECT]', value: 'array[object]' },
  { label: 'ANY', value: 'any' }
]
const OUTPUT_TYPE_LABELS: Record<string, string> = Object.fromEntries(OUTPUT_TYPE_OPTIONS.map((o) => [o.value, o.label]))

const outputTypeLabel = computed(() => {
  const t = String(props.formData?.output_type || 'string')
  return OUTPUT_TYPE_LABELS[t] || 'ANY'
})

function groupOutputTypeLabel(t: string) {
  return OUTPUT_TYPE_LABELS[t] || 'ANY'
}

// 本地 ref：界面用 variable_selector；持久化按 Dify DSL 为 variables: [[nodeId, varKey], ...]
type VariableItem = { variable_selector: [string, string] }
const variablesListRef = ref<VariableItem[]>([])

/** 将 formData.variables 转为本地项：支持 Dify 格式（数组的数组）或旧格式（variable_selector） */
function normalizeVariableItem(item: any): [string, string] {
  if (Array.isArray(item) && item.length >= 2) return [String(item[0]), String(item[1])]
  const sel = item?.variable_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])]
  return ['', '']
}

watch(
  () => props.formData?.variables,
  (v) => {
    if (!Array.isArray(v) || v.length === 0) {
      variablesListRef.value = []
      return
    }
    variablesListRef.value = v.map((item: any) => ({ variable_selector: normalizeVariableItem(item) }))
  },
  { immediate: true, deep: true }
)

const variablesList = computed(() => variablesListRef.value)

const groupsList = computed(() => {
  const g = props.formData?.advanced_settings?.groups
  if (!Array.isArray(g)) return []
  return g.map((grp: any, idx: number) => ({
    output_type: grp?.output_type ?? 'string',
    group_name: grp?.group_name ?? `Group${idx + 1}`,
    groupId: grp?.groupId ?? '',
    variables: (grp?.variables ?? []).map((item: any) => ({ variable_selector: normalizeVariableItem(item) }))
  }))
})

function emitVariables() {
  // Dify DSL：variables 为 [[nodeId, varKey], ...]
  const payload = variablesListRef.value.map((item) => [item.variable_selector[0], item.variable_selector[1]])
  props.updateField('data.variables', payload)
}

function addVariable() {
  variablesListRef.value.push({ variable_selector: ['', ''] })
  emitVariables()
}

function onVariableSelectorChange(index: number, v: [string, string]) {
  const arr: [string, string] = Array.isArray(v) && v.length >= 2 ? [String(v[0]), String(v[1])] : ['', '']
  if (variablesListRef.value[index]) variablesListRef.value[index].variable_selector = arr
  emitVariables()
}

function removeVariable(index: number) {
  variablesListRef.value.splice(index, 1)
  emitVariables()
}

function setGroupEnabled(enabled: boolean) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: false, groups: [] }
  adv.group_enabled = enabled
  if (enabled && !Array.isArray(adv.groups)) adv.groups = []
  props.updateField('data.advanced_settings', { ...adv })
}

function setGroupOutputType(gIdx: number, outputType: string) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = [...(adv.groups ?? [])]
  const g = groups[gIdx]
  if (g) {
    groups[gIdx] = { ...g, output_type: outputType }
    props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
  }
}

function addGroup() {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = [...(adv.groups ?? [])]
  const nextNum = groups.length + 1
  groups.push({
    output_type: 'string',
    variables: [],
    group_name: `Group${nextNum}`,
    groupId: randomUUID()
  })
  props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
}

function removeGroup(gIdx: number) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = [...(adv.groups ?? [])]
  groups.splice(gIdx, 1)
  props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
}

/** 写回时保证每组含 group_name、groupId，variables 为 Dify 格式（数组的数组） */
function ensureGroupsDify(groups: any[]): any[] {
  return groups.map((g: any, idx: number) => ({
    ...g,
    group_name: g.group_name ?? `Group${idx + 1}`,
    groupId: g.groupId ?? randomUUID(),
    variables: Array.isArray(g.variables) ? g.variables.map((x: any) => (Array.isArray(x) ? [x[0], x[1]] : [x?.variable_selector?.[0] ?? '', x?.variable_selector?.[1] ?? ''])) : []
  }))
}

function addGroupVariable(gIdx: number) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = (adv.groups ?? []).map((g: any, i: number) => {
    if (i !== gIdx) return g
    const vars = Array.isArray(g.variables) ? [...g.variables] : []
    vars.push(['', ''])
    return { ...g, variables: vars }
  })
  props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
}

function setGroupVariableSelector(gIdx: number, vIdx: number, val: [string, string]) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = (adv.groups ?? []).map((g: any, i: number) => {
    if (i !== gIdx) return g
    const vars = Array.isArray(g.variables) ? g.variables.map((x: any) => normalizeVariableItem(x)) : []
    vars[vIdx] = [String(val[0]), String(val[1])]
    return { ...g, variables: vars }
  })
  props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
}

function removeGroupVariable(gIdx: number, vIdx: number) {
  const adv = props.formData?.advanced_settings ?? { group_enabled: true, groups: [] }
  const groups = (adv.groups ?? []).map((g: any, i: number) => {
    if (i !== gIdx) return g
    const vars = Array.isArray(g.variables) ? [...g.variables] : []
    vars.splice(vIdx, 1)
    return { ...g, variables: vars }
  })
  props.updateField('data.advanced_settings', { ...adv, groups: ensureGroupsDify(groups) })
}
</script>

<style scoped>
.variable-aggregator-config {
  margin-top: 8px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 10px 0;
}
.mode-tip {
  margin-top: 4px;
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
.section-header-inline {
  display: flex;
  align-items: center;
  gap: 8px;
}
.section-header-inline .data-type-tag,
.section-header-inline .group-type-tag {
  margin-left: auto;
}
.help-icon {
  font-size: 14px;
  color: var(--el-text-color-secondary);
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: var(--config-gap-md);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-empty-border);
  border-radius: var(--config-section-radius);
}
.variables-list .variable-item {
  background: var(--config-section-bg);
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  margin-bottom: 8px;
  border: 1px solid var(--config-section-border);
}
.variable-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.variable-index {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  min-width: 28px;
}
.groups-list {
  margin-top: 10px;
}
.group-block {
  background: var(--config-section-bg);
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  margin-bottom: 10px;
  border: 1px solid var(--config-section-border);
}
.group-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.group-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 13px;
  font-weight: 600;
}
.output-type-select {
  flex: 1 1 140px;
  width: auto;
  min-width: 0;
}
.group-header :deep(.el-button) {
  margin-left: auto;
}
.add-group-btn {
  margin-top: 4px;
}
.group-variables .variable-row {
  margin-bottom: 6px;
}
.group-variables .variable-row:last-of-type {
  margin-bottom: 8px;
}
</style>
