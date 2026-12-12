<template>
  <PortalSidebarFrame space="管理空间">
    <PortalNavLink name="admin-overview" label="管理概览" :icon="Histogram" />
    <span class="nav-section-label">平台管理</span>
    <PortalNavLink name="admin-users" label="用户管理" :icon="User" />
    <PortalNavLink name="admin-workflow-models" label="模型配置" :icon="Setting" />
    <PortalNavLink name="admin-knowledge-archive" label="知识库归档" :icon="Collection" />
    <PortalNavLink name="admin-audit" label="审计日志" :icon="Document" />
    <span class="nav-section-label">实训数据</span>
    <PortalNavLink name="admin-tasks" label="任务数据" :icon="Tickets" />
    <PortalNavLink name="admin-student-workflows" label="学生工作流" :icon="Share" />
    <PortalNavLink name="admin-execution-traces" label="执行轨迹" :icon="DataLine" />
    <PortalNavLink name="admin-execution-snapshots" label="执行快照" :icon="Files" />
    <span class="nav-section-label">切换工作区</span>
    <PortalNavLink name="workspace-dashboard" label="教师端" :icon="OfficeBuilding" />
    <PortalNavLink name="learning-dashboard" label="学生端" :icon="Monitor" />
  </PortalSidebarFrame>
</template>

<script setup lang="ts">
import { Collection, DataLine, Document, Files, Histogram, Monitor, OfficeBuilding, Setting, Share, Tickets, User } from '@element-plus/icons-vue'
import PortalSidebarFrame from './PortalSidebarFrame.vue'
import PortalNavLink from './PortalNavLink.vue'
</script>
