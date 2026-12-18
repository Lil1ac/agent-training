<template>
  <section class="exam-page exam-directory-page" :aria-busy="loading">
    <header v-if="teacher" class="exam-masthead">
      <span v-if="!loading && !failed" class="exam-muted" role="status">已发布 {{ total }} 场测试</span>
      <div class="exam-actions">
        <router-link class="exam-secondary-link" :to="{ name: 'learning-exams' }">查看公开目录</router-link>
        <el-button type="primary" :icon="Plus" @click="openForm">发布测试</el-button>
      </div>
    </header>

    <el-alert v-if="failed" title="测试列表加载失败" type="error" show-icon :closable="false">
      <el-button link @click="load">重新加载</el-button>
    </el-alert>
    <section v-else class="exam-panel exam-directory" :aria-label="teacher ? '已发布测试' : '可参加的测试'">

      <el-skeleton v-if="loading" :rows="4" animated class="exam-skeleton" />
      <template v-else-if="tests.length">
        <div class="exam-catalog-row exam-catalog-head" aria-hidden="true">
          <span>测试名称<template v-if="!teacher">（共 {{ total }} 场）</template></span>
          <span>题量</span>
          <span>满分</span>
          <span>操作</span>
        </div>
        <ul class="exam-directory__list">
          <li v-for="test in tests" :key="test.id">
            <router-link class="exam-catalog-row" :to="testLocation(test.id)">
              <span class="exam-catalog-row__title">
                <el-icon aria-hidden="true"><Document /></el-icon>
                {{ test.title }}
              </span>
              <span class="exam-catalog-row__stat">{{ test.questionCount }} 道题</span>
              <span class="exam-catalog-row__stat"><span class="exam-stat-label">满分 </span>{{ test.maxPoints }} 分</span>
              <span class="exam-row-link">
                {{ teacher ? '管理测试' : '查看测试' }}
                <el-icon aria-hidden="true"><ArrowRight /></el-icon>
              </span>
            </router-link>
          </li>
        </ul>
      </template>
      <div v-else class="exam-empty">
        <span class="exam-paper-icon" aria-hidden="true"><el-icon><Document /></el-icon></span>
        <strong>{{ teacher ? '还没有发布测试' : '暂无可参加的测试' }}</strong>
        <el-button v-if="teacher" type="primary" plain :icon="Plus" @click="openForm">发布第一场测试</el-button>
      </div>
      <footer v-if="!loading && total > 24" class="exam-pagination">
        <el-pagination v-model:current-page="page" :page-size="24" :total="total" :pager-count="5"
          layout="prev, pager, next" @current-change="load" />
      </footer>
    </section>

    <el-dialog v-if="teacher" v-model="showForm" title="发布公开测试" width="min(760px, calc(100vw - 24px))"
      class="exam-dialog" align-center destroy-on-close :close-on-click-modal="false"
      :close-on-press-escape="!saving" :show-close="!saving" @open="focusName">
      <el-form class="publish-form" label-position="top" @submit.prevent="publish">
        <el-form-item label="测试名称" for="exam-publish-title" required>
          <el-input id="exam-publish-title" ref="nameInput" v-model="title" maxlength="160"
            :disabled="saving" placeholder="例如：工作流基础测试" />
        </el-form-item>

        <div class="publish-picker">
          <section class="publish-pane" aria-labelledby="exam-available-heading">
            <header class="publish-pane__head">
              <h3 id="exam-available-heading">可选试题</h3>
              <router-link class="exam-secondary-link" :to="{ name: 'workspace-task-manage' }">去任务配置</router-link>
            </header>
            <p v-if="choices.length" class="exam-muted publish-hint">仅列出已启用通用判题的已发布任务。</p>
            <el-input v-if="choices.length" v-model="choiceQuery" :prefix-icon="Search" clearable
              aria-label="搜索试题" placeholder="搜索试题名称" />
            <el-skeleton v-if="choicesLoading" :rows="3" animated />
            <div v-else-if="choicesError" class="publish-empty" role="status">
              <span>暂时无法加载试题。</span>
              <el-button link type="primary" @click="loadChoices">重新加载</el-button>
            </div>
            <div v-else-if="!choices.length" class="publish-empty">
              <span>暂无可选试题</span>
              <small>在任务配置启用通用判题并发布后，回来重新加载。</small>
              <el-button link type="primary" @click="loadChoices">重新加载试题</el-button>
            </div>
            <p v-else-if="!visibleChoices.length" class="publish-empty" role="status">没有匹配的试题。</p>
            <ul v-else class="publish-items publish-options">
              <li v-for="choice in visibleChoices" :key="choice.id">
                <label class="publish-option" :class="{ 'publish-option--selected': selected.has(choice.id) }">
                  <input type="checkbox" :checked="selected.has(choice.id)"
                    :disabled="saving || (selected.size >= maxQuestions && !selected.has(choice.id))"
                    @change="toggleQuestion(choice)" />
                  <span>{{ choice.name }}</span>
                </label>
              </li>
            </ul>
          </section>

          <section class="publish-pane publish-selection" aria-labelledby="exam-selected-heading">
            <header class="publish-pane__head">
              <h3 id="exam-selected-heading">已选试题</h3>
              <span class="exam-muted" aria-live="polite">{{ selected.size }} 道</span>
            </header>
            <p v-if="selected.size >= maxQuestions" class="exam-muted publish-hint">每场测试最多选 100 道题。</p>
            <p v-if="!selected.size" class="publish-empty">勾选试题后，在这里设置每题满分。</p>
            <ol v-else class="publish-items publish-selected">
              <li v-for="(question, index) in selectedQuestions" :key="question.id" class="publish-selected__row">
                <span class="exam-index" aria-hidden="true">{{ index + 1 }}</span>
                <div class="publish-selected__detail">
                  <strong>{{ question.name }}</strong>
                  <label :for="'exam-points-' + question.id">
                    满分
                    <el-input-number :id="'exam-points-' + question.id" v-model="question.maxPoints"
                      :min="1" :max="1000" :precision="0" :controls="false" :disabled="saving"
                      :aria-label="question.name + '满分'" />
                    分
                  </label>
                </div>
                <el-button text :icon="Close" :disabled="saving" :aria-label="'移除' + question.name"
                  @click="toggleQuestion(question)" />
              </li>
            </ol>
          </section>
        </div>

        <el-alert v-if="publishError" :title="publishError" type="error" :closable="false" show-icon />
        <footer class="publish-footer">
          <div>
            <div class="publish-total" aria-live="polite">总分 <strong>{{ maxPoints }}</strong> 分</div>
            <p class="exam-muted">发布后，所有登录用户都可以参加。</p>
          </div>
          <div class="exam-actions">
            <el-button :disabled="saving" @click="showForm = false">取消</el-button>
            <el-button type="primary" native-type="submit" :loading="saving" :disabled="!canPublish">确认发布</el-button>
          </div>
        </footer>
      </el-form>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, Close, Document, Plus, Search } from '@element-plus/icons-vue'
import { ElMessage, type InputInstance } from 'element-plus'
import { examApi, type QuestionChoice, type TestSummary } from '@/api/examApi'

type SelectedQuestion = QuestionChoice & { maxPoints: number | undefined }

const props = defineProps<{ teacher?: boolean }>()
const router = useRouter()
const tests = ref<TestSummary[]>([])
const page = ref(1)
const total = ref(0)
const loading = ref(true)
const failed = ref(false)
const showForm = ref(false)
const nameInput = ref<InputInstance>()
const saving = ref(false)
const title = ref('')
const choices = ref<QuestionChoice[]>([])
const choicesLoading = ref(false)
const choicesError = ref(false)
const choiceQuery = ref('')
const selected = ref(new Map<string, SelectedQuestion>())
const publishError = ref('')
const maxQuestions = 100
const selectedQuestions = computed(() => [...selected.value.values()])
const maxPoints = computed(() => selectedQuestions.value.reduce((total, question) => total + (question.maxPoints ?? 0), 0))
const visibleChoices = computed(() => {
  const keyword = choiceQuery.value.trim().toLocaleLowerCase()
  return choices.value.filter(choice => choice.name.toLocaleLowerCase().includes(keyword))
})
const canPublish = computed(() => !!title.value.trim() && selected.value.size > 0 &&
  selectedQuestions.value.every(item => Number.isInteger(item.maxPoints) && item.maxPoints! >= 1 && item.maxPoints! <= 1000))

function testLocation(id: string) {
  return { name: props.teacher ? 'workspace-exam' : 'learning-exam', params: { examId: id } }
}

function toggleQuestion(choice: QuestionChoice) {
  if (selected.value.has(choice.id)) {
    selected.value.delete(choice.id)
  } else if (selected.value.size < maxQuestions) {
    // 按勾选顺序提交，以便设置分值时保留试卷题序。
    selected.value.set(choice.id, { ...choice, maxPoints: 10 })
  }
}

let requestVersion = 0
async function load() {
  const version = ++requestVersion
  loading.value = true
  failed.value = false
  try {
    const catalog = await examApi.list(!!props.teacher, page.value)
    if (version !== requestVersion) return
    tests.value = catalog.items
    total.value = catalog.total
  } catch {
    if (version === requestVersion) failed.value = true
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

let choicesVersion = 0
async function loadChoices() {
  const version = ++choicesVersion
  choicesLoading.value = true
  choicesError.value = false
  try {
    const result = await examApi.choices()
    if (version === choicesVersion && showForm.value) choices.value = result
  } catch {
    if (version === choicesVersion) choicesError.value = true
  } finally {
    if (version === choicesVersion) choicesLoading.value = false
  }
}

function openForm() {
  title.value = ''
  choiceQuery.value = ''
  selected.value.clear()
  choices.value = []
  publishError.value = ''
  showForm.value = true
  void loadChoices()
}

async function focusName() {
  await nextTick()
  nameInput.value?.focus()
}

async function publish() {
  if (saving.value || !canPublish.value) return
  saving.value = true
  publishError.value = ''
  try {
    const id = await examApi.publish({
      title: title.value.trim(),
      questions: selectedQuestions.value.map(({ id: taskId, maxPoints }) => ({ taskId, maxPoints: maxPoints! }))
    })
    ElMessage.success('测试已发布')
    showForm.value = false
    await router.push(testLocation(id))
  } catch (error) {
    publishError.value = error instanceof Error ? error.message : '发布失败，请重试。'
  } finally {
    saving.value = false
  }
}

watch(() => props.teacher, () => {
  page.value = 1
  showForm.value = false
  void load()
})
onMounted(load)
</script>

<style scoped src="./exam.css"></style>
