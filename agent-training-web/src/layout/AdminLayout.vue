<template>
  <div class="admin-layout">
    <AdminSidebar />
    <main class="admin-main">
      <header class="admin-header">
        <div class="admin-title-block">
          <span class="admin-eyebrow">管理端</span>
          <div class="admin-title-row">
            <h1 class="admin-title">{{ currentPage.title }}</h1>
            <span v-if="currentPage.subtitle" class="admin-subtitle">{{ currentPage.subtitle }}</span>
          </div>
        </div>
        <HeaderActions audience="admin" />
      </header>
      <section class="admin-content">
        <router-view v-slot="{ Component }">
          <transition name="fade-slide" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AdminSidebar from '@/components/layout/AdminSidebar.vue'
import HeaderActions from '@/components/layout/HeaderActions.vue'

const route = useRoute()

const currentPage = computed(() => {
  const nameMap: Record<string, { title: string; subtitle?: string }> = {
    'admin-overview': { title: '管理概览', subtitle: '核心数据、资源状态与跨端入口' },
    'admin-users': { title: '用户管理', subtitle: '维护账号、角色与基础资料' },
    'admin-tasks': { title: '任务数据管理', subtitle: '维护任务仓库、发布状态与配置数据' },
    'admin-student-workflows': { title: '学生工作流管理', subtitle: '按用户、任务、模式维护工作流记录' },
    'admin-execution-traces': { title: '执行轨迹管理', subtitle: '查询轨迹并维护反馈、标签与状态' },
    'admin-execution-snapshots': { title: '执行快照查询', subtitle: '只读查看节点快照数据' },
    'admin-workflow-models': { title: '模型配置', subtitle: '' },
    'admin-knowledge-archive': { title: '知识库归档', subtitle: '' },
    'admin-audit': { title: '审计日志', subtitle: '只读查询管理员与业务操作记录' }
  }
  return nameMap[route.name as string] || { title: '管理端' }
})
</script>

<style scoped>
.admin-layout {
  --admin-primary: var(--el-color-primary);
  --admin-text: var(--text-color);
  --admin-muted: var(--text-color-secondary);
  --admin-border: var(--card-border);
  --admin-bg: var(--admin-shell-bg);
  --admin-card: var(--card-bg);
  --admin-soft: var(--panel-bg);
  --topbar-text: var(--admin-text);
  --topbar-muted: var(--admin-muted);
  --topbar-border: var(--admin-border);
  --topbar-accent: var(--admin-primary);
  --topbar-control-bg: var(--panel-bg);
  --topbar-control-active-bg: var(--admin-card);
  display: flex;
  height: 100vh;
  min-width: 0;
  background: var(--admin-bg);
  color: var(--admin-text);
  font-family: var(--font-body);
}

.admin-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.admin-header {
  height: 72px;
  background: var(--admin-header-bg);
  border-bottom: 1px solid var(--admin-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 28px;
  flex-shrink: 0;
  backdrop-filter: blur(12px);
}

.admin-title-block {
  min-width: 0;
}

.admin-eyebrow {
  display: block;
  margin-bottom: 4px;
  font-size: 12px;
  line-height: 1;
  color: var(--admin-muted);
}

.admin-title-row {
  display: flex;
  align-items: baseline;
  gap: 12px;
  min-width: 0;
}

.admin-title {
  margin: 0;
  font-size: 20px;
  line-height: 1.2;
  font-weight: 700;
  color: var(--admin-text);
  letter-spacing: 0;
}

.admin-subtitle {
  font-size: 13px;
  line-height: 1.4;
  color: var(--admin-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.admin-content {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 24px 28px 32px;
}

.fade-slide-enter-active,
.fade-slide-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.fade-slide-enter-from,
.fade-slide-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

@media (max-width: 900px) {
  .admin-header {
    height: auto;
    min-height: 72px;
    padding: 14px 18px;
    gap: 12px;
  }

  .admin-title-row {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .admin-subtitle {
    white-space: normal;
  }

  .admin-content {
    padding: 18px;
  }
}
</style>
