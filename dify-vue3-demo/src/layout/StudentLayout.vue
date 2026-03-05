<template>
  <div class="pilot-layout">
    <StudentSidebar />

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

      <div class="content-wrapper" :class="{ 'no-padding': isImmersive }">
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
import StudentSidebar from '@/components/layout/StudentSidebar.vue'

const route = useRoute()

const isImmersive = computed(() => {
  const n = route.name as string | undefined
  if (!n) return false
  // 选择演练模式页需要保留滚动，不视为沉浸式
  if (n === 'learning-training-mode') return false
  return n === 'learning-student-workflow' || (typeof n === 'string' && n.startsWith('learning-training-'))
})

const currentRouteName = computed(() => {
  const nameMap: Record<string, string> = {
    'learning-dashboard': '实训首页',
    'learning-student-workflow': '浸入式实训工作台',
    'learning-training-mode': '选择演练模式',
    'learning-training-standard': '标准演练工作台',
    'learning-training-experiment': '自由实验工作台',
    'learning-execution-trace': '我的执行记录',
    'learning-my-statistics': '我的统计'
  }
  return nameMap[route.name as string] || (route.name as string)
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
  color: #00B578;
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
  overflow: hidden;
}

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
