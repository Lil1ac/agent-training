<template>
  <el-select
    :model-value="selectedKey"
    :disabled="disabled"
    :loading="catalog.loading"
    :placeholder="catalog.error ? '暂时无法读取模型目录' : '选择模型'"
    no-data-text="当前没有可选模型"
    style="width: 100%"
    filterable
    @update:model-value="selectModel"
  >
    <el-option
      v-if="selectedKey && !availableSelection"
      :label="storedLabel"
      :value="selectedKey"
      disabled
    />
    <el-option
      v-for="entry in catalog.catalog?.models ?? []"
      :key="modelKey(entry)"
      :value="modelKey(entry)"
      :label="`${entry.label} · ${entry.providerLabel}`"
    />
  </el-select>
  <div v-if="catalog.error" class="model-note">
    模型目录读取失败
    <el-button type="primary" link size="small" @click="loadModelCatalog(type, true)">重试</el-button>
  </div>
  <div v-else-if="catalog.catalog && selectedKey && !availableSelection" class="model-note">
    当前配置的模型不在可用目录中，请重新选择。
  </div>
</template>

<script setup lang="ts">
import { computed, watch } from 'vue'
import type { ModelSelection, WorkflowModel, WorkflowModelType } from '@/api/modelCatalogApi'
import { loadModelCatalog, modelKey, useModelCatalog } from '@/composables/useModelCatalog'

const props = withDefaults(defineProps<{
  selection?: ModelSelection | null
  type?: WorkflowModelType
  disabled?: boolean
}>(), { type: 'llm', disabled: false })

const emit = defineEmits<{ select: [model: WorkflowModel] }>()
const catalog = computed(() => useModelCatalog(props.type))
const selectedKey = computed(() => props.selection?.model ? modelKey(props.selection) : '')
const availableSelection = computed(() =>
  catalog.value.catalog?.models.find(entry => modelKey(entry) === selectedKey.value))
const storedLabel = computed(() => [props.selection?.model, props.selection?.provider].filter(Boolean).join(' · '))

watch(() => props.type, type => { void loadModelCatalog(type) }, { immediate: true })

function selectModel(key: string) {
  const model = catalog.value.catalog?.models.find(entry => modelKey(entry) === key)
  if (model) emit('select', model)
}
</script>

<style scoped>
.model-note {
  width: 100%;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
  margin-top: 4px;
}
</style>
