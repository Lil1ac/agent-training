<template>
  <aside class="portal-sidebar">
    <header class="sidebar-brand"><PlatformBrand :space="space" /></header>
    <nav class="nav-menu" :aria-label="space + '导航'"><slot /></nav>
    <footer class="sidebar-footer">
      <span class="avatar">{{ user?.username?.slice(0, 1)?.toUpperCase() || roleLabel.slice(0, 1) }}</span>
      <div class="account"><strong>{{ user?.username || roleLabel }}</strong><span>{{ roleLabel }}</span></div>
      <button type="button" class="logout-btn" title="退出登录" aria-label="退出登录" @click="logout"><el-icon><SwitchButton /></el-icon></button>
    </footer>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { SwitchButton } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import PlatformBrand from './PlatformBrand.vue'

defineProps<{ space: string }>()
const { user, logout } = useAuth()
const roleLabel = computed(() => {
  const role = user.value?.role?.toLowerCase()
  return role === 'admin' ? '管理员' : role === 'teacher' ? '教师' : '学生'
})
</script>

<style scoped>
.portal-sidebar {
  box-sizing: border-box;
  width: var(--portal-nav-width);
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--student-border);
  background: var(--student-surface);
  color: var(--student-text);
  font-family: var(--font-body);
}
.sidebar-brand { padding: 22px 20px 25px; }
html[data-density="compact"] .sidebar-brand { padding-block: 16px; }
.nav-menu {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
  padding: 2px 14px 16px;
  scrollbar-width: thin;
}
.nav-menu :deep(.nav-item) {
  box-sizing: border-box;
  display: flex;
  align-items: center;
  width: 100%;
  position: relative;
  gap: 13px;
  min-height: 44px;
  padding: 9px 12px;
  margin-bottom: 5px;
  background: transparent;
  border: 0;
  border-radius: 11px;
  color: var(--portal-secondary);
  transition: background 140ms ease, color 140ms ease;
  font: 500 14px/1.45 var(--font-body);
  text-align: start;
  text-decoration: none;
  cursor: pointer;
}
.nav-menu :deep(.nav-item > .el-icon) { font-size: 19px; flex: none; }
@media (hover: hover) {
  .nav-menu :deep(.nav-item:hover) { color: var(--student-text); background: var(--student-hover); }
  .logout-btn:hover { background: var(--status-fail-bg); color: var(--status-fail-color); }
}
.nav-menu :deep(.nav-item.active) {
  background: var(--student-accent-soft);
  color: var(--student-accent);
  font-weight: 650;
}
.nav-menu :deep(.nav-item.active::before) {
  position: absolute;
  content: '';
  width: 3px;
  height: 17px;
  left: 0;
  border-radius: 0 3px 3px 0;
  background: var(--student-accent);
}
.nav-menu :deep(.nav-section-label) { display: block; margin: 21px 12px 8px; font-size: 12px; font-weight: 600; color: var(--student-muted); }
.sidebar-footer {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 16px;
  padding: 18px 4px;
  border-top: 1px solid var(--student-border);
}
.avatar {
  flex: none;
  width: 38px;
  height: 38px;
  display: grid;
  place-items: center;
  border-radius: 12px;
  background: var(--brand-gradient);
  color: var(--brand-on-solid);
  font-weight: 650;
}
.account { flex: 1; min-width: 0; display: grid; gap: 2px; }
.account strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.account span { color: var(--student-muted); font-size: 12px; }
.logout-btn {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--student-muted);
  font-size: 18px;
  cursor: pointer;
}
@media (max-height: 800px) {
  .sidebar-brand { padding-block: 16px; }
  .nav-menu :deep(.nav-section-label) { margin-top: 13px; }
  .nav-menu :deep(.nav-item) { min-height: 38px; padding-block: 7px; margin-bottom: 2px; }
  .sidebar-footer { padding-block: 12px; }
}
</style>
