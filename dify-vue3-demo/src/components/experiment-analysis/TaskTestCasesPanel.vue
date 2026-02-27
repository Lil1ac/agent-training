<template>
  <div v-if="displayList.length > 0" class="task-test-cases-panel">
    <div class="panel-header">
      <el-icon class="panel-icon"><Document /></el-icon>
      <span class="panel-title">本任务建议测试问题</span>
    </div>
    <ul class="test-cases-list">
      <li
        v-for="(item, index) in displayList"
        :key="index"
        class="test-case-item"
        @click="$emit('fill', item.question)"
      >
        <div class="test-case-content">
          <span class="test-case-index">{{ index + 1 }}</span>
          <div class="test-case-text">
            <span class="test-case-question">{{ item.question }}</span>
            <span v-if="item.hint" class="test-case-hint">{{ item.hint }}</span>
          </div>
        </div>
        <el-button type="primary" link size="small" class="fill-btn" @click.stop="$emit('fill', item.question)">
          <el-icon><EditPen /></el-icon>
          填入
        </el-button>
      </li>
    </ul>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Document, EditPen } from '@element-plus/icons-vue'
import type { TaskTestCase } from '@/types/Task'

const props = withDefaults(
  defineProps<{
    testCases?: TaskTestCase[] | null
  }>(),
  { testCases: () => [] }
)

defineEmits<{
  (e: 'fill', question: string): void
}>()

const displayList = computed(() => {
  const list = props.testCases
  if (!list || !Array.isArray(list)) return []
  return list.filter((t) => t?.question != null && String(t.question).trim() !== '')
})
</script>

<style scoped>
.task-test-cases-panel {
  flex-shrink: 0;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  padding: 16px;
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
}

.task-test-cases-panel:hover {
  box-shadow: var(--card-shadow-hover);
  border-color: var(--primary-border);
}

.panel-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.panel-icon {
  font-size: 18px;
  color: var(--el-color-primary);
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-color);
  letter-spacing: 0.02em;
}

.test-cases-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.test-case-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  background: var(--bg-color);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  cursor: pointer;
  transition: background-color 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease;
}

.test-case-item:hover {
  background: var(--primary-light);
  border-color: var(--primary-border);
  box-shadow: 0 2px 8px rgba(0, 181, 120, 0.08);
}

.test-case-content {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.test-case-index {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-primary);
  background: var(--primary-light);
  border-radius: 6px;
}

.test-case-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.test-case-question {
  font-size: 13px;
  color: var(--text-color);
  line-height: 1.5;
  word-break: break-word;
}

.test-case-hint {
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.4;
}

.fill-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.fill-btn :deep(.el-icon) {
  font-size: 14px;
}
</style>
