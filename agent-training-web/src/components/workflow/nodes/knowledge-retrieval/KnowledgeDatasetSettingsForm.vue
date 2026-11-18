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
      暂无可用 Embedding 模型，请先在管理员模型配置中添加并完成同步。
    </p>
    <div class="settings-grid">
      <el-form-item label="默认分段方式">
        <el-select v-model="settings.processing.processRuleMode" @change="onProcessingChange">
          <el-option label="自动分段" value="automatic" />
          <el-option label="自定义分段" value="custom" />
          <el-option label="父子分段" value="hierarchical" :disabled="settings.indexingTechnique === 'economy'" />
        </el-select>
      </el-form-item>
      <el-form-item label="文档语言">
        <el-select v-model="settings.processing.docLanguage">
          <el-option label="中文" value="Chinese" /><el-option label="英文" value="English" />
        </el-select>
      </el-form-item>
    </div>
    <template v-if="settings.processing.processRuleMode !== 'automatic'">
      <div class="settings-grid settings-grid--three">
        <el-form-item label="分隔符"><el-input v-model="settings.processing.separator" placeholder="\n" /></el-form-item>
        <el-form-item label="分段最大长度"><el-input-number v-model="settings.processing.maxTokens" :min="1" :max="4000" /></el-form-item>
        <el-form-item label="重叠长度"><el-input-number v-model="settings.processing.chunkOverlap" :min="0" :max="3999" /></el-form-item>
      </div>
      <div class="settings-preprocessing">
        <el-checkbox v-model="settings.processing.removeExtraSpaces">合并多余空格</el-checkbox>
        <el-checkbox v-model="settings.processing.removeUrlsEmails">移除 URL 和邮箱</el-checkbox>
      </div>
    </template>
    <template v-if="settings.processing.processRuleMode === 'hierarchical'">
      <div class="settings-grid settings-grid--three">
        <el-form-item label="父分段模式"><el-select v-model="settings.processing.parentMode">
          <el-option label="按段落" value="paragraph" /><el-option label="全文" value="full-doc" />
        </el-select></el-form-item>
        <el-form-item label="子分段最大长度"><el-input-number v-model="settings.processing.subchunkMaxTokens" :min="1" :max="4000" /></el-form-item>
        <el-form-item label="子分段重叠"><el-input-number v-model="settings.processing.subchunkOverlap" :min="0" :max="3999" /></el-form-item>
      </div>
    </template>
    <div class="settings-grid">
      <el-form-item v-if="settings.indexingTechnique === 'high_quality'" label="检索方式">
        <el-select v-model="settings.searchMethod" @change="onSearchChange">
          <el-option label="语义检索" value="semantic_search" /><el-option label="全文检索" value="full_text_search" />
          <el-option label="混合检索（使用重排模型）" value="hybrid_search" />
        </el-select>
      </el-form-item>
      <el-form-item label="返回条数 Top K"><el-input-number v-model="settings.topK" :min="1" :max="20" /></el-form-item>
      <el-form-item label="启用分数阈值"><el-switch v-model="settings.scoreThresholdEnabled" /></el-form-item>
      <el-form-item v-if="settings.scoreThresholdEnabled" label="分数阈值"><el-input-number v-model="settings.scoreThreshold" :min="0" :max="1" :step="0.1" /></el-form-item>
    </div>
    <div v-if="settings.indexingTechnique === 'high_quality'" class="settings-grid">
      <el-form-item label="启用重排"><el-switch v-model="settings.rerankingEnable" :disabled="settings.searchMethod === 'hybrid_search'" /></el-form-item>
      <el-form-item v-if="settings.rerankingEnable" label="重排模型">
        <el-select v-model="settings.rerankingModelId" filterable placeholder="选择平台重排模型">
          <el-option v-for="model in rerankModels" :key="model.id" :value="model.id!" :label="`${model.providerLabel} / ${model.label}`" />
        </el-select>
      </el-form-item>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { KnowledgeDatasetSettings } from '@/api/knowledgeApi'
const settings = defineModel<KnowledgeDatasetSettings>({ required: true })
const embeddingModels = ref<WorkflowModel[]>([])
const rerankModels = ref<WorkflowModel[]>([])
const loading = ref(false)
const catalogError = ref('')
function onProcessingChange() {
  settings.value.processing.docForm = settings.value.processing.processRuleMode === 'hierarchical' ? 'hierarchical_model' : 'text_model'
}
function onTechniqueChange() {
  settings.value.searchMethod = settings.value.indexingTechnique === 'economy' ? 'keyword_search' : 'semantic_search'
  if (settings.value.indexingTechnique === 'economy') {
    settings.value.rerankingEnable = false
    if (settings.value.processing.processRuleMode === 'hierarchical') settings.value.processing.processRuleMode = 'automatic'
    onProcessingChange()
  }
}
function onSearchChange() {
  if (settings.value.searchMethod === 'hybrid_search') settings.value.rerankingEnable = true
}
onMounted(async () => {
  loading.value = true
  // 目录读取自平台；Dify 离线不妨碍编辑已配置的模型绑定。
  const results = await Promise.allSettled([modelCatalogApi.get('text-embedding'), modelCatalogApi.get('rerank')])
  const embedding = results[0], rerank = results[1]
  if (embedding.status === 'fulfilled') {
    embeddingModels.value = embedding.value.models.filter(model => !!model.id)
    if (!settings.value.embeddingModelId) settings.value.embeddingModelId = embedding.value.defaultModel?.id || embeddingModels.value[0]?.id
  }
  if (rerank.status === 'fulfilled') rerankModels.value = rerank.value.models.filter(model => !!model.id)
  if (results.some(result => result.status === 'rejected')) catalogError.value = '模型目录读取失败，请稍后重新打开设置。'
  loading.value = false
})
</script>

<style scoped>
.settings-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
.settings-grid--three { grid-template-columns: repeat(3, minmax(0, 1fr)); }
.settings-grid :deep(.el-select), .settings-grid :deep(.el-input-number) { width: 100%; }
.settings-hint { color: var(--el-text-color-secondary); font-size: 12px; margin: 0 0 16px; }
.settings-error { color: var(--el-color-danger); font-size: 12px; }
.settings-preprocessing { margin: 0 0 16px; }
@media (max-width: 600px) { .settings-grid, .settings-grid--three { grid-template-columns: 1fr; } }
</style>
