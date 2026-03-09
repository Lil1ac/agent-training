<template>
  <div class="model-select-and-config">
    <el-form-item :label="selectLabel" required>
      <el-select
        :model-value="modelId"
        placeholder="选择模型"
        style="width: 100%"
        :disabled="disabled"
        clearable
        @update:model-value="$emit('update:modelId', $event)"
      >
        <el-option v-for="(meta, id) in modelMeta" :key="id" :label="meta.label" :value="id" />
      </el-select>
    </el-form-item>
    <div v-if="modelId" class="model-params-trigger">
      <el-button
        type="primary"
        link
        size="small"
        :disabled="disabled"
        @click="openParamsDialog"
      >
        <el-icon><Setting /></el-icon>
        配置参数
      </el-button>
    </div>
    <ModelParamsDialog
      v-model="paramsDialogVisible"
      :completion-params="completionParams"
      @confirm="onParamsConfirm"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { Setting } from '@element-plus/icons-vue'
import ModelParamsDialog from './ModelParamsDialog.vue'
import type { CompletionParamsDSL } from '@/config/defaultModel'

const props = withDefaults(
  defineProps<{
    modelId: string
    /** 仅用于兼容旧用法，若传了 completionParams 则以弹窗配置为准 */
    temperature?: number
    modelMeta: Record<string, { label: string; params?: string[] }>
    /** 完整 completion_params，弹窗内编辑并回写 */
    completionParams?: CompletionParamsDSL | null
    openKeys?: string[]
    disabled?: boolean
    /** 保留兼容，当前一律用弹窗配置 */
    hideConfigCollapse?: boolean
    selectLabel?: string
  }>(),
  { disabled: false, hideConfigCollapse: true, selectLabel: '模型选择', temperature: 0.7 }
)

const selectLabel = computed(() => props.selectLabel ?? '模型选择')

const emit = defineEmits<{
  (e: 'update:modelId', v: string): void
  (e: 'update:temperature', v: number): void
  (e: 'update:openKeys', v: string[]): void
  (e: 'update:completionParams', v: CompletionParamsDSL): void
}>()

const paramsDialogVisible = ref(false)

function openParamsDialog() {
  paramsDialogVisible.value = true
}

function onParamsConfirm(params: CompletionParamsDSL) {
  emit('update:completionParams', params)
  emit('update:temperature', params.temperature ?? 0.7)
}
</script>

<style scoped>
.model-select-and-config {
  margin-bottom: 0;
}
.model-params-trigger {
  margin-top: 4px;
  margin-bottom: 4px;
}
</style>
