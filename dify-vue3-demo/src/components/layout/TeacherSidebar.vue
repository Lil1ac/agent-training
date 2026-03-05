<template>
  <aside class="unified-sidebar">
    <div class="sidebar-header">
      <div class="logo-wrapper">
        <img src="@/assets/vue.svg" alt="Logo" class="logo-icon" />
      </div>
      <h1 class="app-title">AI Agent Pilot</h1>
    </div>

    <nav class="nav-menu custom-scrollbar">
      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-dashboard' }"
        @click="navigateTo('/workspace')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><OfficeBuilding /></el-icon>
        </div>
        <span class="nav-label">教师工作台</span>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-statistics' }"
        @click="navigateTo('/workspace/statistics')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><DataAnalysis /></el-icon>
        </div>
        <span class="nav-label">执行统计</span>
      </div>

      <div
        class="nav-item"
        :class="{ active: currentRouteName === 'workspace-task-manage' }"
        @click="navigateTo('/workspace/task-manage')"
      >
        <div class="nav-icon-wrapper">
          <el-icon><EditPen /></el-icon>
        </div>
        <span class="nav-label">任务配置</span>
      </div>

      <div class="nav-item student-entry" @click="navigateTo('/learning/dashboard')">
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
          <div class="role">教师</div>
        </div>
        <el-icon class="logout-btn" @click="logout" title="退出"><SwitchButton /></el-icon>
      </div>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { OfficeBuilding, DataAnalysis, EditPen, Monitor, SwitchButton } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'

const router = useRouter()
const route = useRoute()
const { user, logout } = useAuth()

const currentRouteName = computed(() => route.name)

const navigateTo = (path: string) => {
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
}

.logo-icon {
  width: 24px;
  height: 24px;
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
  background-color: #f0f9f6;
  color: #303133;
}

.nav-item.active {
  background-color: #e6f7f1;
  color: #00B578;
}

.nav-item.student-entry {
  margin-top: 8px;
  border-top: 1px solid #eef0f5;
  padding-top: 12px;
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
