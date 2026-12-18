<template>
  <el-form-item class="native-chat-window" label="历史对话轮数">
    <el-input-number :model-value="value ?? 4" :min="0" :max="4" :step="1" step-strictly
      :disabled="disabled" @change="emit('change', $event ?? 4)" />
    <p>只带入最近的完整问答。设为 0 时，此节点不读取历史。</p>
  </el-form-item>
</template>

<script setup lang="ts">
defineProps<{ value?: number; disabled: boolean }>()
const emit = defineEmits<{ change: [value: number] }>()
</script>

<style scoped>
.native-chat-window p {
  width: 100%;
  margin: 6px 0 0;
  color: var(--config-tip-color, var(--el-text-color-secondary));
  font-size: var(--config-tip-size, 12px);
  line-height: 1.55;
}
</style>
