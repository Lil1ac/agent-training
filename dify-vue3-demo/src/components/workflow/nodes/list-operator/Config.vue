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
      <h4>操作类型</h4>
      <el-select
        :model-value="formData.operation"
        placeholder="选择操作"
        style="width: 100%"
        :disabled="!canEdit('data.operation')"
        @update:model-value="(v: string) => updateField('data.operation', v)"
      >
        <el-option label="get（按索引取元素）" value="get" />
        <el-option label="size（长度）" value="size" />
        <el-option label="first（首个）" value="first" />
        <el-option label="last（末个）" value="last" />
      </el-select>
    </div>

    <div v-if="formData.operation === 'get'" class="section">
      <h4>索引</h4>
      <el-input-number
        :model-value="formData.index"
        :min="0"
        placeholder="索引"
        style="width: 100%"
        :disabled="!canEdit('data.index')"
        @update:model-value="(v: number) => updateField('data.index', v)"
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

const listVariableSelector = computed(() => {
  const list = props.formData?.list
  if (Array.isArray(list) && list.length >= 2) return [String(list[0]), String(list[1])]
  const sel = props.formData?.list_variable_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])]
  return ['', '']
})

function onListVariableChange(val: [string, string]) {
  const arr = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : []
  props.updateField('data.list', arr)
}
</script>

<style scoped>
.list-operator-config {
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
</style>
