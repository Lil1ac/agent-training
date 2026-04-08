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
    'learning-student-workflow': '实训工作台',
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
/* 学生端设计变量：与登录/实训首页一致，供子页面与组件继承 */
.pilot-layout {
  --student-bg: #f5f2ed;
  --student-card: #fdfcfa;
  --student-border: #e8e4dd;
  --student-text: #1c1917;
  --student-muted: #57534e;
  --student-accent: #0d5c54;
  --student-font-title: 'Instrument Serif', Georgia, serif;
  --student-font-body: 'Fira Sans', system-ui, sans-serif;
  --panel-bg: #f5f2ed;
  --panel-surface: #fdfcfa;
  --panel-border: #e8e4dd;
  --panel-text: #1c1917;
  --panel-muted: #57534e;
  --panel-accent: #0d5c54;
  --panel-accent-light: rgba(13, 92, 84, 0.12);
  --panel-hover: #ebe7e0;
  --panel-radius: 12px;
  --panel-radius-sm: 8px;
  display: flex;
  height: 100vh;
  background: var(--student-bg);
  font-family: var(--student-font-body);
}

.pilot-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100vh;
  position: relative;
}

.pilot-header {
  height: 64px;
  background: var(--student-card);
  border-bottom: 1px solid var(--student-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 32px;
  flex-shrink: 0;
}

.page-title {
  font-family: var(--student-font-title);
  font-size: 1.125rem;
  font-weight: 400;
  color: var(--student-text);
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 20px;
}

.search-bar {
  display: flex;
  align-items: center;
  background: var(--student-bg);
  padding: 8px 16px;
  border-radius: 20px;
  border: 1px solid var(--student-border);
  color: var(--student-muted);
}

.search-bar input {
  border: none;
  background: transparent;
  outline: none;
  margin-left: 8px;
  font-size: 14px;
  color: var(--student-text);
  width: 200px;
}

.action-icon {
  font-size: 20px;
  color: var(--student-muted);
  cursor: pointer;
  transition: color 0.2s ease;
}

.action-icon:hover {
  color: var(--student-accent);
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
