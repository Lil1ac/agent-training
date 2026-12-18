<template>
  <div class="admin-overview">
    <WorkflowRunMetricsPanel />
    <section class="entry-panel" aria-labelledby="admin-entry-title">
      <header class="entry-header">
        <h2 id="admin-entry-title">管理入口</h2>
        <div class="workspace-links">
          <router-link :to="{ name: 'workspace-dashboard' }">进入教师工作台 <el-icon><TopRight /></el-icon></router-link>
          <router-link :to="{ name: 'learning-dashboard' }">进入学员首页 <el-icon><TopRight /></el-icon></router-link>
        </div>
      </header>
      <div class="entry-groups">
        <section v-for="group in groups" :key="group.title" class="entry-group">
          <h3>{{ group.title }}</h3>
          <router-link v-for="item in group.items" :key="item.name" class="entry-link" :to="{ name: item.name }">
            <span class="entry-icon" aria-hidden="true"><el-icon><component :is="item.icon" /></el-icon></span>
            <span class="entry-copy">
              <strong>{{ item.title }}</strong>
              <span>{{ item.desc }}</span>
            </span>
            <el-icon class="entry-arrow"><ArrowRight /></el-icon>
          </router-link>
        </section>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import WorkflowRunMetricsPanel from '@/components/admin/WorkflowRunMetricsPanel.vue'
import { ArrowRight, Collection, Connection, DataLine, Document, Files, FolderOpened, Histogram, TopRight, User } from '@element-plus/icons-vue'

const groups = [
  {
    title: '实训数据',
    items: [
      { name: 'admin-tasks', title: '任务数据', desc: '任务模板与发布状态', icon: Collection },
      { name: 'admin-student-workflows', title: '学生工作流', desc: '学员图数据与实训进度', icon: Files },
      { name: 'admin-execution-traces', title: '执行轨迹', desc: '运行记录、反馈与标签', icon: DataLine },
      { name: 'admin-execution-snapshots', title: '执行快照', desc: '运行时的节点数据', icon: Document }
    ]
  },
  {
    title: '平台管理',
    items: [
      { name: 'admin-users', title: '用户管理', desc: '账号资料与角色权限', icon: User },
      { name: 'admin-workflow-models', title: '模型配置', desc: '供应商凭据与默认模型', icon: Connection },
      { name: 'admin-knowledge-archive', title: '知识库归档', desc: '归档状态与可下载原件', icon: FolderOpened },
      { name: 'admin-audit', title: '审计日志', desc: '按人员和操作追溯记录', icon: Histogram }
    ]
  }
]
</script>

<style scoped>
.admin-overview {
  display: grid;
  min-width: 0;
  gap: var(--portal-gap);
}
.entry-header, .workspace-links, .workspace-links a {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.entry-header {
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.entry-header h2 { margin: 0; color: var(--student-text); font-size: 19px; }
.workspace-links { gap: 14px; }
.workspace-links a { gap: 4px; font-size: 13px; color: var(--student-accent); text-decoration: none; }
.workspace-links a:hover { text-decoration: underline; }
.entry-groups {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));
  gap: var(--portal-gap);
}
.entry-group {
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  box-shadow: var(--portal-shadow);
  background: var(--student-surface);
}
.entry-group h3 {
  margin: 2px 10px 10px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--portal-line);
  font-size: 15px;
  color: var(--student-text);
  font-weight: 600;
}
.entry-link {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 10px;
  border-radius: 11px;
  transition: background 160ms ease;
  color: var(--student-text);
  text-decoration: none;
}
.entry-link:hover, .entry-link:focus-visible { background: var(--student-hover); }
.entry-link:hover .entry-arrow { color: var(--student-accent); transform: translateX(2px); }
.entry-link:nth-of-type(2) { --entry-color: var(--portal-violet); }
.entry-link:nth-of-type(3) { --entry-color: var(--portal-mint); }
.entry-link:nth-of-type(4) { --entry-color: var(--student-warning); }
.entry-icon {
  display: grid;
  flex: 0 0 36px;
  height: 36px;
  place-items: center;
  border-radius: 10px;
  color: var(--entry-color, var(--student-accent));
  background: color-mix(in srgb, currentColor 10%, var(--student-surface));
  font-size: 18px;
}
.entry-copy { display: grid; min-width: 0; gap: 3px; }
.entry-copy strong { font-size: 15px; font-weight: 650; }
.entry-copy > span, .entry-arrow { font-size: 13px; color: var(--student-muted); }
.entry-arrow { margin-left: auto; transition: transform 160ms ease; }
@media (max-width: 600px) {
  .admin-overview { gap: 18px; }
  .entry-group { padding: 12px; }
}
</style>
