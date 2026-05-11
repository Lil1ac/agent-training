<template>
  <div class="pilot-layout">
    <StudentSidebar />

    <main class="pilot-main">
      <header class="pilot-header" v-if="!isImmersive">
        <div class="breadcrumb">
          <span class="page-title">{{ currentPage.title }}</span>
          <span v-if="currentPage.subtitle" class="page-subtitle">{{ currentPage.subtitle }}</span>
        </div>
        <HeaderActions audience="student" />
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
import StudentSidebar from '@/components/layout/StudentSidebar.vue'
import HeaderActions from '@/components/layout/HeaderActions.vue'

const route = useRoute()

const isImmersive = computed(() => {
  const n = route.name as string | undefined
  if (!n) return false
  // 选择演练模式页需要保留滚动，不视为沉浸式
  if (n === 'learning-training-mode') return false
  return n === 'learning-student-workflow' || (typeof n === 'string' && n.startsWith('learning-training-'))
})

const currentPage = computed(() => {
  const nameMap: Record<string, { title: string; subtitle?: string }> = {
    'learning-dashboard': { title: '实训首页' },
    'learning-student-workflow': { title: '实训工作台' },
    'learning-training-mode': { title: '选择演练模式' },
    'learning-training-standard': { title: '标准演练工作台' },
    'learning-training-experiment': { title: '自由实验工作台' },
    'learning-execution-trace': { title: '我的执行记录', subtitle: '查看每次运行的输入、耗时、结果和评价' },
    'learning-my-statistics': { title: '我的统计', subtitle: '查看最近练习、任务表现和常见失败原因' }
  }
  return nameMap[route.name as string] || { title: route.name as string }
})
</script>

<style scoped>
/* 学生端设计变量：与登录/实训首页一致，供子页面与组件继承 */
.pilot-layout {
  --student-font-title: var(--font-display);
  --student-font-body: var(--font-body);
  --panel-bg: var(--student-shell-bg);
  --panel-surface: var(--student-surface);
  --panel-border: var(--student-border);
  --panel-text: var(--student-text);
  --panel-muted: var(--student-muted);
  --panel-accent: var(--student-accent);
  --panel-accent-light: var(--student-accent-soft);
  --panel-hover: var(--student-hover);
  --topbar-text: var(--student-text);
  --topbar-muted: var(--student-muted);
  --topbar-border: var(--student-border);
  --topbar-accent: var(--student-accent);
  --topbar-control-bg: var(--student-shell-bg);
  --topbar-control-active-bg: var(--student-surface);
  --panel-radius: 12px;
  --panel-radius-sm: 8px;
  display: flex;
  height: 100vh;
  background: var(--student-shell-bg);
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
  background: var(--student-surface);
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

.page-subtitle {
  font-size: 0.8125rem;
  color: var(--student-muted);
  margin-left: 14px;
  padding-left: 14px;
  border-left: 1px solid var(--student-border);
}

.content-wrapper {
  flex: 1;
  overflow: auto;
  padding: 24px 32px 0;
  position: relative;
  min-height: 0;
  background: var(--student-shell-bg);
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

[data-density="compact"] .pilot-header {
  height: 48px;
  padding: 0 24px;
}

[data-density="compact"] .page-title {
  font-size: 1rem;
}

[data-density="compact"] .content-wrapper {
  padding: 12px 24px 0;
}

@media (max-width: 760px) {
  .pilot-header {
    padding: 0 16px;
    gap: 12px;
  }

  .page-title {
    font-size: 1rem;
  }
}
</style>
