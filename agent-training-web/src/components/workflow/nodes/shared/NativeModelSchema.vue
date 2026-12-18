<template>
  <section class="schema">
    <div class="row">
      <strong>{{ classify ? '分类出口' : '提取字段' }}</strong>
      <el-button link type="primary" :disabled="!editable || rows.length >= limit" @click="add">
        {{ classify ? '添加分类' : '添加字段' }}
      </el-button>
    </div>
    <div v-for="(row, i) in rows" :key="row.id ?? i" class="field">
      <div class="row">
        <el-input :model-value="row.name" :maxlength="classify ? 128 : 64" :disabled="!editable"
          :placeholder="classify ? '分类名称' : '字段名，例如 price'" @update:model-value="change(i, 'name', $event)" />
        <el-select v-if="!classify" :model-value="row.type" :disabled="!editable" @change="change(i, 'type', $event)">
          <el-option label="文本" value="string" />
          <el-option label="数字" value="number" />
          <el-option label="布尔" value="boolean" />
        </el-select>
        <el-button link type="danger" :disabled="!editable || rows.length <= minimum" @click="remove(i)">删除</el-button>
      </div>
      <el-input v-if="!classify" :model-value="row.description" maxlength="256" placeholder="说明字段含义和单位（可选）"
        :disabled="!editable" @update:model-value="change(i, 'description', $event)" />
    </div>
    <p v-if="classify">设置 2 至 8 个不同的分类，并连接每个出口。每次只执行选中的分支。</p>
    <p v-else>最多 12 个必填字段。字段名以英文字母或下划线开头，缺失或类型不符会停止运行。</p>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{
  formData: Record<string, any>
  canEdit: (path: string) => boolean
  updateField: (path: string, value: any) => void
}>()
const classify = computed(() => props.formData.type === 'question-classifier')
const name = computed(() => classify.value ? 'classes' : 'parameters')
const path = computed(() => 'data.' + name.value)
const rows = computed<Record<string, any>[]>(() => props.formData[name.value] ?? [])
const minimum = computed(() => classify.value ? 2 : 1)
const limit = computed(() => classify.value ? 8 : 12)
const editable = computed(() => props.canEdit(path.value))
function change(index: number, key: string, value: string) {
  props.updateField(path.value, rows.value.map((row, i) => i === index ? { ...row, [key]: value } : row))
}
function add() {
  // 展示名可编辑，出口 ID 一经创建就保持不变。
  let next = rows.value.length + 1
  while (rows.value.some(row => row.id === 'class_' + next || row.name === '分类 ' + next)) next++
  props.updateField(path.value, [...rows.value, classify.value
    ? { id: 'class_' + next, name: '分类 ' + next } : { name: '', type: 'string' }])
}
function remove(index: number) {
  props.updateField(path.value, rows.value.filter((_, i) => i !== index))
}
</script>

<style scoped>
.schema { display: grid; gap: 12px; }
.row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.row :deep(.el-input) { min-width: 0; }
.row :deep(.el-select) { flex: 0 0 94px; }
.field { display: grid; gap: 6px; }
p { margin: 0; font-size: 12px; color: var(--el-text-color-secondary); line-height: 1.6; }
</style>
