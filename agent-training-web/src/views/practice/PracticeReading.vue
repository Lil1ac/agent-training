<template>
  <div class="reading">
    <nav class="reading-list" aria-label="快速切换题目">
      <button
        v-for="t in tasks"
        type="button"
        :key="t.id"
        :aria-pressed="t.id === current?.id"
        @click="chosen = t.id"
      >
        <span class="oj-id">{{ t.practiceCode }}</span>
        <b>{{ t.name }}</b>
        <small>{{ t.difficulty }} · {{ best(t) == null ? '暂无分数' : '最高 ' + best(t) + ' 分' }}</small>
      </button>
    </nav>
    <article ref="details" class="reading-detail" v-loading="loading">
      <div v-if="paper" :key="paper.id">
        <div class="oj-between">
          <h2><span class="oj-id">{{ paper.practice?.settings.code }}</span> {{ paper.name }}</h2>
          <router-link class="oj-link" :to="problemRoute(paper.id)">
            题解与记录
            <el-icon><ArrowRight /></el-icon>
          </router-link>
        </div>
        <div class="oj-actions">
          <router-link class="oj-button primary" :to="solveRoute(paper.id, 'starter')">初始画布</router-link>
          <router-link class="oj-button" :to="solveRoute(paper.id, 'blank')">自主搭建</router-link>
        </div>
        <ProblemStatement :task="paper" @try="sample" />
      </div>
      <el-empty v-else-if="!loading" description="题目已更新或暂时无法读取">
        <button class="oj-button" @click="$emit('reload')">刷新题库</button>
      </el-empty>
    </article>
  </div>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/types/Task'
import type { PracticeSample } from '@/types/Practice'
import { problemRoute, solveRoute } from './practice'
import ProblemStatement from './ProblemStatement.vue'

const props = defineProps<{ tasks: Task[]; best: (t: Task) => number | null | undefined }>()
defineEmits<{ reload: [] }>()
const router = useRouter()
const chosen = ref('')
const current = computed(() => props.tasks.find((t) => t.id === chosen.value) ?? props.tasks[0])
const loading = ref(false)
const paper = ref<Task>()
const details = ref<HTMLElement>()

// 列表只带摘要。每次只请求选中的学生题面，过期的响应不能覆盖下一题。
watch(
  current,
  async (t, _, cleanup) => {
    let live = true
    cleanup(() => {
      live = false
    })
    if (!t) return
    const previous = paper.value
    if (previous?.id === t.id && previous.publishedVersionId === t.publishedVersionId) return
    paper.value = undefined
    loading.value = true
    try {
      const result = await taskApi.getTaskById(t.id)
      if (live && result?.practice && result.publishedVersionId === t.publishedVersionId) {
        paper.value = result
        details.value?.scrollTo(0, 0)
      }
    } catch {
      // 保留题目列表，可选择其他题目或刷新并重试。
    } finally {
      if (live) loading.value = false
    }
  },
  { immediate: true }
)
function sample(item: PracticeSample) {
  if (paper.value) void router.push(solveRoute(paper.value.id, 'starter', { sample: String(item.index) }))
}
</script>
<style scoped>
.reading {
  display: grid;
  grid-template-columns: minmax(190px, 26%) minmax(0, 1fr);
  border-top: 1px solid var(--portal-line);
}
.reading-list,
.reading-detail {
  max-height: max(410px, calc(100dvh - 320px));
  overflow: auto;
  overscroll-behavior: contain;
  min-width: 0;
}
.reading-list {
  border-right: 1px solid var(--portal-line);
}
.reading .reading-list button {
  display: grid;
  gap: 5px;
  width: 100%;
  text-align: left;
  padding: 14px 19px;
  border-bottom: 1px solid var(--portal-line);
  overflow-wrap: anywhere;
}
@media (hover: hover) {
  .reading-list button:hover { background: var(--student-hover); }
}
.reading .reading-list button:focus-visible { outline-offset: -3px; }
.reading-list button[aria-pressed='true'] {
  background: var(--practice-soft);
  color: var(--practice-accent);
  box-shadow: inset 3px 0 var(--practice-accent);
}
.reading-detail {
  padding: clamp(16px, 2vw, 24px);
  min-height: 300px;
}
.reading-detail .oj-actions {
  margin-block: 18px;
  flex-wrap: wrap;
}
.reading-detail .oj-id { margin-right: 8px; font-weight: 400; }
@media (max-width: 780px) {
  .reading {
    grid-template-columns: minmax(0, 1fr);
  }
  .reading-list {
    display: flex;
    overflow-x: auto;
    scroll-snap-type: x proximity;
    border: 0;
  }
  .reading .reading-list button {
    flex: 0 0 min(220px, 55vw);
    scroll-snap-align: start;
    padding: 12px;
  }
  .reading-list button[aria-pressed='true'] { box-shadow: inset 0 -2px var(--practice-accent); }
  .reading-detail {
    padding: 16px;
    max-height: none;
  }
}
</style>
