<template>
  <div class="grading-value">
    <el-select :model-value="type" :disabled="disabled" :aria-label="`${label}类型`" @change="setType">
      <el-option label="文本" value="string" />
      <el-option label="数字" value="number" />
      <el-option label="布尔值" value="boolean" />
      <el-option label="空值" value="null" />
    </el-select>
    <el-input v-if="type === 'string'" :model-value="String(model ?? '')" :disabled="disabled" :aria-label="label"
      @update:model-value="model = $event" />
    <el-input-number v-else-if="type === 'number'" :model-value="typeof model === 'number' ? model : undefined"
      :disabled="disabled" :aria-label="label" :controls="false" @update:model-value="model = $event ?? undefined" />
    <el-select v-else-if="type === 'boolean'" :model-value="model === true ? 'true' : 'false'" :disabled="disabled"
      :aria-label="label" @change="model = $event === 'true'">
      <el-option label="true" value="true" />
      <el-option label="false" value="false" />
    </el-select>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { GradingPrimitive } from '@/api/taskManageApi'

const model = defineModel<GradingPrimitive>()
defineProps<{ label: string; disabled: boolean }>()
const type = computed(() => model.value === null ? 'null' : typeof model.value === 'undefined' ? 'string' : typeof model.value)

function setType(value: string) {
  if (value === 'number') model.value = 0
  else if (value === 'boolean') model.value = false
  else if (value === 'null') model.value = null
  else model.value = ''
}
</script>

<style scoped>
.grading-value {
  display: grid;
  grid-template-columns: minmax(72px, 90px) minmax(0, 1fr);
  gap: 8px;
  width: 100%;
}

.grading-value > * {
  width: 100%;
}
</style>
