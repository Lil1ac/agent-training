<template>
  <div class="prompt-variable-content" @click.stop>
    <div class="prompt-var-search">
      <el-input
        v-model="searchText"
        placeholder="搜索变量"
        size="small"
        clearable
      >
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
    </div>
    <div class="prompt-var-list">
      <template v-for="group in filteredGroups" :key="group.id">
        <div class="prompt-var-group-title">{{ group.label }}</div>
        <div
          v-for="opt in group.options"
          :key="opt.value"
          class="prompt-var-option"
          @click.stop="onSelect(group.id, opt.value)"
        >
          <span class="prompt-var-name">{{ opt.label }}</span>
          <span class="prompt-var-type">{{ opt.type }}</span>
        </div>
      </template>
      <div v-if="filteredGroups.length === 0" class="prompt-var-empty">无匹配变量</div>
    </div>
    <div class="prompt-var-footer">
      <el-button link type="primary" size="small" @click="onClose">关闭</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { Search } from '@element-plus/icons-vue'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'

const props = defineProps<{
  variableGroups: VariableGroup[]
}>()

const emit = defineEmits<{
  (e: 'select', nodeId: string, varKey: string): void
  (e: 'close'): void
}>()

const searchText = ref('')
const filteredGroups = computed(() => {
  if (!searchText.value) return props.variableGroups
  const lower = searchText.value.toLowerCase()
  return props.variableGroups
    .map(g => ({
      ...g,
      options: g.options.filter(o => o.label.toLowerCase().includes(lower))
    }))
    .filter(g => g.options.length > 0)
})

function onSelect(nodeId: string, varKey: string) {
  emit('select', nodeId, varKey)
}
function onClose() {
  emit('close')
}
</script>

<style scoped>
.prompt-variable-content {
  padding: 4px 0;
}
.prompt-var-search {
  margin-bottom: 8px;
}
.prompt-var-list {
  max-height: 260px;
  overflow-y: auto;
}
.prompt-var-group-title {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 8px 0 4px;
}
.prompt-var-group-title:first-child {
  margin-top: 0;
}
.prompt-var-option {
  padding: 6px 8px;
  cursor: pointer;
  border-radius: 4px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.prompt-var-option:hover {
  background: var(--el-fill-color-light);
}
.prompt-var-name {
  font-size: 13px;
}
.prompt-var-type {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
.prompt-var-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
.prompt-var-footer {
  margin-top: 8px;
  padding-top: 6px;
  border-top: 1px solid var(--el-border-color-lighter);
}
</style>
