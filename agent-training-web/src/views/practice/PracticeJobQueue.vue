<template>
  <section v-if="jobs.length || failure" class="oj-paper queue" aria-label="后台出题与试评">
    <header>
      <h2>后台出题与试评</h2>
      <span v-if="active.length">{{ active.length }} 道待完成，关闭页面后仍会继续</span>
      <span v-else>最近 {{ jobs.length }} 条记录</span>
      <button v-if="jobs.length > 3" class="oj-link" @click="all = !all">{{ all ? '收起' : '查看全部' }}</button>
      <button v-if="failure" class="oj-link" @click="$emit('refresh')">重新加载</button>
    </header>
    <p v-if="failure" role="alert">暂时无法确认后台进度，请勿重复提交。</p>
    <div v-for="job in shown" :key="job.id" class="queue-item">
      <div>
        <b><span v-if="job.count > 1">第 {{ job.ordinal }} / {{ job.count }} 题　</span>{{ job.title || 'AI 出题' }}</b>
        <small v-if="!activeJob(job) && job.status !== 'PASSED' && job.message && !job.stale">{{ job.message }}</small>
        <small v-else>{{ when(job.updatedAt) }}</small>
      </div>
      <div class="progress">
        <span :class="{ warning: ['ERROR','UNKNOWN','REVIEW'].includes(job.status) }">{{ jobLabel(job) }}</span>
        <small v-if="job.total">{{ activeJob(job) ? '已试评 ' + job.completed : '通过 ' + job.passed }} / {{ job.total }}</small>
      </div>
      <div class="oj-actions">
        <button v-if="activeJob(job)" class="oj-link" :disabled="!!busy || job.stopping" @click="control(job, 'stop')">停止</button>
        <button v-if="resumable(job)" class="oj-link" :disabled="!!busy" @click="control(job, 'resume')">继续</button>
        <button v-if="job.taskId && !activeJob(job) && job.title" class="oj-link" @click="$emit('open', job.taskId)">
          {{ job.stale ? '查看草稿' : '审核题目' }}
        </button>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import practice from '@/api/practiceApi'
import { activeJob, jobLabel, resumable, type PracticeJob } from './practiceJobs'
import { when } from './practice'

const props = defineProps<{ jobs: PracticeJob[]; failure: boolean }>()
const emit = defineEmits<{ refresh: []; open: [id: string] }>()
const active = computed(() => props.jobs.filter(activeJob))
const all = ref(false)
const busy = ref('')
const shown = computed(() => all.value ? props.jobs : [...active.value, ...props.jobs.filter(j => !activeJob(j))]
  .slice(0, Math.max(3, active.value.length)))

async function control(job: PracticeJob, action: 'stop' | 'resume') {
  if (busy.value) return
  busy.value = job.id
  try {
    if (action === 'resume' && job.status !== 'CANCELLED') {
      await ElMessageBox.confirm('将从上次未完成的步骤继续，可能再次消耗模型额度。已完成的用例不会重跑。', '继续后台任务',
        { confirmButtonText: '继续', cancelButtonText: '取消' })
    }
    await practice.controlJob(job.id, action)
    emit('refresh')
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error('未能更新后台任务，请刷新核对。')
  } finally {
    busy.value = ''
  }
}
</script>

<style scoped>
.queue { padding: 0 20px; margin-bottom: 16px; }
.queue header, .queue-item { display: flex; align-items: center; gap: 14px; padding: 14px 0; }
.queue h2 { font-size: 16px; margin: 0; }
.queue header span, .queue small { color: var(--student-muted); font-size: 13px; }
.queue header button { margin-left: auto; }
.queue-item { border-top: 1px solid var(--practice-rule); font-size: 14px; }
.queue-item > div:first-child { flex: 1; min-width: 0; overflow-wrap: anywhere; }
.queue-item small { display: block; margin-top: 5px; }
.progress { min-width: 130px; font-weight: 500; color: var(--practice-deep); }
.queue .oj-actions { min-width: 100px; justify-content: flex-end; }
.warning, .queue [role=alert] { color: var(--practice-warm); }
@media(max-width: 660px) {
  .queue header, .queue-item { flex-wrap: wrap; gap: 8px; }
  .queue-item > div:first-child { flex: 1 0 100%; }
  .queue .oj-actions { margin-left: auto; }
}
</style>
