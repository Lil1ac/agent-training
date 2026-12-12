<template>
  <PortalLayout audience="admin" :title="title">
    <template #navigation><AdminSidebar /></template>
  </PortalLayout>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AdminSidebar from '@/components/layout/AdminSidebar.vue'
import PortalLayout from './PortalLayout.vue'

const route = useRoute()
const titles: Record<string, string> = {
  'admin-overview': '管理概览',
  'admin-users': '用户管理',
  'admin-tasks': '任务数据管理',
  'admin-student-workflows': '学生工作流管理',
  'admin-execution-traces': '执行轨迹管理',
  'admin-execution-snapshots': '执行快照查询',
  'admin-workflow-models': '模型配置',
  'admin-knowledge-archive': '知识库归档',
  'admin-audit': '审计日志',
}
const title = computed(() => titles[String(route.name)] || 'Agent 学习平台')
</script>
