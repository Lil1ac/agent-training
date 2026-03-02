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

    <div class="section">
      <h4>提取模式</h4>
      <el-select
        :model-value="formData.extract_mode"
        placeholder="选择模式"
        style="width: 100%"
        :disabled="!canEdit('data.extract_mode')"
        @update:model-value="(v: string) => updateField('data.extract_mode', v)"
      >
        <el-option label="text（文本）" value="text" />
        <el-option label="table（表格）" value="table" />
      </el-select>
    </div>

    <div class="section">
      <h4>预览模式</h4>
      <el-select
        :model-value="formData.preview_mode"
        placeholder="选择预览"
        style="width: 100%"
        :disabled="!canEdit('data.preview_mode')"
        @update:model-value="(v: string) => updateField('data.preview_mode', v)"
      >
        <el-option label="auto" value="auto" />
        <el-option label="manual" value="manual" />
      </el-select>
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
.section-tip {
  margin-bottom: 8px;
}
</style>
