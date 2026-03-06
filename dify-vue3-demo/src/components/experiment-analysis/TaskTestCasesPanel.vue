<template>
  <div v-if="displayGroups.length > 0" class="task-test-cases-panel">
    <div class="panel-header">
      <el-icon class="panel-icon"><Document /></el-icon>
      <span class="panel-title">建议输入</span>
      <span class="panel-counter">{{ currentIndex + 1 }} / {{ displayGroups.length }}</span>
    </div>
    <div class="test-case-carousel">
      <el-button
        type="default"
        circle
        size="small"
        class="carousel-arrow carousel-arrow-left"
        :disabled="currentIndex <= 0"
        @click="prev"
      >
        <el-icon><ArrowLeft /></el-icon>
      </el-button>
      <div class="test-case-group-wrap">
        <div class="test-case-group">
          <div class="test-case-group-header">
            <span class="test-case-group-title">第 {{ currentIndex + 1 }} 组</span>
            <el-button type="primary" link size="small" class="fill-group-btn" @click="fillGroupInputs(currentIndex)">
              <el-icon><EditPen /></el-icon>
              填入
            </el-button>
          </div>
          <ul class="test-cases-list">
            <li v-for="(row, ri) in currentGroup.rows" :key="row.question ?? ri" class="test-case-item">
              <span class="test-case-index">{{ ri + 1 }}</span>
              <span class="test-case-var-name">{{ row.displayLabel || row.question }}</span>
              <span class="test-case-value">{{ row.hint || '—' }}</span>
            </li>
          </ul>
          <div v-if="currentGroup.expectedOutput != null && String(currentGroup.expectedOutput).trim() !== ''" class="test-case-expected">
            <span class="test-case-expected-label">预期输出</span>
            <div class="test-case-expected-text">{{ currentGroup.expectedOutput }}</div>
          </div>
        </div>
      </div>
      <el-button
        type="default"
        circle
        size="small"
        class="carousel-arrow carousel-arrow-right"
        :disabled="currentIndex >= displayGroups.length - 1"
        @click="next"
      >
        <el-icon><ArrowRight /></el-icon>
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { Document, EditPen, ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import type { TaskTestCase, TaskTestCaseGroup } from '@/types/Task'

const props = withDefaults(
  defineProps<{
    /** 多组建议测试（优先） */
    testCaseGroups?: TaskTestCaseGroup[] | null
    /** 兼容旧数据：单组时用 testCases + expectedOutput */
    testCases?: TaskTestCase[] | null
    expectedOutput?: string
  }>(),
  { testCaseGroups: () => [], testCases: () => [], expectedOutput: '' }
)

const emit = defineEmits<{
  (e: 'fill', question: string): void
  (e: 'fillInputs', variableValues: Record<string, string>): void
}>()

const currentIndex = ref(0)

const displayGroups = computed(() => {
  const groups = props.testCaseGroups
  if (Array.isArray(groups) && groups.length > 0) {
    return groups.map((g) => {
      const inputs = g?.inputs && typeof g.inputs === 'object' ? g.inputs : {}
      const rows = Object.entries(inputs)
        .filter(([k]) => k != null && String(k).trim() !== '')
        .map(([question, hint]) => ({ question: question.trim(), hint: String(hint ?? '').trim() }))
      // 对话工作流：每组可有 query（输入内容），学生端填入时作为聊天输入
      if (g && Object.prototype.hasOwnProperty.call(g, 'query')) {
        rows.unshift({ question: 'query', hint: String(g.query ?? '').trim(), displayLabel: '输入内容' })
      }
      return { rows, expectedOutput: (g?.expectedOutput ?? '').trim() }
    })
  }
  const list = props.testCases
  if (!list || !Array.isArray(list) || list.length === 0) return []
  // 新格式：question 为 object（变量Map），每条 testCase 即是一个组
  if (list[0]?.question != null && typeof list[0].question === 'object') {
    return list.map((t) => {
      const inputs = t.question && typeof t.question === 'object' ? t.question as Record<string, string> : {}
      const rows = Object.entries(inputs)
        .filter(([k]) => k != null && String(k).trim() !== '')
        .map(([varName, val]) => ({ question: varName.trim(), hint: String(val ?? '').trim() }))
      return { rows, expectedOutput: String(t.hint ?? '').trim() }
    }).filter((g) => g.rows.length > 0 || g.expectedOutput !== '')
  }
  // 旧格式：question 为字符串（变量名），hint 为建议值，合为一组
  const rows = list
    .filter((t) => t?.question != null && String(t.question).trim() !== '')
    .map((t) => ({ question: String(t.question).trim(), hint: String(t.hint ?? '').trim() }))
  if (rows.length === 0) return []
  return [{ rows, expectedOutput: String(props.expectedOutput ?? '').trim() }]
})

const currentGroup = computed(() => {
  const groups = displayGroups.value
  const i = Math.max(0, Math.min(currentIndex.value, groups.length - 1))
  return groups[i] ?? { rows: [], expectedOutput: '' }
})

watch(displayGroups, (groups) => {
  if (currentIndex.value >= groups.length) currentIndex.value = Math.max(0, groups.length - 1)
}, { immediate: true })

function prev() {
  if (currentIndex.value > 0) currentIndex.value--
}
function next() {
  if (currentIndex.value < displayGroups.value.length - 1) currentIndex.value++
}

function fillGroupInputs(groupIndex: number) {
  const groups = displayGroups.value
  if (groupIndex < 0 || groupIndex >= groups.length) return
  const variableValues: Record<string, string> = {}
  groups[groupIndex].rows.forEach((r) => {
    if (r.question) variableValues[r.question] = r.hint ?? ''
  })
  emit('fillInputs', variableValues)
}
</script>

<style scoped>
.task-test-cases-panel {
  flex-shrink: 0;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  padding: 8px 12px;
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
  max-height: 200px;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.task-test-cases-panel:hover {
  box-shadow: var(--card-shadow-hover);
  border-color: var(--primary-border);
}

.panel-header {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  flex-shrink: 0;
}

.panel-counter {
  margin-left: auto;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.test-case-carousel {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 0;
  flex: 1;
}

.carousel-arrow {
  flex-shrink: 0;
}

.carousel-arrow-left {
  margin-right: 0;
}
.carousel-arrow-right {
  margin-left: 0;
}

.test-case-group-wrap {
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow: auto;
}

.test-case-group {
  padding: 8px 10px;
  background: var(--bg-color);
  border: 1px solid var(--card-border);
  border-radius: 6px;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.test-case-group-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
  flex-shrink: 0;
}

.test-case-group-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color);
}

.fill-group-btn {
  flex-shrink: 0;
}

.test-case-expected {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px dashed var(--card-border);
  flex-shrink: 0;
}

.test-case-expected-label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  margin-bottom: 4px;
}

.test-case-expected-text {
  font-size: 12px;
  color: var(--text-color);
  line-height: 1.4;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 48px;
  overflow-y: auto;
}

.panel-icon {
  font-size: 14px;
  color: var(--el-color-primary);
}

.panel-title {
  font-size: 13px;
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
  gap: 4px;
  min-height: 0;
  overflow-y: auto;
}

.test-case-item {
  display: grid;
  grid-template-columns: 18px minmax(0, 1fr) minmax(0, 1fr);
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  background: var(--bg-color);
  border: 1px solid var(--card-border);
  border-radius: 4px;
  transition: border-color 0.2s ease;
}

.test-case-var-name {
  font-size: 11px;
  font-weight: 500;
  color: var(--text-color);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.test-case-value {
  font-size: 11px;
  color: var(--text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.test-case-index {
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 10px;
  font-weight: 600;
  color: var(--el-color-primary);
  background: var(--primary-light);
  border-radius: 4px;
}

.fill-group-btn :deep(.el-icon) {
  font-size: 12px;
}
</style>
