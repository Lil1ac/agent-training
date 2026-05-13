<template>
  <aside class="unified-sidebar">
    <!-- Logo 区域 -->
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

    <!-- 导航菜单 -->
    <nav class="nav-menu custom-scrollbar">
      <!-- 仪表盘 -->
      <div 
        class="nav-item" 
        :class="{ active: currentRouteName === 'dashboard' }"
        @click="navigateTo('/dashboard')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><List /></el-icon>
        </div>
        <span class="nav-label">实训首页</span>
      </div>

      <!-- 实训工作台 (折叠菜单) -->
      <div class="nav-group">
        <div 
          class="nav-item group-header" 
          :class="{ active: isTrainingActive, expanded: isTrainingExpanded }"
          @click="toggleTrainingGroup"
        >
          <div class="nav-icon-wrapper">
            <el-icon><Monitor /></el-icon>
          </div>
          <span class="nav-label">实训工作台</span>
          <el-icon class="arrow-icon"><ArrowDown /></el-icon>
        </div>

        <!-- 折叠过渡动画 -->
        <transition
          @before-enter="beforeEnter"
          @enter="enter"
          @after-enter="afterEnter"
          @before-leave="beforeLeave"
          @leave="leave"
        >
          <div v-show="isTrainingExpanded" class="sub-menu-container">
            <div class="sub-menu-content">
              <!-- Loading State -->
              <div v-if="loading" class="loading-indicator">
                <el-icon class="is-loading"><Loading /></el-icon>
              </div>

              <!-- Task Groups -->
              <div v-else v-for="(groupTasks, groupName) in groupedTasks" :key="groupName" class="task-group">
                <div class="group-label">{{ groupName }}</div>
                <div 
                  v-for="task in groupTasks" 
                  :key="task.id" 
                  class="sub-nav-item"
                  :class="{ active: currentTaskId === task.id }"
                  @click="handleTaskClick(task.id)"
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

      <!-- 我的执行记录 -->
      <div 
        class="nav-item" 
        :class="{ active: currentRouteName === 'execution-trace' }"
        @click="navigateTo('/execution-trace')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataLine /></el-icon>
        </div>
        <span class="nav-label">我的执行记录</span>
      </div>

      <!-- 我的统计（学生端 / 所有人可见） -->
      <div 
        class="nav-item" 
        :class="{ active: currentRouteName === 'my-statistics' }"
        @click="navigateTo('/my-statistics')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataBoard /></el-icon>
        </div>
        <span class="nav-label">我的统计</span>
      </div>
      
      <!-- 教师端：执行统计 -->
      <div 
        v-if="isTeacher"
        class="nav-item" 
        :class="{ active: currentRouteName === 'statistics' }"
        @click="navigateTo('/statistics')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataAnalysis /></el-icon>
        </div>
        <span class="nav-label">执行统计</span>
      </div>
      
      <!-- 教师端：任务配置 -->
      <div 
        v-if="isTeacher"
        class="nav-item" 
        :class="{ active: currentRouteName === 'task-manage' }"
        @click="navigateTo('/task-manage')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><EditPen /></el-icon>
        </div>
        <span class="nav-label">任务配置</span>
      </div>
    </nav>

    <!-- User Profile (Bottom) -->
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
import { 
  List, Monitor, DataLine, DataBoard, DataAnalysis,
  ArrowDown, Loading, SwitchButton, EditPen 
} from '@element-plus/icons-vue'
import taskApi from '@/api/taskApi'
import type { Task } from '@/api/types'
import useAuth from '@/composables/useAuth'

const router = useRouter()
const route = useRoute()
const { user, logout } = useAuth()

const loading = ref(false)
const tasks = ref<Task[]>([])
const isTrainingExpanded = ref(true)

/** 教师角色：可访问任务配置、执行统计等 */
const isTeacher = computed(() => {
  const r = (user.value?.role || '').toString().toLowerCase()
  return r === 'teacher' || r === 'admin'
})

/** 底部展示的角色文案 */
const roleLabel = computed(() => {
  const r = (user.value?.role || '').toString().toLowerCase()
  if (r === 'admin') return '管理员'
  if (r === 'teacher') return '教师'
  return '学生'
})

const currentRouteName = computed(() => route.name)
const currentTaskId = computed(() => (route.params.taskId as string) || (route.query.taskId as string))
const isTrainingActive = computed(() => {
  const n = route.name as string | undefined
  if (!n) return false
  return n === 'student-workflow' || n.startsWith('training-')
})

// 按任务分类（taskType）分组显示，无 taskType 的归入「未分类」
const TASK_TYPE_ORDER = ['基础功能', '插件工具', '知识问答', '插件工具','流程编排'] as const

const groupedTasks = computed(() => {
  const groups: Record<string, Task[]> = {}
  tasks.value.forEach(task => {
    const groupName = (task.taskType && task.taskType.trim()) ? task.taskType.trim() : '未分类'
    if (!groups[groupName]) {
      groups[groupName] = []
    }
    groups[groupName].push(task)
  })
  // 按约定顺序排序分组键，未在顺序表中的分类排在后面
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

const navigateTo = (path: string) => {
  if (router.currentRoute.value.path === path) return
  router.push(path)
}

const toggleTrainingGroup = () => {
  isTrainingExpanded.value = !isTrainingExpanded.value
}

const handleTaskClick = (taskId: string) => {
  if (route.params.taskId === taskId) return
  router.push({
    name: 'training-mode',
    params: { taskId }
  })
}

// Auto-expand if on workflow page
watch(() => route.name, (newVal) => {
  if (newVal === 'student-workflow' || (typeof newVal === 'string' && newVal.startsWith('training-'))) {
    isTrainingExpanded.value = true
  }
}, { immediate: true })

onMounted(() => {
  fetchTasks()
})

// Accordion Transition Hooks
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
  background-color: #ffffff; /* White Background */
  display: flex;
  flex-direction: column;
  border-right: 1px solid #eef0f5;
  color: #606266;
  flex-shrink: 0;
  transition: all 0.3s ease;
  z-index: 100;
  overflow: hidden; /* 仅让中间 nav-menu 滚动，侧栏本身不出现双滚动条 */
}

.sidebar-header {
  flex-shrink: 0;
  height: 64px;
  min-height: 64px;
  display: flex;
  align-items: center;
  padding: 0 20px;
  border-bottom: 1px solid #eef0f5;
}

.logo-wrapper {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 12px;
  color: #0d5c54;
}

.logo-icon {
  width: 24px;
  height: 24px;
  flex-shrink: 0;
}

.app-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  margin: 0;
  letter-spacing: 0.5px;
}

.nav-menu {
  flex: 1;
  min-height: 0; /* 允许在 flex 布局下收缩，从而出现滚动条而非压缩内容 */
  overflow-y: auto;
  overflow-x: hidden;
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

/* 禁止子项被压缩，保持完整高度，由 nav-menu 整体滚动 */
.nav-menu > * {
  flex-shrink: 0;
}

/* Custom Scrollbar */
.custom-scrollbar::-webkit-scrollbar {
  width: 4px;
}
.custom-scrollbar::-webkit-scrollbar-thumb {
  background: rgba(0, 0, 0, 0.1);
  border-radius: 2px;
}

/* Nav Item Styling */
.nav-item {
  display: flex;
  align-items: center;
  height: 44px;
  padding: 0 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s ease;
  color: #606266;
  position: relative;
  user-select: none;
}

.nav-item:hover {
  background-color: #f0f9f6; /* Very light green hover */
  color: #303133;
}

.nav-item.active {
  background-color: #e6f7f1; /* Light Green */
  color: #00B578; /* Pilot Green */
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

/* Group Header Specifics */
.group-header .arrow-icon {
  font-size: 12px;
  transition: transform 0.3s ease;
  opacity: 0.7;
}

.group-header.expanded .arrow-icon {
  transform: rotate(180deg);
}

/* Sub Menu Animation */
.sub-menu-container {
  transition: height 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  flex-shrink: 0; /* 展开的任务列表不被压缩，保持完整显示 */
}

.sub-menu-content {
  padding: 8px 0 8px 16px; /* Indent sub-items */
  position: relative;
}

.sub-menu-content::before {
  content: '';
  position: absolute;
  left: 21px; /* Align with parent icon center approximately */
  top: 0;
  bottom: 0;
  width: 1px;
  background-color: #eef0f5;
}

.task-group {
  margin-bottom: 8px;
}

.group-label {
  font-size: 11px;
  color: #909399;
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
  color: #606266;
  transition: all 0.2s;
  position: relative;
  margin-top: 2px;
}

.sub-nav-item:hover {
  color: #303133;
  background-color: #f0f9f6;
}

.sub-nav-item.active {
  color: #00B578;
  background-color: #e6f7f1;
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
  color: #909399;
}

.empty-state {
  padding: 12px;
  font-size: 12px;
  color: #909399;
  text-align: center;
}

/* Footer */
.sidebar-footer {
  flex-shrink: 0;
  padding: 16px;
  border-top: 1px solid #eef0f5;
  background-color: #ffffff;
}

.user-profile {
  display: flex;
  align-items: center;
  padding: 8px;
  border-radius: 8px;
  background-color: #f5f7fa;
  transition: background-color 0.2s;
}

.user-profile:hover {
  background-color: #eef0f5;
}

.avatar {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: linear-gradient(135deg, #00B578, #26c28d);
  color: white;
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
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.role {
  font-size: 11px;
  color: #909399;
}

.logout-btn {
  color: #909399;
  cursor: pointer;
  padding: 6px;
  transition: color 0.2s;
}

.logout-btn:hover {
  color: #FF4D4F;
}
</style>
