<template>
  <section class="oj oj-bench" v-if="paper">
    <div class="oj-between">
      <div class="oj-toggle" role="group" aria-label="公开样例">
        <b>公开样例</b>
        <button
          v-for="s in paper.samples"
          :key="s.index"
          :class="{ active: selected?.index === s.index }"
          :aria-pressed="selected?.index === s.index"
          :disabled="working || disabled"
          @click="choose(s)"
        >
          {{ s.name }}
        </button>
      </div>
      <button class="oj-link" :disabled="disabled || working" @click="preview">
        {{ testing ? '试评中…' : '运行全部' }}
      </button>
    </div>
    <div v-if="selected" class="oj-between oj-input-preview">
      <span :title="Object.values(selected.inputs).join(' / ')">
        {{ Object.values(selected.inputs).join(' / ') }}
      </span>
      <button type="button" class="oj-link" :disabled="working || disabled" @click="choose(selected)">
        填入试运行
      </button>
    </div>
    <small v-if="selected" class="oj-expect">预期　{{ selected.expected }}　{{ sampleRule(selected) }}</small>
    <el-drawer v-model="previewOpen" append-to-body title="公开样例试评" size="min(540px,100vw)">
      <div class="oj oj-gap">
        <h2>{{ results.filter((r) => r.status === 'PASSED').length }} / {{ paper.samples.length }} 通过</h2>
        <small>结果对应点击“运行全部”时的画布。公开试评不计入成绩。</small>
        <article class="oj-stack" v-for="item in results" :key="item.index">
          <div class="oj-between">
            <b>{{ item.sample?.name }}</b>
            <span class="oj-status" :class="'is-' + item.status">{{ verdict[item.status] }}</span>
          </div>
          <OutcomeDetail
            :item="item"
            :graph="testedGraph"
            :can-focus="!working && !disabled"
            @focus="locate"
          >
            <button v-if="item.sample" :disabled="working || disabled" class="oj-link" @click="debug(item.sample)">
              在画布上调试
            </button>
          </OutcomeDetail>
        </article>
        <el-alert v-if="testing" :closable="false" :title="'正在评测第 ' + (results.length + 1) + ' 条样例'" />
        <el-alert v-if="previewError" type="warning" :closable="false" :title="previewError" />
        <button v-if="testing" class="oj-button" @click="stopAfterCurrent = true">
          {{ stopAfterCurrent ? '等待当前样例结束' : '当前样例结束后停止' }}
        </button>
        <button v-else class="oj-button primary" :disabled="working || disabled" @click="submit">提交评测</button>
      </div>
    </el-drawer>
    <el-dialog v-model="notesOpen" title="实验笔记" width="min(520px,94vw)" append-to-body>
      <el-input
        v-model="note"
        aria-label="实验笔记"
        type="textarea"
        :rows="9"
        maxlength="8000"
        show-word-limit
        placeholder="记录本次修改、预期结果和实际差异"
      />
      <template #footer>
        <el-button :disabled="!note" @click="download">导出笔记</el-button>
        <el-button type="primary" @click="notesOpen = false">完成</el-button>
      </template>
    </el-dialog>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, onScopeDispose } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { Task } from '@/types/Task'
import type { PracticeOutcome, PracticeSample, StartFrom } from '@/types/Practice'
import { generateDiff } from '@/utils/workflowSerializer'
import api from '@/api/practiceApi'
import { sampleRule, verdict, reportRoute } from './practice'
import OutcomeDetail from './OutcomeDetail.vue'
import './practice.css'

const props = defineProps<{
  task: Task
  source: StartFrom
  disabled: boolean
  sampleIndex: number
  runFull: () => Promise<{ runId: string; graph: Record<string, unknown> } | undefined>
}>()
const emit = defineEmits<{ fill: [s: PracticeSample]; busy: [v: boolean]; focus: [id: string] }>()
const note = defineModel<string>('note', { required: true })
const router = useRouter()
const paper = computed(() => props.task.practice)
const previewOpen = ref(false),
  notesOpen = ref(false),
  testing = ref(false),
  submitting = ref(false),
  stopAfterCurrent = ref(false)
const working = computed(() => testing.value || submitting.value)
const selected = computed(
  () => paper.value?.samples.find((x) => x.index === props.sampleIndex) || paper.value?.samples[0]
)
const testedGraph = ref<{ nodes?: any[]; edges?: any[] }>()
const results = ref<PracticeOutcome[]>([]),
  previewError = ref('')
const lifespan = new AbortController()
onScopeDispose(() => lifespan.abort())
function choose(s: PracticeSample) {
  if (!props.disabled && !working.value) emit('fill', s)
}
function locate(id:string) {
  previewOpen.value=false
  emit('focus',id)
}
function debug(s: PracticeSample) {
  previewOpen.value = false
  choose(s)
}
function download() {
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob([note.value], { type: 'text/plain;charset=utf-8' }))
  link.download = (paper.value?.settings.code || 'OJ') + '-实验笔记.txt'
  link.click()
  URL.revokeObjectURL(link.href)
}
async function preview() {
  if (props.disabled || working.value || !paper.value || !props.task.publishedVersionId) return
  const answer = {
    graph: { graph: generateDiff() },
    versionId: props.task.publishedVersionId,
    source: props.source
  }
  testedGraph.value = JSON.parse(JSON.stringify(answer.graph.graph))
  results.value = []
  previewError.value = ''
  previewOpen.value = true
  stopAfterCurrent.value = false
  testing.value = true
  emit('busy', true)
  try {
    // 用一份冻结图顺序试评，停止时不再发下一条请求，也不会把断开连接当成执行停止。
    for (const s of paper.value.samples) {
      if (lifespan.signal.aborted || stopAfterCurrent.value) break
      results.value.push(await api.sample(props.task.id, s.index, answer, lifespan.signal))
    }
  } catch (e) {
    if (!lifespan.signal.aborted) previewError.value = e instanceof Error ? e.message : '公开样例暂时无法试评'
  } finally {
    testing.value = false
    emit('busy', false)
  }
}
async function submit() {
  if (props.disabled || working.value || !paper.value || !props.task.publishedVersionId) return
  try {
    await ElMessageBox.confirm(
      '将用第一个公开样例完整运行当前图，成功后提交 ' +
        paper.value.totalCases +
        ' 个用例评测。运行和评测可能消耗模型额度。',
      '提交评测',
      { confirmButtonText: '确认提交', cancelButtonText: '再检查一下' }
    )
  } catch {
    return
  }
  if (working.value || props.disabled || lifespan.signal.aborted) return
  previewOpen.value = false
  submitting.value = true
  emit('busy', true)
  try {
    const run = await props.runFull()
    if (lifespan.signal.aborted) return
    if (!run) {
      ElMessage.warning('完整运行未成功，未提交。请查看试运行结果。')
      return
    }
    const id = await api.submit(props.task.id, {
      ...run,
      versionId: props.task.publishedVersionId,
      source: props.source
    })
    if (!lifespan.signal.aborted) await router.push(reportRoute(id))
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '提交结果尚未确认，请先查看提交记录')
  } finally {
    submitting.value = false
    emit('busy', false)
  }
}
defineExpose({
  submit,
  choose,
  notes: () => {
    notesOpen.value = true
  }
})
</script>
<style scoped>
.oj-bench {
  flex: none;
  border-top: 1px solid var(--student-border);
  padding: 10px 18px;
  font-size: 13px;
  background: var(--student-surface);
  max-height: 165px;
  overflow: auto;
  overscroll-behavior: contain;
}
.oj-bench .oj-toggle {
  width: auto;
}
.oj-bench .oj-toggle b {
  margin-right: 9px;
}
.oj-bench .oj-toggle button {
  padding: 4px 9px;
  min-height: 30px;
  max-width: 100%;
  overflow-wrap: anywhere;
}
.oj-input-preview {
  margin: 6px 0;
}
.oj-input-preview span,
.oj-expect {
  display: block;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.oj-input-preview span {
  background: var(--practice-paper);
  border-radius: 6px;
  padding: 7px 10px;
}
.oj-gap article {
  border-top: 1px solid var(--student-border);
  padding: 12px 0;
}
</style>
