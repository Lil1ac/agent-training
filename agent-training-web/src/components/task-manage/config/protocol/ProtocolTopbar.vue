<!--
  协议编辑页顶部栏：说明文案、待修复提示、版本号、工具下拉、导入/导出/新增步骤按钮。
-->
<template>
  <div class="topbar">
    <div class="topbar-left">
      <div class="topbar-left__row">
        <el-text type="info">协议负责控制学生每一步的权限与校验规则。</el-text>
        <el-tag v-if="issues.length > 0" size="small" type="warning" effect="plain">
          {{ issues.length }} 项待修复
        </el-tag>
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
    <div class="topbar-right">
      <el-input :model-value="version" size="small" placeholder="版本号，如 1.0.0" style="width: 180px" @update:model-value="$emit('update:version', $event)" />
      <el-dropdown trigger="click" @command="$emit('toolCommand', $event)">
        <el-button size="small">工具</el-button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="blank">清空协议</el-dropdown-item>
            <el-dropdown-item command="dedupe">修复重复 StepId</el-dropdown-item>
            <el-dropdown-item command="reindex">按 Index 重排</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
      <el-button size="small" @click="$emit('openJson', 'import')">导入</el-button>
      <el-button size="small" @click="$emit('openJson', 'export')">导出</el-button>
      <el-button type="primary" size="small" @click="$emit('addStep')">新增步骤</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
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
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.topbar-left {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.topbar-left__row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.issues-alert {
  margin-top: 8px;
}
.issues-list {
  display: grid;
  gap: 6px;
  padding-top: 6px;
}
.issues-item {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  line-height: 1.45;
}
.issues-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  margin-top: 6px;
  background: var(--el-color-warning);
  flex-shrink: 0;
}
.issues-text {
  color: var(--el-text-color-regular);
  font-size: 12px;
}
.topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}
</style>
