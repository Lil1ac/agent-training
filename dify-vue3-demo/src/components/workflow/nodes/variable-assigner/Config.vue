<template>
  <div class="variable-assigner-config">
    <p class="form-tip">为变量赋值，与 Dify 变量赋值节点一致。聊天工作流中仅可引用「全局变量」中的变量。</p>

    <div class="section">
      <h4>变量</h4>
      <div class="item-row item-row--var">
        <!-- 聊天工作流且有全局变量：从全局变量中选择 -->
        <el-select
          v-if="isChatWorkflow && conversationVariables?.length"
          :model-value="singleItem.variable_selector?.[1] ?? ''"
          placeholder="选择全局变量"
          style="flex: 1"
          :disabled="!canEdit('data.items')"
          filterable
          @update:model-value="(v: string) => setVarName(v)"
        >
          <el-option
            v-for="cv in conversationVariables"
            :key="cv.id || cv.name"
            :label="cv.name"
            :value="cv.name"
          >
            <span>{{ cv.name }}</span>
            <span class="var-type-tag">{{ cv.value_type || 'string' }}</span>
          </el-option>
        </el-select>
        <!-- 聊天工作流但无全局变量：提示先添加 -->
        <div v-else-if="isChatWorkflow" class="assigner-chat-empty-hint">
          请在右侧「全局变量」中先添加变量后再选择
        </div>
        <!-- 非聊天工作流：从上游节点选择 -->
        <VariableSelector
          v-else
          :model-value="singleItem.variable_selector ?? ['', '']"
          :source-nodes="sourceNodes"
          style="flex: 1"
          @update:model-value="setSelector"
        />
      </div>
    </div>

    <div class="section">
      <h4>操作</h4>
      <el-select
        :model-value="uiOperation"
        placeholder="选择操作"
        style="width: 100%"
        :disabled="!canEdit('data.items')"
        @update:model-value="setOperation"
      >
        <el-option label="覆盖" value="over-write" />
        <el-option label="清空" value="clear" />
        <el-option label="设置" value="set" />
      </el-select>
    </div>

    <div v-if="uiOperation === 'set' || uiOperation === 'over-write'" class="section">
      <h4>赋值内容</h4>
      <!-- 聊天工作流：从全局变量中选择一个变量，取其值作为赋值内容 -->
      <template v-if="isChatWorkflow">
        <div v-if="!conversationVariables?.length" class="assigner-chat-empty-hint">
          请在右侧「全局变量」中先添加变量
        </div>
        <el-select
          v-else
          :model-value="singleItem.value_selector?.[1] ?? singleItem.value ?? ''"
          placeholder="从全局变量选择"
          style="width: 100%"
          :disabled="!canEdit('data.items')"
          filterable
          @update:model-value="setValueFromGlobalVar"
        >
          <el-option
            v-for="cv in conversationVariables"
            :key="cv.id || cv.name"
            :label="cv.name"
            :value="cv.name"
          >
            <span>{{ cv.name }}</span>
            <span class="var-type-tag">{{ cv.value_type || 'string' }}</span>
          </el-option>
        </el-select>
      </template>
      <!-- 非聊天工作流：常量或上游节点变量 -->
      <template v-else>
        <el-select
          :model-value="singleItem.input_type ?? 'constant'"
          placeholder="输入类型"
          size="small"
          style="width: 100px; margin-bottom: 6px"
          :disabled="!canEdit('data.items')"
          @update:model-value="(v: string) => setField('input_type', v)"
        >
          <el-option label="常量" value="constant" />
          <el-option label="变量" value="variable" />
        </el-select>
        <el-input
          v-if="(singleItem.input_type ?? 'constant') === 'constant'"
          :model-value="singleItem.value ?? ''"
          placeholder="赋值内容"
          size="small"
          :disabled="!canEdit('data.items')"
          @update:model-value="(v: string) => setField('value', v)"
        />
        <VariableSelector
          v-else
          :model-value="singleItem.value_selector ?? ['', '']"
          :source-nodes="sourceNodes"
          @update:model-value="(v: [string, string]) => setValueSelector(v)"
        />
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import VariableSelector from '../../VariableSelector.vue'

export interface ConversationVariable {
  id?: string
  name: string
  value_type?: string
  value?: string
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
  const selector: [string, string] = Array.isArray(sel) && sel.length >= 2
    ? [String(sel[0]), String(sel[1])]
    : ['conversation', '']
  return {
    variable_selector: selector,
    write_mode: raw?.write_mode ?? 'over-write',
    input_type: raw?.input_type ?? 'constant',
    value: raw?.value ?? '',
    operation: raw?.operation ?? 'set',
    value_selector: Array.isArray(raw?.value_selector) && raw.value_selector.length >= 2
      ? [String(raw.value_selector[0]), String(raw.value_selector[1])]
      : ['', '']
  }
}

/** 只保留一条，与 DSL items[0] 对应 */
const singleItem = computed(() => {
  const form = props.formData
  if (Array.isArray(form?.items) && form.items.length > 0) {
    return normalizeItem(form.items[0])
  }
  if (Array.isArray(form?.variables) && form.variables.length > 0) {
    return normalizeItem(form.variables[0])
  }
  return normalizeItem({})
})

/** 操作：覆盖 / 清空 / 设置。DSL 中 清空=operation clear；覆盖=set+over-write；设置=set+append */
const uiOperation = computed(() => {
  const op = singleItem.value.operation
  if (op === 'clear') return 'clear'
  const mode = singleItem.value.write_mode
  if (mode === 'over-write') return 'over-write'
  return 'set'
})

function ensureItems() {
  const form = props.formData
  if (!form) return
  if (!Array.isArray(form.items) || form.items.length === 0) {
    const legacy = form.variables
    if (Array.isArray(legacy) && legacy.length > 0) {
      props.updateField('data.items', legacy.map((v: any) => ({
        variable_selector: Array.isArray(v?.variable_selector) && v.variable_selector.length >= 2
          ? [String(v.variable_selector[0]), String(v.variable_selector[1])]
          : ['conversation', ''],
        write_mode: v?.write_mode ?? 'over-write',
        input_type: v?.input_type ?? 'constant',
        value: v?.value ?? '',
        operation: v?.operation ?? 'set'
      })))
    } else {
      props.updateField('data.items', [{
        variable_selector: ['conversation', ''],
        write_mode: 'over-write',
        input_type: 'constant',
        value: '',
        operation: 'set'
      }])
    }
    return
  }
}

function writeSingleItem(partial: Record<string, any>) {
  ensureItems()
  const form = props.formData
  const list = Array.isArray(form?.items) ? [...form.items] : []
  if (list.length === 0) list.push(normalizeItem({}))
  const cur = list[0] as any
  Object.assign(cur, partial)
  props.updateField('data.items', list)
}

function setVarName(name: string) {
  writeSingleItem({ variable_selector: ['conversation', name] })
}

function setSelector(v: [string, string]) {
  writeSingleItem({ variable_selector: v })
}

function setOperation(uiOp: string) {
  if (uiOp === 'clear') {
    writeSingleItem({ operation: 'clear' })
    return
  }
  if (uiOp === 'over-write') {
    writeSingleItem({ operation: 'set', write_mode: 'over-write' })
    return
  }
  writeSingleItem({ operation: 'set', write_mode: 'append' })
}

function setField(field: string, value: any) {
  const update: Record<string, any> = {}
  update[field] = value
  writeSingleItem(update)
}

function setValueSelector(v: [string, string]) {
  writeSingleItem({ value_selector: v })
}

/** 聊天工作流下：赋值内容选自全局变量，存为 value_selector ['conversation', name] */
function setValueFromGlobalVar(varName: string) {
  writeSingleItem({
    input_type: 'variable',
    value_selector: ['conversation', varName],
    value: ''
  })
}
</script>

<style scoped>
.variable-assigner-config {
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
.item-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.item-row--var {
  margin-bottom: 0;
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
