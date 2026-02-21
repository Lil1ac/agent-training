<template>
  <div class="pilot-layout">
    <!-- 统一侧边栏 -->
    <UnifiedSidebar />

    <!-- 主要内容区域 -->
    <main class="pilot-main">
      <header class="pilot-header" v-if="!isImmersive">
        <div class="breadcrumb">
          <span class="page-title">{{ currentRouteName }}</span>
        </div>
        <div class="header-actions">
          <div class="search-bar">
            <el-icon><Search /></el-icon>
            <input type="text" placeholder="搜索..." />
          </div>
          <el-icon class="action-icon"><Bell /></el-icon>
          <el-icon class="action-icon"><Setting /></el-icon>
        </div>
      </header>

      <div class="content-wrapper" :class="{ 'no-padding': isImmersive || isTaskManage, 'no-scroll': isTaskManage }">
        <router-view v-slot="{ Component }">
          <transition name="fade-slide" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Search, Bell, Setting } from '@element-plus/icons-vue'
import UnifiedSidebar from '@/components/layout/UnifiedSidebar.vue'

const route = useRoute()

const isImmersive = computed(() => {
  const n = route.name as string | undefined
  if (!n) return false
  return n === 'student-workflow' || n.startsWith('training-')
})

const isTaskManage = computed(() => {
  return route.name === 'task-manage'
})

const currentRouteName = computed(() => {
  const nameMap: Record<string, string> = {
    'task-management': '实训首页',
    'student-workflow': '浸入式实训工作台',
    'training-mode': '选择演练模式',
    'training-standard': '标准演练工作台',
    'training-experiment': '自由实验工作台',
    'execution-trace': '我的执行记录',
    'statistics': '执行统计',
    'workflow-execution': '工作流执行',
    'task-manage': '任务配置'
  }
  return nameMap[route.name as string] || route.name
})
</script>

<style scoped>
.pilot-layout {
  display: flex;
  height: 100vh;
  background-color: #f5f7fa;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
}

.pilot-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100vh;
}

.pilot-header {
  height: 64px;
  background-color: #ffffff;
  border-bottom: 1px solid #eef0f5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 32px;
  flex-shrink: 0;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
  color: #1a1a1a;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 20px;
}

.search-bar {
  display: flex;
  align-items: center;
  background-color: #f5f7fa;
  padding: 8px 16px;
  border-radius: 20px;
  color: #909399;
}

.search-bar input {
  border: none;
  background: transparent;
  outline: none;
  margin-left: 8px;
  font-size: 14px;
  color: #606266;
  width: 200px;
}

.action-icon {
  font-size: 20px;
  color: #606266;
  cursor: pointer;
  transition: color 0.2s;
}

.action-icon:hover {
  color: #00B578; /* Pilot Green */
}

.content-wrapper {
  flex: 1;
  overflow: auto;
  padding: 24px 32px 0;
  position: relative;
  min-height: 0;
}

.content-wrapper.no-padding {
  padding: 0;
  overflow: hidden; /* Prevent double scrollbars if canvas handles scrolling */
}

.content-wrapper.no-scroll {
  overflow: hidden;
}

/* Transitions */
.fade-slide-enter-active,
.fade-slide-leave-active {
  transition: opacity 0.3s ease, transform 0.3s ease;
}

.fade-slide-enter-from {
  opacity: 0;
  transform: translateY(10px);
}

.fade-slide-leave-to {
  opacity: 0;
  transform: translateY(-10px);
}

/* Sidebar */
.pilot-sidebar {
  width: 240px;
  background-color: #ffffff;
  display: flex;
  flex-direction: column;
  border-right: 1px solid #eef0f5;
  flex-shrink: 0;
  z-index: 10;
}

.logo-area {
  height: 64px;
  display: flex;
  align-items: center;
  padding: 0 24px;
  border-bottom: 1px solid transparent;
}

.logo-img {
  width: 32px;
  height: 32px;
  margin-right: 12px;
}

.logo-text {
  font-weight: 600;
  font-size: 16px;
  color: #1a1a1a;
}

.nav-menu {
  flex: 1;
  padding: 20px 12px;
  overflow-y: auto;
}

.nav-item {
  display: flex;
  align-items: center;
  padding: 12px 16px;
  color: #606266;
  text-decoration: none;
  border-radius: 8px;
  margin-bottom: 4px;
  transition: all 0.2s;
  font-size: 14px;
}

.nav-item:hover {
  background-color: #f5f7fa;
  color: #000;
}

.nav-item.active {
  background-color: #e6f7ff; /* 浅蓝/绿提示色 */
  color: #00b96b; /* Pilot 绿色 */
  font-weight: 500;
}

.nav-item .el-icon {
  margin-right: 12px;
  font-size: 18px;
}

.user-profile {
  padding: 16px 20px;
  border-top: 1px solid #f0f0f0;
  display: flex;
  align-items: center;
}

.avatar-circle {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background-color: #00b96b;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: bold;
  margin-right: 12px;
  font-size: 14px;
}

.user-info {
  flex: 1;
  overflow: hidden;
}

.username {
  font-size: 14px;
  font-weight: 500;
  color: #333;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.user-role {
  font-size: 12px;
  color: #999;
}

.logout-icon {
  cursor: pointer;
  color: #999;
  transition: color 0.2s;
}

.logout-icon:hover {
  color: #ff4d4f;
}

/* 主要内容区域 */
.pilot-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.pilot-header {
  height: 64px;
  background-color: #fff; /* 如果想要融合效果，可以使用 transparent */
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 32px;
  border-bottom: 1px solid #eef0f5;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
  color: #1a1a1a;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 20px;
}

.search-bar {
  display: flex;
  align-items: center;
  background-color: #f5f7fa;
  padding: 6px 12px;
  border-radius: 20px;
  width: 200px;
}

.search-bar input {
  border: none;
  background: transparent;
  outline: none;
  margin-left: 8px;
  font-size: 13px;
  width: 100%;
}

.action-icon {
  font-size: 20px;
  color: #606266;
  cursor: pointer;
}

.content-wrapper {
  flex: 1;
  overflow-y: auto;
  padding: 24px 32px 0;
}

/* 过渡动画 */
.fade-slide-enter-active,
.fade-slide-leave-active {
  transition: opacity 0.3s ease, transform 0.3s ease;
}

.fade-slide-enter-from {
  opacity: 0;
  transform: translateY(10px);
}

.fade-slide-leave-to {
  opacity: 0;
  transform: translateY(-10px);
}
</style>
