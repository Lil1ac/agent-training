<template>
  <el-select
    :model-value="modelValue"
    :placeholder="placeholder"
    size="small"
    class="config-value-type-select"
    @update:model-value="(value: string) => emit('update:modelValue', value)"
  >
    <el-option v-for="option in normalizedOptions" :key="option.value" :label="option.label" :value="option.value" />
  </el-select>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    modelValue?: string
    options?: Array<string | { label: string; value: string }>
    placeholder?: string
  }>(),
  {
    placeholder: '类型',
    options: () => ['string', 'number', 'boolean', 'object', 'array[string]']
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
}>()

const normalizedOptions = computed(() =>
  props.options.map((option) => (typeof option === 'string' ? { label: option, value: option } : option))
)
</script>

<style scoped>
.config-value-type-select {
  width: 100%;
}
</style>

