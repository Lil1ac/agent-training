<template>
  <div class="knowledge-settings" v-loading="loading">
    <div class="settings-grid">
      <el-form-item label="索引方式">
        <el-select v-model="settings.indexingTechnique" @change="onTechniqueChange">
          <el-option label="高质量 · 向量检索" value="high_quality" />
          <el-option label="经济 · 关键词检索" value="economy" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="settings.indexingTechnique === 'high_quality'" label="Embedding 模型">
        <el-select v-model="settings.embeddingModelId" filterable placeholder="选择平台已配置的模型">
          <el-option v-for="model in embeddingModels" :key="model.id" :value="model.id!" :label="`${model.providerLabel} / ${model.label}`" />
        </el-select>
      </el-form-item>
    </div>
    <p v-if="catalogError" class="settings-error">{{ catalogError }}</p>
    <p v-else-if="settings.indexingTechnique === 'high_quality' && !embeddingModels.length" class="settings-hint">
      当前未配置向量模型，可选择经济索引进行全文检索。
    </p>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { KnowledgeDatasetSettings } from '@/api/knowledgeApi'
const settings = defineModel<KnowledgeDatasetSettings>({ required: true })
const embeddingModels = ref<WorkflowModel[]>([])
const loading = ref(false)
const catalogError = ref('')
let defaultEmbeddingId: string | undefined

function onTechniqueChange() {
  settings.value.embeddingModelId = settings.value.indexingTechnique === 'high_quality' ? defaultEmbeddingId : undefined
}

onMounted(async () => {
  loading.value = true
  try {
    const catalog = await modelCatalogApi.get('text-embedding')
    embeddingModels.value = catalog.models.filter(model => !!model.id)
    defaultEmbeddingId = catalog.defaultModel?.id || embeddingModels.value[0]?.id
    if (settings.value.indexingTechnique === 'high_quality' && !settings.value.embeddingModelId) onTechniqueChange()
  } catch {
    catalogError.value = '向量模型目录读取失败，请稍后重新打开设置。'
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.settings-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
.settings-grid :deep(.el-select) { width: 100%; }
.settings-error { color: var(--el-color-danger); font-size: 12px; }
@media (max-width: 600px) { .settings-grid { grid-template-columns: 1fr; } }
</style>
