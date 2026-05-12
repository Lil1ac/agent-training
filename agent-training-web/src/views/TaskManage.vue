<!--
  任务配置页：左侧任务列表（可从 Dify 添加），右侧四步配置（基础信息 / 模板 / 标准协议 / 答案图预览与发布）。
  路由：/workspace/task-manage
-->
<template>
  <div class="task-manage-container">
    <!-- 侧栏收起后的浮动展开按钮 -->
    <div v-if="taskListCollapsed" class="sidebar-expand-float" @click="taskListCollapsed = false" title="展开任务列表">
      <el-icon :size="16"><DArrowRight /></el-icon>
    </div>
    <div class="dashboard-grid" :class="{ 'task-list-collapsed': taskListCollapsed }">
      <aside class="grid-column left-column" aria-label="任务列表">
        <div class="glass-card full-height task-list-card">
          <header class="card-header task-list-card__header">
            <div class="card-header-actions">
              <template v-if="!taskListCollapsed">
                <el-button type="primary" size="small" :loading="taskListLoading" @click="fetchTaskList">刷新</el-button>
                <el-button size="small" @click="openAddFromDifyDialog">从 Dify 添加</el-button>
              </template>
              <el-button
                size="small"
                class="task-list-toggle-btn"
                :title="taskListCollapsed ? '展开任务列表' : '收起任务列表'"
                @click="taskListCollapsed = !taskListCollapsed"
              >
                <el-icon><component :is="DArrowLeft" /></el-icon>
              </el-button>
            </div>
          </header>

          <div v-show="!taskListCollapsed" class="search-bar task-list-card__search">
            <el-input v-model="searchQuery" placeholder="搜索任务名称..." clearable @keyup.enter="fetchTaskList" />
          </div>

          <div v-show="!taskListCollapsed" class="task-list-container" v-loading="taskListLoading">
            <div v-if="taskItems.length === 0 && !taskListLoading" class="empty-state">
              <el-empty description="暂无任务">
                <template #description>
                  <p class="empty-state-hint">点击「从 Dify 添加」从 Dify 应用创建任务</p>
                </template>
              </el-empty>
            </div>
            <template v-else>
              <div class="task-list-scroll">
                <div class="task-list">
                  <div v-for="row in taskItems" :key="row.id" class="task-cell"
                    :class="{ 'is-selected': task?.id === row.id }" role="button" tabindex="0"
                    :aria-pressed="task?.id === row.id ? 'true' : 'false'"
                    :aria-label="`选择任务 ${row.name}`"
                    @click="selectTask(row)" @keydown.enter.prevent="selectTask(row)" @keydown.space.prevent="selectTask(row)">
                    <div class="task-cell__main">
                      <div class="task-cell__title">{{ row.name || '未命名任务' }}</div>
                      <div class="task-cell__meta">
                        <el-tag size="small" :type="row.publishStatus === 'PUBLISHED' ? 'success' : 'info'">
                          {{ row.publishStatus === 'PUBLISHED' ? '已发布' : '草稿' }}
                        </el-tag>
                        <span v-if="row.difyAppName" class="task-cell__app">{{ row.difyAppName }}</span>
                      </div>
                    </div>
                    <el-button
                      class="task-cell__delete"
                      type="danger"
                      link
                      size="small"
                      :icon="Delete"
                      title="删除任务"
                      @click.stop="onDeleteTask(row)"
                    />
                  </div>
                </div>
              </div>
              <div v-if="taskTotal > taskPageSize" class="task-pagination">
                <Pagination
                  :total="taskTotal"
                  v-model:current-page="taskPage"
                  v-model:page-size="taskPageSize"
                  :page-sizes="[10, 20, 50]"
                  layout="prev, pager, next, sizes"
                />
              </div>
            </template>
          </div>
        </div>
      </aside>

      <!-- 从 Dify 添加任务弹窗 -->
      <el-dialog v-model="addFromDifyVisible" title="从 Dify 添加任务" width="520px" destroy-on-close
        @closed="addFromDifyClosed">
        <div class="add-from-dify-body">
          <p class="add-from-dify-hint">选择要关联的 Dify 应用，将创建或打开对应任务。</p>
          <div class="add-from-dify-list" v-loading="difyAppListLoading">
            <div v-if="difyAppItems.length === 0" class="add-from-dify-empty">
              <el-empty description="暂无 Dify 应用，请先在 Dify 控制台创建" />
            </div>
            <div v-else class="dify-app-options">
              <div v-for="app in difyAppItems" :key="app.id" class="dify-app-option"
                :class="{ 'is-selected': addFromDifySelectedId === app.id }"
                @click="addFromDifySelectedId = app.id">
                <span class="dify-app-option__name">{{ app.name }}</span>
                <el-tag size="small" :type="app.mode === 'workflow' ? 'success' : 'primary'">{{ app.mode }}</el-tag>
              </div>
            </div>
          </div>
        </div>
        <template #footer>
          <el-button @click="addFromDifyVisible = false">取消</el-button>
          <el-button type="primary" :loading="addFromDifySubmitting" :disabled="!addFromDifySelectedId"
            @click="confirmAddFromDify">确定</el-button>
        </template>
      </el-dialog>

      <main class="grid-column right-column">
        <div class="right-panel">
          <div class="right-panel__body" v-loading="taskLoading">
            <div v-if="!task" class="empty-config">
              <el-empty description="请选择左侧任务或从 Dify 添加" :image-size="100">
                <template #description>
                  <p class="empty-config__text">从左侧任务列表选择任务进行配置，或点击「从 Dify 添加」从 Dify 应用创建新任务。</p>
                </template>
              </el-empty>
            </div>
            <div v-else class="editor-shell">

              <!-- 任务介绍与操作栏，紧凑一行 -->
              <TaskHeader :task="task" :selected-app="null" :is-dirty="isDirty" :save-loading="saveLoading"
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
                            <el-form-item class="basic-info-field basic-info-field--desc">
                              <template #label>
                                <div class="basic-info-label-row">
                                  <span>任务描述</span>
                                  <el-button
                                    type="primary"
                                    link
                                    size="small"
                                    :icon="EditPen"
                                    @click="openDescriptionEditor"
                                  >
                                    Markdown 编辑器
                                  </el-button>
                                </div>
                              </template>
                              <div
                                class="desc-preview-card"
                                :class="{ 'is-empty': !form.description }"
                                role="button"
                                tabindex="0"
                                @click="openDescriptionEditor"
                                @keydown.enter.prevent="openDescriptionEditor"
                                @keydown.space.prevent="openDescriptionEditor"
                              >
                                <div v-if="form.description" class="desc-preview-card__body markdown-body" v-html="descriptionPreviewHtml" />
                                <div v-else class="desc-preview-card__empty">
                                  <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/><polyline points="10 9 9 9 8 9"/></svg>
                                  <span>点击此处使用 Markdown 编辑器撰写任务描述</span>
                                </div>
                                <div class="desc-preview-card__overlay">
                                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
                                  编辑
                                </div>
                              </div>
                              <div class="basic-info-field-hint">学生端将自动渲染 Markdown 为富文本展示，点击卡片或上方按钮即可编辑</div>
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
                            <li>Key 仅保存在本任务内，用于答案拉取。</li>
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
                              <PropertyPanel :node="selectedNode" :task-id="task?.id" :dify-app-mode="task?.difyAppMode" />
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
                    <!-- ====== 答案图预览 ====== -->
                    <div class="pv-block pv-block--answer">
                      <div class="pv-block-top">
                        <div class="pv-block-hd">
                          <span class="pv-block-hd__icon pv-block-hd__icon--answer">
                            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>
                          </span>
                          <div>
                            <h3 class="pv-block-hd__title">答案图预览</h3>
                            <p class="pv-block-hd__sub">Dify 发布态工作流，可查看完整结构与节点属性</p>
                          </div>
                        </div>
                        <el-button size="small" :disabled="!task" :loading="pullLoading" @click="pullAnswer()">
                          <el-icon><Refresh /></el-icon> 刷新答案
                        </el-button>
                      </div>

                      <div v-if="answerPreviewStats" class="pv-stats">
                        <div class="pv-stat">
                          <span class="pv-stat__val">{{ answerPreviewStats.nodeCount }}</span>
                          <span class="pv-stat__lbl">节点</span>
                        </div>
                        <div class="pv-stat">
                          <span class="pv-stat__val">{{ answerPreviewStats.edgeCount }}</span>
                          <span class="pv-stat__lbl">连线</span>
                        </div>
                        <div class="pv-stat">
                          <span class="pv-stat__val">{{ task?.difyGraphUpdatedAt ? formatAnswerTime(task.difyGraphUpdatedAt) : '-' }}</span>
                          <span class="pv-stat__lbl">更新时间</span>
                        </div>
                        <div v-if="answerPreviewStats.typeLabels" class="pv-stat pv-stat--wide">
                          <span class="pv-stat__val pv-stat__val--sm">{{ answerPreviewStats.typeLabels }}</span>
                          <span class="pv-stat__lbl">类型</span>
                        </div>
                      </div>

                      <div v-if="!hasAnswerGraph" class="pv-empty">
                        <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="0.8" stroke-linecap="round"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>
                        <p class="pv-empty__text">暂无答案图</p>
                        <p class="pv-empty__hint">点击右上角「刷新答案」拉取</p>
                      </div>
                      <div v-else class="pv-canvas">
                        <WorkflowCanvas v-if="showAnswerPreviewCanvas" :graph="answerGraphForPreview" :read-only="true" />
                      </div>
                    </div>

                    <!-- ====== 建议测试 ====== -->
                    <div class="pv-block">
                      <div class="pv-block-top">
                        <div class="pv-block-hd">
                          <span class="pv-block-hd__icon pv-block-hd__icon--test">
                            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M9 11l3 3L22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/></svg>
                          </span>
                          <div>
                            <h3 class="pv-block-hd__title">建议测试</h3>
                            <p class="pv-block-hd__sub">配置多组输入与预期输出，学生端可一键填入后运行并自检</p>
                          </div>
                        </div>
                        <div class="pv-block-top__extra">
                          <el-tag size="small" type="info" effect="light" round>可选</el-tag>
                          <el-button v-if="startNodeVariablesFromAnswer.length > 0 || isChatWorkflowTask" type="primary" size="small" plain @click="syncTestCasesFromStartNode">
                            <el-icon><Plus /></el-icon> 添加一组
                          </el-button>
                        </div>
                      </div>

                      <div v-if="startNodeVariablesFromAnswer.length > 0 || isChatWorkflowTask" class="pv-tc-wrap">
                        <div class="tc-table">
                          <div class="tc-row tc-row--head">
                            <span class="tc-cell tc-cell--idx">#</span>
                            <template v-if="isChatWorkflowTask">
                              <span class="tc-cell tc-cell--query">输入内容（对话）</span>
                            </template>
                            <template v-for="v in startNodeVariablesFromAnswer" :key="v.variable">
                              <span class="tc-cell tc-cell--var">{{ v.label || v.variable }}</span>
                            </template>
                            <span class="tc-cell tc-cell--out">预期输出</span>
                            <span class="tc-cell tc-cell--act"></span>
                          </div>
                          <div v-for="(_, gi) in form.testCaseGroups" :key="gi" class="tc-row">
                            <span class="tc-cell tc-cell--idx">{{ gi + 1 }}</span>
                            <template v-if="isChatWorkflowTask">
                              <span class="tc-cell tc-cell--query">
                                <el-input :model-value="getTestCaseGroupQuery(gi)" @update:model-value="setTestCaseGroupQuery(gi, $event)" placeholder="对话内容" size="small" />
                              </span>
                            </template>
                            <template v-for="v in startNodeVariablesFromAnswer" :key="v.variable">
                              <span class="tc-cell tc-cell--var">
                                <el-input :model-value="getTestCaseGroupInput(gi, v.variable)" @update:model-value="setTestCaseGroupInput(gi, v.variable, $event)" placeholder="可选" size="small" clearable />
                              </span>
                            </template>
                            <span class="tc-cell tc-cell--out">
                              <el-input :model-value="getTestCaseGroupExpectedOutput(gi)" @update:model-value="setTestCaseGroupExpectedOutput(gi, $event)" placeholder="参考答案（可选）" size="small" />
                            </span>
                            <span class="tc-cell tc-cell--act">
                              <button type="button" class="tc-del" title="删除此组" @click="removeTestCaseGroup(gi)">
                                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
                              </button>
                            </span>
                          </div>
                        </div>

                        <button type="button" class="tc-add" @click="addTestCaseGroup">
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>
                          新建测试组
                        </button>
                      </div>

                      <div v-else class="pv-empty">
                        <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="0.8" stroke-linecap="round"><path d="M9 5H7a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2"/><rect x="9" y="3" width="6" height="4" rx="1"/><path d="M9 12h6M9 16h6"/></svg>
                        <p class="pv-empty__text">暂无开始节点变量</p>
                        <p class="pv-empty__hint">请先刷新答案图，再点击上方按钮生成测试模板</p>
                      </div>
                    </div>

                    <!-- ====== 原始 JSON ====== -->
                    <div class="pv-raw" :class="{ expanded: rawExpanded }" @click="rawExpanded = !rawExpanded">
                      <div class="pv-raw__bar">
                        <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><polyline points="6 9 12 15 18 9"/></svg>
                        <span>查看原始数据（答案图 JSON）</span>
                      </div>
                      <div v-show="rawExpanded" class="pv-raw__body" @click.stop>
                        <el-input v-model="answerJson" type="textarea" :rows="12" readonly placeholder="答案图 JSON" class="pv-raw__input" />
                      </div>
                    </div>
                  </div>
                </template>
              </TaskEditorPanel>
            </div>
          </div>
        </div>
      </main>
    </div>
    <MarkdownEditorDialog
      v-model="descriptionEditorVisible"
      :content="form.description"
      title="编辑任务描述"
      @save="updateDescriptionFromEditor"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close, DArrowLeft, DArrowRight, Delete, Document, EditPen, Plus, Refresh } from '@element-plus/icons-vue'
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
import MarkdownEditorDialog from '@/components/common/MarkdownEditorDialog.vue'
import Pagination from '@/components/common/Pagination.vue'
import { useTaskStore } from '@/stores/taskStore'
import { renderMarkdown } from '@/utils/markdown'
import { generateDiff } from '@/utils/workflowSerializer'
import { DIFFICULTY_OPTIONS, TAG_OPTIONS } from '@/constants/studyPlan'

const taskStore = useTaskStore()

// ---------- 加载与 UI 状态 ----------
const taskLoading = ref(false)
const saveLoading = ref(false)
const pullLoading = ref(false)
const initFromAnswerLoading = ref(false)
const publishLoading = ref(false)
const refreshLoading = ref(false)

const task = ref<Task | null>(null)
const searchQuery = ref('')
const activeStep = ref(0)
// 仅通过顶部按钮收起/展开
const taskListCollapsed = ref(false)
const descriptionEditorVisible = ref(false)

// 任务列表（分页）
const taskListLoading = ref(false)
const taskItems = ref<Task[]>([])
const taskPage = ref(1)
const taskPageSize = ref(10)
const taskTotal = ref(0)

// 从 Dify 添加任务弹窗
const addFromDifyVisible = ref(false)
const difyAppItems = ref<DifyApp[]>([])
const difyAppListLoading = ref(false)
const addFromDifySelectedId = ref<string | null>(null)
const addFromDifySubmitting = ref(false)

const selectedNode = ref<any>(null)
const answerJson = ref('')
// 步骤 4 答案图画布延迟挂载，避免 Vue Flow viewport 未初始化告警
const showAnswerPreviewCanvas = ref(false)
const rawExpanded = ref(false)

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

const descriptionPreviewHtml = computed(() => renderMarkdown(form.description))

function openDescriptionEditor() {
  descriptionEditorVisible.value = true
}

function updateDescriptionFromEditor(value: string) {
  form.description = value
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

// 拉取任务列表（分页）
async function fetchTaskList() {
  taskListLoading.value = true
  try {
    const res = await taskManageApi.listPage({
      page: taskPage.value,
      pageSize: taskPageSize.value,
      keyword: searchQuery.value?.trim() || undefined
    })
    taskItems.value = Array.isArray((res as any)?.items) ? (res as any).items : []
    taskTotal.value = typeof (res as any)?.total === 'number' ? (res as any).total : 0
  } catch (e: any) {
    ElMessage.error(e?.message || '加载任务列表失败')
    taskItems.value = []
    taskTotal.value = 0
  } finally {
    taskListLoading.value = false
  }
}

// 搜索关键词变化时回到第一页
watch(searchQuery, () => {
  taskPage.value = 1
})

// 分页、每页条数或关键词变化时拉取列表
watch([taskPage, taskPageSize, searchQuery], () => {
  fetchTaskList()
}, { immediate: true })

// 删除任务
async function onDeleteTask(row: Task) {
  try {
    await ElMessageBox.confirm(
      `确定删除任务「${row.name || '未命名'}」？删除后不可恢复。`,
      '确认删除',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await taskManageApi.delete(row.id)
    if (task.value?.id === row.id) {
      task.value = null
      taskStore.setTaskData({ nodes: [], edges: [] }, undefined, [])
    }
    ElMessage.success('已删除')
    await fetchTaskList()
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  }
}

// 选择任务时的竞态防护：只应用与当前点击一致的结果
const selectedTaskIdForLoad = ref<string | null>(null)

const selectTask = async (taskItem: Task) => {
  const loadingId = taskItem.id
  selectedTaskIdForLoad.value = loadingId
  taskLoading.value = true
  selectedNode.value = null
  activeStep.value = 0
  task.value = null
  taskStore.setTaskData({ nodes: [], edges: [] }, undefined, [])
  try {
    const result = await taskManageApi.getById(loadingId)
    if (selectedTaskIdForLoad.value !== loadingId) return
    task.value = result
    hydrateFormFromTask()
    loadTemplateToCanvas()
    markBaseline()
  } catch (e: any) {
    if (selectedTaskIdForLoad.value === loadingId) {
      ElMessage.error(e?.message || '加载任务失败')
    }
  } finally {
    if (selectedTaskIdForLoad.value === loadingId) taskLoading.value = false
  }
}

// 从 Dify 添加任务：打开弹窗并拉取 Dify 应用列表
async function openAddFromDifyDialog() {
  addFromDifyVisible.value = true
  addFromDifySelectedId.value = null
  difyAppItems.value = []
  difyAppListLoading.value = true
  try {
    const res = await appApi.getAppPage({ page: 1, pageSize: 100 })
    difyAppItems.value = Array.isArray((res as any)?.items) ? (res as any).items : []
  } catch (e) {
    ElMessage.error('获取 Dify 应用列表失败')
  } finally {
    difyAppListLoading.value = false
  }
}

function addFromDifyClosed() {
  addFromDifySelectedId.value = null
  difyAppItems.value = []
}

// 确认从 Dify 添加：调用 fromApp，刷新任务列表并选中新任务
async function confirmAddFromDify() {
  const appId = addFromDifySelectedId.value
  if (!appId) return
  addFromDifySubmitting.value = true
  try {
    const created = await taskManageApi.fromApp({ difyAppId: appId })
    addFromDifyVisible.value = false
    await fetchTaskList()
    task.value = created
    hydrateFormFromTask()
    loadTemplateToCanvas()
    await pullAnswer({ silent: true })
    const graphObj = processGraphData(task.value?.templateGraph)
    const hasTemplateNodes = Array.isArray(graphObj?.nodes) && graphObj.nodes.length > 0
    if (!hasTemplateNodes) await initTemplateFromAnswer({ silent: true })
    markBaseline()
    ElMessage.success('已从 Dify 添加任务')
  } catch (e: any) {
    ElMessage.error(e?.message || '添加失败')
  } finally {
    addFromDifySubmitting.value = false
  }
}

const pullLatestTask = async () => {
  const difyAppId = task.value?.difyAppId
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
  const mode = (task.value?.difyAppMode ?? '').toString()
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
  --tm-primary: #00b578;
  --tm-primary-hover: #008f5e;
  --tm-text: var(--text-color);
  --tm-muted: var(--text-color-secondary);
  --tm-border: var(--card-border);
  --tm-bg: var(--card-bg);
  --tm-bg-soft: var(--panel-bg);
  --tm-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
  --tm-shadow-hover: 0 2px 8px rgba(0, 0, 0, 0.06);
  --tm-transition: 180ms ease;
  position: relative;
  padding: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-color);
  min-height: 0;
  overflow: hidden;
  font-family: 'Fira Sans', -apple-system, BlinkMacSystemFont, sans-serif;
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

.dashboard-grid.task-list-collapsed {
  grid-template-columns: 0 1fr;
}

.dashboard-grid.task-list-collapsed .left-column {
  overflow: hidden;
  min-width: 0;
}

.task-list-toggle-btn {
  flex-shrink: 0;
  width: 28px;
  padding: 0 4px;
}

/* 侧栏收起后浮动展开按钮 */
.sidebar-expand-float {
  position: absolute;
  left: 4px;
  top: 50%;
  transform: translateY(-50%);
  z-index: 10;
  width: 28px;
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 0 8px 8px 0;
  cursor: pointer;
  color: var(--tm-muted);
  transition: color var(--tm-transition), background var(--tm-transition), box-shadow var(--tm-transition);
}

.sidebar-expand-float:hover {
  color: var(--tm-primary);
  background: var(--tm-bg-soft);
  box-shadow: var(--tm-shadow-hover);
}

.grid-column {
  min-height: 0;
  overflow: hidden;
}

.glass-card {
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 10px;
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

/* 左侧任务列表卡片按内容高度，不撑满列高 */
.task-list-card {
  height: fit-content;
  max-height: 100%;
  align-self: start;
}

.task-list-card__header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  background: var(--tm-bg);
  border-bottom: 1px solid var(--tm-border);
}

.card-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.task-list-card__search {
  padding: 8px 14px 0;
}

/* ===== Right config panel ===== */
.right-panel {
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--tm-bg);
  border: 1px solid var(--tm-border);
  border-radius: 10px;
  overflow: hidden;
}

.right-panel__body {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding: 8px 14px 12px;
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

.task-list-container {
  flex: 0 1 auto;
  min-height: 0;
  padding: 10px 14px 14px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.task-list-scroll {
  overflow-y: auto;
  flex: 1;
  min-height: 0;
}

.task-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.task-cell {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid var(--tm-border);
  background: var(--tm-bg);
  cursor: pointer;
  transition: border-color var(--tm-transition), box-shadow var(--tm-transition);
}

.task-cell__delete {
  flex-shrink: 0;
  padding: 2px;
}

.task-cell__delete:hover {
  color: var(--el-color-danger);
}

.task-cell:hover {
  border-color: var(--tm-primary);
  box-shadow: var(--tm-shadow-hover);
}

.task-cell.is-selected {
  border-color: var(--tm-primary);
  background: var(--tm-bg);
  box-shadow: 0 0 0 2px rgba(0, 181, 120, 0.18);
}

.task-cell__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.task-pagination {
  padding-top: 12px;
  border-top: 1px solid var(--tm-border);
  margin-top: 8px;
}

.task-cell__title {
  font-weight: 600;
  color: var(--tm-text);
  font-size: 14px;
  line-height: 1.3;
}

.task-cell__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--tm-muted);
}

.task-cell__app {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 140px;
}

.empty-state-hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--tm-muted);
}

/* 从 Dify 添加任务弹窗 */
.add-from-dify-body {
  min-height: 200px;
}

.add-from-dify-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--tm-muted);
}

.add-from-dify-list {
  max-height: 320px;
  overflow-y: auto;
  border: 1px solid var(--tm-border);
  border-radius: 8px;
  padding: 8px;
}

.add-from-dify-empty {
  padding: 24px;
}

.dify-app-options {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.dify-app-option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--tm-border);
  cursor: pointer;
  transition: border-color var(--tm-transition), background var(--tm-transition);
}

.dify-app-option:hover {
  border-color: var(--tm-primary);
  background: var(--tm-bg-soft);
}

.dify-app-option.is-selected {
  border-color: var(--tm-primary);
  background: var(--tm-bg-soft);
}

.dify-app-option__name {
  font-weight: 500;
  color: var(--tm-text);
}

.empty-state {
  padding: 24px 16px;
  text-align: center;
}

.task-cell:focus-visible {
  outline: 2px solid var(--tm-primary);
  outline-offset: 2px;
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
  background: var(--tm-bg-soft);
  border-radius: 10px;
  border: 1px dashed var(--tm-border);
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
  gap: 6px;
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
  background: var(--tm-bg);
  border-radius: 0 10px 10px 0;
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
  font-size: 15px;
  font-weight: 600;
  color: var(--tm-text);
  letter-spacing: -0.02em;
  padding-left: 10px;
  border-left: 3px solid var(--tm-primary);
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

.basic-info-label-row {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.basic-info-field :deep(.el-input__wrapper),
.basic-info-field :deep(.el-textarea__inner) {
  border-radius: 8px;
  transition: box-shadow var(--tm-transition);
}

/* ===== 任务描述预览卡片 ===== */
.desc-preview-card {
  position: relative;
  min-height: 120px;
  max-height: 260px;
  overflow-y: auto;
  border: 1px solid var(--tm-border);
  border-radius: 10px;
  background: var(--tm-bg);
  cursor: pointer;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.desc-preview-card:hover {
  border-color: var(--tm-primary);
  box-shadow: 0 0 0 3px rgba(0, 181, 120, 0.1);
}

.desc-preview-card:focus-visible {
  outline: 2px solid var(--tm-primary);
  outline-offset: 2px;
}

.desc-preview-card.is-empty {
  display: flex;
  align-items: center;
  justify-content: center;
}

.desc-preview-card__body {
  padding: 14px 16px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-color-secondary);
}

.desc-preview-card__empty {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 20px 16px;
  font-size: 13px;
  color: var(--text-color-secondary);
}

.desc-preview-card__empty svg {
  flex-shrink: 0;
  color: var(--text-color-secondary);
}

.desc-preview-card__overlay {
  position: absolute;
  top: 8px;
  right: 8px;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  font-size: 11px;
  font-weight: 500;
  color: var(--text-color-secondary);
  background: var(--card-bg);
  border: 1px solid var(--tm-border);
  border-radius: 6px;
  opacity: 0;
  transition: opacity 0.2s ease;
  pointer-events: none;
  backdrop-filter: blur(4px);
}

.desc-preview-card:hover .desc-preview-card__overlay {
  opacity: 1;
}

/* 预览卡片内的 Markdown 排版 */
.desc-preview-card__body :deep(h1) {
  font-size: 1.3em;
  font-weight: 700;
  margin: 0 0 10px;
  color: var(--text-color);
}

.desc-preview-card__body :deep(h2) {
  font-size: 1.1em;
  font-weight: 600;
  margin: 14px 0 8px;
  color: var(--text-color);
}

.desc-preview-card__body :deep(h3) {
  font-size: 1em;
  font-weight: 600;
  margin: 12px 0 6px;
  color: var(--text-color-secondary);
}

.desc-preview-card__body :deep(p) {
  margin: 0 0 8px;
}

.desc-preview-card__body :deep(p:last-child) {
  margin-bottom: 0;
}

.desc-preview-card__body :deep(ul),
.desc-preview-card__body :deep(ol) {
  margin: 0 0 8px;
  padding-left: 1.5em;
}

.desc-preview-card__body :deep(li) {
  margin-bottom: 2px;
}

.desc-preview-card__body :deep(strong) {
  font-weight: 600;
  color: var(--text-color);
}

.desc-preview-card__body :deep(blockquote) {
  margin: 0 0 10px;
  padding: 6px 12px;
  border-left: 3px solid var(--tm-primary);
  background: rgba(0, 181, 120, 0.04);
  border-radius: 0 4px 4px 0;
  color: var(--text-color-secondary);
}

.desc-preview-card__body :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
  font-size: 0.9em;
  padding: 1px 5px;
  border-radius: 3px;
  background: var(--panel-bg);
  color: #e11d48;
}

.desc-preview-card__body :deep(pre) {
  margin: 0 0 10px;
  padding: 12px;
  border-radius: 6px;
  background: #1e293b;
  overflow-x: auto;
}

.desc-preview-card__body :deep(pre code) {
  background: none;
  color: var(--code-text-dark, #e2e8f0);
  padding: 0;
}

.desc-preview-card__body :deep(a) {
  color: var(--tm-primary);
  text-decoration: none;
}

.desc-preview-card__body :deep(table) {
  width: 100%;
  margin: 0 0 10px;
  border-collapse: collapse;
  font-size: 0.9em;
}

.desc-preview-card__body :deep(th),
.desc-preview-card__body :deep(td) {
  border: 1px solid var(--card-border);
  padding: 6px 10px;
  text-align: left;
}

.desc-preview-card__body :deep(th) {
  background: var(--panel-bg);
  font-weight: 600;
  color: var(--text-color-secondary);
}

.basic-info__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: -4px 0 10px;
  line-height: 1.5;
}

.basic-info-field-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--text-color-secondary);
  margin-top: 8px;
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
  background: var(--tm-bg);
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

/* ===== Step 4: Preview & Publish ===== */
.step-scroll--preview {
  display: flex;
  flex-direction: column;
  min-height: 0;
  gap: 14px;
}

/* ── Block card ── */
.pv-block {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  overflow: hidden;
}

.pv-block--answer {
  border-left: 3px solid var(--tm-primary, #00b578);
}

/* ── Block top bar ── */
.pv-block-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--card-border);
}

.pv-block-hd {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.pv-block-hd__icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 7px;
  flex-shrink: 0;
}

.pv-block-hd__icon--answer {
  color: var(--tm-primary, #00b578);
  background: rgba(0, 181, 120, 0.08);
}

.pv-block-hd__icon--test {
  color: var(--el-color-success);
  background: rgba(34, 197, 94, 0.08);
}

.pv-block-hd__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
}

.pv-block-hd__sub {
  margin: 1px 0 0;
  font-size: 11px;
  color: var(--text-color-secondary);
  line-height: 1.4;
}

.pv-block-top__extra {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

/* ── Stats row ── */
.pv-stats {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 8px 14px;
  border-bottom: 1px solid var(--card-border);
  background: var(--panel-bg);
  flex-wrap: wrap;
}

.pv-stat {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.pv-stat--wide {
  max-width: 260px;
  min-width: 0;
}

.pv-stat__val {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color);
  font-variant-numeric: tabular-nums;
}

.pv-stat__val--sm {
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pv-stat__lbl {
  font-size: 10px;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

/* ── Empty state ── */
.pv-empty {
  padding: 36px 20px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  color: var(--text-color-secondary);
}

.pv-empty__text {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-color);
}

.pv-empty__hint {
  margin: 0;
  font-size: 11px;
  color: var(--text-color-secondary);
}

/* ── Canvas ── */
.pv-canvas {
  height: 380px;
  border-top: 1px solid var(--card-border);
  overflow: hidden;
  background: var(--panel-bg);
}

/* ── Test case wrapper ── */
.pv-tc-wrap {
  padding: 8px 12px 10px;
}

/* ── Test case table ── */
.tc-table {
  border: 1px solid var(--card-border);
  border-radius: 8px;
  overflow: hidden;
  margin-bottom: 8px;
}

.tc-row {
  display: flex;
  align-items: stretch;
  gap: 0;
}

.tc-row + .tc-row {
  border-top: 1px solid var(--card-border);
}

.tc-row--head {
  background: var(--panel-bg);
}

.tc-row--head .tc-cell {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  padding: 6px 8px;
  text-transform: none;
  letter-spacing: 0;
}

/* ── Table cells ── */
.tc-cell {
  display: flex;
  align-items: center;
  padding: 5px 8px;
  font-size: 12px;
  color: var(--text-color);
  min-width: 0;
}

.tc-cell--idx {
  width: 36px;
  flex-shrink: 0;
  justify-content: center;
  font-weight: 700;
  font-size: 11px;
  color: var(--text-color-secondary);
  background: var(--panel-bg);
  border-right: 1px solid var(--card-border);
}

.tc-row--head .tc-cell--idx {
  color: var(--text-color-secondary);
}

.tc-cell--query,
.tc-cell--var,
.tc-cell--out {
  flex: 1;
  min-width: 100px;
}

.tc-cell--query {
  min-width: 140px;
}

.tc-cell--act {
  width: 32px;
  flex-shrink: 0;
  justify-content: center;
  padding: 0;
}

.tc-del {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  padding: 0;
  color: var(--text-color-secondary);
  background: transparent;
  border: none;
  border-radius: 4px;
  cursor: pointer;
  transition: color 0.15s ease, background 0.15s ease;
}

.tc-del:hover {
  color: var(--el-color-danger);
  background: rgba(255, 77, 79, 0.08);
}

/* ── Add test case button ── */
.tc-add {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  width: 100%;
  padding: 7px 16px;
  font-size: 12px;
  font-weight: 500;
  color: var(--tm-primary, #00b578);
  background: transparent;
  border: 1px dashed var(--tm-primary, #00b578);
  border-radius: 7px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.tc-add:hover {
  background: rgba(0, 181, 120, 0.06);
}

/* ── Raw JSON collapsible ── */
.pv-raw {
  border: 1px dashed var(--card-border);
  border-radius: 8px;
  overflow: hidden;
  cursor: pointer;
  user-select: none;
  transition: border-color 0.15s ease;
}

.pv-raw:hover {
  border-color: var(--tm-primary, #00b578);
}

.pv-raw__bar {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 9px 14px;
  font-size: 12px;
  color: var(--text-color-secondary);
  transition: color 0.15s ease;
}

.pv-raw__bar:hover {
  color: var(--text-color);
}

.pv-raw__bar svg {
  flex-shrink: 0;
  transition: transform 0.2s ease;
}

.pv-raw.expanded .pv-raw__bar svg {
  transform: rotate(180deg);
}

.pv-raw__body {
  padding: 0 14px 12px;
}

.pv-raw__input {
  font-family: ui-monospace, SFMono-Regular, monospace;
  font-size: 12px;
}

.pv-raw__input :deep(.el-textarea__inner) {
  border-radius: 7px;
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
