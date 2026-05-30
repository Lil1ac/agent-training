<!--
  选择演练模式页：任务书式布局，左侧任务详情、右侧模式选择。
  路由：/training/:taskId/mode
-->
<template>
  <div class="mode-page">
    <header class="mode-header">
      <div class="mode-header__inner">
        <el-button
          text
          class="mode-back"
          aria-label="返回任务列表"
          @click="router.push({ name: 'learning-dashboard' })"
        >
          <el-icon class="mode-back__icon"><ArrowLeft /></el-icon>
          <span>返回</span>
        </el-button>
        <span v-if="task || taskId" class="mode-header__task">{{ task?.name || taskIdTag }}</span>
      </div>
    </header>

    <main class="mode-main">
      <!-- 左栏：任务书 -->
      <div class="mode-main__book">
        <section v-if="task || taskId || loadingTask" class="task-bar" aria-label="当前任务">
          <div v-if="!task && !taskId" class="task-bar__empty">请从实训首页选择任务</div>
          <div v-else-if="loadingTask" class="task-bar__loading">
            <div class="skeleton-dots">
              <span class="skeleton-dot"></span>
              <span class="skeleton-dot"></span>
              <span class="skeleton-dot"></span>
            </div>
            <span class="loading-text">
              <span class="loading-word">正</span>
              <span class="loading-word">在</span>
              <span class="loading-word">加</span>
              <span class="loading-word">载</span>
              <span class="loading-word">任</span>
              <span class="loading-word">务</span>
              <span class="loading-word">信</span>
              <span class="loading-word">息</span>
              <span class="loading-dots">
                <span class="loading-dot"></span>
                <span class="loading-dot"></span>
                <span class="loading-dot"></span>
              </span>
            </span>
          </div>
          <div v-else-if="task" class="task-bar__body">
            <div class="task-bar__row">
              <span class="task-bar__name">{{ task.name || '—' }}</span>
              <span class="task-bar__sep" aria-hidden="true">·</span>
              <span
                class="task-bar__difficulty"
                :class="'task-bar__difficulty--' + difficultyClass(task.difficulty)"
              >
                {{ difficultyLabel(task.difficulty) }}
              </span>
              <span v-if="task.taskType" class="task-bar__sep" aria-hidden="true">·</span>
              <span v-if="task.taskType" class="task-bar__type">{{ task.taskType }}</span>
            </div>
            <div v-if="taskTags.length > 0" class="task-bar__tags">
              <span
                v-for="tag in taskTags"
                :key="tag"
                class="task-bar__tag"
              >
                {{ tag }}
              </span>
            </div>
          </div>
        </section>

        <section v-if="task && task.description" class="task-detail" aria-label="任务详情">
          <h2 class="task-detail__title">任务详情</h2>
          <el-collapse v-model="taskDetailActiveNames" class="task-detail__collapse">
            <el-collapse-item
              v-for="(sec, idx) in taskDetailSections"
              :key="idx"
              :name="String(idx)"
            >
              <template #title>
                <span class="task-detail__section-title">{{ sec.title }}</span>
              </template>
              <div class="task-detail__section-body markdown-body" v-html="sec.html" />
            </el-collapse-item>
          </el-collapse>
        </section>
      </div>

      <!-- 右栏：选择模式（固定可见） -->
      <aside class="mode-main__aside">
        <div class="mode-aside__sticky">
          <h1 class="mode-hero__title" id="mode-title">选择演练模式</h1>
          <p class="mode-hero__subtitle">按步骤跟练或自由编排，可随时切换。</p>

          <section class="mode-cards" aria-label="演练模式选项">
            <article
              class="mode-card mode-card--standard"
              :class="{ 'mode-card--disabled': !canGo }"
              role="button"
              tabindex="0"
              aria-labelledby="mode-standard-title"
              @click="canGo && goStandard()"
              @keydown.enter.prevent="canGo && goStandard()"
              @keydown.space.prevent="canGo && goStandard()"
            >
              <div class="mode-card__accent mode-card__accent--standard" aria-hidden="true" />
              <div class="mode-card__head">
                <span class="mode-card__icon mode-card__icon--standard" aria-hidden="true">
                  <el-icon><Compass /></el-icon>
                </span>
                <div class="mode-card__meta">
                  <h2 id="mode-standard-title" class="mode-card__title">标准演练</h2>
                  <span class="mode-card__tag mode-card__tag--recommend">推荐</span>
                </div>
              </div>
              <p class="mode-card__desc">步骤引导，跟练与考核</p>
              <el-button
                type="primary"
                size="default"
                class="mode-card__btn"
                :disabled="!canGo"
                @click.stop="canGo && goStandard()"
              >
                进入
              </el-button>
            </article>

            <article
              class="mode-card mode-card--experiment"
              :class="{ 'mode-card--disabled': !canGo }"
              role="button"
              tabindex="0"
              aria-labelledby="mode-experiment-title"
              @click="canGo && goExperiment()"
              @keydown.enter.prevent="canGo && goExperiment()"
              @keydown.space.prevent="canGo && goExperiment()"
            >
              <div class="mode-card__accent mode-card__accent--experiment" aria-hidden="true" />
              <div class="mode-card__head">
                <span class="mode-card__icon mode-card__icon--experiment" aria-hidden="true">
                  <el-icon><MagicStick /></el-icon>
                </span>
                <div class="mode-card__meta">
                  <h2 id="mode-experiment-title" class="mode-card__title">自由实验</h2>
                  <span class="mode-card__tag mode-card__tag--open">开放</span>
                </div>
              </div>
              <p class="mode-card__desc">独立草稿，自由编排调试</p>
              <el-button
                size="default"
                class="mode-card__btn"
                :disabled="!canGo"
                @click.stop="canGo && goExperiment()"
              >
                进入
              </el-button>
            </article>
          </section>
        </div>
      </aside>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Compass, Loading, MagicStick } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import { getDifficultyLabel, getDifficultyClass } from '@/constants/studyPlan'
import { renderMarkdown, splitMarkdownByHeadings } from '@/utils/markdown'
import { scheduleWorkbenchPreload } from '@/utils/preloadRoutes'

const route = useRoute()
const router = useRouter()

const taskId = computed(() => (route.params.taskId as string) || '')
const task = ref<Task | null>(null)
const loadingTask = ref(false)

async function loadTask(id: string) {
  if (!id) {
    task.value = null
    return
  }
  loadingTask.value = true
  try {
    task.value = await taskApi.getTaskById(id)
  } catch {
    task.value = null
  } finally {
    loadingTask.value = false
  }
}

onMounted(() => loadTask(taskId.value))
onMounted(() => scheduleWorkbenchPreload())
watch(taskId, (id) => loadTask(id), { immediate: false })

const taskIdTag = computed(() => {
  const text = String(taskId.value || '')
  return text.length <= 12 ? text : text.slice(0, 12) + '…'
})

/** 任务标签，用于模式选择页展示 */
const taskTags = computed(() => {
  const t = task.value?.tags
  if (!t || !Array.isArray(t)) return []
  return t.filter((s) => s != null && String(s).trim()).map((s) => String(s).trim())
})

const canGo = computed(() => !!taskId.value)

const taskDetailSections = computed(() => {
  const desc = task.value?.description
  if (!desc || typeof desc !== 'string') return []
  return splitMarkdownByHeadings(desc).map((s) => ({
    title: s.title,
    html: s.content ? renderMarkdown(s.content) : ''
  }))
})

const taskDetailActiveNames = ref<string[]>([])

watch(
  taskDetailSections,
  (sections) => {
    taskDetailActiveNames.value = sections.map((_, i) => String(i))
  },
  { immediate: true }
)

function difficultyLabel(d: string | undefined) {
  return getDifficultyLabel(d)
}

function difficultyClass(d: string | undefined) {
  return getDifficultyClass(d)
}

function goStandard() {
  if (!canGo.value) return
  router.push({ name: 'learning-training-standard', params: { taskId: taskId.value } })
}

function goExperiment() {
  if (!canGo.value) return
  router.push({ name: 'learning-training-experiment', params: { taskId: taskId.value } })
}
</script>

<style scoped>
.mode-page {
  min-height: 100%;
  box-sizing: border-box;
  overflow-x: hidden;
  overflow-y: auto;
}

.mode-header {
  margin-bottom: 16px;
}

.mode-header__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
}

.mode-back {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  font-size: 13px;
  color: var(--panel-text);
}

.mode-back:hover {
  color: var(--panel-accent);
}

.mode-back:focus-visible {
  outline: 2px solid var(--panel-accent);
  outline-offset: 2px;
  border-radius: 4px;
}

.mode-header__task {
  font-size: 14px;
  font-weight: 600;
  color: var(--panel-text);
}

/* 左右分栏：左任务书，右选模式，尽量用满宽度 */
.mode-main {
  display: grid;
  grid-template-columns: 1fr;
  gap: 20px;
  max-width: 100%;
}

@media (min-width: 900px) {
  .mode-main {
    grid-template-columns: minmax(0, 1fr) 300px;
    gap: 24px;
    max-width: 1320px;
    margin: 0 auto;
  }
}

.mode-main__book {
  min-width: 0;
}

.mode-main__aside {
  min-width: 0;
}

.mode-aside__sticky {
  position: static;
}

@media (min-width: 900px) {
  .mode-aside__sticky {
    position: sticky;
    top: 24px;
  }
}

/* 任务条 */
.task-bar {
  margin-bottom: 14px;
  padding: 8px 12px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  font-size: 13px;
}

.task-bar__empty,
.task-bar__loading {
  color: var(--panel-muted);
  display: flex;
  align-items: center;
  gap: 8px;
}

.task-bar__body {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.task-bar__row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
}

.task-bar__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.task-bar__tag {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 4px;
  background: rgba(13, 92, 84, 0.12);
  color: var(--panel-accent, #0d5c54);
  border: 1px solid rgba(13, 92, 84, 0.25);
}

.task-bar__name {
  font-weight: 600;
  color: var(--panel-text);
}

.task-bar__sep {
  color: var(--panel-muted);
}

.task-bar__difficulty {
  font-weight: 600;
  font-size: 12px;
  padding: 2px 6px;
  border-radius: 4px;
}

.task-bar__difficulty--easy {
  background: rgba(34, 197, 94, 0.12);
  color: #15803d;
}

.task-bar__difficulty--medium {
  background: rgba(245, 158, 11, 0.12);
  color: #b45309;
}

.task-bar__difficulty--hard {
  background: rgba(239, 68, 68, 0.12);
  color: #b91c1c;
}

.task-bar__type {
  color: var(--panel-muted);
}

/* 任务详情：折叠面板 */
.task-detail {
  padding: 12px 16px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  border-left: 3px solid var(--panel-accent);
}

.task-detail__title {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 700;
  color: var(--panel-muted);
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.task-detail__collapse {
  --el-collapse-header-bg-color: transparent;
  --el-collapse-content-bg-color: transparent;
  border: none;
}

.task-detail__collapse :deep(.el-collapse-item) {
  margin-bottom: 2px;
}

.task-detail__collapse :deep(.el-collapse-item__header) {
  height: 40px;
  padding-left: 0;
  font-size: 14px;
  color: var(--panel-text);
  border-bottom: none;
  background: transparent;
}

.task-detail__collapse :deep(.el-collapse-item__wrap) {
  border-bottom: none;
}

.task-detail__collapse :deep(.el-collapse-item__content) {
  padding: 0 0 10px 0;
}

.task-detail__section-title {
  font-weight: 600;
  color: var(--panel-text);
}

.task-detail__section-body {
  margin: 0;
  padding-top: 4px;
  max-width: 100%;
  font-size: 13px;
  line-height: 1.6;
  color: var(--panel-text);
}

.task-detail__section-body :deep(p) {
  margin: 0 0 0.5em;
}
.task-detail__section-body :deep(p:last-child) {
  margin-bottom: 0;
}
.task-detail__section-body :deep(h1),
.task-detail__section-body :deep(h2),
.task-detail__section-body :deep(h3) {
  margin: 0.85em 0 0.35em;
  font-weight: 600;
  font-size: 1em;
  color: var(--panel-text);
}
.task-detail__section-body :deep(h1:first-child),
.task-detail__section-body :deep(h2:first-child),
.task-detail__section-body :deep(h3:first-child) {
  margin-top: 0;
}
.task-detail__section-body :deep(ul),
.task-detail__section-body :deep(ol) {
  margin: 0.4em 0;
  padding-left: 2em;
  list-style-position: outside;
}
.task-detail__section-body :deep(li) {
  margin-bottom: 0.25em;
  padding-left: 0.35em;
  display: list-item;
}
.task-detail__section-body :deep(li p) {
  margin: 0 0 0.25em;
}
.task-detail__section-body :deep(li p:first-child) {
  margin-top: 0;
}
.task-detail__section-body :deep(li p:last-child) {
  margin-bottom: 0;
}
.task-detail__section-body :deep(li ul),
.task-detail__section-body :deep(li ol) {
  margin: 0.25em 0;
  padding-left: 1.5em;
}
.task-detail__section-body :deep(pre),
.task-detail__section-body :deep(code) {
  background: var(--markdown-code-bg, #f1f5f9);
  border-radius: 4px;
  font-family: ui-monospace, monospace;
}
.task-detail__section-body :deep(pre) {
  padding: 10px;
  overflow-x: auto;
  margin: 0.5em 0;
}
.task-detail__section-body :deep(code) {
  padding: 2px 5px;
  font-size: 0.9em;
}
.task-detail__section-body :deep(a) {
  color: var(--panel-accent);
}
.task-detail__section-body :deep(blockquote) {
  margin: 0.5em 0;
  padding-left: 1em;
  border-left: 3px solid var(--panel-border);
  color: var(--panel-muted);
}

/* 右栏：标题 + 卡片 */
.mode-hero__title {
  margin: 0 0 6px;
  font-family: var(--student-font-title, 'Instrument Serif', Georgia, serif);
  font-size: 1.125rem;
  font-weight: 400;
  color: var(--panel-text);
}

.mode-hero__subtitle {
  margin: 0 0 14px;
  font-size: 13px;
  color: var(--panel-muted);
}

.mode-cards {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mode-card {
  position: relative;
  padding: 12px 14px;
  background: var(--panel-surface);
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius);
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s;
  overflow: hidden;
}

.mode-card:hover:not(.mode-card--disabled) {
  border-color: var(--panel-accent);
  box-shadow: 0 4px 12px rgba(13, 92, 84, 0.15);
}

.mode-card--experiment:hover:not(.mode-card--disabled) {
  border-color: #b45309;
  box-shadow: 0 4px 12px rgba(180, 83, 9, 0.12);
}

.mode-card--disabled {
  cursor: not-allowed;
  opacity: 0.8;
}

.mode-card:focus-visible {
  outline: none;
  border-color: var(--panel-accent);
  box-shadow: 0 0 0 2px rgba(13, 92, 84, 0.25);
}

.mode-card__accent {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 2px;
}

.mode-card__accent--standard {
  background: linear-gradient(90deg, #0d5c54, #0f766e);
}

.mode-card__accent--experiment {
  background: linear-gradient(90deg, #b45309, #d97706);
}

.mode-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}

.mode-card__icon {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
  font-size: 18px;
}

.mode-card__icon--standard {
  background: rgba(13, 92, 84, 0.12);
  color: #0d5c54;
}

.mode-card__icon--experiment {
  background: rgba(180, 83, 9, 0.12);
  color: #b45309;
}

.mode-card__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.mode-card__title {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: var(--panel-text);
}

.mode-card__tag {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 4px;
}

.mode-card__tag--recommend {
  background: rgba(245, 158, 11, 0.15);
  color: #b45309;
}

.mode-card__tag--open {
  background: rgba(180, 83, 9, 0.15);
  color: #b45309;
}

.mode-card__desc {
  margin: 0 0 12px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--panel-muted);
}

.mode-card__btn {
  width: 100%;
}

@media (max-width: 899px) {
  .mode-page {
    padding: 12px 16px 20px;
  }

  .mode-hero__title {
    font-size: 17px;
  }

  .mode-cards {
    gap: 10px;
  }

  .mode-card {
    padding: 14px 16px;
  }
}

/* 加载动画 */
.task-bar__loading {
  display: flex;
  align-items: center;
  gap: 12px;
}

.skeleton-dots {
  display: flex;
  gap: 4px;
}

.skeleton-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: linear-gradient(135deg, #0d5c54, #0d9488);
  animation: skeleton-pulse 1.4s ease-in-out infinite;
}

.skeleton-dot:nth-child(2) {
  animation-delay: 0.2s;
}

.skeleton-dot:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes skeleton-pulse {
  0%, 100% {
    opacity: 0.3;
    transform: scale(0.8);
  }
  50% {
    opacity: 1;
    transform: scale(1.1);
  }
}

.loading-text {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: var(--panel-text);
  font-size: 13px;
}

.loading-word {
  animation: word-fade 1.6s ease-in-out infinite;
  display: inline-block;
}

.loading-word:nth-child(2) { animation-delay: 0.05s; }
.loading-word:nth-child(3) { animation-delay: 0.1s; }
.loading-word:nth-child(4) { animation-delay: 0.15s; }
.loading-word:nth-child(5) { animation-delay: 0.2s; }
.loading-word:nth-child(6) { animation-delay: 0.25s; }
.loading-word:nth-child(7) { animation-delay: 0.3s; }
.loading-word:nth-child(8) { animation-delay: 0.35s; }

@keyframes word-fade {
  0%, 100% {
    opacity: 0.4;
    color: var(--panel-muted);
  }
  50% {
    opacity: 1;
    color: #0d5c54;
  }
}

.loading-dots {
  display: inline-flex;
  gap: 2px;
  margin-left: 2px;
}

.loading-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #0d9488;
  animation: dot-bounce 1.2s ease-in-out infinite;
}

.loading-dot:nth-child(2) {
  animation-delay: 0.2s;
}

.loading-dot:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes dot-bounce {
  0%, 100% {
    transform: translateY(0);
    opacity: 0.3;
  }
  50% {
    transform: translateY(-4px);
    opacity: 1;
  }
}
</style>
