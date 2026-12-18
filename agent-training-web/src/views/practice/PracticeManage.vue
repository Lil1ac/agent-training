<template>
  <div class="oj manage" v-loading="loading">
    <header class="oj-top">
      <nav class="oj-nav" aria-label="管理题库">
        <button :class="{ selected: tab === 'mine' }" :aria-pressed="tab === 'mine'" @click="tab = 'mine'">
          <el-icon><Collection /></el-icon>
          题目管理
        </button>
        <button :class="{ selected: tab === 'templates' }" :aria-pressed="tab === 'templates'" @click="tab = 'templates'">
          <el-icon><Files /></el-icon>
          题目模板
        </button>
        <button aria-haspopup="dialog" @click="sourcesOpen = true">
          <el-icon><Coin /></el-icon>
          工具数据源
        </button>
      </nav>
      <PracticeSources v-model="sourcesOpen" />
      <router-link class="oj-link" :to="{ name: 'learning-dashboard' }">
        查看学生题库
        <el-icon><Right /></el-icon>
      </router-link>
    </header>
    <div v-if="failed" role="alert" class="oj-paper oj-pad oj-between">
      无法加载题库。
      <button class="oj-button" @click="load()">重新加载</button>
    </div>
    <template v-else-if="tab === 'mine'">
      <div class="oj-heading">
        <small>共 {{ drafts.length }} 题，已上架 {{ published }} 题</small>
        <div class="oj-actions">
          <button class="oj-button" @click="tab = 'templates'">从模板创建</button>
          <button class="oj-button" @click="aiOpen = true">AI 出题</button>
          <button class="oj-button primary" @click="choose()">
            <el-icon aria-hidden="true"><Plus /></el-icon>自定义题目
          </button>
        </div>
      </div>
      <PracticeJobQueue :jobs="jobs" :failure="jobsFailed" @refresh="refreshJobs()" @open="openDraft" />
      <section class="oj-paper">
        <div class="oj-filters">
          <div class="oj-toggle" role="group" aria-label="上架状态">
            <button v-for="opt in filters" :key="opt" :class="{ active: filter === opt }"
              :aria-pressed="filter === opt" @click="filter = opt">
              {{ opt }}
            </button>
          </div>
          <el-input
            v-model="keyword"
            aria-label="搜索题库"
            :prefix-icon="Search"
            placeholder="搜索题号或题名"
            clearable
          />
        </div>
        <el-empty
          v-if="!filtered.length"
          :description="
            drafts.length ? '暂时没有符合条件的题目' : '从模板创建一道题，或配置自己的输入、输出与判定规则。'
          "
        >
          <button v-if="!drafts.length" class="oj-button primary" @click="tab = 'templates'">浏览题目模板</button>
          <button v-else class="oj-button" @click="keyword = ''; filter = '全部'">清除筛选</button>
        </el-empty>
        <article v-for="d in filtered" :key="d.id" class="manage-row">
          <router-link :to="edit(d.id)" class="oj-question-link">
            <span class="oj-id">{{ d.code || d.publishedCode }}</span>
            <span class="oj-flex">
              <b>{{ d.name }}</b>
              <small>{{ d.difficulty }} · {{ d.total }} 个用例 · {{ when(d.updatedAt) }} 更新</small>
            </span>
          </router-link>
          <span class="row-status" :class="onShelf(d) ? 'full' : 'muted'">
            {{ onShelf(d) ? '已上架' : '草稿' }}
            <small v-if="onShelf(d) && d.publishedCode !== d.code">当前题号 {{ d.publishedCode }}</small>
          </span>
          <div class="oj-actions" role="group" :aria-label="d.name + '的操作'">
            <router-link class="oj-link" :to="edit(d.id)">编辑</router-link>
            <button v-if="d.code" class="oj-link" :disabled="!!publishing" @click="duplicate(d)">复制</button>
            <button v-if="d.code" class="oj-link" @click="verification=d">发布检查</button>
            <button class="oj-link" @click="report = d">提交统计</button>
            <button class="oj-link publish" :disabled="!!publishing || working(d.id)" @click="publish(d, true)">
              {{ working(d.id) ? '试评中' : d.status === 'PUBLISHED' ? '发布新版' : '发布' }}
            </button>
            <button
              v-if="d.status === 'PUBLISHED'"
              class="oj-link off"
              :disabled="!!publishing"
              @click="publish(d, false)"
            >
              下架
            </button>
          </div>
        </article>
      </section>
      <p class="oj-note">
        草稿发布后学生才能看到更新。旧版提交可在「提交统计」中按版本查看。
      </p>
    </template>
    <template v-else>
      <div class="oj-heading">
        <div class="oj-toggle" role="group" aria-label="模板类型">
          <button :class="{ active: !advanced }" :aria-pressed="!advanced" @click="advanced = false">基础题 · {{ templates.length }}</button>
          <button :class="{ active: advanced }" :aria-pressed="advanced" @click="advanced = true">进阶与实践 · {{ extensions.length }}</button>
        </div>
        <div class="oj-actions">
          <button class="oj-button" @click="choose()">自定义题目</button>
          <button class="oj-button" @click="aiOpen = true">AI 出题</button>
          <button v-if="!advanced" class="oj-button primary" :disabled="!templates.length" @click="chooseBatch">
            批量创建草稿
          </button>
        </div>
      </div>
      <el-empty v-if="!loading && !visibleTemplates.length" description="暂无此类模板" :image-size="68" />
      <section v-else class="examples">
        <article v-for="t in visibleTemplates" :key="t.code" class="oj-paper oj-pad">
          <div class="oj-between">
            <span class="oj-id">{{ t.code }} · {{ t.difficulty }}</span>
            <small>{{ t.needsModel ? '需要对话模型' : '无需模型' }}</small>
          </div>
          <h2>{{ t.name }}</h2>
          <p>{{ t.description }}</p>
          <small>{{ t.tags.join(' · ') }}</small>
          <div class="oj-between">
            <small>{{ t.samples }} 个公开样例 · {{ t.total - t.samples }} 个隐藏用例</small>
            <button class="oj-button" @click="choose(t)">创建草稿</button>
          </div>
        </article>
      </section>
    </template>

    <PracticeVerificationDialog v-if="verification" :task="verification" @close="verification=undefined" />
    <PracticeAiDialog v-if="aiOpen" @close="aiOpen = false" @created="reviewGenerated" @uncertain="checkDrafts()" />
    <el-dialog
      v-model="creating"
      :title="batch ? '批量创建草稿' : original ? '复制题目' : choice ? choice.name : '自定义题目'"
      width="min(510px,92vw)"
      append-to-body
      destroy-on-close
      :show-close="!saving"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
    >
      <el-form label-position="top" :disabled="saving">
        <div class="batch" v-if="batch">
          <div>
            <el-button size="small" @click="selectBatch('all')">全选</el-button>
            <el-button size="small" @click="selectBatch('new')">仅未创建</el-button>
            <el-button size="small" @click="selectBatch('local')">仅无需模型</el-button>
            <el-button size="small" text @click="chosen = []">清空</el-button>
          </div>
          <el-checkbox-group v-model="chosen" aria-label="选择题目模板">
            <el-checkbox v-for="item in plan" :key="item.code" :value="item.code">
              <span>{{ item.next }}　{{ item.name }}</span>
              <small>{{ item.needsModel ? '对话模型' : '本地工具' }}</small>
            </el-checkbox>
          </el-checkbox-group>
          <p>已占用的题号会自动加后缀。新草稿独立保存，不会覆盖已有题目或自动发布。</p>
        </div>
        <el-form-item v-else label="题号">
          <el-input v-model="code" maxlength="24" placeholder="例如 B1001" />
        </el-form-item>
        <el-form-item v-if="needsModel" label="起始图与参考图使用的对话模型">
          <el-select v-model="selection" :loading="loadingModels" filterable placeholder="请选择平台模型">
            <el-option
              v-for="(m, index) in models"
              :key="index"
              :value="index"
              :label="m.model + ' · ' + m.providerLabel"
            />
          </el-select>
          <p v-if="!loadingModels && !models.length">没有可选模型，请先配置平台模型，或选择无需模型的题目。</p>
        </el-form-item>
        <SharedPracticeMaterial v-if="choice?.material" v-model="datasetId" :material="choice.material" />
        <p v-if="original">
          将复制“{{ original.name }}”最近保存的题面、两张画布和用例。副本单独保存，不带入原题成绩。
        </p>
        <p v-else-if="!choice && !batch">
          将创建可运行的文本示例。进入编辑页后，点击“批量生成规则”，选择“替换全部”，即可用自己的输入和答案出题。
        </p>
        <p v-else-if="!batch">只创建草稿。参考工作流通过全部用例后才可发布。</p>
      </el-form>
      <template #footer>
        <el-button @click="creating = false" :disabled="saving">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="!canCreate"
          @click="batch ? createBatch() : create()"
        >
          {{
            batch
              ? saving
                ? '已创建 ' + completed + ' / ' + selected.length
                : '创建 ' + selected.length + ' 份草稿'
              : '创建并编辑'
          }}
        </el-button>
      </template>
    </el-dialog>
    <PracticeStatistics v-if="report" :task="report" @close="report = undefined" />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Coin, Collection, Files, Plus, Search, Right } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import practice from '@/api/practiceApi'
import taskApi from '@/api/taskManageApi'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { PracticeDraft, PracticeTemplate } from '@/types/Practice'
import { suggestedCode, when } from './practice'
import { activeJob, type PracticeJob } from './practiceJobs'
import PracticeJobQueue from './PracticeJobQueue.vue'
import PracticeSources from './PracticeSources.vue'
import PracticeAiDialog from './PracticeAiDialog.vue'
import PracticeVerificationDialog from './PracticeVerificationDialog.vue'
import SharedPracticeMaterial from './SharedPracticeMaterial.vue'
import PracticeStatistics from './PracticeStatistics.vue'
import './practice.css'

const router = useRouter()
const drafts = ref<PracticeDraft[]>([])
const templates = ref<PracticeTemplate[]>([])
const extensions = ref<PracticeTemplate[]>([])
const advanced = ref(false)
const datasetId = ref<string>()
const visibleTemplates = computed(() => advanced.value ? extensions.value : templates.value)
const report = ref<PracticeDraft>()
const verification = ref<PracticeDraft>()
const loading = ref(false)
const failed = ref(false)
const tab = ref<'mine' | 'templates'>('mine')
const filters = ['全部', '已上架', '草稿']
const filter = ref('全部')
const keyword = ref('')
const onShelf = (d: PracticeDraft) => d.status === 'PUBLISHED' && !!d.publishedCode
const published = computed(() => drafts.value.filter(onShelf).length)
const filtered = computed(() =>
  drafts.value.filter(
    (d) =>
      (filter.value === '全部' || onShelf(d) === (filter.value === '已上架')) &&
      [d.code, d.name, d.publishedCode].join(' ').toLowerCase().includes(keyword.value.trim().toLowerCase())
  )
)
const edit = (id: string) => ({ name: 'workspace-task-manage', query: { taskId: id, practice: '1' } })
const publishing = ref('')
const sourcesOpen=ref(false)
const aiOpen = ref(false)
const creating = ref(false)
const saving = ref(false)
const code = ref('')
const choice = ref<PracticeTemplate>()
const original = ref<PracticeDraft>()
const models = ref<WorkflowModel[]>([])
const loadingModels = ref(false)
const selection = ref(-1)
const batch = ref(false)
const chosen = ref<string[]>([])
const completed = ref(0)
const plan = computed(() => templates.value.map((t) => ({ ...t, next: suggestedCode(t.code, drafts.value) })))
const selected = computed(() => plan.value.filter((t) => chosen.value.includes(t.code)))
const needsModel = computed(() =>
  batch.value ? selected.value.some((t) => t.needsModel) : choice.value?.needsModel
)
const canCreate = computed(
  () =>
    (batch.value ? selected.value.length > 0 : /^[A-Za-z0-9][A-Za-z0-9_-]{0,23}$/.test(code.value.trim())) &&
    (!original.value || code.value.trim().toUpperCase() !== original.value.code?.toUpperCase()) &&
    (!choice.value?.material || !!datasetId.value) &&
    (!needsModel.value || !!models.value[selection.value])
)

async function load(initial = false) {
  loading.value = true
  failed.value = false
  try {
    const [items, examples, advancedExamples] = await Promise.all([practice.drafts(), practice.templates(), practice.extensions()])
    extensions.value = advancedExamples
    drafts.value = items
    templates.value = examples
    if (initial && !items.length) tab.value = 'templates'
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
const jobs = ref<PracticeJob[]>([])
const jobsFailed = ref(false)
const working = (id: string) => jobs.value.some(job => job.taskId === id && activeJob(job))
let autoOpen = ''
let timer: ReturnType<typeof setTimeout> | undefined
let request: AbortController | undefined
watch(tab, value => { if (value !== 'mine') autoOpen = '' })
onMounted(async () => {
  await load(true)
  await refreshJobs()
  if (jobs.value.some(activeJob) && !drafts.value.length) tab.value = 'mine'
})
onBeforeUnmount(() => {
  clearTimeout(timer)
  request?.abort()
})

async function refreshJobs() {
  clearTimeout(timer)
  request?.abort()
  const current = new AbortController()
  request = current
  try {
    const rows = await practice.jobs(undefined, current.signal)
    if (current.signal.aborted) return
    const finished = rows.some(row => !activeJob(row) && jobs.value.some(old => old.id === row.id && activeJob(old)))
    jobsFailed.value = false
    jobs.value = rows
    const target = rows.find(row => row.id === autoOpen)
    if (target && !activeJob(target)) {
      autoOpen = ''
      if (target.taskId && ['PASSED', 'REVIEW'].includes(target.status) && tab.value === 'mine'
          && !aiOpen.value && !creating.value && !report.value) {
        await openDraft(target.taskId)
        return
      }
    }
    if (finished) drafts.value = await practice.drafts()
  } catch {
    if (!current.signal.aborted) jobsFailed.value = true
  } finally {
    // 查看进度只发 GET。刷新、重新打开或暂时断网均不会再次提交出题请求。
    if (!current.signal.aborted && (jobs.value.some(activeJob) || autoOpen)) {
      timer = setTimeout(() => void refreshJobs(), jobsFailed.value ? 5000 : 1300)
    }
  }
}
async function checkDrafts(created = false) {
  aiOpen.value = false
  tab.value = 'mine'
  keyword.value = ''
  filter.value = '草稿'
  ElMessage.warning(created
    ? '草稿已创建，未能打开编辑页。请在题目管理中打开草稿并试评。'
    : '暂时无法确认是否创建成功。请先核对草稿列表，避免重复生成。')
  await load()
  await refreshJobs()
}

function reviewGenerated(created: PracticeJob[]) {
  aiOpen.value = false
  tab.value = 'mine'
  jobs.value = [...created, ...jobs.value.filter(old => !created.some(row => row.id === old.id))]
  autoOpen = created.length === 1 ? created[0]!.id : ''
  ElMessage.success(autoOpen ? '已提交，试评结束后会打开审核页' : '已提交，完成后可逐题审核')
  void refreshJobs()
}

async function openDraft(id: string) {
  autoOpen = ''
  try {
    if (!(await router.push(edit(id)))) return
  } catch {
    // 草稿已写入。路由加载失败也不能再次请求生成。
  }
  await checkDrafts(true)
}

function duplicate(task: PracticeDraft) {
  choose()
  original.value = task
  code.value = suggestedCode(task.code || 'B1001', drafts.value)
}
function choose(example?: PracticeTemplate) {
  original.value = undefined
  batch.value = false
  datasetId.value = undefined
  choice.value = example
  code.value = suggestedCode(example?.code || 'B1001', drafts.value)
  creating.value = true
  if (example?.needsModel) void loadModels()
}
function selectBatch(mode: 'all' | 'new' | 'local') {
  chosen.value = plan.value
    .filter((t) => mode === 'all' || (mode === 'local' ? !t.needsModel : t.next === t.code))
    .map((t) => t.code)
}
function chooseBatch() {
  original.value = undefined
  batch.value = true
  choice.value = undefined
  completed.value = 0
  selectBatch('new')
  creating.value = true
  if (plan.value.some((t) => t.needsModel)) void loadModels()
}
async function createBatch() {
  if (!canCreate.value || saving.value) return
  saving.value = true
  completed.value = 0
  const model = models.value[selection.value]
  const jobs = selected.value
  try {
    // 每题一次独立创建，失败后停止。先刷新列表核实最后一项，避免超时时重试生成重复草稿。
    for (const item of jobs) {
      await practice.create({
        source: item.code,
        code: item.next,
        ...(item.needsModel && model ? { provider: model.provider, model: model.model } : {})
      })
      completed.value++
    }
    ElMessage.success('已创建 ' + completed.value + ' 份草稿。逐题试评后即可发布。')
  } catch {
    ElMessage.warning(
      '已确认创建 ' +
        completed.value +
        ' 份。请核对 ' +
        jobs[completed.value]?.next +
        ' 是否保存，后续题目尚未创建。'
    )
  } finally {
    creating.value = false
    saving.value = false
    keyword.value = ''
    filter.value = '草稿'
    tab.value = 'mine'
    await load()
  }
}
async function loadModels() {
  if (models.value.length || loadingModels.value) return
  loadingModels.value = true
  try {
    const catalog = await modelCatalogApi.get('llm')
    models.value = catalog.models
    selection.value = Math.max(
      0,
      models.value.findIndex(
        (m) => m.model === catalog.defaultModel?.model && m.provider === catalog.defaultModel?.provider
      )
    )
  } catch {
    models.value = []
  } finally {
    loadingModels.value = false
  }
}
async function create() {
  if (saving.value || !canCreate.value) return
  saving.value = true
  try {
    const model = choice.value?.needsModel ? models.value[selection.value] : undefined
    const id = original.value
      ? await practice.copy(original.value.id, code.value.trim())
      : await practice.create({
          source: choice.value?.code || 'blank',
          code: code.value.trim(),
          provider: model?.provider,
          datasetId: choice.value?.material ? datasetId.value : undefined,
          model: model?.model
        })
    creating.value = false
    ElMessage.success('已创建草稿，发布后对学生可见')
    await router.push(edit(id))
  } catch (e: any) {
    ElMessage.error(e?.message || '未能创建题目')
  } finally {
    saving.value = false
  }
}
async function publish(item: PracticeDraft, online: boolean) {
  if (publishing.value) return
  const title = online ? '发布题目' : '下架题目'
  const message = online
    ? item.code
      ? '学生将看到已保存的题面和起始图。若内容发生变化，成绩和进度将按新版本单独统计。'
      : '这份草稿已关闭题库模式，发布后题目会从学生题库移除。'
    : '学生将无法再进入该题作答。历史记录会保留。'
  try {
    await ElMessageBox.confirm(message, title + ' · ' + item.name, {
      confirmButtonText: title,
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  publishing.value = item.id
  try {
    await (online ? taskApi.publish(item.id) : taskApi.unpublish(item.id))
    ElMessage.success(online ? '发布成功' : '已下架')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || title + '失败')
  } finally {
    publishing.value = ''
  }
}
</script>

<style scoped>
.batch {
  margin-bottom: 16px;
  display: grid;
  gap: 12px;
}
.batch .el-checkbox-group {
  max-height: 37dvh;
  overflow: auto;
  overscroll-behavior: contain;
}
.batch .el-checkbox {
  display: flex;
  margin: 0;
  height: auto;
  min-height: 34px;
  white-space: normal;
}
.batch :deep(.el-checkbox__label) {
  display: flex;
  flex: 1;
  align-items: center;
  gap: 8px;
  justify-content: space-between;
}
.batch small {
  color: var(--student-muted);
  white-space: nowrap;
}
.batch p {
  margin: 0;
  line-height: 1.6;
}
.manage {
  padding-bottom: 24px;
  container-type: inline-size;
}
.manage .oj-filters .el-input { width: min(280px, 100%); }
.manage .oj-toggle { width: auto; font-size: 14px; }
.manage .oj-nav button { min-height: 42px; }
.manage .oj-heading .oj-actions { width: auto; }
.manage-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 104px 350px;
  align-items: center;
  padding: 12px 18px;
  gap: 18px;
  border-top: 1px solid var(--portal-line);
}
.manage-row .oj-actions {
  gap: 4px 14px;
  justify-content: flex-end;
  flex-wrap: wrap;
  border-left: 1px solid var(--student-border);
}
.row-status { font-size: 13px; text-align: center; overflow-wrap: anywhere; }
.row-status small { display: block; }
.manage-row .oj-actions .oj-link {
  min-height: 32px;
  font-size: 13px;
  font-weight: 500;
}
.manage-row .oj-actions .oj-link:not(.publish, .off) { color: var(--portal-secondary); }
.manage-row .oj-actions .publish { font-weight: 600; }
.manage .oj-actions {
  flex-wrap: wrap;
}
.manage-row .oj-actions .oj-link.off {
  color: var(--student-muted);
}
@media (hover: hover) {
  .manage-row:hover { background: var(--practice-paper); }
  .manage-row .oj-actions .oj-link.off:hover { color: var(--status-fail-color); }
}
.manage-row .oj-id {
  max-width: 32%;
}
.manage > p {
  margin-top: 14px;
}
.examples {
  display: grid;
  gap: 16px;
  grid-template-columns: repeat(auto-fit, minmax(min(370px, 100%), 1fr));
}
.examples article {
  display: grid;
  gap: 10px;
  grid-template-rows: auto auto 1fr auto auto;
}
.examples p {
  color: var(--portal-secondary);
}
.examples article > div:last-child {
  border-top: 1px solid var(--portal-line);
  padding-top: 14px;
}
@container (max-width: 800px) {
  .manage-row {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 6px;
    padding: 12px 14px 8px;
  }
  .row-status { max-width: 92px; text-align: right; }
  .manage-row .oj-actions {
    grid-column: 1/-1;
    justify-content: start;
    border: 0;
  }
}
@container (max-width: 560px) {
  .manage .oj-top { gap: 6px; margin-bottom: 12px; }
  .manage .oj-top > .oj-link { margin-left: auto; padding-bottom: 8px; font-size: 13px; }
  .manage .oj-heading .oj-button { padding-inline: 9px; font-size: 13px; }
  .manage .oj-filters { padding: 12px 14px; }
  .manage .oj-filters .el-input { width: 100%; }
  .manage-row .oj-actions {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 0 8px;
  }
  .manage-row .oj-actions .oj-link { justify-content: center; min-height: 36px; }
}
@container (max-width: 340px) {
  .manage .oj-heading .oj-actions { gap: 6px; }
  .manage .oj-heading .oj-button { padding-inline: 6px; }
  .manage .oj-heading .el-icon { display: none; }
}
</style>
