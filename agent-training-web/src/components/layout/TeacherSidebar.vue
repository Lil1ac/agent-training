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
      <!-- 1. 工作台 -->
      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-dashboard' }"
        @click="navigateTo('/workspace')"
        @mouseenter="prefetchRoute('workspace-dashboard')"
        @touchstart.passive="prefetchRoute('workspace-dashboard')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><OfficeBuilding /></el-icon>
        </div>
        <span class="nav-label">教师工作台</span>
      </div>

      <!-- 2. 业务管理：任务 → 执行记录 → 用户 -->
      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-task-manage' }"
        @click="navigateTo('/workspace/task-manage')"
        @mouseenter="prefetchRoute('workspace-task-manage')"
        @touchstart.passive="prefetchRoute('workspace-task-manage')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><EditPen /></el-icon>
        </div>
        <span class="nav-label">任务配置</span>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-execution-manage' }"
        @click="navigateTo('/workspace/execution-manage')"
        @mouseenter="prefetchRoute('workspace-execution-manage')"
        @touchstart.passive="prefetchRoute('workspace-execution-manage')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><List /></el-icon>
        </div>
        <span class="nav-label">执行记录与报表</span>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-student-task-progress' }"
        @click="navigateTo('/workspace/student-task-progress')"
        @mouseenter="prefetchRoute('workspace-student-task-progress')"
        @touchstart.passive="prefetchRoute('workspace-student-task-progress')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataBoard /></el-icon>
        </div>
        <span class="nav-label">学生任务进度</span>
      </div>

      <!-- 用户管理：仅管理员可见 -->
      <div
        v-if="isAdmin"
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-user-manage' }"
        @click="navigateTo('/workspace/user-manage')"
        @mouseenter="prefetchRoute('workspace-user-manage')"
        @touchstart.passive="prefetchRoute('workspace-user-manage')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><User /></el-icon>
        </div>
        <span class="nav-label">用户管理</span>
      </div>

      <!-- 3. 数据与统计 -->
      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-statistics' }"
        @click="navigateTo('/workspace/statistics')"
        @mouseenter="prefetchRoute('workspace-statistics')"
        @touchstart.passive="prefetchRoute('workspace-statistics')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataAnalysis /></el-icon>
        </div>
        <span class="nav-label">执行统计</span>
      </div>

      <!-- 4. 系统：审计 - 仅管理员可见 -->
      <div
        v-if="isAdmin"
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-pool-monitor' }"
        @click="navigateTo('/workspace/pool-monitor')"
        @mouseenter="prefetchRoute('workspace-pool-monitor')"
        @touchstart.passive="prefetchRoute('workspace-pool-monitor')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><Monitor /></el-icon>
        </div>
        <span class="nav-label">App池监控</span>
      </div>

      <div
        v-if="isAdmin"
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-audit-log' }"
        @click="navigateTo('/workspace/audit-log')"
        @mouseenter="prefetchRoute('workspace-audit-log')"
        @touchstart.passive="prefetchRoute('workspace-audit-log')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><Document /></el-icon>
        </div>
        <span class="nav-label">操作审计</span>
      </div>

      <!-- 5. 学生端入口（与上方用分隔线隔开，但行高与其它项一致，保证选中框居中） -->
      <div class="nav-divider" aria-hidden="true" />
      <div
        class="nav-item nav-item--role-switch"
        @click="navigateTo('/learning/dashboard')"
        @mouseenter="prefetchRoute('learning-dashboard')"
        @touchstart.passive="prefetchRoute('learning-dashboard')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><Monitor /></el-icon>
        </div>
        <span class="nav-label">学生端</span>
      </div>
    </nav>

    <div class="sidebar-footer">
      <div class="user-profile">
        <div class="avatar">
          {{ user?.username?.charAt(0).toUpperCase() || 'T' }}
        </div>
        <div class="user-info">
          <div class="username">{{ user?.username || 'Teacher' }}</div>
          <div class="role">{{ roleLabel }}</div>
        </div>
        <el-icon class="logout-btn" @click="logout" title="退出"><SwitchButton /></el-icon>
      </div>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { OfficeBuilding, DataAnalysis, DataBoard, EditPen, List, User, Document, Monitor, SwitchButton } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import { preloadRouteByName } from '@/utils/routePreload'

const router = useRouter()
const route = useRoute()
const { user, logout } = useAuth()

const currentRouteName = computed(() => route.name)

/** 是否为管理员 */
const isAdmin = computed(() => {
  return (user.value?.role || '').toString().toLowerCase() === 'admin'
})

/** 角色显示标签 */
const roleLabel = computed(() => {
  return isAdmin.value ? '管理员' : '教师'
})

const prefetchRoute = (routeName: string) => {
  preloadRouteByName(routeName)
}

const navigateTo = (path: string) => {
  if (router.currentRoute.value.path === path) return
  router.push(path)
}
</script>

<style scoped>
.unified-sidebar {
  width: 240px;
  height: 100vh;
  max-height: 100vh;
  background-color: #ffffff;
  display: flex;
  flex-direction: column;
  border-right: 1px solid #eef0f5;
  color: #606266;
  flex-shrink: 0;
  transition: all 0.3s ease;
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
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-item {
  display: flex;
  align-items: center;
  min-height: 44px;
  height: 44px;
  padding: 0 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s ease;
  color: #606266;
  position: relative;
  user-select: none;
  box-sizing: border-box;
}

.nav-item:hover {
  background-color: #f0f9f6;
  color: #303133;
}

.nav-item.active {
  background-color: #e6f7f1;
  color: #00B578;
}

.nav-divider {
  height: 0;
  margin: 12px 0 4px;
  border-top: 1px solid #eef0f5;
  flex-shrink: 0;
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

.custom-scrollbar::-webkit-scrollbar {
  width: 4px;
}
.custom-scrollbar::-webkit-scrollbar-thumb {
  background: rgba(0, 0, 0, 0.1);
  border-radius: 2px;
}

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
  background: linear-gradient(135deg, #1890ff, #40a9ff);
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
