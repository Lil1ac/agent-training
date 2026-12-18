<!--
  选择演练模式页：任务书式布局，左侧任务详情、右侧模式选择。
  路由：/training/:taskId/mode
-->
<template>
  <div class="mode-page">
    <router-link class="mode-back" :to="{ name: 'learning-dashboard' }"><el-icon><ArrowLeft /></el-icon>任务目录</router-link>
    <header v-if="task" class="task-heading">
      <div class="task-mark" aria-hidden="true"><el-icon><Connection /></el-icon></div>
      <div>
        <h1>{{ task.name }}</h1>
        <div class="task-meta">
          <span v-if="task.taskType">{{ task.taskType }}</span>
          <span v-if="task.difficulty">{{ getDifficultyLabel(task.difficulty) }}</span>
          <span v-for="tag in taskTags" :key="tag">{{ tag }}</span>
        </div>
      </div>
    </header>
    <el-skeleton v-else-if="loadingTask" animated :rows="2" class="task-loading" />
    <el-alert v-else title="任务信息暂时无法读取" type="warning" :closable="false" show-icon>
      <el-button text @click="loadTask(taskId)">重新加载</el-button>
    </el-alert>

    <div class="mode-main">
      <aside class="mode-main__aside">
        <h2>选择实训方式</h2>
        <nav class="mode-cards" aria-label="演练模式">
          <router-link v-for="mode in modes" :key="mode.route" class="mode-card" :class="{ 'mode-card--primary': mode.primary }"
            :to="{ name: mode.route, params: { taskId } }">
            <span class="mode-icon"><el-icon><component :is="mode.icon" /></el-icon></span>
            <span class="mode-choice"><strong>{{ mode.title }}</strong><span>{{ mode.description }}</span></span>
            <el-icon class="mode-arrow" aria-hidden="true"><Right /></el-icon>
          </router-link>
        </nav>
      </aside>
      <section v-if="task" class="task-detail" aria-label="任务详情">
        <h2><el-icon aria-hidden="true"><Document /></el-icon>任务说明</h2>
        <el-collapse v-if="taskDetailSections.length" v-model="taskDetailActiveNames">
          <el-collapse-item v-for="(sec, idx) in taskDetailSections" :key="idx" :name="String(idx)">
            <template #title><span class="task-detail__section-title">{{ sec.title }}</span></template>
            <div class="task-detail__section-body markdown-body" v-html="sec.html" />
          </el-collapse-item>
        </el-collapse>
        <p v-else class="task-empty">该任务暂无说明。</p>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowLeft, Compass, Connection, MagicStick, Right, Document } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import { getDifficultyLabel } from '@/constants/studyPlan'
import { renderMarkdown, splitMarkdownByHeadings } from '@/utils/markdown'
import { scheduleWorkbenchPreload } from '@/utils/preloadRoutes'

const route = useRoute()

const taskId = computed(() => (route.params.taskId as string) || '')
const task = ref<Task | null>(null)
const loadingTask = ref(false)

async function loadTask(id: string) {
  task.value = null
  loadingTask.value = !!id
  if (!id) return
  try {
    const loaded = await taskApi.getTaskById(id)
    if (taskId.value === id) task.value = loaded
  } catch {
    // 请求失败时由模板提供重试入口。
  } finally {
    if (taskId.value === id) loadingTask.value = false
  }
}

onMounted(() => scheduleWorkbenchPreload())
watch(taskId, loadTask, { immediate: true })

const modes = [
  { title: '标准演练', description: '按步骤编排、校验并提交任务', route: 'learning-training-standard', icon: Compass, primary: true },
  { title: '自由实验', description: '在独立草稿中搭建和调试工作流', route: 'learning-training-experiment', icon: MagicStick, primary: false }
]

/** 任务标签，用于模式选择页展示 */
const taskTags = computed(() => {
  const t = task.value?.tags
  if (!t || !Array.isArray(t)) return []
  return t.filter((s) => s != null && String(s).trim()).map((s) => String(s).trim())
})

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

</script>

<style scoped>
.mode-page { max-width: 1260px; margin: 0 auto; padding-bottom: 26px; color: var(--student-text); }
.mode-back { display: inline-flex; align-items: center; gap: 5px; color: var(--student-muted); font-size: 13px; text-decoration: none; }
.mode-back:hover { color: var(--student-accent); }
.task-loading { padding-block: 24px; }
.task-heading { display: flex; align-items: center; gap: 18px; margin: 22px 0 26px; }
.task-mark { display: grid; place-items: center; flex: none; width: 60px; height: 60px; border-radius: 18px; color: var(--brand-on-solid); background: var(--brand-gradient); font-size: 30px; }
.task-heading > div { min-width: 0; }
.task-heading h1 { margin: 0; font-size: var(--portal-title-size); line-height: 1.35; overflow-wrap: anywhere; }
.task-meta { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 14px; margin-top: 8px; color: var(--student-muted); font-size: 13px; overflow-wrap: anywhere; }
.task-meta span:first-child { font-weight: 600; color: var(--student-accent); }
.task-meta span + span { padding-left: 14px; border-left: 1px solid var(--portal-control-border); }
.mode-main { display: grid; grid-template-columns: minmax(0,1fr) minmax(288px,32%); grid-template-areas: "detail choice"; align-items: start; gap: var(--portal-gap); }
.mode-main h2 { margin: 0; font-size: 18px; font-weight: 660; }
.mode-main__aside { grid-area: choice; position: sticky; top: 12px; }
.mode-main__aside > h2 { margin: 0 0 14px; }
.mode-cards { display: grid; gap: 14px; }
.mode-card {
  display: grid;
  grid-template-columns: 42px minmax(0,1fr) 20px;
  align-items: center;
  gap: 14px;
  padding: 23px 19px;
  border-radius: var(--portal-radius);
  background: var(--student-surface);
  color: var(--student-text);
  border: 1px solid var(--student-border);
  box-shadow: var(--portal-shadow);
  text-decoration: none;
  transition: border-color 150ms ease, box-shadow 150ms ease;
}
.mode-icon { display: grid; place-items: center; width: 42px; height: 42px; border-radius: 13px; font-size: 23px; color: var(--portal-mint); background: var(--status-success-bg); }
.mode-choice { display: grid; gap: 6px; }
.mode-choice strong { font-size: 17px; }
.mode-choice > span { line-height: 1.6; color: var(--student-muted); font-size: 13px; }
.mode-arrow { color: var(--student-muted); font-size: 18px; }
.mode-card--primary { background: var(--brand-gradient); color: var(--brand-on-solid); border-color: transparent; }
.mode-card--primary :is(.mode-choice > span, .mode-arrow, .mode-icon) { color: var(--brand-on-solid); }
.mode-card--primary .mode-icon { background: color-mix(in srgb, var(--brand-on-solid) 16%, transparent); }
@media (hover: hover) {
  .mode-card:hover { border-color: var(--student-accent); box-shadow: var(--workbench-control-shadow); }
}
.mode-page a:focus-visible { outline: 2px solid var(--student-accent); outline-offset: 3px; }
.task-detail { grid-area: detail; min-width: 0; box-shadow: var(--portal-shadow); border-radius: var(--portal-radius); border: 1px solid var(--student-border); padding: 24px clamp(16px,2.1vw,28px); background: var(--student-surface); }
.task-detail > h2 { display: flex; align-items: center; gap: 8px; margin-bottom: 18px; }
.task-detail > h2 .el-icon { color: var(--student-accent); font-size: 20px; }
.task-detail :deep(.el-collapse-item__header) { min-height: 56px; height: auto; text-align: left; overflow-wrap: anywhere; }
.task-detail :deep(.el-collapse-item__wrap) { border-bottom-color: var(--portal-line); }
.task-detail :deep(.el-collapse-item:last-child .el-collapse-item__wrap) { border-bottom: 0; }
.task-detail :deep(.el-collapse) { --el-collapse-header-bg-color: transparent; --el-collapse-content-bg-color: transparent; --el-collapse-border-color: var(--student-border); }
.task-detail__section-title { font-size: 15px; color: var(--student-text); font-weight: 600; }
.task-detail__section-body { max-width: 100%; color: var(--portal-secondary); font-size: 15px; line-height: 1.85; overflow-wrap: anywhere; }
.task-empty { font-size: 14px; color: var(--student-muted); }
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
  background: var(--markdown-code-bg);
  border-radius: 4px;
  font-family: var(--font-mono);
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

@media (max-width: 560px) {
  .task-heading { gap: 12px; margin: 16px 0; }
  .task-mark { width: 44px; height: 44px; font-size: 24px; border-radius: 13px; }
  .task-meta { gap: 5px 8px; }
  .task-meta span + span { padding-left: 8px; }
  .mode-card { padding: 16px; gap: 10px; }
  .mode-cards { gap: 10px; }
  .task-detail { padding-block: 18px; }
}

@media (max-width: 900px) {
  .mode-main { grid-template-columns: minmax(0,1fr); grid-template-areas: "choice" "detail"; }
  .mode-main__aside { position: static; }
  .mode-cards { grid-template-columns: repeat(auto-fit,minmax(min(220px,100%),1fr)); }
}
</style>
