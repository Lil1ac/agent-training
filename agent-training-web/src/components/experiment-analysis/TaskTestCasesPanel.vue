<template>
  <div v-if="displayGroups.length > 0" class="suggested-input suggested-input--guide">
    <div class="suggested-input__bar">
      <span class="suggested-input__group-label">第 {{ currentIndex + 1 }} 组</span>
      <div class="suggested-input__nav">
        <button
          type="button"
          class="suggested-input__nav-btn"
          :disabled="currentIndex <= 0"
          aria-label="上一组"
          @click="prev"
        >
          ‹
        </button>
        <span class="suggested-input__nav-counter">{{ currentIndex + 1 }} / {{ displayGroups.length }}</span>
        <button
          type="button"
          class="suggested-input__nav-btn"
          :disabled="currentIndex >= displayGroups.length - 1"
          aria-label="下一组"
          @click="next"
        >
          ›
        </button>
      </div>
      <button
        type="button"
        class="suggested-input__fill-btn"
        @click="fillGroupInputs(currentIndex)"
      >
        填入
      </button>
    </div>

    <div class="suggested-input__body">
      <div
        v-for="(row, ri) in currentGroup.rows"
        :key="row.question ?? ri"
        class="suggested-input__row"
      >
        <span class="suggested-input__key">{{ row.displayLabel || row.question }}</span>
        <span class="suggested-input__value">{{ row.hint || '—' }}</span>
      </div>

      <template v-if="currentGroup.expectedOutput != null && String(currentGroup.expectedOutput).trim() !== ''">
        <div class="suggested-input__expected">
          <span class="suggested-input__expected-label">预期</span>
          <div class="suggested-input__expected-text">{{ currentGroup.expectedOutput }}</div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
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
  (e: 'fillInputs', variableValues: Record<string, string>): void
}>()

const currentIndex = ref(0)

interface TestCaseRow {
  question: string
  hint: string
  displayLabel?: string
}

const displayGroups = computed<{ rows: TestCaseRow[]; expectedOutput: string }[]>(() => {
  const groups = props.testCaseGroups
  if (Array.isArray(groups) && groups.length > 0) {
    return groups.map((g) => {
      const inputs = g?.inputs && typeof g.inputs === 'object' ? g.inputs : {}
      const rows: TestCaseRow[] = Object.entries(inputs)
        .filter(([k]) => k != null && String(k).trim() !== '')
        .map(([question, hint]) => ({ question: question.trim(), hint: String(hint ?? '').trim() }))
      if (g && Object.prototype.hasOwnProperty.call(g, 'query')) {
        rows.unshift({ question: 'query', hint: String(g.query ?? '').trim(), displayLabel: '输入内容' })
      }
      return { rows, expectedOutput: (g?.expectedOutput ?? '').trim() }
    })
  }
  const list = props.testCases
  if (!list || !Array.isArray(list) || list.length === 0) return []
  if (list[0]?.question != null && typeof list[0].question === 'object') {
    return list.map((t) => {
      const inputs = t.question && typeof t.question === 'object' ? t.question as Record<string, string> : {}
      const rows = Object.entries(inputs)
        .filter(([k]) => k != null && String(k).trim() !== '')
        .map(([varName, val]) => ({ question: varName.trim(), hint: String(val ?? '').trim() }))
      return { rows, expectedOutput: String(t.hint ?? '').trim() }
    }).filter((g) => g.rows.length > 0 || g.expectedOutput !== '')
  }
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
/* 与实验进展面板同套变量，嵌入步骤区风格 */
.suggested-input--guide {
  --si-accent: var(--guide-accent);
  --si-surface: var(--guide-surface);
  --si-border: var(--guide-border);
  --si-text: var(--guide-text);
  --si-muted: var(--guide-text-muted);
  --si-hover-bg: var(--guide-active-bg);
}

.suggested-input {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 0;
}

.suggested-input__bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.suggested-input__group-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--si-text);
  letter-spacing: 0.02em;
}

.suggested-input__nav {
  display: flex;
  align-items: center;
  gap: 4px;
}

.suggested-input__nav-btn {
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  color: var(--si-muted);
  background: var(--si-surface);
  border: 1px solid var(--si-border);
  border-radius: 6px;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease, background 0.15s ease;
}

.suggested-input__nav-btn:hover:not(:disabled) {
  color: var(--si-accent);
  border-color: var(--si-accent);
  background: var(--si-hover-bg);
}

.suggested-input__nav-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.suggested-input__nav-counter {
  font-size: 11px;
  color: var(--si-muted);
  min-width: 2ch;
  text-align: center;
}

.suggested-input__fill-btn {
  margin-left: auto;
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 500;
  color: var(--el-color-white);
  background: var(--si-accent);
  border: none;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease, opacity 0.15s ease;
}

.suggested-input__fill-btn:hover {
  background: var(--el-color-primary-dark-2);
}

.suggested-input__fill-btn:active {
  opacity: 0.92;
}

.suggested-input__body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-height: 0;
  overflow-y: auto;
}

/* 每行与步骤区 step-guide-text 同风格：白底、细边框、圆角 */
.suggested-input__row {
  padding: 8px 10px;
  background: var(--si-surface);
  border: 1px solid var(--si-border);
  border-radius: 6px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.suggested-input__key {
  font-size: 11px;
  font-weight: 600;
  color: var(--si-muted);
  letter-spacing: 0.01em;
}

.suggested-input__value {
  font-size: 12px;
  color: var(--si-text);
  line-height: 1.4;
  word-break: break-word;
  white-space: pre-wrap;
}

.suggested-input__expected {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px dashed var(--si-border);
}

.suggested-input__expected-label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: var(--si-muted);
  margin-bottom: 4px;
}

.suggested-input__expected-text {
  padding: 8px 10px;
  background: var(--si-surface);
  border: 1px solid var(--si-border);
  border-radius: 6px;
  font-size: 12px;
  color: var(--si-text);
  line-height: 1.45;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 72px;
  overflow-y: auto;
}
</style>
