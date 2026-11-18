<template>
  <aside class="admin-sidebar">
    <div class="sidebar-header">
      <div class="logo-wrapper" aria-hidden="true">
        <el-icon><Setting /></el-icon>
      </div>
      <div class="brand-copy">
        <h1 class="app-title">Agent 管理台</h1>
        <span class="app-subtitle">Admin Console</span>
      </div>
    </div>

    <nav class="nav-menu" aria-label="管理端导航">
      <div class="nav-section-label">核心管理</div>
      <button
        v-for="item in adminItems"
        :key="item.name"
        class="nav-item"
        :class="{ active: currentRouteName === item.name }"
        type="button"
        @click="router.push({ name: item.name })"
      >
        <el-icon class="nav-icon"><component :is="item.icon" /></el-icon>
        <span>{{ item.label }}</span>
      </button>

      <div class="nav-section-label nav-section-label--switch">切换视角</div>
      <button class="nav-item nav-item--switch" type="button" @click="router.push({ name: 'workspace-dashboard' })">
        <el-icon class="nav-icon"><OfficeBuilding /></el-icon>
        <span>教师端</span>
      </button>
      <button class="nav-item nav-item--switch" type="button" @click="router.push({ name: 'learning-dashboard' })">
        <el-icon class="nav-icon"><Monitor /></el-icon>
        <span>学生端</span>
      </button>
    </nav>

    <div class="sidebar-footer">
      <div class="user-profile">
        <div class="avatar">{{ user?.username?.charAt(0).toUpperCase() || 'A' }}</div>
        <div class="user-info">
          <div class="username">{{ user?.username || 'Admin' }}</div>
          <div class="role">管理员</div>
        </div>
        <el-tooltip content="退出登录" placement="top">
          <button class="logout-btn" type="button" @click="logout">
            <el-icon><SwitchButton /></el-icon>
          </button>
        </el-tooltip>
      </div>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { computed, markRaw } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Collection,
  DataLine,
  Document,
  Files,
  Histogram,
  Monitor,
  OfficeBuilding,
  Setting,
  SwitchButton,
  User
} from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'

const router = useRouter()
const route = useRoute()
const { user, logout } = useAuth()

const currentRouteName = computed(() => route.name)

const adminItems = [
  { name: 'admin-overview', label: '管理概览', icon: markRaw(Histogram) },
  { name: 'admin-users', label: '用户管理', icon: markRaw(User) },
  { name: 'admin-tasks', label: '任务数据', icon: markRaw(Collection) },
  { name: 'admin-student-workflows', label: '学生工作流', icon: markRaw(Files) },
  { name: 'admin-execution-traces', label: '执行轨迹', icon: markRaw(DataLine) },
  { name: 'admin-execution-snapshots', label: '执行快照', icon: markRaw(Document) },
  { name: 'admin-workflow-models', label: '模型配置', icon: markRaw(Setting) },
  { name: 'admin-knowledge-archive', label: '知识库归档', icon: markRaw(Collection) },
  { name: 'admin-audit', label: '审计日志', icon: markRaw(Document) }
]
</script>

<style scoped>
.admin-sidebar {
  width: 248px;
  height: 100vh;
  background: var(--admin-sidebar-bg);
  color: var(--admin-sidebar-text);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  box-shadow: 1px 0 0 var(--admin-sidebar-border) inset;
}

.sidebar-header {
  height: 72px;
  display: flex;
  align-items: center;
  padding: 0 18px;
  border-bottom: 1px solid var(--admin-sidebar-border);
  flex-shrink: 0;
}

.logo-wrapper {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--el-color-primary);
  color: var(--el-color-white);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-right: 12px;
  box-shadow: var(--admin-logo-shadow);
}

.brand-copy {
  min-width: 0;
}

.app-title {
  margin: 0;
  font-size: 15px;
  line-height: 1.2;
  font-weight: 700;
  color: var(--admin-sidebar-title);
}

.app-subtitle {
  display: block;
  margin-top: 3px;
  font-size: 11px;
  line-height: 1;
  color: var(--admin-sidebar-muted);
}

.nav-menu {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-section-label {
  margin: 8px 10px 6px;
  font-size: 11px;
  line-height: 1;
  color: var(--admin-sidebar-label);
}

.nav-section-label--switch {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--admin-sidebar-border);
}

.nav-item {
  width: 100%;
  height: 42px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--admin-sidebar-item);
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 0 12px;
  cursor: pointer;
  font: inherit;
  font-size: 14px;
  text-align: left;
  letter-spacing: 0;
  transition: background 0.16s ease, color 0.16s ease;
}

.nav-item:hover {
  background: var(--admin-sidebar-hover);
  color: var(--admin-sidebar-title);
}

.nav-item.active {
  background: var(--admin-sidebar-active);
  color: var(--admin-sidebar-title);
  box-shadow: inset 3px 0 0 var(--el-color-primary);
}

.nav-item--switch {
  color: var(--admin-sidebar-switch);
}

.nav-icon {
  width: 18px;
  font-size: 18px;
  flex-shrink: 0;
}

.sidebar-footer {
  padding: 14px;
  border-top: 1px solid var(--admin-sidebar-border);
  flex-shrink: 0;
}

.user-profile {
  display: flex;
  align-items: center;
  padding: 10px;
  border-radius: 10px;
  background: var(--admin-sidebar-hover);
}

.avatar {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: var(--admin-sidebar-avatar-bg);
  color: var(--admin-sidebar-avatar-text);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  margin-right: 10px;
  flex-shrink: 0;
}

.user-info {
  flex: 1;
  min-width: 0;
}

.username {
  font-size: 13px;
  line-height: 1.2;
  font-weight: 600;
  color: var(--admin-sidebar-title);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.role {
  font-size: 11px;
  color: var(--admin-sidebar-muted);
  margin-top: 3px;
}

.logout-btn {
  width: 30px;
  height: 30px;
  border: 0;
  border-radius: 8px;
  color: var(--admin-sidebar-muted);
  background: transparent;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.logout-btn:hover {
  color: var(--admin-sidebar-title);
  background: var(--admin-sidebar-danger-soft);
}

@media (max-width: 900px) {
  .admin-sidebar {
    width: 216px;
  }
}
</style>
