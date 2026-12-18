<template>
  <PortalSidebarFrame space="学员空间">
    <PortalNavLink name="learning-dashboard" label="实训首页" :icon="House" />
    <button type="button" class="nav-item" :class="{ active: isTrainingActive }" :aria-expanded="expanded"
      aria-controls="student-task-links" @click="expanded = !expanded">
      <el-icon><Monitor /></el-icon><span>实训工作台</span>
      <el-icon class="disclosure" :class="{ expanded }"><ArrowDown /></el-icon>
    </button>
    <div v-show="expanded" id="student-task-links" class="task-tree">
      <span v-if="loading" class="tree-hint" role="status">正在加载任务…</span>
      <div v-else-if="loadFailed && !tasks.length" class="tree-hint" role="status">
        任务列表加载失败 <button type="button" class="tree-retry" @click="fetchTasks">重试</button>
      </div>
      <template v-else>
        <div v-for="(items, category) in groupedTasks" :key="category" class="task-group">
          <span class="group-label">{{ category }}</span>
          <router-link v-for="task in items" :key="task.id" class="sub-nav-item"
            :class="{ active: currentTaskId === task.id }" :title="task.name"
            :to="{ name: 'learning-training-mode', params: { taskId: task.id } }"
            @focus="preloadRouteByName('learning-training-mode')" @mouseenter="preloadRouteByName('learning-training-mode')">
            {{ task.name }}
          </router-link>
        </div>
        <span v-if="!Object.keys(groupedTasks).length" class="tree-hint">暂无实训任务</span>
      </template>
    </div>
    <PortalNavLink name="learning-exams" label="公开测试" :icon="Tickets" :active="String(route.name).includes('exam')" />
    <PortalNavLink name="learning-knowledge" label="我的知识库" :icon="Collection" />
    <span class="nav-section-label">学习分析</span>
    <PortalNavLink name="learning-execution-trace" label="我的执行记录" :icon="Clock" />
    <PortalNavLink name="learning-my-statistics" label="我的统计" :icon="DataAnalysis" />
    <template v-if="isTeacher">
      <span class="nav-section-label">切换工作区</span>
      <PortalNavLink v-if="isAdmin" name="admin-overview" label="管理端" :icon="Setting" />
      <PortalNavLink name="workspace-dashboard" label="教师工作台" :icon="OfficeBuilding" />
    </template>
  </PortalSidebarFrame>
</template>

<script setup lang="ts">
import { computed, ref, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { House, Monitor, ArrowDown, Tickets, Collection, Clock, DataAnalysis, OfficeBuilding, Setting } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import useAuth from '@/composables/useAuth'
import { preloadRouteByName } from '@/utils/routePreload'
import PortalSidebarFrame from './PortalSidebarFrame.vue'
import PortalNavLink from './PortalNavLink.vue'

const route = useRoute()
const { user } = useAuth()
const tasks = ref<Task[]>([])
const loading = ref(false)
const isAdmin = computed(() => user.value?.role?.toLowerCase() === 'admin')
const isTeacher = computed(() => isAdmin.value || user.value?.role?.toLowerCase() === 'teacher')
const currentTaskId = computed(() => String(route.params.taskId || route.query.taskId || ''))
const isTrainingActive = computed(() => ['learning-training-mode', 'learning-training-standard', 'learning-training-experiment', 'learning-student-workflow'].includes(String(route.name)))
const expanded = ref(isTrainingActive.value)
// 从首页或测试详情进入画布时，在侧栏展开对应任务。
watch(() => route.name, () => { if (isTrainingActive.value) expanded.value = true })
const TASK_TYPE_ORDER = ['基础功能', '插件工具', '知识问答', '流程编排'] as const

const groupedTasks = computed(() => {
  const groups: Record<string, Task[]> = {}
  tasks.value.forEach(task => {
    const groupName = (task.taskType && task.taskType.trim()) ? task.taskType.trim() : '未分类'
    if (!groups[groupName]) {
      groups[groupName] = []
    }
    groups[groupName].push(task)
  })
  const keys = Object.keys(groups)
  keys.sort((a, b) => {
    const ia = TASK_TYPE_ORDER.indexOf(a as any)
    const ib = TASK_TYPE_ORDER.indexOf(b as any)
    if (ia !== -1 && ib !== -1) return ia - ib
    if (ia !== -1) return -1
    if (ib !== -1) return 1
    return a.localeCompare(b)
  })
  const ordered: Record<string, Task[]> = {}
  keys.forEach(k => { ordered[k] = groups[k] })
  return ordered
})

const loadFailed = ref(false)
const fetchTasks = async () => {
  loadFailed.value = false
  const cachedTasks = taskApi.getCachedTasks()
  if (cachedTasks) {
    tasks.value = cachedTasks
  } else {
    loading.value = true
  }

  try {
    const res = await taskApi.getAllTasks()
    tasks.value = res || []
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

onMounted(fetchTasks)
</script>

<style scoped>
.disclosure { margin-left: auto; transition: transform 160ms ease; font-size: 12px !important; }
.disclosure.expanded { transform: rotate(180deg); }
.task-tree { margin: 7px 0 14px 21px; padding-left: 11px; border-left: 1px solid var(--student-border); }
.task-group + .task-group { margin-top: 9px; }
.group-label, .tree-hint { display: block; padding: 4px 6px; color: var(--student-muted); font-size: 12px; }
.group-label { font-weight: 600; }
.tree-retry { padding: 4px 6px; border: 0; background: transparent; color: var(--student-accent); font: inherit; cursor: pointer; text-decoration: underline; }
.sub-nav-item {
  display: block;
  padding: 8px;
  border-radius: 7px;
  color: var(--student-muted);
  font-size: 13px;
  text-decoration: none;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sub-nav-item.active { color: var(--student-accent); background: var(--student-accent-soft); font-weight: 600; }
@media (hover: hover) {
  .sub-nav-item:hover { background: var(--student-hover); color: var(--student-accent); }
}
</style>
