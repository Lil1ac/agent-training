<template>
  <section class="empty-library">
    <div class="welcome">
      <h3>还没有个人知识库</h3>
      <p>建库后可以上传课件和笔记，在工作流中检索。<br />个人资料不会与其他学员共享。</p>
      <el-button type="primary" :icon="Plus" @click="$emit('create')">新建知识库</el-button>
    </div>
  </section>
</template>

<script setup lang="ts">
import { Plus } from '@element-plus/icons-vue'
defineEmits<{ create: [] }>()
</script>

<style scoped>
.empty-library {
  padding: 32px 18px;
  background: var(--student-surface);
  border-radius: var(--portal-radius);
  border: 1px solid var(--student-border);
  text-align: center;
}
h3 { margin: 0; font-size: 17px; line-height: 1.4; }
p { margin: 8px 0 18px; color: var(--student-muted); font-size: 14px; line-height: 1.75; }
.el-button { height: 38px; padding-inline: 14px 16px; }
</style>
