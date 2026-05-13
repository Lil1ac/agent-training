<template>
  <aside class="unified-sidebar">
    <div class="sidebar-header">
      <div class="logo-wrapper" aria-hidden="true">
        <svg class="logo-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 2L2 7l10 5 10-5L12 2Z"/>
          <path d="M2 17l10 5 10-5"/>
          <path d="M2 12l10 5 10-5"/>
        </svg>
      </div>
      <h1 class="app-title">Agent 实训平台</h1>
    </div>

    <nav class="nav-menu custom-scrollbar">
      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'learning-dashboard' }"
        @click="navigateTo('/learning/dashboard')"
        @mouseenter="prefetchRoute('learning-dashboard')"
        @touchstart.passive="prefetchRoute('learning-dashboard')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><List /></el-icon>
        </div>
        <span class="nav-label">实训首页</span>
      </div>

      <div class="nav-group">
        <div
          class="nav-item group-header"
          :class="{ active: isTrainingActive, expanded: isTrainingExpanded }"
          @click="toggleTrainingGroup"
          @mouseenter="prefetchRoute('learning-training-mode')"
        >
          <div class="nav-icon-wrapper">
            <el-icon><Monitor /></el-icon>
          </div>
          <span class="nav-label">实训工作台</span>
          <el-icon class="arrow-icon"><ArrowDown /></el-icon>
        </div>

        <transition
          @before-enter="beforeEnter"
          @enter="enter"
          @after-enter="afterEnter"
          @before-leave="beforeLeave"
          @leave="leave"
        >
          <div v-show="isTrainingExpanded" class="sub-menu-container">
            <div class="sub-menu-content">
              <div v-if="loading" class="loading-indicator">
                <el-icon class="is-loading"><Loading /></el-icon>
              </div>

              <div v-else v-for="(groupTasks, groupName) in groupedTasks" :key="groupName" class="task-group">
                <div class="group-label">{{ groupName }}</div>
                <div
                  v-for="task in groupTasks"
                  :key="task.id"
                  class="sub-nav-item"
                  :class="{ active: currentTaskId === task.id }"
                  @click="handleTaskClick(task.id)"
                  @mouseenter="prefetchRoute('learning-training-mode')"
                  @touchstart.passive="prefetchRoute('learning-training-mode')"
                >
                  <div class="dot-indicator"></div>
                  <span class="task-name" :title="task.name">{{ task.name }}</span>
                </div>
              </div>

              <div v-if="!loading && Object.keys(groupedTasks).length === 0" class="empty-state">
                暂无实验
              </div>
            </div>
          </div>
        </transition>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'learning-execution-trace' }"
        @click="navigateTo('/learning/execution-trace')"
        @mouseenter="prefetchRoute('learning-execution-trace')"
        @touchstart.passive="prefetchRoute('learning-execution-trace')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataLine /></el-icon>
        </div>
        <span class="nav-label">我的执行记录</span>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'learning-my-statistics' }"
        @click="navigateTo('/learning/my-statistics')"
        @mouseenter="prefetchRoute('learning-my-statistics')"
        @touchstart.passive="prefetchRoute('learning-my-statistics')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataBoard /></el-icon>
        </div>
        <span class="nav-label">我的统计</span>
      </div>

      <!-- 教师/管理员：切回教师端（与上方用分隔线隔开，行高与其它项一致，保证选中框居中） -->
      <template v-if="isTeacher">
        <div class="nav-divider" aria-hidden="true" />
        <div
          v-if="isAdmin"
          class="nav-item nav-item--role-switch"
          @click="navigateTo('/admin')"
          @mouseenter="prefetchRoute('admin-overview')"
          @touchstart.passive="prefetchRoute('admin-overview')"
        >
          <div class="nav-icon-wrapper">
            <el-icon><OfficeBuilding /></el-icon>
          </div>
          <span class="nav-label">管理端</span>
        </div>
        <div
          class="nav-item nav-item--role-switch"
          @click="navigateTo('/workspace')"
          @mouseenter="prefetchRoute('workspace-dashboard')"
          @touchstart.passive="prefetchRoute('workspace-dashboard')"
        >
          <div class="nav-icon-wrapper">
            <el-icon><OfficeBuilding /></el-icon>
          </div>
          <span class="nav-label">教师工作台</span>
        </div>
      </template>
    </nav>

    <div class="sidebar-footer">
      <div class="user-profile">
        <div class="avatar">
          {{ user?.username?.charAt(0).toUpperCase() || 'S' }}
        </div>
        <div class="user-info">
          <div class="username">{{ user?.username || 'Student' }}</div>
          <div class="role">{{ roleLabel }}</div>
        </div>
        <el-icon class="logout-btn" @click="logout" title="退出"><SwitchButton /></el-icon>
      </div>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { List, Monitor, DataLine, DataBoard, ArrowDown, Loading, SwitchButton, OfficeBuilding } from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import useAuth from '@/composables/useAuth'
import { preloadRouteByName } from '@/utils/routePreload'

const router = useRouter()
const route = useRoute()
const { user, logout } = useAuth()

const loading = ref(false)
const tasks = ref<Task[]>([])
const isTrainingExpanded = ref(true)

/** 教师/管理员：在学生端侧栏显示「教师工作台」入口 */
const isTeacher = computed(() => {
  const r = (user.value?.role ?? '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

const isAdmin = computed(() => {
  return (user.value?.role ?? '').toString().toLowerCase() === 'admin'
})

const roleLabel = computed(() => {
  const r = (user.value?.role ?? '').toString().toLowerCase()
  if (r === 'admin') return '管理员'
  if (r === 'teacher') return '教师'
  return '学生'
})

const currentRouteName = computed(() => route.name)
const currentTaskId = computed(() => (route.params.taskId as string) || (route.query.taskId as string))
const isTrainingActive = computed(() => {
  const n = route.name as string | undefined
  if (!n) return false
  return n === 'learning-student-workflow' || (typeof n === 'string' && n.startsWith('learning-training-'))
})

const TASK_TYPE_ORDER = ['基础功能', '插件工具', '知识问答', '插件工具', '流程编排'] as const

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

const fetchTasks = async () => {
  const cachedTasks = taskApi.getCachedTasks()
  if (cachedTasks) {
    tasks.value = cachedTasks
  } else {
    loading.value = true
  }

  try {
    const res = await taskApi.getAllTasks()
    tasks.value = res || []
  } catch (error) {
    console.error('Failed to load tasks', error)
  } finally {
    loading.value = false
  }
}

const prefetchRoute = (routeName: string) => {
  preloadRouteByName(routeName)
}

const navigateTo = (path: string) => {
  router.push(path)
}

const toggleTrainingGroup = () => {
  isTrainingExpanded.value = !isTrainingExpanded.value
}

const handleTaskClick = (taskId: string) => {
  prefetchRoute('learning-training-mode')
  router.push({
    name: 'learning-training-mode',
    params: { taskId }
  })
}

watch(() => route.name, (newVal) => {
  if (newVal === 'learning-student-workflow' || (typeof newVal === 'string' && newVal.startsWith('learning-training-'))) {
    isTrainingExpanded.value = true
  }
}, { immediate: true })

onMounted(() => {
  fetchTasks()
})

const beforeEnter = (el: Element) => {
  (el as HTMLElement).style.height = '0';
  (el as HTMLElement).style.overflow = 'hidden';
}

const enter = (el: Element) => {
  (el as HTMLElement).style.height = (el as HTMLElement).scrollHeight + 'px';
}

const afterEnter = (el: Element) => {
  (el as HTMLElement).style.height = 'auto';
  (el as HTMLElement).style.overflow = '';
}

const beforeLeave = (el: Element) => {
  (el as HTMLElement).style.height = (el as HTMLElement).scrollHeight + 'px';
  (el as HTMLElement).style.overflow = 'hidden';
}

const leave = (el: Element) => {
  (el as HTMLElement).style.height = '0';
}
</script>

<style scoped>
.unified-sidebar {
  width: 240px;
  height: 100vh;
  max-height: 100vh;
  background: var(--student-card, #fdfcfa);
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--student-border, #e8e4dd);
  color: var(--student-muted, #57534e);
  flex-shrink: 0;
  transition: border-color 0.2s ease;
  z-index: 100;
  overflow: hidden;
}

.sidebar-header {
  flex-shrink: 0;
  height: 64px;
  min-height: 64px;
  display: flex;
  align-items: center;
  padding: 0 20px;
  border-bottom: 1px solid var(--student-border, #e8e4dd);
}

.logo-wrapper {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 12px;
  color: var(--student-accent, #0d5c54);
}

.logo-icon {
  width: 24px;
  height: 24px;
  flex-shrink: 0;
}

.app-title {
  font-family: var(--student-font-title, 'Instrument Serif', Georgia, serif);
  font-size: 1rem;
  font-weight: 400;
  color: var(--student-text, #1c1917);
  margin: 0;
  letter-spacing: 0.02em;
}

.nav-menu {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-menu > * {
  flex-shrink: 0;
}

.custom-scrollbar::-webkit-scrollbar {
  width: 4px;
}
.custom-scrollbar::-webkit-scrollbar-thumb {
  background: rgba(0, 0, 0, 0.1);
  border-radius: 2px;
}

.nav-item {
  display: flex;
  align-items: center;
  min-height: 44px;
  height: 44px;
  padding: 0 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: background-color 0.2s ease, color 0.2s ease;
  color: var(--student-muted, #57534e);
  position: relative;
  user-select: none;
  box-sizing: border-box;
}

.nav-item:hover {
  background: var(--panel-hover, #ebe7e0);
  color: var(--student-text, #1c1917);
}

.nav-item.active {
  background: var(--panel-accent-light, rgba(13, 92, 84, 0.12));
  color: var(--student-accent, #0d5c54);
}

.nav-divider {
  height: 0;
  margin: 12px 0 4px;
  border-top: 1px solid var(--student-border, #e8e4dd);
  flex-shrink: 0;
}

.nav-item--role-switch {
  color: var(--student-accent, #0d5c54);
}

.nav-item--role-switch:hover {
  background: var(--panel-accent-light, rgba(13, 92, 84, 0.12));
  color: var(--student-accent, #0d5c54);
}

.nav-icon-wrapper {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  margin-right: 12px;
  font-size: 18px;
}

.nav-label {
  font-size: 14px;
  font-weight: 500;
  flex: 1;
}

.group-header .arrow-icon {
  font-size: 12px;
  transition: transform 0.3s ease;
  opacity: 0.7;
}

.group-header.expanded .arrow-icon {
  transform: rotate(180deg);
}

.sub-menu-container {
  transition: height 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  flex-shrink: 0;
}

.sub-menu-content {
  padding: 8px 0 8px 16px;
  position: relative;
}

.sub-menu-content::before {
  content: '';
  position: absolute;
  left: 21px;
  top: 0;
  bottom: 0;
  width: 1px;
  background: var(--student-border, #e8e4dd);
}

.task-group {
  margin-bottom: 8px;
}

.group-label {
  font-size: 11px;
  color: var(--student-muted, #57534e);
  padding: 4px 12px;
  text-transform: uppercase;
  letter-spacing: 0.5px;
  font-weight: 600;
}

.sub-nav-item {
  display: flex;
  align-items: center;
  height: 36px;
  padding: 0 12px 0 24px;
  cursor: pointer;
  border-radius: 6px;
  color: var(--student-muted, #57534e);
  transition: background-color 0.2s ease, color 0.2s ease;
  position: relative;
  margin-top: 2px;
}

.sub-nav-item:hover {
  color: var(--student-text, #1c1917);
  background: var(--panel-hover, #ebe7e0);
}

.sub-nav-item.active {
  color: var(--student-accent, #0d5c54);
  background: var(--panel-accent-light, rgba(13, 92, 84, 0.12));
}

.dot-indicator {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background-color: currentColor;
  margin-right: 10px;
  opacity: 0.5;
  transition: all 0.2s;
}

.sub-nav-item:hover .dot-indicator,
.sub-nav-item.active .dot-indicator {
  opacity: 1;
  transform: scale(1.2);
}

.task-name {
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.loading-indicator {
  padding: 20px;
  display: flex;
  justify-content: center;
  color: var(--student-muted, #57534e);
}

.empty-state {
  padding: 12px;
  font-size: 12px;
  color: var(--student-muted, #57534e);
  text-align: center;
}

.sidebar-footer {
  flex-shrink: 0;
  padding: 16px;
  border-top: 1px solid var(--student-border, #e8e4dd);
  background: var(--student-card, #fdfcfa);
}

.user-profile {
  display: flex;
  align-items: center;
  padding: 8px;
  border-radius: 8px;
  background: var(--student-bg, #f5f2ed);
  transition: background-color 0.2s ease;
}

.user-profile:hover {
  background: var(--panel-hover, #ebe7e0);
}

.avatar {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: linear-gradient(135deg, #0d5c54, #0a4942);
  color: #faf8f5;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 14px;
  margin-right: 10px;
}

.user-info {
  flex: 1;
  overflow: hidden;
}

.username {
  font-size: 13px;
  font-weight: 500;
  color: var(--student-text, #1c1917);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.role {
  font-size: 11px;
  color: var(--student-muted, #57534e);
}

.logout-btn {
  color: var(--student-muted, #57534e);
  cursor: pointer;
  padding: 6px;
  transition: color 0.2s ease;
}

.logout-btn:hover {
  color: #b91c1c;
}

[data-density="compact"] .unified-sidebar {
  width: 220px;
}

[data-density="compact"] .sidebar-header {
  height: 48px;
  min-height: 48px;
}

[data-density="compact"] .nav-item {
  min-height: 38px;
  height: 38px;
}

[data-density="compact"] .nav-menu {
  padding: 10px 8px;
}
</style>
