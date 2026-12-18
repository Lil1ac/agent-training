<template>
  <PortalLayout audience="teacher" :title="title" :edge-to-edge="route.name === 'workspace-task-manage'"
    :page-handles-padding="!['workspace-exams', 'workspace-exam', 'workspace-practice'].includes(String(route.name))">
    <template #navigation><TeacherSidebar /></template>
  </PortalLayout>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import TeacherSidebar from '@/components/layout/TeacherSidebar.vue'
import PortalLayout from './PortalLayout.vue'

const route = useRoute()
const titles: Record<string, string> = {
  'workspace-exams': '测试管理',
  'workspace-exam': '测试详情',
  'workspace-dashboard': '教师工作台',
  'workspace-practice': '题库管理',
  'workspace-statistics': '执行统计',
  'workspace-task-manage': '任务配置',
  'workspace-execution-manage': '执行记录与报表',
  'workspace-student-task-progress': '学生任务进度',
  'workspace-user-manage': '用户管理',
  'workspace-audit-log': '操作审计',
}
const title = computed(() => titles[String(route.name)] || 'Agent 学习平台')
</script>
