<template>
  <div class="oj-history">
    <router-link v-for="row in items" :key="row.runId" :to="reportRoute(row.runId)" class="oj-run">
      <span class="oj-id">{{ row.code }}</span>
      <span class="oj-flex">
        <b>{{ row.title }}</b>
        <small>
          {{ when(row.submittedAt) }} · {{ row.source === 'blank' ? '自主搭建' : '初始画布' }}
          <template v-if="versions && versions.get(row.taskId) !== row.versionId">· 历史版本</template>
        </small>
      </span>
      <span :class="'oj-status is-' + row.status">{{ verdict[row.status] }}</span>
      <span>{{ row.score == null ? '—' : row.passed + ' / ' + row.total }}</span>
      <strong>{{ row.score == null ? '—' : row.score + ' 分' }}</strong>
      <el-icon><ArrowRight /></el-icon>
    </router-link>
    <el-empty v-if="!items.length" :image-size="68" description="还没有提交记录" />
  </div>
</template>
<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'
import type { PracticeAttempt } from '@/types/Practice'
import { reportRoute, verdict, when } from './practice'
defineProps<{ items: PracticeAttempt[]; versions?: Map<string, string | null | undefined> }>()
</script>
