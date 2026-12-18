<template>
  <PortalSidebarFrame space="教师空间">
    <PortalNavLink name="workspace-dashboard" label="教师工作台" :icon="House" />
    <span class="nav-section-label">教学管理</span>
    <PortalNavLink name="workspace-practice" label="题库管理" :icon="Reading" />
    <PortalNavLink name="workspace-task-manage" label="任务配置" :icon="EditPen" />
    <PortalNavLink name="workspace-exams" label="测试管理" :icon="Tickets" :active="route.name === 'workspace-exam'" />
    <PortalNavLink name="workspace-student-task-progress" label="学生任务进度" :icon="User" />
    <span class="nav-section-label">执行分析</span>
    <PortalNavLink name="workspace-execution-manage" label="执行记录与报表" :icon="Clock" />
    <PortalNavLink name="workspace-statistics" label="执行统计" :icon="DataAnalysis" />
    <span class="nav-section-label">切换工作区</span>
    <PortalNavLink v-if="user?.role?.toLowerCase() === 'admin'" name="admin-overview" label="管理端" :icon="Setting" />
    <PortalNavLink name="learning-dashboard" label="学生端" :icon="Monitor" />
  </PortalSidebarFrame>
</template>

<script setup lang="ts">
import { House, Reading, EditPen, Tickets, User, Clock, DataAnalysis, Monitor, Setting } from '@element-plus/icons-vue'
import { useRoute } from 'vue-router'
import useAuth from '@/composables/useAuth'
import PortalSidebarFrame from './PortalSidebarFrame.vue'
import PortalNavLink from './PortalNavLink.vue'

const { user } = useAuth()
const route = useRoute()
</script>
