<template>
  <div class="list-operator-config">
    <p class="form-tip">对上游列表变量进行操作，如取元素、长度、首尾等。与 Dify 列表操作节点一致。</p>

    <div class="section">
      <h4>列表来源</h4>
      <VariableSelector
        :model-value="listVariableSelector"
        :source-nodes="sourceNodes"
        @update:model-value="onListVariableChange"
      />
    </div>

    <div class="section">
      <h4>过滤</h4>
      <el-switch
        :model-value="!!formData.filter_by?.enabled"
        :disabled="!canEdit('data.filter_by.enabled')"
        @update:model-value="(v: boolean) => updateFilterEnabled(v)"
      />
      <div v-if="formData.filter_by?.enabled" class="sub-form">
        <el-input
          :model-value="firstCondition.key"
          placeholder="字段名，文件列表可用 name"
          :disabled="!canEdit('data.filter_by.conditions')"
          @update:model-value="(v: string) => updateCondition({ key: v })"
        />
        <el-select
          :model-value="firstCondition.comparison_operator"
          placeholder="比较方式"
          style="width: 100%"
          :disabled="!canEdit('data.filter_by.conditions')"
          @update:model-value="(v: string) => updateCondition({ comparison_operator: v })"
        >
          <el-option label="包含" value="contains" />
          <el-option label="不包含" value="not contains" />
          <el-option label="等于" value="is" />
          <el-option label="不等于" value="is not" />
          <el-option label="为空" value="empty" />
          <el-option label="不为空" value="not empty" />
        </el-select>
        <el-input
          :model-value="String(firstCondition.value ?? '')"
          placeholder="比较值"
          :disabled="!canEdit('data.filter_by.conditions') || conditionNoValue"
          @update:model-value="(v: string) => updateCondition({ value: v })"
        />
      </div>
    </div>

    <div class="section">
      <h4>提取</h4>
      <el-checkbox
        :model-value="!!formData.extract_by?.enabled"
        :disabled="!canEdit('data.extract_by.enabled')"
        @update:model-value="(v: boolean) => updateExtractEnabled(v)"
      >
        按序号提取片段
      </el-checkbox>
      <el-input
        v-if="formData.extract_by?.enabled"
        :model-value="formData.extract_by?.serial || '1'"
        placeholder="例如 1、2、1:3"
        :disabled="!canEdit('data.extract_by.serial')"
        @update:model-value="(v: string) => updateField('data.extract_by.serial', v)"
      />
    </div>

    <div class="section">
      <h4>排序</h4>
      <el-checkbox
        :model-value="!!formData.order_by?.enabled"
        :disabled="!canEdit('data.order_by.enabled')"
        @update:model-value="(v: boolean) => updateOrderEnabled(v)"
      >
        启用排序
      </el-checkbox>
      <div v-if="formData.order_by?.enabled" class="sub-form">
        <el-input
          :model-value="String(formData.order_by?.key || '')"
          placeholder="排序字段，简单数组可留空"
          :disabled="!canEdit('data.order_by.key')"
          @update:model-value="(v: string) => updateField('data.order_by.key', v)"
        />
        <el-select
          :model-value="formData.order_by?.value || 'asc'"
          style="width: 100%"
          :disabled="!canEdit('data.order_by.value')"
          @update:model-value="(v: string) => updateField('data.order_by.value', v)"
        >
          <el-option label="升序" value="asc" />
          <el-option label="降序" value="desc" />
        </el-select>
      </div>
    </div>

    <div class="section">
      <h4>限制数量</h4>
      <el-checkbox
        :model-value="!!formData.limit?.enabled"
        :disabled="!canEdit('data.limit.enabled')"
        @update:model-value="(v: boolean) => updateLimitEnabled(v)"
      >
        只保留前 N 条
      </el-checkbox>
      <el-input-number
        v-if="formData.limit?.enabled"
        :model-value="Number(formData.limit?.size ?? 10)"
        :min="1"
        style="width: 100%"
        :disabled="!canEdit('data.limit.size')"
        @update:model-value="(v: number) => updateField('data.limit.size', v)"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import VariableSelector from '../../VariableSelector.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const listVariableSelector = computed<[string, string]>(() => {
  const sel = props.formData?.variable
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])]
  return ['', '']
})

const firstCondition = computed(() => {
  const conditions = props.formData?.filter_by?.conditions
  return Array.isArray(conditions) && conditions[0]
    ? conditions[0]
    : { key: '', comparison_operator: 'contains', value: '' }
})

const conditionNoValue = computed(() =>
  ['empty', 'not empty'].includes(String(firstCondition.value.comparison_operator || ''))
)

function onListVariableChange(val: [string, string]) {
  const arr = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : []
  props.updateField('data.variable', arr)
}

function updateFilterEnabled(enabled: boolean) {
  props.updateField('data.filter_by.enabled', enabled)
  if (enabled && !Array.isArray(props.formData?.filter_by?.conditions)) {
    props.updateField('data.filter_by.conditions', [])
  }
}

function updateCondition(partial: Record<string, unknown>) {
  const current = firstCondition.value
  const next = { ...current, ...partial }
  if (['empty', 'not empty'].includes(String(next.comparison_operator))) next.value = ''
  props.updateField('data.filter_by.conditions', [next])
}

function updateExtractEnabled(enabled: boolean) {
  props.updateField('data.extract_by.enabled', enabled)
  if (enabled && !props.formData?.extract_by?.serial) props.updateField('data.extract_by.serial', '1')
}

function updateOrderEnabled(enabled: boolean) {
  props.updateField('data.order_by.enabled', enabled)
  if (enabled && !props.formData?.order_by?.value) props.updateField('data.order_by.value', 'asc')
}

function updateLimitEnabled(enabled: boolean) {
  props.updateField('data.limit.enabled', enabled)
  if (enabled && props.formData?.limit?.size == null) props.updateField('data.limit.size', 10)
}
</script>

<style scoped>
.list-operator-config {
  margin-top: var(--config-gap-sm);
}
.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0 0 var(--config-gap-sm) 0;
  line-height: 1.5;
}
.section {
  margin-bottom: var(--config-gap-lg);
}
.section h4 {
  margin: 0 0 var(--config-gap-sm) 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.sub-form {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
  margin-top: var(--config-gap-sm);
}
</style>
