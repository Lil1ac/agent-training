<template>
  <section class="empty-library">
    <div class="welcome">
      <h3>创建你的第一个知识库</h3>
      <p>上传课件和笔记，在工作流中检索相关内容。<br />个人资料不会与其他学员共享。</p>
      <el-button type="primary" :icon="Plus" @click="$emit('create')">新建知识库</el-button>
    </div>
    <div class="books" aria-hidden="true">
      <svg viewBox="0 0 390 210" fill="none" focusable="false">
        <ellipse cx="196" cy="185" rx="153" ry="10" fill="var(--student-accent)" opacity=".12" />
        <path d="M42 168Q24 39 191 29T352 157" stroke="var(--student-accent)" stroke-width="1.5" stroke-dasharray="4 6" opacity=".32" />
        <path d="M80 168Q34 148 26 100Q78 104 80 168M296 178Q365 146 363 98Q310 106 296 178" fill="var(--art-teal)" opacity=".75" />
        <path d="M26 100Q62 127 80 168M363 98Q324 129 296 178" stroke="var(--brand-on-solid)" stroke-width="2" opacity=".72" />
        <path d="M48 46Q49 60 63 61Q49 62 48 76Q47 62 33 61Q47 60 48 46" fill="var(--art-violet)" />
        <path d="M318 22Q319 41 338 42Q319 43 318 62Q317 43 298 42Q317 41 318 22" fill="var(--art-teal)" />
        <circle cx="84" cy="27" r="5" fill="var(--art-sky)" />
        <circle cx="339" cy="81" r="6" fill="var(--book-gold)" />
      </svg>
      <LibraryCover pattern="shared" class="left" />
      <LibraryCover pattern="arch" class="right" />
      <LibraryCover class="center" />
    </div>
  </section>
</template>

<script setup lang="ts">
import { Plus } from '@element-plus/icons-vue'
import LibraryCover from './LibraryCover.vue'
defineEmits<{ create: [] }>()
</script>

<style scoped>
.empty-library {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 32px clamp(32px, 6%, 80px); border-radius: var(--portal-radius);
  background: linear-gradient(112deg, var(--student-surface) 30%, var(--student-accent-soft));
  border: 1px solid var(--student-border); box-shadow: var(--portal-shadow);
}
h3 { margin: 0; font-size: var(--portal-title-size); line-height: 1.4; }
p { margin: 12px 0 23px; color: var(--student-muted); font-size: 15px; line-height: 1.8; }
.el-button { height: 40px; padding-inline: 16px 18px; }
.books { position: relative; width: min(46%, 400px); flex: none; aspect-ratio: 390 / 210; }
svg { width: 100%; display: block; }
.books .library-cover { position: absolute; width: 25%; bottom: 17%; }
.left { left: 19%; transform: rotate(-16deg); }
.right { right: 19%; transform: rotate(16deg); }
.books .center { width: 31%; bottom: 11%; left: 34.5%; transform: rotate(-2deg); box-shadow: var(--portal-float-shadow); }
@container library (max-width: 620px) {
  .empty-library { flex-direction: column-reverse; padding: 15px 12px 24px; text-align: center; }
  .books { width: min(74%, 230px); }
  h3 { font-size: 20px; }
  p { margin: 8px 0 17px; font-size: 14px; }
}
</style>
