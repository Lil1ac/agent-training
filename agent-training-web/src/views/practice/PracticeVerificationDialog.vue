<template>
  <el-dialog :model-value="true" title="发布检查" width="min(620px,92vw)" append-to-body @closed="$emit('close')">
    <section class="oj oj-stack check">
      <h2>{{ task.code }}　{{ task.name }}</h2>
      <el-alert v-if="error" type="warning" :closable="false" :title="error" />
      <p v-else-if="!report">正在核对参考图和用例…</p>
      <template v-else>
        <div class="oj-toggle" role="group" aria-label="检查版本">
          <button :class="{ active: !published }" :aria-pressed="!published" @click="published = false">
            当前草稿 · {{ proofSummary(report.draft) }}
          </button>
          <button
            v-if="report.published.length && !report.sameChecks"
            :class="{ active: published }"
            :aria-pressed="published"
            @click="published = true"
          >
            已发布版 · {{ proofSummary(report.published) }}
          </button>
        </div>
        <p v-if="report.sameChecks" class="oj-note">草稿和已发布版共用这组验证记录。</p>
        <p v-else-if="published" class="oj-note">这里显示与已发布版匹配的最近一次试评，不影响学生成绩。</p>
        <p v-else-if="rows.length && rows.every((item) => item.status === 'UNTESTED')" class="oj-note">
          当前配置还没有匹配的试评记录。到编辑页试评全部用例，通过后才能发布。
        </p>
        <p v-else-if="pass(rows) !== rows.length" class="oj-note">
          参考图和规则须通过全部用例才能发布。修改提示词、用例或资源后，受影响的记录会失效。
        </p>
        <p v-else class="oj-note">当前草稿的参考图已通过全部用例，可在题目管理页发布。</p>
        <ol class="list">
          <li v-for="item in rows" :key="item.index" class="oj-between">
            <div>
              <b>{{ item.index + 1 }}. {{ item.name }}</b>
              <small>
                {{ item.sample ? '公开' : '隐藏' }}{{ item.checkedAt ? ' · ' + when(item.checkedAt) : '' }}
              </small>
            </div>
            <span
              class="oj-status"
              :class="{ 'is-PASSED': item.status === 'PASSED', 'is-FAILED': item.status === 'NOT_PASSED' }"
            >
              {{ labels[item.status] }}
            </span>
          </li>
        </ol>
        <p class="oj-note">查看记录不调用模型。“待确认”表示服务尚未收到结果，请先核对任务进度。</p>
      </template>
    </section>
    <template #footer>
      <el-button :loading="loading" @click="refresh">刷新记录</el-button>
      <router-link
        class="review"
        :to="{ name: 'workspace-task-manage', query: { taskId: task.id, practice: '1' } }"
      >
        打开编辑页
      </router-link>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import practice from '@/api/practiceApi'
import type { PracticeCaseProof, PracticeVerification, PracticeDraft } from '@/types/Practice'
import { when } from './practice'
import { proofSummary } from './practiceReview'
const props = defineProps<{ task: PracticeDraft }>()
defineEmits<{ close: [] }>()
const labels = { PASSED: '通过', NOT_PASSED: '未通过', UNKNOWN: '待确认', UNTESTED: '暂无记录' }
const published = ref(false),
  loading = ref(false),
  error = ref('')
const report = ref<PracticeVerification>()
const rows = computed(() => (published.value ? report.value?.published : report.value?.draft) || [])
const pass = (list: PracticeCaseProof[]) => list.filter((entry) => entry.status === 'PASSED').length
const controller = new AbortController()
async function refresh() {
  loading.value = true
  error.value = ''
  try {
    const result = await practice.verification(props.task.id, controller.signal)
    if (result.sameChecks || !result.published.length) published.value = false
    report.value = result
  } catch (e) {
    if (!controller.signal.aborted) error.value = e instanceof Error ? e.message : '获取验证记录失败'
  } finally {
    loading.value = false
  }
}
onMounted(refresh)
onBeforeUnmount(() => controller.abort())
</script>
<style scoped>
.check {
  gap: 12px;
}
.check h2 {
  font-size: 18px;
  line-height: 1.45;
}
.list {
  margin: 0;
  padding: 0;
  max-height: 48vh;
  overflow: auto;
  overscroll-behavior: contain;
}
li {
  padding: 10px 0;
  border-bottom: 1px solid var(--portal-line);
}
b {
  font-weight: 500;
  overflow-wrap: anywhere;
}
small {
  display: block;
  margin-top: 5px;
  color: var(--student-muted);
}
.review {
  color: var(--el-color-primary);
  margin-left: 18px;
  text-decoration: none;
}
</style>
