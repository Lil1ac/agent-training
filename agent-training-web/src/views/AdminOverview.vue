<template>
  <div class="admin-overview">
    <section class="hero-card">
      <div class="hero-bg"></div>
      <div class="hero-body">
        <div class="hero-copy">
          <span class="hero-kicker">管理后台</span>
          <h2>Agent 实训平台管理中心</h2>
          <p>集中管理用户、任务、工作流、执行记录与审计日志</p>
        </div>
        <div class="hero-actions">
          <el-button type="primary" size="large" :icon="OfficeBuilding" @click="$router.push({ name: 'workspace-dashboard' })">
            进入教师端
          </el-button>
          <el-button size="large" :icon="Monitor" @click="$router.push({ name: 'learning-dashboard' })">
            进入学生端
          </el-button>
        </div>
      </div>
    </section>

    <section class="entry-panel">
      <div class="panel-head">
        <div>
          <h3>管理入口</h3>
          <p>按业务域组织，快速导航到各管理模块</p>
        </div>
      </div>
      <div class="entry-grid">
        <button
          v-for="item in items"
          :key="item.name"
          class="entry-card"
          type="button"
          @click="$router.push({ name: item.name })"
        >
          <div class="entry-icon" :class="item.accentClass">
            <el-icon :size="24"><component :is="item.icon" /></el-icon>
          </div>
          <div class="entry-body">
            <span class="entry-title">{{ item.title }}</span>
            <span class="entry-desc">{{ item.desc }}</span>
          </div>
          <el-icon class="entry-arrow"><ArrowRight /></el-icon>
        </button>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { markRaw } from 'vue'
import {
  ArrowRight,
  Collection,
  DataLine,
  Document,
  Files,
  Histogram,
  Monitor,
  OfficeBuilding,
  User
} from '@element-plus/icons-vue'

const items = [
  { name: 'admin-users', title: '用户管理', desc: '账号、角色、基础资料维护', icon: markRaw(User), accentClass: 'accent-blue' },
  { name: 'admin-tasks', title: '任务数据', desc: '任务仓库与发布状态管理', icon: markRaw(Collection), accentClass: 'accent-green' },
  { name: 'admin-student-workflows', title: '学生工作流', desc: '学生图数据与学习进度', icon: markRaw(Files), accentClass: 'accent-teal' },
  { name: 'admin-execution-traces', title: '执行轨迹', desc: '运行记录、反馈与标签', icon: markRaw(DataLine), accentClass: 'accent-orange' },
  { name: 'admin-execution-snapshots', title: '执行快照', desc: '节点快照只读查询', icon: markRaw(Document), accentClass: 'accent-purple' },
  { name: 'admin-workflow-app-pool', title: 'App 池管理', desc: '池槽位状态与运维操作', icon: markRaw(Monitor), accentClass: 'accent-cyan' },
  { name: 'admin-audit', title: '审计日志', desc: '操作审计只读查询', icon: markRaw(Histogram), accentClass: 'accent-slate' }
]
</script>

<style scoped>
.admin-overview {
  display: flex;
  flex-direction: column;
  gap: 20px;
  animation: overview-in 0.35s ease-out;
}

@keyframes overview-in {
  from { opacity: 0; transform: translateY(8px); }
  to { opacity: 1; transform: translateY(0); }
}

/* ===== Hero Card ===== */
.hero-card {
  position: relative;
  overflow: hidden;
  border-radius: 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  box-shadow: var(--card-shadow);
}

.hero-bg {
  position: absolute;
  inset: 0;
  background: linear-gradient(135deg, rgba(0,181,120,0.06) 0%, rgba(0,181,120,0.01) 40%, rgba(14,165,233,0.04) 100%);
  pointer-events: none;
}

.hero-body {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 28px 32px;
}

.hero-kicker {
  display: inline-block;
  margin-bottom: 8px;
  padding: 2px 10px;
  border-radius: 4px;
  background: rgba(0,181,120,0.1);
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-transform: uppercase;
}

.hero-card h2 {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 700;
  color: var(--text-color);
  letter-spacing: -0.01em;
}

.hero-card p {
  margin: 0;
  color: var(--text-color-secondary);
  font-size: 14px;
  line-height: 1.6;
}

.hero-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

/* ===== Entry Panel ===== */
.entry-panel {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  box-shadow: var(--card-shadow);
  overflow: hidden;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 22px;
  border-bottom: 1px solid var(--card-border);
  background: var(--panel-bg);
}

.panel-head h3 {
  margin: 0 0 3px;
  font-size: 15px;
  font-weight: 700;
  color: var(--text-color);
}

.panel-head p {
  margin: 0;
  font-size: 13px;
  color: var(--text-color-secondary);
}

.entry-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 1px;
  background: var(--card-border);
}

.entry-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 20px 22px;
  border: 0;
  background: var(--card-bg);
  color: var(--text-color);
  cursor: pointer;
  text-align: left;
  font: inherit;
  transition: background 0.18s ease, box-shadow 0.18s ease;
  position: relative;
}

.entry-card:hover {
  background: var(--panel-bg);
  box-shadow: 0 2px 12px rgba(0,0,0,0.06);
  z-index: 1;
}

.entry-icon {
  width: 46px;
  height: 46px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.entry-icon.accent-blue   { background: rgba(59,130,246,0.1);  color: #3b82f6; }
.entry-icon.accent-green  { background: rgba(0,181,120,0.1);   color: #00B578; }
.entry-icon.accent-teal   { background: rgba(20,184,166,0.1);  color: #14b8a6; }
.entry-icon.accent-orange { background: rgba(245,158,11,0.1);  color: #f59e0b; }
.entry-icon.accent-purple { background: rgba(139,92,246,0.1);  color: #8b5cf6; }
.entry-icon.accent-cyan   { background: rgba(6,182,212,0.1);   color: #06b6d4; }
.entry-icon.accent-slate  { background: rgba(100,116,139,0.1); color: #64748b; }

.entry-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.entry-title {
  font-weight: 650;
  font-size: 14px;
}

.entry-desc {
  font-size: 12.5px;
  color: var(--text-color-secondary);
}

.entry-arrow {
  color: var(--text-color-secondary);
  flex-shrink: 0;
  transition: transform 0.18s ease, color 0.18s ease;
}

.entry-card:hover .entry-arrow {
  transform: translateX(3px);
  color: var(--el-color-primary);
}

/* ===== Responsive ===== */
@media (max-width: 1100px) {
  .entry-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .hero-body {
    flex-direction: column;
    align-items: flex-start;
    padding: 20px 22px;
  }
  .hero-actions {
    width: 100%;
    flex-wrap: wrap;
  }
}
</style>
