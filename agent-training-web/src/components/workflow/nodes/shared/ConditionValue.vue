<template>
  <el-select
    v-if="kind === 'boolean'"
    :model-value="String(value ?? '')"
    size="small"
    :aria-label="label"
    :placeholder="label"
    :disabled="disabled"
    @change="emit('change', $event)"
  >
    <el-option label="真 (true)" value="true" />
    <el-option label="假 (false)" value="false" />
  </el-select>
  <el-input
    v-else
    :model-value="String(value ?? '')"
    size="small"
    :disabled="disabled"
    :aria-label="label"
    :placeholder="kind === 'number' ? '输入数字' : label"
    :maxlength="kind === 'number' ? 64 : 4000"
    :inputmode="kind === 'number' ? 'decimal' : 'text'"
    @update:model-value="emit('change', $event)"
  />
  <span v-if="kind === 'number' && !numeric" class="invalid-number" role="alert">请输入数字，例如 0 或 0.8。</span>
</template>
<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ kind?: string; value?: unknown; disabled: boolean; label: string }>()
const emit = defineEmits<{ change: [value: string] }>()
// 保留数字输入的原始精度，允许输入过程中的负号和小数点，编译阶段负责精度范围检查。
const numeric = computed(() => /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?$/.test(String(props.value)))
</script>
<style scoped>
.invalid-number {
  grid-column: 1/-1;
  font-size: 12px;
  color: var(--status-fail-color);
}
</style>
