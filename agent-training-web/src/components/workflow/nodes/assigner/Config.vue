<template>
  <div class="native-assigner">
    <p v-if="!variables.length" class="hint">请将节点放入循环，并在循环节点中添加变量。</p>
    <p v-else class="hint">每条路径上，每个变量一轮只能写入一次。新值在本轮结束时生效。</p>
    <section v-for="(row, i) in items" :key="i" class="assignment">
      <div class="line">
        <el-select :model-value="row.variable_selector?.[1]" placeholder="循环变量" :disabled="!editable"
          @change="patch(i, { variable_selector: [owner, $event], operation: 'set', input_type: 'constant', value: '' })">
          <el-option v-for="v in variables" :key="v.label" :value="v.label" :label="v.label"
            :disabled="items.some((r, j) => i !== j && r.variable_selector?.[1] === v.label)" />
        </el-select>
        <el-select :model-value="row.operation" :disabled="!editable" @change="patch(i, { operation: $event })">
          <el-option label="设为" value="set" />
          <el-option label="清空" value="clear" />
          <el-option v-for="op in arithmetic(row)" :key="op" :value="op" :label="op" />
        </el-select>
        <el-button link type="danger" :disabled="!editable" @click="remove(i)">删除</el-button>
      </div>
      <div v-if="row.operation !== 'clear'" class="line">
        <el-select :model-value="row.input_type" :disabled="!editable"
          @change="patch(i, { input_type: $event, value: $event === 'variable' ? ['', ''] : '' })">
          <el-option label="常量" value="constant" />
          <el-option label="上游变量" value="variable" />
        </el-select>
        <el-select v-if="row.input_type === 'variable'" :model-value="row.value?.[0] ? row.value.join('.') : undefined"
          filterable placeholder="选择变量" :disabled="!editable" @change="patch(i, { value: $event.split('.') })">
          <el-option-group v-for="group in variableGroups" :key="group.id" :label="group.label">
            <el-option v-for="opt in group.options" :key="opt.value" :value="group.id + '.' + opt.value"
              :label="group.label + ' · ' + opt.label" :disabled="opt.type?.toLowerCase() !== kind(row)" />
          </el-option-group>
        </el-select>
        <el-select v-else-if="kind(row) === 'boolean'" :model-value="String(row.value)" :disabled="!editable"
          @change="patch(i, { value: $event })">
          <el-option value="true" label="true" /><el-option value="false" label="false" />
        </el-select>
        <el-input v-else :model-value="row.value" :disabled="!editable" :placeholder="kind(row) === 'number' ? '输入数字' : '输入文本'"
          @update:model-value="patch(i, { value: $event })" />
      </div>
    </section>
    <el-button plain :disabled="!editable || items.length >= variables.length" @click="add">添加赋值</el-button>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, type Ref } from 'vue'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

defineOptions({ inheritAttrs: false })
type Item = { variable_selector: string[]; input_type: string; operation: string; value: any }
const props = defineProps<{
  formData: Record<string, any>
  variableGroups: VariableGroup[]
  sourceNodes: any[]
  canEdit: (path: string) => boolean
  updateField: (path: string, value: any) => void
}>()
const node = inject<Ref<any>>('editingNode')
const owner = computed(() => node?.value?.parentNode ?? node?.value?.parentId)
const editable = computed(() => props.canEdit('data.items'))
const variables = computed<Array<{label: string; var_type: string}>>(() =>
  props.sourceNodes.find(n => n.id === owner.value)?.data?.loop_variables ?? [])
const items = computed<Item[]>(() => props.formData.items ?? [])
const kind = (item: Item) => variables.value.find(v => v.label === item.variable_selector?.[1])?.var_type
const arithmetic = (item: Item) => kind(item) === 'number' ? ['+=', '-=', '*=', '/='] : []
function patch(i: number, fields: Partial<Item>) {
  props.updateField('data.items', items.value.map((row, j) => i === j ? { ...row, ...fields } : row))
}
function remove(i: number) {
  props.updateField('data.items', items.value.filter((_, j) => i !== j))
}
function add() {
  const variable = variables.value.find(v => !items.value.some(row => row.variable_selector?.[1] === v.label))
  if (!variable) return
  props.updateField('data.items', [...items.value, {
    variable_selector: [owner.value, variable.label], input_type: 'constant',
    operation: variable.var_type === 'number' ? '+=' : 'set',
    value: variable.var_type === 'number' ? '1' : variable.var_type === 'boolean' ? 'true' : ''
  }])
}
</script>

<style scoped>
.line { display: flex; gap: 8px; align-items: center; margin-block: 8px; }
.line > :first-child { flex: 0 0 38%; }
.assignment { padding-block: 8px; border-top: 1px solid var(--node-card-border); }
.hint { line-height: 1.6; color: var(--el-text-color-secondary); }
</style>
