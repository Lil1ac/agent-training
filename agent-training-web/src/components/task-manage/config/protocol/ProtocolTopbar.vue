<template>
  <div class="topbar">
    <div class="topbar-inner">
      <div class="topbar-left">
        <el-tooltip content="协议负责控制学生每一步的权限与校验规则，定义每步可执行的操作和验证条件。" placement="bottom">
          <span class="topbar-icon">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg>
          </span>
        </el-tooltip>
        <span class="topbar-title">步骤协议</span>
        <el-tag v-if="issues.length > 0" size="small" type="warning" effect="plain">{{ issues.length }} 项</el-tag>
        <span v-else class="topbar-status-ok"><span class="topbar-status-dot" />无异常</span>
      </div>
      <div class="topbar-right">
        <el-input :model-value="version" size="small" aria-label="协议版本" placeholder="1.0.0" class="topbar-version" @update:model-value="$emit('update:version', $event)" />
        <el-dropdown trigger="click" @command="$emit('toolCommand', $event)">
          <el-button size="small" class="topbar-action-btn">工具</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="blank">清空协议</el-dropdown-item>
              <el-dropdown-item command="dedupe">修复重复 StepId</el-dropdown-item>
              <el-dropdown-item command="reindex">按 Index 重排</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button size="small" class="topbar-action-btn" @click="$emit('openJson', 'import')">导入</el-button>
        <el-button size="small" class="topbar-action-btn" @click="$emit('openJson', 'export')">导出</el-button>
        <el-button type="primary" size="small" class="topbar-add-btn" @click="$emit('addStep')">
          <el-icon><Plus /></el-icon>
          新增步骤
        </el-button>
      </div>
    </div>
    <el-alert
      v-if="issues.length > 0"
      type="warning"
      :closable="false"
      show-icon
      class="issues-alert"
      title="协议存在配置问题，可能导致学生端校验/步骤推进异常"
    >
      <div class="issues-list">
        <div v-for="(it, i) in issues" :key="i" class="issues-item">
          <span class="issues-dot" />
          <span class="issues-text">{{ it }}</span>
        </div>
      </div>
    </el-alert>
  </div>
</template>

<script setup lang="ts">
import { Plus } from '@element-plus/icons-vue'

defineProps<{
  version: string
  issues: string[]
}>()

defineEmits<{
  (e: 'update:version', v: string): void
  (e: 'toolCommand', cmd: string): void
  (e: 'openJson', mode: 'import' | 'export'): void
  (e: 'addStep'): void
}>()
</script>

<style scoped>
.topbar {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.topbar-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  flex-wrap: wrap;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  flex: 1;
}

.topbar-icon {
  display: flex;
  align-items: center;
  color: var(--student-accent);
  flex-shrink: 0;
  cursor: help;
}

.topbar-title {
  font-size: 15px;
  font-weight: 650;
  color: var(--text-color);
}

.topbar-status-ok {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.topbar-status-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--el-color-success);
  flex-shrink: 0;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
}

.topbar-version {
  width: 90px;
}

.topbar-action-btn {
  font-size: 12px;
  font-weight: 500;
  border-radius: 6px;
}

.topbar-add-btn {
  font-size: 12px;
  font-weight: 600;
  border-radius: 6px;
  padding: 5px 12px;
}

.topbar-add-btn .el-icon {
  margin-right: 3px;
  font-size: 14px;
}

.issues-alert {
  border-radius: 8px;
  border-left: 4px solid var(--el-color-warning);
}

.issues-list {
  display: grid;
  gap: 4px;
  padding-top: 4px;
}

.issues-item {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  line-height: 1.4;
}

.issues-dot {
  width: 5px;
  height: 5px;
  border-radius: 999px;
  margin-top: 5px;
  background: var(--el-color-warning);
  flex-shrink: 0;
}

.issues-text {
  color: var(--el-text-color-regular);
  font-size: 12px;
}
.topbar-right :deep(.el-button) { min-height: 30px; margin: 0; }
</style>
