<template>
  <div class="assigner-config">
    <p class="form-tip">为变量赋值，支持多个变量。聊天工作流中仅可引用「全局变量」中的变量。</p>

    <div class="section">
      <div class="section-head">
        <h4>变量列表</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.items')"
          @click="addItem"
        >
          <el-icon><Plus /></el-icon>
          添加变量
        </el-button>
      </div>

      <div v-if="!itemsList.length" class="empty-hint">暂无赋值项，点击「添加变量」添加。</div>

      <div v-for="(item, idx) in itemsList" :key="idx" class="item-card">
        <div class="item-card__head">
          <span class="item-card__title">变量 {{ idx + 1 }}</span>
          <el-button
            type="danger"
            link
            size="small"
            :disabled="!canEdit('data.items') || itemsList.length <= 1"
            @click="removeItem(idx)"
          >
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
        </div>

        <div class="item-row">
          <span class="item-label">变量</span>
          <template v-if="isChatWorkflow && conversationVariables?.length">
            <el-select
              :model-value="conversationVarNameForDisplay(item)"
              placeholder="选择全局变量"
              style="flex: 1"
              :disabled="!canEdit('data.items')"
              filterable
              @update:model-value="(v: string) => setItemVarName(idx, v)"
            >
              <el-option
                v-for="cv in conversationVariables"
                :key="cv.name"
                :label="cv.name || '—'"
                :value="cv.name"
              >
                <span>{{ cv.name || '—' }}</span>
                <span class="var-type-tag">{{ cv.value_type || 'string' }}</span>
              </el-option>
            </el-select>
          </template>
          <div v-else-if="isChatWorkflow" class="assigner-chat-empty-hint">
            请在右侧「全局变量」中先添加变量后再选择
          </div>
          <VariableSelector
            v-else
            :model-value="item.variable_selector ?? ['', '']"
            :source-nodes="sourceNodes"
            style="flex: 1"
            @update:model-value="(v: [string, string]) => setItemSelector(idx, v)"
          />
        </div>

        <div class="item-row">
          <span class="item-label">操作</span>
          <el-select
            :model-value="uiOperation(item)"
            placeholder="选择操作"
            style="flex: 1"
            :disabled="!canEdit('data.items')"
            @update:model-value="(v: string) => setItemOperation(idx, v)"
          >
            <el-option label="覆盖" value="over-write" />
            <el-option label="清空" value="clear" />
            <el-option label="设置" value="set" />
            <template v-if="isNumberType(item)">
              <el-option label="+=" value="+=" />
              <el-option label="-=" value="-=" />
              <el-option label="*=" value="*=" />
              <el-option label="/=" value="/=" />
            </template>
          </el-select>
        </div>

        <template v-if="showValueInput(item)">
          <div class="item-row">
            <span class="item-label">赋值内容</span>
            <template v-if="isChatWorkflow">
              <!-- 设置操作：只支持自己打字，不选变量 -->
              <el-input
                :model-value="Array.isArray(item.value) ? '' : (item.value ?? '')"
                placeholder="输入赋值内容"
                size="small"
                style="flex: 1"
                :disabled="!canEdit('data.items')"
                @update:model-value="(v: string) => setItemField(idx, 'value', v)"
              />
            </template>
            <template v-else>
              <el-select
                :model-value="item.input_type ?? 'constant'"
                placeholder="输入类型"
                size="small"
                class="input-type-select"
                :disabled="!canEdit('data.items')"
                @update:model-value="(v: string) => setItemField(idx, 'input_type', v)"
              >
                <el-option label="常量" value="constant" />
                <el-option label="变量" value="variable" />
              </el-select>
              <el-input
                v-if="(item.input_type ?? 'constant') === 'constant'"
                :model-value="item.value ?? ''"
                placeholder="赋值内容"
                size="small"
                style="flex: 1"
                :disabled="!canEdit('data.items')"
                @update:model-value="(v: string) => setItemField(idx, 'value', v)"
              />
              <VariableSelector
                v-else
                :model-value="(Array.isArray(item.value) ? item.value : ['', '']) as [string, string]"
                :source-nodes="sourceNodes"
                style="flex: 1"
                @update:model-value="(v: [string, string]) => setItemValueSelector(idx, v)"
              />
            </template>
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, watch } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import { getOutputVariables } from '../index'

export interface ConversationVariable {
  id?: string
  name: string
  value_type?: string
  value?: unknown
  description?: string
}

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
  conversationVariables?: ConversationVariable[]
  isChatWorkflow?: boolean
}>()

function normalizeItem(raw: any): Record<string, any> {
  const sel = raw?.variable_selector
  let selector: [string, string] = Array.isArray(sel) && sel.length >= 2
    ? [String(sel[0]), String(sel[1])]
    : ['conversation', '']
  if (props.isChatWorkflow && selector[0] === 'conversation' && selector[1] && props.conversationVariables?.length) {
    const cv = props.conversationVariables.find((c) => c.id === selector[1] || c.name === selector[1])
    if (cv) selector = ['conversation', cv.name]
  }
  const inputType = raw?.input_type ?? 'constant'
  let value: any = raw?.value ?? ''
  if (inputType === 'variable') {
    if (Array.isArray(value) && value.length >= 2) {
      value = [String(value[0]), String(value[1])]
    } else if (Array.isArray(raw?.value_selector) && raw.value_selector.length >= 2) {
      value = [String(raw.value_selector[0]), String(raw.value_selector[1])]
    } else {
      value = ['', '']
    }
  }
  return {
    variable_selector: selector,
    write_mode: raw?.write_mode ?? 'over-write',
    input_type: inputType,
    value,
    operation: raw?.operation ?? 'over-write',
  }
}

function ensureItems(): Record<string, any>[] {
  const form = props.formData
  if (!form) return []
  if (Array.isArray(form.items) && form.items.length > 0) {
    return form.items.map((v: any) => normalizeItem(v))
  }
  if (Array.isArray(form.variables) && form.variables.length > 0) {
    return form.variables.map((v: any) => normalizeItem(v))
  }
  return [normalizeItem({})]
}

const itemsList = computed(() => ensureItems())

// 加载时若节点里存的是全局变量 id，统一写回为 name，保证序列化 DSL 为 ["conversation","变量名"]
watch(
  () => [props.formData?.items, props.conversationVariables] as const,
  ([items, convVars]) => {
    if (!props.isChatWorkflow || !Array.isArray(items) || !convVars?.length) return
    const normalized = items.map((v: any) => normalizeItem(v))
    const changed = normalized.some((n: any, i: number) => {
      const a = items[i]?.variable_selector
      return Array.isArray(a) && a[0] === 'conversation' && a[1] && n.variable_selector[1] !== a[1]
    })
    if (changed) props.updateField('data.items', normalized)
  },
  { deep: true }
)

/** 当前赋值项选中的变量是否为数字类型（用于展示 +=、-=、*=、/=） */
function isNumberType(item: Record<string, any>): boolean {
  if (props.isChatWorkflow && props.conversationVariables?.length) {
    const varName = item?.variable_selector?.[1] ?? ''
    const cv = props.conversationVariables.find(
      (c) => (c.id || c.name) === varName
    )
    const t = (cv?.value_type ?? '').toString().toLowerCase()
    return t === 'number' || t === 'num' || t === 'integer' || t === 'float'
  }
  const [nodeId, varKey] = item?.variable_selector ?? ['', '']
  if (!nodeId || !varKey) return false
  const node = props.sourceNodes?.find((n: any) => n.id === nodeId)
  if (!node?.data) return false
  const nodeType = (node.data?.type ?? node.data?.originalType ?? '').toString().toLowerCase().replace(/_/g, '-')
  const outputs = getOutputVariables(nodeType, node.data)
  const out = outputs.find((o: { name: string }) => o.name === varKey)
  const t = (out?.type ?? '').toString().toLowerCase()
  return t === 'number' || t === 'num' || t === 'integer' || t === 'float' || t === 'number[]'
}

const ARITHMETIC_OPS = ['+=', '-=', '*=', '/='] as const

function uiOperation(item: Record<string, any>): string {
  if (item?.operation === 'clear') return 'clear'
  if (ARITHMETIC_OPS.includes(item?.operation as any)) return item.operation
  if (item?.operation === 'over-write' || item?.write_mode === 'over-write') return 'over-write'
  return 'set'
}

/** 是否需要显示「赋值内容」输入（覆盖/设置/+=/-=/*=//= 均需填值） */
function showValueInput(item: Record<string, any>): boolean {
  const op = uiOperation(item)
  return op === 'set' || op === 'over-write' || ARITHMETIC_OPS.includes(op as any)
}

function writeItems(newList: Record<string, any>[]) {
  props.updateField('data.items', newList)
}

function addItem() {
  const list = ensureItems().map((i) => ({ ...i }))
  list.push(normalizeItem({}))
  writeItems(list)
}

function removeItem(idx: number) {
  const list = ensureItems().map((i) => ({ ...i }))
  if (list.length <= 1) return
  list.splice(idx, 1)
  writeItems(list)
}

function updateItemAt(idx: number, partial: Record<string, any>) {
  const list = ensureItems().map((i) => ({ ...i }))
  if (idx < 0 || idx >= list.length) return
  Object.assign(list[idx], partial)
  writeItems(list)
}

/** 聊天工作流：variable_selector 第二项应为全局变量 name；若存的是 id 则解析为 name 用于展示与持久化 */
function conversationVarNameForDisplay(item: Record<string, any>): string {
  const key = item?.variable_selector?.[1] ?? ''
  if (!key || !props.conversationVariables?.length) return key
  const cv = props.conversationVariables.find((c) => c.name === key || c.id === key)
  return cv ? cv.name : key
}

function setItemVarName(idx: number, name: string) {
  updateItemAt(idx, { variable_selector: ['conversation', name] })
}

function setItemSelector(idx: number, v: [string, string]) {
  updateItemAt(idx, { variable_selector: v })
}

function setItemOperation(idx: number, uiOp: string) {
  if (uiOp === 'clear') {
    updateItemAt(idx, { operation: 'clear' })
    return
  }
  if (uiOp === 'over-write') {
    updateItemAt(idx, { operation: 'over-write', write_mode: 'over-write' })
    return
  }
  if (ARITHMETIC_OPS.includes(uiOp as any)) {
    updateItemAt(idx, { operation: uiOp, write_mode: 'over-write' })
    return
  }
  updateItemAt(idx, { operation: 'set', write_mode: 'append' })
}

function setItemField(idx: number, field: string, value: any) {
  if (field === 'input_type') {
    const resetValue = value === 'variable' ? ['', ''] : ''
    updateItemAt(idx, { input_type: value, value: resetValue })
    return
  }
  if (field === 'value') {
    const item = ensureItems()[idx]
    if (item && item.input_type === 'constant') {
      const op = item.operation
      if (ARITHMETIC_OPS.includes(op as any) || isNumberType(item)) {
        const num = Number(value)
        if (value !== '' && !isNaN(num)) {
          updateItemAt(idx, { value: num })
          return
        }
      }
    }
  }
  updateItemAt(idx, { [field]: value })
}

function setItemValueSelector(idx: number, v: [string, string]) {
  updateItemAt(idx, { value: v })
}

</script>

<style scoped>
.assigner-config {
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
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: 8px;
}
.section h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.empty-hint {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: var(--config-gap-md);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-empty-border);
  border-radius: var(--config-section-radius);
  margin-bottom: 8px;
}
.item-card {
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  padding: var(--config-gap-md);
  margin-bottom: 10px;
  background: var(--config-section-bg);
}
.item-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.item-card__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}
.item-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
  min-width: 0;
}
.item-row > :not(.item-label) {
  min-width: 0;
  max-width: 100%;
}
.item-row:last-child {
  margin-bottom: 0;
}
.item-label {
  flex-shrink: 0;
  width: 56px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.input-type-select {
  flex: 0 1 110px;
  width: 110px;
  min-width: 0;
}
.var-type-tag {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  margin-left: 6px;
}
.assigner-chat-empty-hint {
  flex: 1;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 6px 8px;
  background: var(--el-fill-color-lighter);
  border-radius: 4px;
}
</style>
