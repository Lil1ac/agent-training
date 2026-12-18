<template>
  <div class="model-select-and-config">
    <el-form-item :label="selectLabel" required>
      <WorkflowModelSelect
        :selection="selection"
        :disabled="disabled"
        @select="emit('select', $event)"
      />
    </el-form-item>
    <div v-if="selection?.model" class="model-params-trigger">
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
      :ecnu="isEcnuChat(selection?.provider, selection?.model)"
      @confirm="onParamsConfirm"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { Setting } from '@element-plus/icons-vue'
import ModelParamsDialog from './ModelParamsDialog.vue'
import WorkflowModelSelect from './WorkflowModelSelect.vue'
import type { ModelSelection, WorkflowModel } from '@/api/modelCatalogApi'
import { isEcnuChat } from '@/config/modelParameters'
import type { CompletionParamsDSL } from '@/config/defaultModel'

const props = withDefaults(
  defineProps<{
    selection?: ModelSelection | null
    /** 完整 completion_params，弹窗内编辑并回写 */
    completionParams?: CompletionParamsDSL | null
    disabled?: boolean
    selectLabel?: string
  }>(),
  { disabled: false, selectLabel: '模型选择' }
)

const selectLabel = computed(() => props.selectLabel ?? '模型选择')

const emit = defineEmits<{
  (e: 'select', model: WorkflowModel): void
  (e: 'update:temperature', v: number): void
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
