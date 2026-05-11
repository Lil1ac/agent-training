<template>
  <div class="pilot-layout">
    <TeacherSidebar />

    <main class="pilot-main">
      <header class="pilot-header">
        <div class="breadcrumb">
          <span class="page-title">{{ currentPage.title }}</span>
          <span v-if="currentPage.subtitle" class="page-subtitle">{{ currentPage.subtitle }}</span>
        </div>
        <HeaderActions audience="teacher" />
      </header>

      <div class="content-wrapper" :class="{ 'no-padding': isTaskManage, 'no-scroll': isTaskManage }">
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
import TeacherSidebar from '@/components/layout/TeacherSidebar.vue'
import HeaderActions from '@/components/layout/HeaderActions.vue'

const route = useRoute()

const isTaskManage = computed(() => route.name === 'workspace-task-manage')

const currentPage = computed(() => {
  const nameMap: Record<string, { title: string; subtitle?: string }> = {
    'workspace-dashboard': { title: '教师工作台' },
    'workspace-statistics': { title: '执行统计', subtitle: '按任务查看演练量、成功率、耗时和模式分布' },
    'workspace-task-manage': { title: '任务配置' },
    'workspace-execution-manage': { title: '执行记录与报表', subtitle: '按条件筛选学生运行记录，查看详情或导出结果' },
    'workspace-student-task-progress': { title: '学生任务进度', subtitle: '查看每位学生在各项任务上的完成进度与执行情况' },
    'workspace-user-manage': { title: '用户管理' },
    'workspace-audit-log': { title: '操作审计' },
    'workspace-pool-monitor': { title: 'App 池运维控制台', subtitle: '实时监控池容量、排队积压与槽位健康' }
  }
  return nameMap[route.name as string] || { title: route.name as string }
})
</script>

<style scoped>
/* 教师后台设计系统变量（与 design-system/MASTER.md 一致） */
.pilot-layout {
  --teacher-primary: var(--el-color-primary);
  --teacher-primary-hover: var(--teacher-accent-hover);
  --teacher-text: var(--text-color);
  --teacher-muted: var(--text-color-secondary);
  --teacher-border: var(--card-border);
  --teacher-bg: var(--bg-color);
  --teacher-card: var(--card-bg);
  --teacher-radius: 8px;
  --teacher-transition: 0.2s ease;
  --topbar-text: var(--teacher-text);
  --topbar-muted: var(--teacher-muted);
  --topbar-border: var(--teacher-border);
  --topbar-accent: var(--teacher-primary);
  --topbar-control-bg: var(--panel-bg);
  --topbar-control-active-bg: var(--card-bg);

  display: flex;
  height: 100vh;
  background-color: var(--teacher-bg);
  font-family: var(--font-body);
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
  height: 60px;
  background-color: var(--teacher-card);
  border-bottom: 1px solid var(--teacher-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 28px;
  flex-shrink: 0;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.03);
}

.page-title {
  font-size: 0.9375rem;
  font-weight: 600;
  color: var(--teacher-text);
  letter-spacing: -0.01em;
}

.page-subtitle {
  font-size: 0.75rem;
  color: var(--teacher-muted);
  margin-left: 12px;
  padding-left: 12px;
  border-left: 1px solid var(--teacher-border);
}

.content-wrapper {
  flex: 1;
  overflow: auto;
  padding: 0;
  position: relative;
  min-height: 0;
  background: var(--bg-color);
}

.content-wrapper.no-padding {
  padding: 0;
}

.content-wrapper.no-scroll {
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
  font-size: 0.8125rem;
}

[data-density="compact"] .content-wrapper {
  padding: 0;
}

@media (max-width: 760px) {
  .pilot-header {
    padding: 0 16px;
    gap: 12px;
  }

  .page-title {
    font-size: 0.875rem;
  }
}
</style>
