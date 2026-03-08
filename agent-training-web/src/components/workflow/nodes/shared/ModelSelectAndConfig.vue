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
    <el-collapse v-if="!hideConfigCollapse" :model-value="openKeys" class="model-config-collapse" @update:model-value="$emit('update:openKeys', $event)">
      <el-collapse-item name="config">
        <template #title>
          <span class="model-config-title"><el-icon><Setting /></el-icon> {{ configTitle }}</span>
        </template>
        <div class="model-config-body">
          <template v-if="modelParams.includes('temperature')">
            <el-form-item label="温度 (Temperature)">
              <div class="slider-container">
                <el-slider
                  :model-value="temperature"
                  :min="0"
                  :max="1"
                  :step="0.1"
                  :disabled="disabled"
                  @update:model-value="$emit('update:temperature', $event)"
                />
                <span class="slider-value">{{ temperature }}</span>
              </div>
            </el-form-item>
          </template>
          <div v-else-if="modelParams.length === 0" class="form-tip text-gray-400">该模型暂无额外配置项</div>
        </div>
      </el-collapse-item>
    </el-collapse>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Setting } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    modelId: string
    temperature: number
    modelMeta: Record<string, { label: string; params: string[] }>
    openKeys: string[]
    disabled?: boolean
    /** 为 true 时不渲染模型配置折叠区（温度等），仅显示模型选择下拉；逻辑与代码保留 */
    hideConfigCollapse?: boolean
    /** 表单项标签，默认「模型选择」 */
    selectLabel?: string
  }>(),
  { disabled: false, hideConfigCollapse: false, selectLabel: '模型选择' }
)
const selectLabel = computed(() => props.selectLabel ?? '模型选择')

defineEmits<{
  (e: 'update:modelId', v: string): void
  (e: 'update:temperature', v: number): void
  (e: 'update:openKeys', v: string[]): void
}>()

const configTitle = computed(() =>
  props.modelId && props.modelMeta[props.modelId] ? `${props.modelId} 配置` : '模型配置'
)
const modelParams = computed(() => props.modelMeta[props.modelId]?.params ?? [])
</script>

<style scoped>
.model-select-and-config {
  margin-bottom: 0;
}
.model-config-collapse {
  margin-top: 4px;
}
.model-config-collapse :deep(.el-collapse-item__header) {
  font-size: 13px;
}
.model-config-title {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.model-config-body {
  padding: 4px 0;
}
.slider-container {
  display: flex;
  align-items: center;
  gap: 12px;
}
.slider-container .el-slider {
  flex: 1;
}
.slider-value {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  min-width: 28px;
}
.form-tip {
  font-size: 12px;
}
</style>
