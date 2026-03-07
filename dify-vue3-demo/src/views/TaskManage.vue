<!--
  任务配置页：左侧 Dify 应用列表，右侧四步配置（基础信息 / 模板 / 标准协议 / 答案图预览与发布）。
  路由：/workspace/task-manage
-->
<template>
  <div class="task-manage-container">
    <div class="dashboard-grid" :class="{ 'app-list-collapsed': appListCollapsed }">
      <aside class="grid-column left-column" aria-label="Dify 应用列表">
        <div class="glass-card full-height app-list-card">
          <header class="card-header">
            <h2 class="card-title">Dify 应用列表</h2>
            <el-button v-if="!appListCollapsed" type="primary" size="small" :loading="appLoading" @click="fetchApps">同步</el-button>
          </header>

          <div v-show="!appListCollapsed" class="search-bar">
            <el-input v-model="searchQuery" placeholder="搜索应用名称或ID..." clearable />
          </div>

          <div v-show="!appListCollapsed" class="app-list-container" v-loading="appLoading">
            <div v-if="appItems.length === 0" class="empty-state">
              <el-empty description="暂无应用数据" />
            </div>
            <template v-else>
              <div class="app-list-scroll">
                <div class="app-grid">
                  <div v-for="row in pagedApps" :key="row.id" class="app-cell"
                :class="{ 'is-selected': selectedApp?.id === row.id }" role="button" tabindex="0"
                :aria-pressed="selectedApp?.id === row.id ? 'true' : 'false'"
                :aria-label="`选择应用 ${row.name}`"
                @click="selectApp(row)" @keydown.enter.prevent="selectApp(row)" @keydown.space.prevent="selectApp(row)">
                <div class="app-cell__main">
                  <div class="app-cell__title">{{ row.name }}</div>
                  <div class="app-cell__meta">
                    <el-tag size="small" :type="row.mode === 'workflow' ? 'success' : 'primary'">{{ row.mode }}</el-tag>
                    <span class="app-cell__id">{{ shortId(row.id) }}</span>
                  </div>
                </div>
              </div>
            </div>
            </div>
            <div v-if="appTotal > 10" class="app-pagination">
              <Pagination
                :total="appTotal"
                v-model:current-page="appPage"
                :page-size="10"
                layout="prev, pager, next"
              />
            </div>
            </template>
          </div>
        </div>
      </aside>

      <main class="grid-column right-column">
        <div class="glass-card full-height">
          <header class="card-header">
            <div class="header-left">
              <el-button
                type="default"
                size="small"
                class="app-list-toggle-btn"
                :title="appListCollapsed ? '展开应用列表' : '收起应用列表'"
                @click="appListCollapsed = !appListCollapsed"
              >
                <el-icon><component :is="appListCollapsed ? DArrowRight : DArrowLeft" /></el-icon>
                <span class="toggle-btn-text">{{ appListCollapsed ? '展开应用' : '收起应用' }}</span>
              </el-button>
              <h2 class="card-title">任务配置</h2>
            </div>
          </header>

          <div class="card-content" v-loading="taskLoading">
            <div v-if="!task" class="empty-config">
              <el-empty description="请选择左侧 Dify 应用开始配置" :image-size="100">
                <template #description>
                  <p class="empty-config__text">从左侧列表选择或同步 Dify 应用，即可在此配置任务名称、模板与协议。</p>
                </template>
              </el-empty>
            </div>
            <div v-else class="editor-shell">

              <!-- 任务介绍与操作栏，紧凑一行 -->
              <TaskHeader :task="task" :selected-app="selectedApp" :is-dirty="isDirty" :save-loading="saveLoading"
                :publish-loading="publishLoading" :refresh-loading="refreshLoading" @save="saveAll"
                @publish="publishTask" @pull-latest="pullLatestTask" @reset="resetToSnapshot" />

              <!-- 流程条 -->
              <TaskSteps :model-value="activeStep" @request-change="handleStepChange" />

              <!-- 任务编辑面板 -->
              <TaskEditorPanel :step="activeStep">
                <template #step1>
                  <div class="step-scroll step-scroll--form">
                    <div class="basic-info-layout">
                      <div class="basic-info-main">
                        <div class="basic-info-head">
                          <h3 class="basic-info__title">基础信息</h3>
                          <p class="basic-info__desc">填写任务名称、难度、任务标签（多选，如循环/对话/工具调用）及 Dify 发布态 API Key。展示顺序请在教师工作台「已发布任务」中拖拽调整。</p>
                        </div>
                        <el-form :model="form" label-position="top" class="basic-info-form">
                          <div class="basic-info-row basic-info-row--pair">
                            <el-form-item label="任务名称" class="basic-info-field">
                              <el-input v-model="form.name" placeholder="请输入任务名称" />
                            </el-form-item>
                            <el-form-item label="任务描述" class="basic-info-field basic-info-field--desc">
                              <el-input v-model="form.description" type="textarea" :rows="5" placeholder="请输入任务描述，支持 Markdown 格式（标题、列表、代码块、链接等），将显示在学生端「选择演练模式」页面" />
                              <div class="basic-info-field-hint">支持 Markdown，展示在学生端选择演练模式页的任务描述区域</div>
                            </el-form-item>
                          </div>
                          <div class="basic-info-row basic-info-row--pair">
                            <el-form-item label="难度" class="basic-info-field">
                              <el-select v-model="form.difficulty" placeholder="请选择难度" style="width: 100%">
                                <el-option v-for="opt in DIFFICULTY_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
                              </el-select>
                            </el-form-item>
                            <el-form-item label="任务标签" class="basic-info-field">
                              <el-select v-model="form.tags" multiple placeholder="多选，如循环、对话、工具调用" style="width: 100%">
                                <el-option v-for="opt in TAG_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
                              </el-select>
                            </el-form-item>
                          </div>
                          <div class="basic-info-row basic-info-row--pair">
                            <el-form-item label="任务类型" class="basic-info-field">
                              <el-select v-model="form.taskType" placeholder="请选择任务类型" style="width: 100%" clearable>
                                <el-option label="智能对话" value="智能对话" />
                                <el-option label="知识问答" value="知识问答" />
                                <el-option label="插件工具" value="插件工具" />
                                <el-option label="流程编排" value="流程编排" />
                                <el-option label="基础功能" value="基础功能" />
                              </el-select>
                            </el-form-item>
                          </div>
                          <div class="basic-info-row basic-info-row--full">
                            <el-form-item label="Dify 发布态 App API Key" class="basic-info-field">
                              <el-input v-model="form.difyApiKey" type="password" show-password
                                placeholder="请在 Dify 应用设置 → API 访问 中获取发布态 Key" />
                            </el-form-item>
                          </div>
                        </el-form>
                      </div>
                      <aside class="basic-info-aside">
                        <div class="basic-info-tips">
                          <div class="basic-info-tips__title">配置说明</div>
                          <ul class="basic-info-tips__list">
                            <li>发布态 API Key 在 Dify 控制台对应应用的「API 访问」中获取。</li>
                            <li>Key 仅保存在本任务内，用于学生端调用与答案拉取。</li>
                            <li>难度为「简单 / 中等 / 困难」；任务标签可多选（循环、对话、工具调用等），首页按 tag 分组。展示顺序在教师工作台「已发布任务」中拖拽调整。</li>
                          </ul>
                        </div>
                      </aside>
                    </div>
                  </div>
                </template>

                <template #step2>
                  <div class="step-scroll step-scroll--template">
                    <div class="template-step">
                      <div class="step-section step-section--toolbar">
                        <div class="template-toolbar">
                          <el-button size="small" :disabled="!task" :loading="initFromAnswerLoading"
                            @click="onClickInitTemplateFromAnswer">用答案覆盖模板</el-button>
                          <el-button size="small" type="primary" :disabled="!task" @click="saveTemplate">保存模板</el-button>
                        </div>
                        <p class="template-tip">选择任务后会自动拉取答案；若模板为空将自动用答案图初始化。可在此编辑模板后保存。拖拽左侧节点库中的节点到画布添加。</p>
                      </div>

                      <div class="template-canvas-layout">
                        <aside class="template-node-library-wrap">
                          <NodeSidebar class="template-node-library" />
                        </aside>
                        <div class="template-canvas">
                          <WorkflowCanvas :key="task?.id" :read-only="false" @node-select="handleNodeSelect" />
                        </div>
                        <aside class="template-property" :class="{ 'is-open': selectedNode }">
                          <div v-if="selectedNode" class="template-property-inner">
                            <div class="drawer-header">
                              <span>属性配置</span>
                              <el-icon class="close-btn" @click="selectedNode = null">
                                <Close />
                              </el-icon>
                            </div>
                            <div class="drawer-content">
                              <PropertyPanel :node="selectedNode" :task-id="task?.id" :dify-app-mode="selectedApp?.mode" />
                            </div>
                          </div>
                        </aside>
                      </div>
                    </div>
                  </div>
                </template>

                <template #step3>
                  <div class="step-scroll step-scroll--protocol">
                    <el-alert v-if="templateNodes.length === 0" type="warning" :closable="false" show-icon
                      style="margin-bottom: 12px" title="当前模板节点为空，标准协议无法配置。请回到上一步：选择任务后会自动拉取答案并初始化模板，或点击「用答案覆盖模板」后保存。" />
                    <el-card shadow="never" class="policy-section policy-section--protocol">
                      <StandardProtocolEditor
                        v-model="form.standardStepProtocol"
                        :task-id="task!.id"
                        :template-nodes="templateNodes"
                        :answer-nodes="answerNodes"
                        :template-graph="task.templateGraph"
                        :answer-graph="task.difyGraph"
                      />
                    </el-card>
                  </div>
                </template>

                <template #step4>
                  <div class="step-scroll step-scroll--preview">
                    <div class="answer-box">
                      <div class="answer-box__header">
                        <h3 class="answer-box__title">答案图预览与发布</h3>
                        <p class="answer-box__desc">此处预览 Dify 发布态答案图；发布请点击顶部「发布任务」。</p>
                      </div>
                      <div class="answer-toolbar">
                        <div class="answer-meta answer-meta--row">
                          <span class="answer-meta__item">
                            <span class="answer-meta__label">更新时间</span>
                            <span class="answer-meta__value">{{ task?.difyGraphUpdatedAt ? formatAnswerTime(task.difyGraphUpdatedAt) : '未拉取' }}</span>
                          </span>
                          <template v-if="answerPreviewStats">
                            <span class="answer-meta__divider">|</span>
                            <span class="answer-meta__item">
                              <span class="answer-meta__label">节点</span>
                              <span class="answer-meta__value">{{ answerPreviewStats.nodeCount }}</span>
                            </span>
                            <span class="answer-meta__item">
                              <span class="answer-meta__label">连线</span>
                              <span class="answer-meta__value">{{ answerPreviewStats.edgeCount }}</span>
                            </span>
                            <span v-if="answerPreviewStats.typeLabels" class="answer-meta__item answer-meta__types">
                              <span class="answer-meta__label">类型</span>
                              <span class="answer-meta__value">{{ answerPreviewStats.typeLabels }}</span>
                            </span>
                          </template>
                        </div>
                        <el-button size="small" :disabled="!task" :loading="pullLoading"
                          @click="pullAnswer()">刷新答案</el-button>
                      </div>
                      <div v-if="!hasAnswerGraph" class="answer-empty">
                        <el-empty description="暂无答案图">
                          <template #description>
                            <p class="answer-empty__text">请点击「刷新答案」拉取 Dify 发布态工作流，或检查应用是否已配置工作流。</p>
                          </template>
                          <el-button type="primary" size="small" :disabled="!task" :loading="pullLoading"
                            @click="pullAnswer()">刷新答案</el-button>
                        </el-empty>
                      </div>
                      <div v-else class="answer-preview-canvas">
                        <WorkflowCanvas
                          v-if="showAnswerPreviewCanvas"
                          :graph="answerGraphForPreview"
                          :read-only="true"
                        />
                      </div>
                      <el-card shadow="never" class="answer-box__test-cases">
                        <template #header>
                          <div class="test-cases-card-header">
                            <el-icon class="test-cases-card-icon"><Document /></el-icon>
                            <span>本任务建议测试问题</span>
                            <el-tag size="small" type="info" effect="plain">可选</el-tag>
                            <el-button
                              v-if="startNodeVariablesFromAnswer.length > 0 || isChatWorkflowTask"
                              type="primary"
                              link
                              size="small"
                              class="test-cases-sync-btn"
                              @click="syncTestCasesFromStartNode"
                            >
                              <el-icon><Refresh /></el-icon>
                              {{ startNodeVariablesFromAnswer.length > 0 ? '根据开始节点同步' : '添加一组' }}
                            </el-button>
                          </div>
                        </template>
                        <p class="test-cases-card-hint">
                          <template v-if="isChatWorkflowTask">
                            对话工作流可添加<strong>多组</strong>建议测试：每组填写<strong>输入内容</strong>（用户会发送的对话）与<strong>预期输出</strong>；若工作流有开始节点变量，也可填写建议输入值。学生端可一键填入某组后运行并对照自检。
                          </template>
                          <template v-else>
                            可添加<strong>多组</strong>建议测试：每组包含与工作流<strong>开始节点输入变量</strong>一一对应的「建议输入值」，以及该组对应的「预期输出」。学生端可一键填入某组后运行并对照自检。
                          </template>
                        </p>
                        <div class="test-cases-editor">
                          <template v-if="startNodeVariablesFromAnswer.length > 0 || isChatWorkflowTask">
                            <div v-for="(_, gi) in form.testCaseGroups" :key="gi" class="test-case-group">
                              <div class="test-case-group-header">
                                <span class="test-case-group-title">第 {{ gi + 1 }} 组</span>
                                <el-button type="danger" link size="small" @click="removeTestCaseGroup(gi)">
                                  删除本组
                                </el-button>
                              </div>
                              <template v-if="isChatWorkflowTask">
                                <div class="test-case-row">
                                  <span class="test-case-row-index">1</span>
                                  <span class="test-case-var-name">输入内容</span>
                                  <el-input
                                    :model-value="getTestCaseGroupQuery(gi)"
                                    @update:model-value="setTestCaseGroupQuery(gi, $event)"
                                    type="textarea"
                                    :rows="2"
                                    placeholder="建议测试的用户输入（对话内容）"
                                    class="test-case-suggested-value"
                                    clearable
                                  />
                                </div>
                              </template>
                              <div v-for="(v, idx) in startNodeVariablesFromAnswer" :key="v.variable" class="test-case-row">
                                <span class="test-case-row-index">{{ isChatWorkflowTask ? idx + 2 : idx + 1 }}</span>
                                <span class="test-case-var-name" :title="v.variable">{{ v.label || v.variable }}</span>
                                <el-input
                                  :model-value="getTestCaseGroupInput(gi, v.variable)"
                                  @update:model-value="setTestCaseGroupInput(gi, v.variable, $event)"
                                  placeholder="建议输入值（可选）"
                                  class="test-case-suggested-value"
                                  clearable
                                />
                              </div>
                              <div class="test-case-expected-row">
                                <span class="test-case-expected-label">预期输出</span>
                                <el-input
                                  :model-value="getTestCaseGroupExpectedOutput(gi)"
                                  @update:model-value="setTestCaseGroupExpectedOutput(gi, $event)"
                                  type="textarea"
                                  :rows="3"
                                  placeholder="与上述建议输入对应的预期输出或参考答案（可选）"
                                  class="test-case-expected-input"
                                />
                              </div>
                            </div>
                            <div class="test-case-group-actions">
                              <el-button type="primary" plain size="small" @click="addTestCaseGroup">
                                <el-icon><Document /></el-icon>
                                添加一组
                              </el-button>
                            </div>
                          </template>
                          <template v-else>
                            <p class="test-cases-empty-tip">暂无开始节点变量，请先刷新答案图后点击「根据开始节点同步」。</p>
                          </template>
                        </div>
                      </el-card>
                      <el-collapse class="answer-json-collapse">
                        <el-collapse-item name="json" title="查看原始数据（答案图 JSON）">
                          <el-input v-model="answerJson" type="textarea" :rows="12" readonly
                            placeholder="答案图 JSON" class="answer-box__textarea" />
                        </el-collapse-item>
                      </el-collapse>
                    </div>
                  </div>
                </template>
              </TaskEditorPanel>
            </div>
          </div>
        </div>
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close, DArrowLeft, DArrowRight, Document, Refresh } from '@element-plus/icons-vue'
import appApi from '@/api/appApi'
import taskManageApi from '@/api/taskManageApi'
import type { DifyApp, Task, TaskTestCaseGroup } from '@/api/types'
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import StandardProtocolEditor from '@/components/task-manage/config/StandardProtocolEditor.vue'
import TaskHeader from '@/components/task-manage/layout/TaskHeader.vue'
import TaskSteps from '@/components/task-manage/layout/TaskSteps.vue'
import TaskEditorPanel from '@/components/task-manage/layout/TaskEditorPanel.vue'
import Pagination from '@/components/common/Pagination.vue'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff } from '@/utils/workflowSerializer'
import { DIFFICULTY_OPTIONS, TAG_OPTIONS } from '@/constants/studyPlan'

const taskStore = useTaskStore()

// ---------- 加载与 UI 状态 ----------
const appLoading = ref(false)
const taskLoading = ref(false)
const saveLoading = ref(false)
const pullLoading = ref(false)
const initFromAnswerLoading = ref(false)
const publishLoading = ref(false)
const refreshLoading = ref(false)

const selectedApp = ref<DifyApp | null>(null)
const task = ref<Task | null>(null)
const searchQuery = ref('')
const activeStep = ref(0)
// 仅通过顶部按钮收起/展开，点击应用不会自动收起
const appListCollapsed = ref(false)

const selectedNode = ref<any>(null)
const answerJson = ref('')
// 步骤 4 答案图画布延迟挂载，避免 Vue Flow viewport 未初始化告警
const showAnswerPreviewCanvas = ref(false)

const baselineTaskSnapshot = ref<any>(null)
const baselineComparable = ref<string>('')

// 深拷贝（优先 structuredClone，降级 JSON）
function deepClone<T>(v: T): T {
  try {
    return structuredClone(v)
  } catch {
    return JSON.parse(JSON.stringify(v))
  }
}

// 稳定序列化（key 排序 + 去循环引用），用于脏检查
function stableStringify(input: any): string {
  const seen = new WeakSet<object>()
  const normalize = (v: any): any => {
    if (v === null || typeof v !== 'object') return v
    if (seen.has(v)) return null
    seen.add(v)
    if (Array.isArray(v)) return v.map(normalize)
    const out: Record<string, any> = {}
    for (const key of Object.keys(v).sort()) {
      out[key] = normalize(v[key])
    }
    return out
  }
  return JSON.stringify(normalize(input))
}

// 画布是否有未保存的变更（节点增删改）
const canvasDirty = computed(() => {
  return (
    Object.keys(taskStore.changedData || {}).length > 0 ||
    (taskStore.addedNodes || []).length > 0 ||
    (taskStore.deletedNodes || []).length > 0
  )
})

// 当前表单+模板的可比较快照，用于脏检查
function buildComparable() {
  return {
    name: form.name,
    description: form.description,
    difficulty: form.difficulty,
    tags: form.tags,
    sortOrder: form.sortOrder,
    taskType: form.taskType,
    difyApiKey: form.difyApiKey,
    standardStepProtocol: form.standardStepProtocol || null,
    templateGraph: task.value?.templateGraph || null,
    testCaseGroups: JSON.stringify(form.testCaseGroups || [])
  }
}

// 将当前任务与表单记为基线（用于后续 isDirty 比较）
function markBaseline() {
  baselineTaskSnapshot.value = task.value ? deepClone(task.value) : null
  baselineComparable.value = stableStringify(buildComparable())
}

// 是否有未保存的修改（表单或画布）
const isDirty = computed(() => {
  if (!task.value) return false
  const current = stableStringify(buildComparable())
  return (baselineComparable.value && current !== baselineComparable.value) || canvasDirty.value
})

// 步骤条切换
function handleStepChange(next: number) {
  if (next === activeStep.value) return
  activeStep.value = next
}

watch(activeStep, (step) => {
  if (step === 3) {
    showAnswerPreviewCanvas.value = false
    nextTick(() => {
      showAnswerPreviewCanvas.value = true
    })
  } else {
    showAnswerPreviewCanvas.value = false
  }
}, { immediate: true })

const form = reactive({
  name: '',
  description: '',
  difficulty: '中等',
  tags: [] as string[],
  sortOrder: 0,
  taskType: '流程编排',
  difyApiKey: '',
  standardStepProtocol: null as any,
  testCases: [] as { question: string; hint?: string }[],
  /** 多组建议测试：每组一组输入 + 一个预期输出 */
  testCaseGroups: [] as TaskTestCaseGroup[]
})

const appPage = ref(1)
const appTotal = ref(0)
const appItems = ref<DifyApp[]>([])
const pagedApps = computed(() => appItems.value)

// 应用 ID 短显：≤12 字原样，否则前6+…+后4
function shortId(id: string) {
  const text = String(id || '')
  return text.length <= 12 ? text : `${text.slice(0, 6)}…${text.slice(-4)}`
}

// 拉取 Dify 应用分页列表（支持关键词搜索）
async function fetchApps() {
  appLoading.value = true
  try {
    const keyword = searchQuery.value?.trim() || undefined
    const res = await appApi.getAppPage({
      page: appPage.value,
      pageSize: 10,
      keyword
    })
    console.log('[TaskManage] 获取应用列表成功:', res)
    appItems.value = Array.isArray(res.items) ? (res.items as any) : []
    appTotal.value = typeof res.total === 'number' ? res.total : 0
  } finally {
    appLoading.value = false
  }
}

let lastKeyword = ''
watch([searchQuery, appPage], ([keyword, page]) => {
  const normalized = (keyword || '').trim()
  if (normalized !== lastKeyword) {
    lastKeyword = normalized
    if (page !== 1) {
      appPage.value = 1
      return
    }
  }
  fetchApps()
}, { immediate: true })

// 选择左侧应用：清空旧数据、拉取任务、拉答案、空模板时用答案初始化，并做竞态防护
const selectApp = async (app: DifyApp) => {
  selectedApp.value = app
  taskLoading.value = true
  selectedNode.value = null
  activeStep.value = 0
  // 立即清空当前任务与画布，避免切换时仍显示上一个任务
  task.value = null
  taskStore.setTaskData({ nodes: [], edges: [] }, undefined, [])
  const loadingAppId = app.id
  try {
    const result = await taskManageApi.fromApp({ difyAppId: app.id })
    // 仅当当前选中的仍是本次请求的应用时才应用结果，避免快速连续切换时显示错乱
    if (selectedApp.value?.id !== loadingAppId) return
    task.value = result
    hydrateFormFromTask()
    loadTemplateToCanvas()
    // 自动拉取答案（无需手动点击）
    await pullAnswer({ silent: true })
    // 再次校验：拉取答案后可能已切换应用
    if (selectedApp.value?.id !== loadingAppId) return
    // 模板默认用答案初始化：若当前模板为空，则用答案图初始化（内部会解析嵌套 graph）
    const graphObj = processGraphData(task.value?.templateGraph)
    const hasTemplateNodes = Array.isArray(graphObj?.nodes) && graphObj.nodes.length > 0
    if (!hasTemplateNodes) {
      await initTemplateFromAnswer({ silent: true })
    }
    if (selectedApp.value?.id !== loadingAppId) return
    markBaseline()
  } catch (e: any) {
    if (selectedApp.value?.id === loadingAppId) {
      ElMessage.error(e?.message || '加载任务失败')
    }
  } finally {
    // 仅当当前选中的仍是本次请求的应用时才关闭 loading，避免快速切换时 loading 被先完成的请求关掉
    if (selectedApp.value?.id === loadingAppId) {
      taskLoading.value = false
    }
  }
}

const pullLatestTask = async () => {
  const difyAppId = selectedApp.value?.id || task.value?.difyAppId
  if (!difyAppId) return
  if (isDirty.value) {
    try {
      await ElMessageBox.confirm('将覆盖当前未保存的更改，是否继续拉取？', '确认覆盖', {
        confirmButtonText: '继续拉取',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      return
    }
  }
  refreshLoading.value = true
  selectedNode.value = null
  try {
    task.value = await taskManageApi.fromApp({ difyAppId })
    hydrateFormFromTask()
    loadTemplateToCanvas()
    markBaseline()
    ElMessage.success('已拉取 Dify 最新配置')
  } catch (e: any) {
    ElMessage.error(e?.message || '拉取失败')
  } finally {
    refreshLoading.value = false
  }
}

const resetToSnapshot = () => {
  if (!baselineTaskSnapshot.value) return
  task.value = deepClone(baselineTaskSnapshot.value)
  selectedNode.value = null
  activeStep.value = 0
  hydrateFormFromTask()
  loadTemplateToCanvas()
  markBaseline()
  ElMessage.success('已恢复为默认配置')
}

const formatAnswerTime = (raw: string) => {
  const d = new Date(raw)
  if (Number.isNaN(d.getTime())) return String(raw)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const parseJson = (text: string, fallback: any) => {
  try {
    return JSON.parse(text)
  } catch (e) {
    return fallback
  }
}

const hydrateFormFromTask = () => {
  if (!task.value) return
  form.name = task.value.name || ''
  form.description = task.value.description || ''
  form.difficulty = (task.value.difficulty === '简单' || task.value.difficulty === '中等' || task.value.difficulty === '困难') ? task.value.difficulty : '中等'
  form.tags = Array.isArray(task.value.tags) ? [...task.value.tags] : []
  form.sortOrder = typeof task.value.sortOrder === 'number' ? task.value.sortOrder : 0
  form.taskType = task.value.taskType || '流程编排'
  // 后端已返回 difyApiKey，直接回显；若未返回则保留当前输入避免被清空
  if (task.value.difyApiKey !== undefined && task.value.difyApiKey !== null) {
    form.difyApiKey = task.value.difyApiKey || ''
  }
  form.standardStepProtocol = task.value.standardStepProtocol || null
  const raw = (task.value as any).testCases
  // 新格式：question 为 object（变量 Map，对话工作流时含 query 为输入内容）；旧格式：question 为字符串（变量名）
  if (Array.isArray(raw) && raw.length > 0 && raw[0]?.question && typeof raw[0].question === 'object') {
    form.testCaseGroups = raw.map((t: any) => {
      const q = t.question || {}
      const { query: queryVal, ...inputsWithoutQuery } = q
      return {
        inputs: { ...inputsWithoutQuery },
        expectedOutput: String(t.hint ?? '').trim(),
        query: typeof queryVal === 'string' ? queryVal.trim() : (queryVal != null ? String(queryVal).trim() : '')
      }
    })
  } else {
    const inputs: Record<string, string> = {}
    if (Array.isArray(raw)) {
      for (const t of raw) {
        const q = typeof t?.question === 'string' ? t.question.trim() : ''
        if (q) inputs[q] = (t?.hint ?? '').trim()
      }
    }
    form.testCaseGroups = Object.keys(inputs).length > 0 ? [{ inputs, expectedOutput: '' }] : []
  }
  answerJson.value = task.value.difyGraph ? JSON.stringify(task.value.difyGraph, null, 2) : ''
}

const processGraphData = (data: any) => {
  const graphObj = typeof data === 'string' ? parseJson(data, {}) : (data || {})
  if (graphObj.workflow?.graph) return graphObj.workflow.graph
  if (graphObj.graph) return graphObj.graph
  return graphObj
}

const loadTemplateToCanvas = () => {
  if (!task.value) return
  const graphObj = processGraphData(task.value.templateGraph)
  // 传入新引用，确保 WorkflowCanvas 的 watch 能触发、画布能刷新
  const graphClone = graphObj && typeof graphObj === 'object'
    ? deepClone(graphObj)
    : graphObj
  taskStore.setTaskData(graphClone, undefined, [])
  // 任务配置页无步骤策略，确保拖入 loop/iteration 等会正常带上 loop-start/iteration-start
  taskStore.setStepPolicy(null)
}

const templateNodes = computed(() => {
  if (!task.value) return []
  const graphObj = processGraphData(task.value.templateGraph)
  const rawNodes = graphObj?.nodes
  const nodes: any[] = Array.isArray(rawNodes) ? rawNodes : []
  return nodes.map(n => {
    const data = n?.data || {}
    const type = data.type || data.originalType || n.originalType || n.type || ''
    const title = data.title || data.label || ''
    return { id: String(n.id), type: String(type), title: String(title), data }
  })
})

// 答案图节点：用于协议「添加节点」等步骤的节点 ID 选择（ID 强绑定答案）
const answerNodes = computed(() => {
  const graphPayload = getAnswerGraphPayload()
  if (!graphPayload) return []
  const rawNodes = graphPayload.nodes
  const nodes: any[] = Array.isArray(rawNodes) ? rawNodes : []
  return nodes.map((n: any) => {
    const data = n?.data || {}
    const type = data.type || data.originalType || n.originalType || n.type || ''
    const title = data.title || data.label || ''
    return { id: String(n.id), type: String(type), title: String(title), data }
  })
})

const handleNodeSelect = (node: any) => {
  selectedNode.value = node
}

const mergeGraphData = (baseData: any, graphDiff: any) => {
  let finalData: any = baseData ? { ...baseData } : {}
  if (finalData.workflow?.graph) {
    finalData.workflow.graph = {
      ...finalData.workflow.graph,
      ...graphDiff
    }
    return finalData
  }

  if (!finalData.graph) finalData.graph = {}
  finalData.graph = {
    ...finalData.graph,
    ...graphDiff
  }
  if (!finalData.features) {
    finalData.features = {
      opening_statement: '',
      suggested_questions: [],
      sensitive_word_avoidance: { enabled: false },
      file_upload: { enabled: false }
    }
  }
  return finalData
}

const saveTemplate = async () => {
  if (!task.value) return
  const graphDiff = generateDiff()
  const baseData = task.value.templateGraph || {}
  const finalData = mergeGraphData(typeof baseData === 'string' ? parseJson(baseData, {}) : baseData, graphDiff)
  task.value.templateGraph = finalData
  taskStore.clearChanges()
  const ok = await saveAll({ silent: true })
  if (!ok) return
  ElMessage.success('模板已保存，可直接进入下一步')
}

// 从答案中解析出可用的 graph（支持 difyGraph.graph 或嵌套 workflow.graph），始终返回含 nodes/edges 的层
const getAnswerGraphPayload = (): { nodes?: any[]; edges?: any[] } | null => {
  if (!task.value?.difyGraph) return null
  let raw = processGraphData(task.value.difyGraph)
  while (raw && (raw.workflow?.graph || raw.graph) && !Array.isArray(raw?.nodes)) {
    raw = raw.workflow?.graph ?? raw.graph
  }
  return raw && (Array.isArray(raw.nodes) || Array.isArray(raw.edges)) ? raw : null
}

// 预览步骤用：答案图 { nodes, edges }，无则 { nodes: [], edges: [] }
const answerGraphForPreview = computed(() => {
  const payload = getAnswerGraphPayload()
  return payload ? { nodes: payload.nodes ?? [], edges: payload.edges ?? [] } : { nodes: [], edges: [] }
})

// 是否有答案图（用于显示画布或空状态）
const hasAnswerGraph = computed(() => {
  const g = answerGraphForPreview.value
  return (g.nodes?.length ?? 0) > 0 || (g.edges?.length ?? 0) > 0
})

// 从答案图开始节点解析出的输入变量（用于生成建议测试问题）
const startNodeVariablesFromAnswer = computed(() => {
  const payload = getAnswerGraphPayload()
  const nodes = payload?.nodes
  if (!Array.isArray(nodes)) return []
  const startNode = nodes.find((n: any) => {
    const t = (n?.data?.type ?? n?.data?.originalType ?? n?.type ?? '').toString().toLowerCase()
    return t === 'start'
  })
  const vars = startNode?.data?.variables
  if (!Array.isArray(vars)) return []
  return vars.map((v: any) => ({
    variable: String(v?.variable ?? '').trim() || 'query',
    label: String(v?.label ?? v?.variable ?? '').trim() || String(v?.variable ?? '')
  })).filter((v: { variable: string }) => v.variable.length > 0)
})

/** 是否为对话工作流任务（advanced-chat）：对话工作流建议测试需有「输入内容」即用户发送的对话 */
const isChatWorkflowTask = computed(() => {
  const mode = (task.value?.difyAppMode ?? selectedApp.value?.mode ?? '').toString()
  return mode === 'advanced-chat'
})

function ensureTestCaseGroup(gi: number) {
  if (!form.testCaseGroups) form.testCaseGroups = []
  while (form.testCaseGroups.length <= gi) {
    const defaultGroup: TaskTestCaseGroup = { inputs: {}, expectedOutput: '' }
    if (isChatWorkflowTask.value) defaultGroup.query = ''
    form.testCaseGroups.push(defaultGroup)
  }
  if (!form.testCaseGroups[gi].inputs || typeof form.testCaseGroups[gi].inputs !== 'object') {
    form.testCaseGroups[gi].inputs = {}
  }
}

function getTestCaseGroupInput(gi: number, variable: string): string {
  ensureTestCaseGroup(gi)
  return (form.testCaseGroups[gi].inputs[variable] ?? '').trim()
}

function setTestCaseGroupInput(gi: number, variable: string, value: string) {
  ensureTestCaseGroup(gi)
  const val = (value ?? '').trim()
  if (val) form.testCaseGroups[gi].inputs[variable] = val
  else delete form.testCaseGroups[gi].inputs[variable]
}

function getTestCaseGroupExpectedOutput(gi: number): string {
  ensureTestCaseGroup(gi)
  return (form.testCaseGroups[gi].expectedOutput ?? '').trim()
}

function setTestCaseGroupExpectedOutput(gi: number, value: string) {
  ensureTestCaseGroup(gi)
  form.testCaseGroups[gi].expectedOutput = (value ?? '').trim()
}

function getTestCaseGroupQuery(gi: number): string {
  ensureTestCaseGroup(gi)
  return (form.testCaseGroups[gi].query ?? '').trim()
}

function setTestCaseGroupQuery(gi: number, value: string) {
  ensureTestCaseGroup(gi)
  const val = (value ?? '').trim()
  form.testCaseGroups[gi].query = val
}

function addTestCaseGroup() {
  const vars = startNodeVariablesFromAnswer.value
  const inputs: Record<string, string> = {}
  for (const v of vars) inputs[v.variable] = ''
  const group: TaskTestCaseGroup = { inputs, expectedOutput: '' }
  if (isChatWorkflowTask.value) group.query = ''
  form.testCaseGroups.push(group)
}

function removeTestCaseGroup(gi: number) {
  form.testCaseGroups.splice(gi, 1)
}

function syncTestCasesFromStartNode() {
  const vars = startNodeVariablesFromAnswer.value
  if (vars.length === 0 && !isChatWorkflowTask.value) {
    ElMessage.warning('答案图中未找到开始节点或开始节点无输入变量，请先刷新答案')
    return
  }
  addTestCaseGroup()
  ElMessage.success(`已添加一组，共 ${form.testCaseGroups.length} 组建议测试，可填写每组的输入与预期输出`)
}

// 预览步骤用：节点数、边数、类型摘要
const answerPreviewStats = computed(() => {
  const payload = getAnswerGraphPayload()
  if (!payload) return null
  const nodes = Array.isArray(payload.nodes) ? payload.nodes : []
  const edges = Array.isArray(payload.edges) ? payload.edges : []
  const typeCount: Record<string, number> = {}
  for (const n of nodes) {
    const t = (n?.data?.type ?? n?.data?.originalType ?? n?.type ?? 'unknown') as string
    typeCount[t] = (typeCount[t] ?? 0) + 1
  }
  const typeLabels = Object.keys(typeCount).length
    ? Object.entries(typeCount).map(([k, v]) => `${k} × ${v}`).join('、')
    : ''
  return { nodeCount: nodes.length, edgeCount: edges.length, typeCount, typeLabels }
})

const initTemplateFromAnswer = async (opts?: { silent?: boolean }) => {
  if (!task.value) return
  let graphPayload = getAnswerGraphPayload()
  if (!graphPayload) {
    if (!opts?.silent) ElMessage.info('正在拉取答案…')
    await pullAnswer({ silent: true })
    graphPayload = getAnswerGraphPayload()
  }
  if (!graphPayload) {
    if (!opts?.silent) ElMessage.warning('当前任务没有答案图，请先到「答案图预览」步骤点击「刷新答案」，或检查 Dify 应用是否已配置工作流')
    return
  }
  // 深拷贝一份，避免与 store 中 originalGraph 同引用导致第二次点击时 watch 不触发、画布不更新
  const graphPayloadClone = deepClone(graphPayload)
  const baseData = task.value.templateGraph || {}
  const normalized = typeof baseData === 'string' ? parseJson(baseData, {}) : baseData
  const difyGraph = task.value.difyGraph
  const nextData: Record<string, any> = {
    ...normalized,
    graph: graphPayloadClone,
    features: difyGraph?.features ?? normalized?.features
  }
  if (Array.isArray(difyGraph?.conversation_variables) && difyGraph.conversation_variables.length > 0) {
    nextData.conversation_variables = difyGraph.conversation_variables
  }
  task.value.templateGraph = nextData
  loadTemplateToCanvas()
  if (!opts?.silent) ElMessage.success('已用答案覆盖模板')
}

const onClickInitTemplateFromAnswer = async () => {
  initFromAnswerLoading.value = true
  try {
    await initTemplateFromAnswer()
  } finally {
    initFromAnswerLoading.value = false
  }
}

const applyCanvasDiffToTemplateGraph = () => {
  if (!task.value) return
  if (!canvasDirty.value) return
  const graphDiff = generateDiff()
  const baseData = task.value.templateGraph || {}
  const finalData = mergeGraphData(typeof baseData === 'string' ? parseJson(baseData, {}) : baseData, graphDiff)
  task.value.templateGraph = finalData
}

const saveAll = async (opts?: { silent?: boolean }): Promise<boolean> => {
  if (!task.value) return false
  saveLoading.value = true
  try {
    applyCanvasDiffToTemplateGraph()
    const payload: any = {
      id: task.value.id,
      difyAppId: task.value.difyAppId,
      difyApiKey: form.difyApiKey,
      name: form.name,
      description: form.description,
      difficulty: form.difficulty,
      tags: Array.isArray(form.tags) ? form.tags : [],
      sortOrder: form.sortOrder,
      taskType: form.taskType,
      standardStepProtocol: form.standardStepProtocol || {},
      templateGraph: task.value.templateGraph,
      // 每组 testCaseGroup 序列化为 { question: {变量Map, query?}, hint: 预期输出 }，对话工作流的「输入内容」放入 question.query
      testCases: (form.testCaseGroups || []).map((g) => {
        const question: Record<string, string> = { ...(g.inputs || {}) }
        if (g.query != null && String(g.query).trim() !== '') question.query = String(g.query).trim()
        return { question, hint: (g.expectedOutput ?? '').trim() }
      })
    }

    task.value = await taskManageApi.update(task.value.id, payload)
    hydrateFormFromTask()
    loadTemplateToCanvas()
    markBaseline()
    if (!opts?.silent) ElMessage.success('保存成功')
    return true
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
    return false
  } finally {
    saveLoading.value = false
  }
}

const pullAnswer = async (opts?: { silent?: boolean }): Promise<void> => {
  if (!task.value) return
  pullLoading.value = true
  try {
    task.value = await taskManageApi.pullAnswer(task.value.id)
    hydrateFormFromTask()
    if (!opts?.silent) ElMessage.success('拉取成功')
  } catch (e: any) {
    ElMessage.error(e?.message || '拉取失败')
  } finally {
    pullLoading.value = false
  }
}

const publishTask = async () => {
  if (!task.value) return
  publishLoading.value = true
  try {
    const isPublished = task.value.publishStatus === 'PUBLISHED'
    if (isPublished) {
      try {
        await ElMessageBox.confirm(
          '确认取消发布该任务？取消发布后，学生端将无法使用已发布版本。',
          '取消发布确认',
          { confirmButtonText: '确认取消发布', cancelButtonText: '取消', type: 'warning' }
        )
      } catch {
        return
      }
      task.value = await taskManageApi.unpublish(task.value.id)
      markBaseline()
      ElMessage.success('已取消发布')
      return
    }

    if (isDirty.value) {
      const ok = await saveAll({ silent: true })
      if (!ok) {
        ElMessage.warning('保存失败，已取消发布')
        return
      }
    }

    task.value = await taskManageApi.publish(task.value.id)
    markBaseline()
    ElMessage.success('发布成功')
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  } finally {
    publishLoading.value = false
  }
}

</script>

<style scoped>
.task-manage-container {
  /* 与教师工作台一致的设计变量 */
  --tm-primary: #00b578;
  --tm-primary-hover: #009963;
  --tm-text: #0f172a;
  --tm-muted: #475569;
  --tm-border: #e2e8f0;
  --tm-bg: #ffffff;
  --tm-bg-soft: #f8fafc;
  --tm-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  --tm-shadow-hover: 0 4px 12px rgba(0, 181, 120, 0.12);
  --tm-transition: 200ms ease;
  padding: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--task-config-bg, #f1f5f9);
  min-height: 0;
  overflow: hidden;
  font-family: var(--font-body);
}

.dashboard-grid {
  display: grid;
  grid-template-columns: 300px 1fr;
  grid-template-rows: 1fr;
  gap: 0;
  flex: 1;
  min-height: 0;
  padding: 0;
  height: 100%;
  overflow: hidden;
}

.dashboard-grid.app-list-collapsed {
  grid-template-columns: 0 1fr;
}

.dashboard-grid.app-list-collapsed .left-column {
  overflow: hidden;
  min-width: 0;
}

.app-list-toggle-btn {
  flex-shrink: 0;
}

.app-list-toggle-btn .toggle-btn-text {
  margin-left: 4px;
}

.grid-column {
  min-height: 0;
  overflow: hidden;
}

.glass-card {
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  box-shadow: var(--tm-shadow);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 0;
  transition: box-shadow var(--tm-transition), border-color var(--tm-transition);
}

.glass-card:hover {
  box-shadow: var(--tm-shadow-hover);
}

.full-height {
  height: 100%;
}

/* 左侧应用列表卡片按内容高度，不撑满列高，避免下方大片空白 */
.app-list-card {
  height: fit-content;
  max-height: 100%;
  align-self: start;
}

.card-header {
  padding: 16px 20px;
  border-bottom: 1px solid var(--tm-border);
  background: linear-gradient(180deg, #f0fdf4 0%, var(--tm-bg) 100%);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-family: var(--font-display);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-title {
  font-size: 17px;
  font-weight: 700;
  color: var(--tm-text);
  margin: 0;
  letter-spacing: -0.02em;
}

.card-content {
  padding: 18px 20px;
  flex: 1;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.search-bar {
  padding: 16px 20px 0;
}

.search-bar :deep(.el-input__wrapper) {
  border-radius: 8px;
  transition: box-shadow var(--tm-transition);
}

.search-bar :deep(.el-input__wrapper:hover),
.search-bar :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 2px var(--tm-primary) inset;
}

.app-list-container {
  flex: 0 1 auto;
  min-height: 0;
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.empty-state {
  padding: 24px 16px;
  text-align: center;
}

/* 列表+分页整体可滚动，避免分页被裁切导致“只显示两页、后面看不到” */
.app-list-scroll {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  min-height: min-content;
}

.app-grid {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.app-cell {
  position: relative;
  display: flex;
  align-items: center;
  padding: 12px 16px;
  border: 1px solid var(--tm-border);
  border-radius: 10px;
  margin-bottom: 6px;
  background: var(--tm-bg);
  cursor: pointer;
  transition: background var(--tm-transition), border-color var(--tm-transition), box-shadow var(--tm-transition);
}

.app-cell:last-of-type {
  margin-bottom: 0;
}

.app-cell:hover {
  background: var(--tm-bg-soft);
  border-color: var(--tm-primary);
  box-shadow: var(--tm-shadow-hover);
}

.app-cell:focus-visible {
  outline: 2px solid var(--tm-primary);
  outline-offset: 2px;
}

.app-cell.is-selected {
  background: rgba(0, 181, 120, 0.08);
  border-color: var(--tm-primary);
  box-shadow: 0 0 0 1px var(--tm-primary);
}

.app-cell.is-selected::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 4px;
  height: 28px;
  background: var(--tm-primary);
  border-radius: 0 2px 2px 0;
}

.app-cell__main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.app-cell__title {
  font-size: 14px;
  font-weight: 600;
  color: var(--tm-text);
  line-height: 1.3;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-cell__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--tm-muted);
}

.app-cell__id {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-item {
  display: flex;
  align-items: center;
  padding: 16px;
  margin-bottom: 12px;
  background: #fafafa;
  cursor: pointer;
}

.app-item:hover {
  background: #f0f0f0;
}

.app-item.is-selected {
  border: 1px solid #c0c0c0;
}

.app-icon {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  margin-right: 12px;
  background: #e8e8e8;
}

.app-info {
  flex: 1;
  min-width: 0;
}

.app-name {
  font-size: 14px;
  font-weight: 600;
  margin: 0 0 6px 0;
  color: var(--text-color);
}

.app-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.app-id {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.empty-config {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 280px;
  background: linear-gradient(180deg, var(--tm-bg) 0%, #f0fdf4 50%, #ecfdf5 100%);
  border-radius: 14px;
  border: 1px dashed rgba(0, 181, 120, 0.35);
}

.empty-config :deep(.el-empty__description) {
  margin-top: 12px;
}

.empty-config__text {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--tm-muted);
  max-width: 320px;
  line-height: 1.6;
}

.editor-shell {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
  animation: editor-shell-in 0.3s ease-out;
}

@keyframes editor-shell-in {
  from { opacity: 0; }
  to { opacity: 1; }
}



.step-scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 4px;
  display: flex;
  flex-direction: column;
}

.step-section {
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  box-shadow: var(--tm-shadow);
  padding: 18px 20px;
  transition: box-shadow var(--tm-transition);
}

.step-section__title {
  margin: 0 0 6px 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--tm-text);
  padding-bottom: 8px;
  border-bottom: 1px solid var(--tm-border);
}

.step-section__desc {
  margin: 0 0 16px 0;
  font-size: 12px;
  color: var(--tm-muted);
  line-height: 1.5;
}

.step-section--toolbar {
  padding: 14px 18px;
  margin-bottom: 14px;
  border-left: 4px solid var(--tm-primary);
  background: linear-gradient(90deg, rgba(0, 181, 120, 0.06) 0%, var(--tm-bg) 14px);
  border-radius: 0 12px 12px 0;
}

/* 基础信息：主栏 + 右侧说明，占满宽度、减少留白 */
.step-scroll--form {
  padding: 0;
}

.basic-info-layout {
  display: grid;
  grid-template-columns: 1fr 260px;
  gap: 20px;
  align-items: start;
  min-height: 100%;
  padding: 2px 0;
}

.basic-info-main {
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  box-shadow: var(--tm-shadow);
  padding: 22px 26px;
  min-width: 0;
}

.basic-info-head {
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--tm-border);
}

.basic-info__title {
  margin: 0 0 8px 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--tm-text);
  letter-spacing: -0.02em;
  font-family: var(--font-display);
  padding-left: 12px;
  border-left: 4px solid var(--tm-primary);
}

.basic-info__desc {
  margin: 0;
  font-size: 13px;
  color: var(--tm-muted);
  line-height: 1.55;
}

.basic-info-form {
  display: flex;
  flex-direction: column;
  gap: 0;
}

.basic-info-row {
  display: grid;
  gap: 0 20px;
}

.basic-info-row--pair {
  grid-template-columns: 1fr 1fr;
  margin-bottom: 18px;
}

.basic-info-row--full {
  grid-template-columns: 1fr;
  margin-bottom: 0;
}

.basic-info-field :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--tm-text);
  margin-bottom: 6px;
}

.basic-info-field :deep(.el-input__wrapper),
.basic-info-field :deep(.el-textarea__inner) {
  border-radius: 8px;
  transition: box-shadow var(--tm-transition);
}

.basic-info__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: -4px 0 10px;
  line-height: 1.5;
}

.basic-info-field-hint {
  font-size: 12px;
  color: var(--tm-muted, #64748b);
  margin-top: 6px;
  line-height: 1.5;
}

.basic-info-aside {
  position: sticky;
  top: 0;
}

.basic-info-tips {
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  box-shadow: var(--tm-shadow);
  padding: 18px 20px;
  border-left: 4px solid var(--tm-primary);
}

.basic-info-tips__title {
  font-size: 14px;
  font-weight: 600;
  color: var(--tm-text);
  margin-bottom: 10px;
  letter-spacing: -0.01em;
}

.basic-info-tips__list {
  margin: 0;
  padding-left: 1.1em;
  font-size: 12px;
  color: var(--tm-muted);
  line-height: 1.65;
}

.basic-info-tips__list li {
  margin-bottom: 6px;
}

.basic-info-tips__list li:last-child {
  margin-bottom: 0;
}

@media (max-width: 900px) {
  .basic-info-layout {
    grid-template-columns: 1fr;
  }

  .basic-info-aside {
    position: static;
  }

  .test-case-row {
    grid-template-columns: 28px 1fr auto;
  }

  .test-case-row .test-case-hint {
    grid-column: 2 / -1;
  }
}

@media (max-width: 600px) {
  .test-case-row {
    grid-template-columns: 28px 1fr auto;
    grid-template-rows: auto auto;
  }

  .test-case-row .test-case-row-index {
    grid-row: 1 / -1;
    align-self: start;
  }

  .test-case-row .test-case-question {
    grid-column: 2;
    grid-row: 1;
  }

  .test-case-row .test-case-hint {
    grid-column: 2;
    grid-row: 2;
  }

  .test-case-row .test-case-delete-btn {
    grid-row: 1 / -1;
    align-self: start;
  }
}

/* 协议步骤内只保留右侧步骤详情的单滚动，避免双滚动条 */
.step-scroll--protocol {
  overflow: hidden;
  padding: 0;
}

.step-scroll--template {
  padding: 0;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px 20px;
}

.form-grid :deep(.el-form-item) {
  margin-bottom: 0;
}

.form-grid :deep(.el-form-item__label) {
  font-weight: 600;
  color: var(--tm-text);
}

.form-grid :deep(.el-input__wrapper),
.form-grid :deep(.el-textarea__inner) {
  border-radius: 6px;
}


/* 标准协议 tab 内卡片占满高度，便于步骤列表内部滚动 */
.policy-section--protocol {
  height: 100%;
  border-radius: 12px;
  border-color: var(--tm-border);
  box-shadow: var(--tm-shadow);
  border-left: 4px solid var(--tm-primary);
  transition: box-shadow var(--tm-transition);
}

.policy-section--protocol:hover {
  box-shadow: var(--tm-shadow-hover);
}

.policy-section--protocol :deep(.el-card__body) {
  min-height: 0;
  overflow: hidden;
}

.task-manage-container :deep(.el-card) {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-radius: 12px;
  border-color: var(--tm-border);
}

.task-manage-container :deep(.el-card__body) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.policy-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.policy-header__left {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.policy-header__title {
  font-weight: 700;
  color: var(--tm-text);
}

.policy-header__right {
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: flex-end;
  min-width: 180px;
}

.policy-header__progress-text {
  font-size: 12px;
  color: var(--tm-muted);
}

.policy-tabs {
  flex: 1;
  min-height: 0;
}

.policy-tabs :deep(.el-tabs__content) {
  height: 100%;
}

.policy-tabs :deep(.el-tab-pane) {
  height: 100%;
}

.app-pagination {
  padding-top: 12px;
  flex-shrink: 0;
  display: flex;
  justify-content: center;
}

.template-toolbar {
  display: flex;
  gap: 10px;
  margin-bottom: 8px;
}

.template-step {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.template-hint {
  flex-shrink: 0;
  margin-bottom: 12px;
}

.template-id-hint {
  margin-bottom: 12px;
}

/* 模板配置三栏布局：节点库(左) | 画布(中) | 属性(右，选中节点时展开) — Canvas 设计：舞台感、层次 */
.template-canvas-layout {
  flex: 1;
  min-height: 0;
  min-height: 50vh;
  display: flex;
  overflow: hidden;
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  background: var(--tm-bg-soft);
  box-shadow: var(--tm-shadow);
}

.template-node-library-wrap {
  width: 220px;
  flex-shrink: 0;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--tm-border);
  background: var(--tm-bg);
}

.template-node-library-wrap .template-node-library {
  height: 100%;
  min-height: 0;
}

.template-canvas {
  flex: 1;
  min-width: 0;
  min-height: 0;
  position: relative;
  background: var(--tm-bg-soft);
  border-right: 1px solid var(--tm-border);
}

.template-property {
  width: 0;
  flex-shrink: 0;
  overflow: hidden;
  transition: width 0.25s ease, box-shadow 0.25s ease;
  border-left: 1px solid transparent;
  background: var(--card-bg);
}

.template-property.is-open {
  width: 360px;
  border-left-color: var(--tm-border);
  box-shadow: -8px 0 24px rgba(0, 0, 0, 0.06);
}

.template-property-inner {
  width: 360px;
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.drawer-header {
  padding: 14px 18px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid var(--tm-border);
  flex-shrink: 0;
  font-weight: 600;
  font-size: 14px;
  color: var(--tm-text);
  letter-spacing: -0.01em;
  background: linear-gradient(180deg, #f0fdf4 0%, var(--tm-bg) 100%);
}

.close-btn {
  cursor: pointer;
  padding: 6px;
  border-radius: 8px;
  transition: background var(--tm-transition), color var(--tm-transition);
}

.close-btn:hover {
  background: rgba(0, 181, 120, 0.12);
  color: var(--tm-primary);
}

.close-btn:focus-visible {
  outline: 2px solid var(--tm-primary);
  outline-offset: 2px;
}

.drawer-content {
  flex: 1;
  overflow: auto;
  padding: 14px;
  min-height: 0;
}

.answer-box {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.answer-box__header {
  margin: 0;
  padding: 18px 20px;
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  box-shadow: var(--tm-shadow);
}

.answer-box__title {
  margin: 0 0 6px 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--tm-text);
  padding-left: 12px;
  border-left: 4px solid var(--tm-primary);
}

.answer-box__desc {
  margin: 0;
  font-size: 13px;
  color: var(--tm-muted);
  line-height: 1.55;
}

.step-scroll--preview {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.answer-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.answer-meta {
  font-size: 12px;
  color: var(--tm-muted);
  display: flex;
  align-items: center;
  gap: 6px;
}

.answer-meta--row {
  flex-wrap: wrap;
  gap: 8px;
}

.answer-meta__item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.answer-meta__divider {
  color: var(--el-border-color);
  margin: 0 2px;
}

.answer-meta__types {
  max-width: 280px;
}

.answer-meta__types .answer-meta__value {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.answer-meta__label {
  color: var(--tm-muted);
}

.answer-meta__value {
  color: var(--tm-text);
  font-variant-numeric: tabular-nums;
}

.answer-empty {
  padding: 48px 28px;
  text-align: center;
  background: linear-gradient(180deg, #f0fdf4 0%, #ecfdf5 100%);
  border: 1px dashed rgba(0, 181, 120, 0.35);
  border-radius: 14px;
  transition: border-color var(--tm-transition), background var(--tm-transition);
}

.answer-empty__text {
  margin: 0 0 12px 0;
  font-size: 13px;
  color: var(--tm-muted);
}

.answer-preview-canvas {
  flex: 1;
  min-height: 320px;
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  overflow: hidden;
  background: var(--tm-bg-soft);
  box-shadow: var(--tm-shadow);
}

.answer-box__test-cases {
  margin-top: 16px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid var(--tm-border);
  box-shadow: var(--tm-shadow);
}

.test-case-expected-row {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--tm-border);
}

.test-case-expected-label {
  display: block;
  font-size: 13px;
  font-weight: 500;
  color: var(--tm-text);
  margin-bottom: 8px;
}

.test-case-expected-input {
  width: 100%;
}

.answer-box__test-cases :deep(.el-card__header) {
  padding: 14px 18px;
  background: linear-gradient(180deg, #f0fdf4 0%, var(--tm-bg-soft) 100%);
  border-bottom: 1px solid var(--tm-border);
}

.test-cases-card-header {
  display: flex;
  align-items: center;
  gap: 10px;
}

.test-cases-sync-btn {
  margin-left: auto;
}

.test-cases-card-icon {
  font-size: 18px;
  color: var(--tm-primary);
}

.test-cases-card-hint {
  font-size: 13px;
  color: var(--tm-muted);
  margin: 0 0 14px;
  line-height: 1.5;
  padding: 0 2px;
}

.test-cases-editor {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.test-case-group {
  padding: 14px;
  background: var(--tm-bg-soft);
  border: 1px solid var(--tm-border);
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.test-case-group-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.test-case-group-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--tm-text);
}

.test-case-group-actions {
  margin-top: 8px;
}

.test-case-row {
  display: grid;
  grid-template-columns: 28px auto 1fr;
  gap: 12px;
  align-items: center;
  padding: 12px 14px;
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 10px;
  transition: border-color var(--tm-transition), box-shadow var(--tm-transition);
}

.test-case-row:hover {
  border-color: var(--tm-primary);
  box-shadow: var(--tm-shadow-hover);
}

.test-case-row-index {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--tm-primary);
  background: rgba(0, 181, 120, 0.1);
  border-radius: 6px;
}

.test-case-var-name {
  font-size: 13px;
  color: var(--tm-text);
  min-width: 80px;
  flex-shrink: 0;
}

.test-case-suggested-value {
  min-width: 0;
}

.test-cases-empty-tip {
  font-size: 13px;
  color: var(--tm-muted);
  margin: 0;
  padding: 8px 0;
}

.test-case-question {
  min-width: 0;
}

.test-case-question :deep(.el-input__wrapper) {
  border-radius: 6px;
  transition: box-shadow 0.2s ease;
}

.test-case-question :deep(.el-input__wrapper:hover),
.test-case-question :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 2px var(--tm-primary) inset;
}

.test-case-hint {
  min-width: 0;
}

.test-case-hint :deep(.el-input__wrapper) {
  border-radius: 6px;
}

.test-case-delete-btn {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  transition: color 0.2s ease;
}

.test-case-delete-btn:hover {
  color: var(--el-color-danger);
}

.test-cases-add-btn {
  margin-top: 6px;
  border-style: dashed;
  border-width: 1px;
  border-color: var(--tm-primary);
  background: rgba(0, 181, 120, 0.08);
  color: var(--tm-primary);
  cursor: pointer;
  transition: background-color var(--tm-transition), border-color var(--tm-transition), color var(--tm-transition);
}

.test-cases-add-btn:hover {
  background: rgba(0, 181, 120, 0.15);
  border-color: var(--tm-primary-hover);
  color: var(--tm-primary-hover);
}

.answer-box__test-cases .basic-info__hint {
  margin-top: 0;
}

.answer-json-collapse {
  margin-top: 12px;
  border: none;
}

.answer-json-collapse :deep(.el-collapse-item__header) {
  font-size: 12px;
  color: var(--tm-muted);
  border-bottom: 1px solid var(--tm-border);
}

.answer-json-collapse :deep(.el-collapse-item__wrap) {
  border-bottom: none;
}

.answer-json-collapse :deep(.el-collapse-item__content) {
  padding: 8px 0 0 0;
}

.answer-box__textarea {
  font-family: ui-monospace, monospace;
  font-size: 12px;
}

.template-tip {
  margin: 0;
  font-size: 12px;
  color: var(--tm-muted);
  line-height: 1.55;
}

@media (prefers-reduced-motion: reduce) {
  .task-manage-container {
    --tm-transition: 0ms;
  }
  .editor-shell {
    animation: none;
  }
}
</style>
