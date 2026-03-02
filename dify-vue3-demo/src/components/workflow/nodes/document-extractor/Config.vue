<template>
  <div class="document-extractor-config">
    <p class="form-tip">从文档中提取内容，支持按文本或表格等模式。与 Dify 文档提取节点一致。</p>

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
const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()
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
</style>
