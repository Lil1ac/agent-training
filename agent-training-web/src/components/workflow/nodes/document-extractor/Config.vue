<template>
  <div class="document-extractor-config">
    <p class="form-tip">从文档中提取内容，支持按文本或表格等模式。与 Dify 文档提取节点一致。</p>

    <div class="section">
      <h4>文档来源</h4>
      <div class="form-tip section-tip">选择上游节点的文件变量（通常为「用户输入」的 file）</div>
      <VariableSelector
        :model-value="variableSelector"
        :source-nodes="sourceNodes"
        @update:model-value="onVariableSelectorChange"
      />
    </div>

    <div class="section">
      <h4>多文件</h4>
      <el-checkbox
        :model-value="!!formData.is_array_file"
        :disabled="!canEdit('data.is_array_file')"
        @update:model-value="(v: boolean) => updateField('data.is_array_file', v)"
      >
        输入为文件列表（file-list）
      </el-checkbox>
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

const variableSelector = computed(() => {
  const sel = props.formData?.variable_selector
  if (Array.isArray(sel) && sel.length >= 2) return [String(sel[0]), String(sel[1])] as [string, string]
  return ['', ''] as [string, string]
})

function onVariableSelectorChange(value: [string, string]) {
  const arr = value && value.length >= 2 ? [String(value[0]), String(value[1])] : ['', '']
  props.updateField('data.variable_selector', arr)
}
</script>

<style scoped>
.document-extractor-config {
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
.section-tip {
  margin-bottom: var(--config-gap-sm);
}
</style>
