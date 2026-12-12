<!--
  任务配置页：左侧创建和选择任务，右侧编辑基础信息、模板、标准协议并预览发布。
  路由：/workspace/task-manage
-->
<template>
  <div class="task-manage-container">
    <button v-if="taskListCollapsed" type="button" class="reopen-task-list" @click="taskListCollapsed = false">
      <el-icon><DArrowRight /></el-icon> 任务列表
    </button>
    <div class="dashboard-grid" :class="{ 'task-list-collapsed': taskListCollapsed }">
      <aside class="grid-column left-column" aria-label="任务列表">
        <div class="glass-card full-height task-list-card">
          <header class="card-header task-list-card__header">
            <h2 class="task-list-heading">任务列表 <span>{{ taskTotal }}</span></h2>
            <div class="card-header-actions">
              <template v-if="!taskListCollapsed">
                <el-button type="primary" size="small" :icon="Plus" :disabled="taskOperationsPending" @click="createTaskVisible = true">创建任务</el-button>
                <el-button class="task-list-refresh-btn" size="small" :icon="Refresh" :loading="taskListLoading"
                  title="刷新任务列表" aria-label="刷新任务列表" @click="fetchTaskList" />
              </template>
              <el-button
                size="small"
                class="task-list-toggle-btn"
                aria-label="收起任务列表"
                :title="taskListCollapsed ? '展开任务列表' : '收起任务列表'"
                @click="taskListCollapsed = !taskListCollapsed"
              >
                <el-icon><component :is="DArrowLeft" /></el-icon>
              </el-button>
            </div>
            <div v-if="!taskListCollapsed" class="card-header-actions">
              <el-button size="small" :loading="importingGraph" @click="graphFileInput?.click()">导入工作流</el-button>
              <input ref="graphFileInput" type="file" accept=".json,application/json" hidden @change="importGraphTask" />
              <el-button size="small" @click="openAddFromDifyDialog">从 Dify 添加</el-button>
            </div>
          </header>

          <div v-show="!taskListCollapsed" class="search-bar task-list-card__search">
            <el-input v-model="searchQuery" aria-label="搜索任务名称" placeholder="搜索任务名称" clearable @keyup.enter="fetchTaskList" />
          </div>

          <div v-show="!taskListCollapsed" class="task-list-container" v-loading="taskListLoading">
            <div v-if="taskItems.length === 0 && !taskListLoading" class="empty-state">
              <el-empty description="暂无任务" />
            </div>
            <template v-else>
              <div class="task-list-scroll">
                <div class="task-list">
                  <div v-for="row in taskItems" :key="row.id" class="task-cell"
                    :class="{ 'is-selected': task?.id === row.id }" role="button" tabindex="0"
                    :aria-pressed="task?.id === row.id ? 'true' : 'false'"
                    :aria-label="`选择任务 ${row.name}`"
                    @click="selectTask(row)" @keydown.enter.self.prevent="selectTask(row)" @keydown.space.self.prevent="selectTask(row)">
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

      <TaskConfigCreateDialog v-model="createTaskVisible" :before-create="confirmTaskSwitchForCreate" @created="openCreatedTask" />

      <!-- 从 Dify 添加任务弹窗 -->
      <el-dialog v-model="addFromDifyVisible" title="从 Dify 添加任务" width="min(520px, 94vw)" destroy-on-close
        @closed="addFromDifyClosed">
        <div class="add-from-dify-body">
          <p class="add-from-dify-hint">选择要关联的 Dify 应用，将创建或打开对应任务。</p>
          <div class="add-from-dify-list" v-loading="difyAppListLoading">
            <div v-if="difyAppItems.length === 0" class="add-from-dify-empty">
              <el-empty description="暂无 Dify 应用，请先在 Dify 控制台创建" />
            </div>
            <div v-else class="dify-app-options">
              <button v-for="app in difyAppItems" type="button" :aria-pressed="addFromDifySelectedId === app.id" :key="app.id" class="dify-app-option"
                :class="{ 'is-selected': addFromDifySelectedId === app.id }"
                @click="addFromDifySelectedId = app.id">
                <span class="dify-app-option__name">{{ app.name }}</span>
                <el-tag size="small" :type="app.mode === 'workflow' ? 'success' : 'primary'">{{ app.mode }}</el-tag>
              </button>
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
              <el-empty :description="taskItems.length ? '请选择左侧任务' : '暂无选中的任务'" :image-size="100">
                <el-button v-if="taskListCollapsed" type="primary" :disabled="taskOperationsPending" @click="createTaskVisible = true">创建任务</el-button>
              </el-empty>
            </div>
            <div v-else class="editor-shell">

              <!-- 任务介绍与操作栏，紧凑一行 -->
              <TaskHeader :task="task" :selected-app="null" :is-dirty="isDirty" :save-loading="saveLoading"
                :publish-loading="publishLoading" :refresh-loading="refreshLoading" @save="saveAll"
                @publish="publishTask" @unpublish="unpublishTask" @pull-latest="pullLatestTask" @reset="resetToSnapshot" />

              <!-- 流程条 -->
              <TaskSteps :model-value="activeStep" @request-change="handleStepChange" />

              <!-- 任务编辑面板 -->
              <TaskEditorPanel :step="activeStep">
                <template #step1>
                  <div class="step-scroll step-scroll--form">
                    <div class="basic-info-layout">
                      <div class="basic-info-main">
                        <div class="basic-info-head">
                          <div>
                            <h3 class="basic-info__title">基础信息</h3>
                          </div>
                        </div>
                        <el-form :model="form" label-position="top" class="basic-info-form">
                          <div class="basic-info-grid">
                            <el-form-item label="任务名称" class="basic-info-field">
                              <el-input v-model="form.name" placeholder="请输入任务名称" />
                            </el-form-item>
                            <el-form-item label="难度" class="basic-info-field">
                              <el-select v-model="form.difficulty" placeholder="请选择难度" style="width: 100%">
                                <el-option v-for="opt in DIFFICULTY_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
                              </el-select>
                            </el-form-item>
                            <el-form-item label="任务类型" class="basic-info-field">
                              <el-select v-model="form.taskType" placeholder="请选择任务类型" style="width: 100%" clearable>
                                <el-option label="智能对话" value="智能对话" />
                                <el-option label="知识问答" value="知识问答" />
                                <el-option label="插件工具" value="插件工具" />
                                <el-option label="流程编排" value="流程编排" />
                                <el-option label="基础功能" value="基础功能" />
                              </el-select>
                            </el-form-item>
                            <el-form-item label="任务标签" class="basic-info-field">
                              <el-select v-model="form.tags" multiple placeholder="多选，如循环、对话、工具调用" style="width: 100%">
                                <el-option v-for="opt in TAG_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
                              </el-select>
                            </el-form-item>
                          </div>

                          <div class="basic-info-description">
                            <el-form-item class="basic-info-field">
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
                                  <span>添加任务描述</span>
                                </div>
                                <div class="desc-preview-card__overlay">
                                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
                                  编辑
                                </div>
                              </div>
                            </el-form-item>
                          </div>

                        </el-form>
                      </div>
                    </div>
                  </div>
                </template>

                <template #step2>
                  <div class="step-scroll step-scroll--template">
                    <div class="template-step">
                      <div class="step-section step-section--toolbar">
                        <div class="template-toolbar">
                          <button type="button" class="template-library-toggle" :aria-expanded="templateLibraryOpen"
                            @click="templateLibraryOpen = !templateLibraryOpen; selectedNode = null">节点库</button>
                          <el-button v-if="task?.difyAppId" size="small" :loading="initFromAnswerLoading"
                            @click="onClickInitTemplateFromAnswer">用答案覆盖模板</el-button>
                          <el-button size="small" type="primary" :disabled="!task" @click="saveTemplate">保存模板</el-button>
                        </div>
                        <p class="template-tip">在画布上编辑学生使用的初始模板，完成后保存。</p>
                      </div>

                      <div class="template-canvas-layout" :class="{ 'library-open': templateLibraryOpen }">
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
                              <button type="button" class="close-btn" aria-label="关闭属性配置" @click="selectedNode = null">
                                <el-icon><Close /></el-icon>
                              </button>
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
                            <p v-if="task?.difyAppId" class="pv-block-hd__sub">查看从 Dify 同步的工作流结构与节点属性</p>
                            <p v-else class="pv-block-hd__sub">本地导入的任务使用学生提交的工作流执行</p>
                          </div>
                        </div>
                        <el-button v-if="task?.difyAppId" size="small" :loading="pullLoading" @click="pullAnswer()">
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

                    <GenericGradingEditor
                      v-model="genericGradingConfig"
                      :disabled="taskOperationsPending"
                      :unavailable="genericGradingUnavailable"
                      :load-failed="genericGradingLoadFailed"
                      :task-id="task.id"
                      :inputs="genericGradingInputs"
                      :outputs="genericGradingOutputs"
                      :retrieval-nodes="genericGradingRetrievalNodes"
                      @reload="loadGenericGradingConfig"
                    />
                    <MeetingNotesGradingEditor
                      v-if="canConfigureMeetingNotesGrading || gradingConfig?.enabled || gradingDirty"
                      v-model="gradingConfig"
                      :disabled="saveLoading || publishLoading"
                      :unavailable="!canConfigureMeetingNotesGrading"
                      :load-failed="gradingLoadFailed"
                      :reference-graph="gradingReferenceGraph"
                      @reload="loadGradingConfig"
                    />
                    <KnowledgeQaGradingEditor
                      v-if="canConfigureKnowledgeQaGrading || knowledgeGradingConfig?.enabled || knowledgeGradingDirty"
                      v-model="knowledgeGradingConfig"
                      :disabled="taskOperationsPending"
                      :unavailable="!canConfigureKnowledgeQaGrading"
                      :load-failed="knowledgeGradingLoadFailed"
                      :task-id="task?.id"
                      @reload="loadKnowledgeGradingConfig"
                    />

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
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Close, DArrowLeft, DArrowRight, Delete, EditPen, Plus, Refresh } from '@element-plus/icons-vue'
import appApi from '@/api/appApi'
import taskManageApi, { type GenericGradingConfig, type KnowledgeQaGradingConfig, type MeetingNotesGradingConfig } from '@/api/taskManageApi'
import type { DifyApp, Task, TaskTestCaseGroup } from '@/api/types'
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import StandardProtocolEditor from '@/components/task-manage/config/StandardProtocolEditor.vue'
import TaskConfigCreateDialog from '@/components/task-manage/config/TaskConfigCreateDialog.vue'
import MeetingNotesGradingEditor from '@/components/task-manage/config/MeetingNotesGradingEditor.vue'
import GenericGradingEditor from '@/components/task-manage/config/GenericGradingEditor.vue'
import KnowledgeQaGradingEditor from '@/components/task-manage/config/KnowledgeQaGradingEditor.vue'
import TaskHeader from '@/components/task-manage/layout/TaskHeader.vue'
import TaskSteps from '@/components/task-manage/layout/TaskSteps.vue'
import TaskEditorPanel from '@/components/task-manage/layout/TaskEditorPanel.vue'
import MarkdownEditorDialog from '@/components/common/MarkdownEditorDialog.vue'
import Pagination from '@/components/common/Pagination.vue'
import { useTaskStore } from '@/stores/taskStore'
import { renderMarkdown } from '@/utils/markdown'
import { generateDiff } from '@/utils/workflowSerializer'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import {
  getGraphPayload,
  mergeGraphData,
  parseTaskGraphData,
  toGraphNodeOptions
} from '@/components/task-manage/graph/taskTemplateGraph'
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
const createTaskVisible = ref(false)
const graphFileInput = ref<HTMLInputElement | null>(null)
const importingGraph = ref(false)
const searchQuery = ref('')
const activeStep = ref(0)
// 仅通过顶部按钮收起/展开
const taskListCollapsed = ref(false)
const templateLibraryOpen = ref(false)

// 窄屏同时保留两栏会挤压画布，选中任务后将当前区域切到编辑器。
function showSelectedTask() {
  templateLibraryOpen.value = false
  if (window.matchMedia('(max-width: 820px)').matches) taskListCollapsed.value = true
}
const descriptionEditorVisible = ref(false)

// 任务列表（分页）
const taskListLoading = ref(false)
const taskItems = ref<Task[]>([])
const taskPage = ref(1)
const taskPageSize = ref(10)
const taskTotal = ref(0)
let taskListRequestId = 0

// 从 Dify 添加任务弹窗
const addFromDifyVisible = ref(false)
const difyAppItems = ref<DifyApp[]>([])
const difyAppListLoading = ref(false)
const addFromDifySelectedId = ref<string | null>(null)
const addFromDifySubmitting = ref(false)
const taskOperationsPending = computed(() => taskLoading.value || saveLoading.value || pullLoading.value ||
  initFromAnswerLoading.value || publishLoading.value || refreshLoading.value || importingGraph.value ||
  addFromDifySubmitting.value)

const selectedNode = ref<any>(null)
const answerJson = ref('')
// 步骤 4 答案图画布延迟挂载，避免 Vue Flow viewport 未初始化告警
const showAnswerPreviewCanvas = ref(false)
const rawExpanded = ref(false)

const baselineTaskSnapshot = ref<any>(null)
const baselineComparable = ref<string>('')
const gradingConfig = ref<MeetingNotesGradingConfig | null>(null)
const savedGradingConfig = ref<MeetingNotesGradingConfig | null>(null)
const gradingLoadFailed = ref(false)
let gradingRequest: AbortController | undefined
const knowledgeGradingConfig = ref<KnowledgeQaGradingConfig | null>(null)
const savedKnowledgeGradingConfig = ref<KnowledgeQaGradingConfig | null>(null)
const knowledgeGradingLoadFailed = ref(false)
let knowledgeGradingRequest: AbortController | undefined
const genericGradingConfig = ref<GenericGradingConfig | null>(null)
const savedGenericGradingConfig = ref<GenericGradingConfig | null>(null)
const genericGradingLoadFailed = ref(false)
let genericGradingRequest: AbortController | undefined

const gradingDirty = computed(() => gradingConfig.value !== null &&
  stableStringify(gradingConfig.value) !== stableStringify(savedGradingConfig.value))
const knowledgeGradingDirty = computed(() => knowledgeGradingConfig.value !== null &&
  stableStringify(knowledgeGradingConfig.value) !== stableStringify(savedKnowledgeGradingConfig.value))
const genericGradingDirty = computed(() => genericGradingConfig.value !== null &&
  stableStringify(genericGradingConfig.value) !== stableStringify(savedGenericGradingConfig.value))

async function loadGradingConfig() {
  const id = task.value?.id
  if (!id || gradingConfig.value) return
  gradingRequest?.abort()
  const request = new AbortController()
  gradingRequest = request
  gradingLoadFailed.value = false
  try {
    const config = await taskManageApi.getMeetingNotesGrading(id, request.signal)
    if (request.signal.aborted || task.value?.id !== id) return
    savedGradingConfig.value = config
    gradingConfig.value = deepClone(config)
  } catch {
    if (!request.signal.aborted && task.value?.id === id) gradingLoadFailed.value = true
  }
}

async function loadKnowledgeGradingConfig() {
  const id = task.value?.id
  if (!id || knowledgeGradingConfig.value) return
  knowledgeGradingRequest?.abort()
  const request = new AbortController()
  knowledgeGradingRequest = request
  knowledgeGradingLoadFailed.value = false
  try {
    const config = await taskManageApi.getKnowledgeQaGrading(id, request.signal)
    if (request.signal.aborted || task.value?.id !== id) return
    savedKnowledgeGradingConfig.value = config
    knowledgeGradingConfig.value = deepClone(config)
  } catch {
    if (!request.signal.aborted && task.value?.id === id) knowledgeGradingLoadFailed.value = true
  }
}

async function loadGenericGradingConfig() {
  const id = task.value?.id
  if (!id || genericGradingConfig.value) return
  genericGradingRequest?.abort()
  const request = new AbortController()
  genericGradingRequest = request
  genericGradingLoadFailed.value = false
  try {
    const config = await taskManageApi.getGenericGrading(id, request.signal)
    if (request.signal.aborted || task.value?.id !== id) return
    savedGenericGradingConfig.value = config
    genericGradingConfig.value = deepClone(config)
  } catch {
    if (!request.signal.aborted && task.value?.id === id) genericGradingLoadFailed.value = true
  }
}

watch([() => task.value?.id, activeStep], ([id, step], [previousId]) => {
  if (id !== previousId) {
    gradingRequest?.abort()
    gradingConfig.value = null
    savedGradingConfig.value = null
    gradingLoadFailed.value = false
    knowledgeGradingRequest?.abort()
    knowledgeGradingConfig.value = null
    savedKnowledgeGradingConfig.value = null
    knowledgeGradingLoadFailed.value = false
    genericGradingRequest?.abort()
    genericGradingConfig.value = null
    savedGenericGradingConfig.value = null
    genericGradingLoadFailed.value = false
  }
  if (step === 3) {
    void loadGradingConfig()
    void loadKnowledgeGradingConfig()
    void loadGenericGradingConfig()
  }
})
onBeforeUnmount(() => {
  gradingRequest?.abort()
  knowledgeGradingRequest?.abort()
  genericGradingRequest?.abort()
})

// 节点与连线共用同一变更判断，保存全部和离开页面提示保持一致。
const canvasDirty = computed(() => taskStore.hasGraphChanges)

// 当前表单+模板的可比较快照，用于脏检查
function buildComparable() {
  return {
    name: form.name,
    description: form.description,
    difficulty: form.difficulty,
    tags: form.tags,
    sortOrder: form.sortOrder,
    taskType: form.taskType,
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
const taskDraftDirty = computed(() => {
  if (!task.value) return false
  const current = stableStringify(buildComparable())
  return (baselineComparable.value && current !== baselineComparable.value) || canvasDirty.value
})
const isDirty = computed(() => taskDraftDirty.value || gradingDirty.value || knowledgeGradingDirty.value || genericGradingDirty.value)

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
  standardStepProtocol: null as any,
  testCases: [] as { question: string; hint?: string }[],
  /** 多组建议测试：每组一组输入 + 一个预期输出 */
  testCaseGroups: [] as TaskTestCaseGroup[]
})

// 拉取任务列表（分页）
async function fetchTaskList() {
  const requestId = ++taskListRequestId
  taskListLoading.value = true
  try {
    const res = await taskManageApi.listPage({
      page: taskPage.value,
      pageSize: taskPageSize.value,
      keyword: searchQuery.value?.trim() || undefined
    })
    // 创建后主动刷新任务列表，旧分页或搜索结果不能覆盖本次列表。
    if (requestId !== taskListRequestId) return
    taskItems.value = Array.isArray((res as any)?.items) ? (res as any).items : []
    taskTotal.value = typeof (res as any)?.total === 'number' ? (res as any).total : 0
  } catch (e: any) {
    if (requestId !== taskListRequestId) return
    ElMessage.error(e?.message || '加载任务列表失败')
    taskItems.value = []
    taskTotal.value = 0
  } finally {
    if (requestId === taskListRequestId) taskListLoading.value = false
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

async function confirmTaskSwitchForCreate(): Promise<boolean> {
  if (!isDirty.value) return true
  try {
    await ElMessageBox.confirm('创建后将打开新草稿，当前任务未保存的改动将丢失。', '当前任务尚未保存', {
      confirmButtonText: '继续创建',
      cancelButtonText: '返回',
      type: 'warning'
    })
    return true
  } catch {
    return false
  }
}

function openCreatedTask(created: Task) {
  // 创建响应已经包含完整草稿，直接加载，避免列表请求与任务详情请求交错覆盖。
  selectedTaskIdForLoad.value = null
  taskLoading.value = false
  selectedNode.value = null
  activeStep.value = 0
  task.value = created
  showSelectedTask()
  hydrateFormFromTask()
  loadTemplateToCanvas()
  markBaseline()
  void fetchTaskList()
  ElMessage.success('任务草稿已创建')
}

const selectTask = async (taskItem: Pick<Task, 'id'>) => {
  const loadingId = taskItem.id
  if (saveLoading.value || publishLoading.value) return
  if (gradingDirty.value || knowledgeGradingDirty.value || genericGradingDirty.value) {
    try {
      await ElMessageBox.confirm('切换后会丢失当前未保存的判题配置。', '判题配置尚未保存', {
        confirmButtonText: '继续切换', cancelButtonText: '返回', type: 'warning'
      })
    } catch { return }
  }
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
    showSelectedTask()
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

const route = useRoute()
watch(() => route.query.taskId, (id) => {
  if (typeof id === 'string' && id && id !== task.value?.id) void selectTask({ id })
}, { immediate: true })

async function importGraphTask(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  importingGraph.value = true
  try {
    const { name, mode, graph } = JSON.parse(await file.text())
    const created = await taskManageApi.fromGraph({ name, mode, graph })
    await fetchTaskList()
    await selectTask(created)
    ElMessage.success('已导入工作流')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导入工作流失败')
  } finally {
    importingGraph.value = false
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
    showSelectedTask()
    hydrateFormFromTask()
    loadTemplateToCanvas()
    await pullAnswer({ silent: true })
    const graphObj = getGraphPayload(task.value?.templateGraph)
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
    gradingConfig.value = deepClone(savedGradingConfig.value)
    knowledgeGradingConfig.value = deepClone(savedKnowledgeGradingConfig.value)
    genericGradingConfig.value = deepClone(savedGenericGradingConfig.value)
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
  gradingConfig.value = deepClone(savedGradingConfig.value)
  knowledgeGradingConfig.value = deepClone(savedKnowledgeGradingConfig.value)
  genericGradingConfig.value = deepClone(savedGenericGradingConfig.value)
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

const hydrateFormFromTask = () => {
  if (!task.value) return
  form.name = task.value.name || ''
  form.description = task.value.description || ''
  form.difficulty = (task.value.difficulty === '简单' || task.value.difficulty === '中等' || task.value.difficulty === '困难') ? task.value.difficulty : '中等'
  form.tags = Array.isArray(task.value.tags) ? [...task.value.tags] : []
  form.sortOrder = typeof task.value.sortOrder === 'number' ? task.value.sortOrder : 0
  form.taskType = task.value.taskType || '流程编排'
  form.standardStepProtocol = task.value.standardStepProtocol || null
  const raw = (task.value as any).testCases
  form.testCaseGroups = Array.isArray(raw)
    ? raw
        .filter((t: any) => t?.question && typeof t.question === 'object')
        .map((t: any) => {
          const q = t.question || {}
          const { query: queryVal, ...inputsWithoutQuery } = q
          return {
            inputs: { ...inputsWithoutQuery },
            expectedOutput: String(t.hint ?? '').trim(),
            query: typeof queryVal === 'string' ? queryVal.trim() : (queryVal != null ? String(queryVal).trim() : '')
          }
        })
    : []
  answerJson.value = task.value.difyGraph ? JSON.stringify(task.value.difyGraph, null, 2) : ''
}

const loadTemplateToCanvas = () => {
  if (!task.value) return
  const graphObj = getGraphPayload(task.value.templateGraph) ?? parseTaskGraphData(task.value.templateGraph)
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
  return toGraphNodeOptions(getGraphPayload(task.value.templateGraph))
})

// 答案图节点：用于协议「添加节点」等步骤的节点 ID 选择（ID 强绑定答案）
const answerNodes = computed(() => {
  const graphPayload = getAnswerGraphPayload()
  if (!graphPayload) return []
  return toGraphNodeOptions(graphPayload)
})

const handleNodeSelect = (node: any) => {
  selectedNode.value = node
  if (node) templateLibraryOpen.value = false
}

const saveTemplate = async () => {
  if (!task.value) return
  const graphDiff = generateDiff()
  const baseData = task.value.templateGraph || {}
  const finalData = mergeGraphData(baseData, graphDiff)
  task.value.templateGraph = finalData
  taskStore.clearChanges()
  const ok = await saveAll({ silent: true })
  if (!ok) return
  ElMessage.success('模板已保存，可直接进入下一步')
}

// 从答案中解析出可用的 graph（支持 difyGraph.graph 或嵌套 workflow.graph），始终返回含 nodes/edges 的层
const getAnswerGraphPayload = (): { nodes?: any[]; edges?: any[] } | null => {
  if (!task.value?.difyGraph) return null
  return getGraphPayload(task.value.difyGraph)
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

const gradingReferenceGraph = computed(() => task.value?.difyGraph ? parseTaskGraphData(task.value.difyGraph) : null)

const canConfigureMeetingNotesGrading = computed(() => {
  if (isChatWorkflowTask.value) return false
  const inputs = startNodeVariablesFromAnswer.value.map(input => input.variable)
  const output = toGraphNodeOptions(getAnswerGraphPayload()).find(node => node.type === 'end')?.data.outputs
  return ['topic', 'decisions', 'actions'].every(name => inputs.includes(name)) &&
    Array.isArray(output) && output.some(item => item?.variable === 'minutes')
})

const canConfigureKnowledgeQaGrading = computed(() => {
  if (isChatWorkflowTask.value) return false
  const nodes = toGraphNodeOptions(getAnswerGraphPayload())
  const outputs = nodes.find(node => node.type === 'end')?.data.outputs
  return startNodeVariablesFromAnswer.value.some(input => input.variable === 'question') &&
    nodes.some(node => node.type === 'knowledge-retrieval') &&
    Array.isArray(outputs) && outputs.some(item => item?.variable === 'answer')
})

const genericGradingNodes = computed(() => toGraphNodeOptions(getAnswerGraphPayload()))
const genericGradingInputs = computed(() => {
  const variables = genericGradingNodes.value.find(node => node.type === 'start')?.data.variables
  if (!Array.isArray(variables)) return []
  return variables.filter(item => item?.variable).map(item => ({
    name: String(item.variable), label: String(item.label || item.variable), required: item.required === true,
    multiline: item.type === 'paragraph',
    maxLength: Number(item.max_length) > 0 ? Math.min(Number(item.max_length), 12000) : 12000,
    type: item.type
  }))
})
const genericGradingOutputs = computed(() => [...new Set(genericGradingNodes.value.flatMap(node => {
  const outputs = node.type === 'end' ? node.data.outputs : undefined
  return Array.isArray(outputs) ? outputs.map(output => String(output?.variable ?? '')).filter(Boolean) : []
}))])
const genericGradingRetrievalNodes = computed(() => genericGradingNodes.value.filter(node => node.type === 'knowledge-retrieval'))
const genericGradingUnavailable = computed(() => {
  if (isChatWorkflowTask.value) return '通用判题适用于普通工作流的标准演练。'
  if (!form.standardStepProtocol?.steps?.length) return '请先在「权限与协议」添加标准演练步骤。'
  if (!genericGradingOutputs.value.length) return '请先配置参考工作流的结束节点输出。'
  if (genericGradingInputs.value.some(input => !['text-input', 'paragraph'].includes(input.type))) {
    return '通用判题目前支持文本和段落输入。'
  }
  return undefined
})

function genericGradingError(config: GenericGradingConfig) {
  if (config.enabled && genericGradingUnavailable.value) return genericGradingUnavailable.value
  if (config.enabled && !config.cases.length) return '启用通用判题需要至少一个隐藏用例。'
  if (config.enabled && genericGradingRetrievalNodes.value.length && !config.datasetId) return '请为参考流程中的知识检索选择判题共享知识库。'
  const seen = new Set<string>()
  for (const [index, item] of config.cases.entries()) {
    const name = item.name.trim()
    if (!name || seen.has(name)) return '请为每个隐藏用例填写不同的名称。'
    seen.add(name)
    const missing = config.enabled && genericGradingInputs.value.find(input => input.required && !item.inputs[input.name]?.trim())
    if (missing) return `隐藏用例 ${index + 1} 缺少「${missing.label}」输入。`
    if (!item.checks.length) return `请为「${name}」添加检查项。`
    for (const check of item.checks) {
      if (!check.label.trim()) return `请填写「${name}」的检查项名称。`
      if (check.type !== 'RETRIEVED' && (!check.output || (config.enabled && !genericGradingOutputs.value.includes(check.output)))) {
        return `请为「${check.label}」选择有效的输出变量。`
      }
      if (check.path && !/^[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*$/.test(check.path.trim())) {
        return `「${check.label}」的 JSON 字段路径格式不正确。`
      }
      if (check.type === 'SEMANTIC' && (!check.criterion?.trim() || config.enabled && !config.judgeModelId)) {
        return '请填写语义评审要求并选择评分模型。'
      }
      if ((check.type === 'RETRIEVED' || check.type === 'CITATION') && !check.retrievalNodeId) {
        return `请为「${check.label}」选择取证节点。`
      }
      if (config.enabled && check.retrievalNodeId && (!config.datasetId || !genericGradingRetrievalNodes.value.some(node => node.id === check.retrievalNodeId))) {
        return '请选择有效的取证节点和判题共享知识库。'
      }
      if (check.type === 'CITATION' && check.citation?.trim() && !check.referenceText?.trim()) {
        return '填写预期引用编号时，请一并填写参考资料片段。'
      }
      if (check.type === 'FIELD_TYPE' && !check.valueType || check.type === 'IN_SET' && !check.values?.length ||
        check.type === 'EQUALS' && check.expected === undefined || check.type === 'CONTAINS' &&
        (check.expected === undefined || (check.outputFormat !== 'JSON' && (typeof check.expected !== 'string' || !check.expected.trim())))) {
        return `请补齐「${check.label}」的判定条件。`
      }
    }
  }
  return undefined
}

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
  const normalized = parseTaskGraphData(baseData)
  const difyGraph = task.value.difyGraph
  const nextData: Record<string, any> = {
    ...normalized,
    graph: graphPayloadClone,
    features: difyGraph?.features ?? normalized?.features
  }
  if (Array.isArray(difyGraph?.environment_variables) && difyGraph.environment_variables.length > 0) {
    nextData.environment_variables = difyGraph.environment_variables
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
  const finalData = mergeGraphData(baseData, graphDiff)
  task.value.templateGraph = finalData
}

const saveAll = async (opts?: { silent?: boolean }): Promise<boolean> => {
  if (!task.value || saveLoading.value) return false
  const grading = gradingDirty.value && gradingConfig.value
  const knowledgeGrading = knowledgeGradingDirty.value && knowledgeGradingConfig.value
  const genericGrading = genericGradingDirty.value && genericGradingConfig.value
  if (grading) {
    const hasBlankField = grading.cases.some(item => Object.values(item).some(value => !value.trim()))
    const hasDuplicateName = new Set(grading.cases.map(item => item.name.trim())).size !== grading.cases.length
    if (grading.enabled && (!canConfigureMeetingNotesGrading.value || !grading.cases.length)) {
      ElMessage.warning('启用自动判题需要会议纪要参考工作流和至少一条隐藏用例')
      activeStep.value = 3
      return false
    }
    if (hasBlankField || hasDuplicateName) {
      ElMessage.warning('请填写隐藏用例的所有字段，并使用不同的用例名称')
      activeStep.value = 3
      return false
    }
  }
  if (knowledgeGrading) {
    if (knowledgeGrading.enabled && (!canConfigureKnowledgeQaGrading.value || !knowledgeGrading.datasetId ||
      !knowledgeGrading.judgeModelId || !knowledgeGrading.cases.length)) {
      ElMessage.warning('请配置问答参考工作流、判题共享知识库、评分模型和至少一条隐藏用例')
      activeStep.value = 3
      return false
    }
    const invalidCase = knowledgeGrading.cases.some(item => {
      const citation = item.citation?.trim().replace(/^\[(.*)\]$/, '$1')
      return !item.name.trim() || !item.question.trim() || !item.expectedFacts.trim() ||
        (citation && (!item.referenceText?.trim() || citation.length > 32 || !/^[A-Z][A-Z0-9_]*-[A-Z0-9_-]+$/.test(citation)))
    })
    const hasDuplicateName = new Set(knowledgeGrading.cases.map(item => item.name.trim())).size !== knowledgeGrading.cases.length
    if (invalidCase || hasDuplicateName) {
      ElMessage.warning('请填写各用例的问题和预期回应，使用不同名称。有条款时须填写参考资料及有效条款编号')
      activeStep.value = 3
      return false
    }
  }
  if (genericGrading) {
    const error = genericGradingError(genericGrading)
    if (error) {
      ElMessage.warning(error)
      activeStep.value = 3
      return false
    }
  }
  saveLoading.value = true
  try {
    if (taskDraftDirty.value || (!grading && !knowledgeGrading && !genericGrading)) {
      applyCanvasDiffToTemplateGraph()
      const payload: any = {
        id: task.value.id,
        difyAppId: task.value.difyAppId,
        name: form.name,
        description: form.description,
        difficulty: form.difficulty,
        tags: Array.isArray(form.tags) ? form.tags : [],
        sortOrder: form.sortOrder,
        taskType: form.taskType,
        standardStepProtocol: form.standardStepProtocol || {},
        templateGraph: task.value.templateGraph,
        // 对话工作流的「输入内容」沿用公开用例的 question.query。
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
    }
    if (grading) {
      const saved = await taskManageApi.saveMeetingNotesGrading(task.value.id, grading)
      savedGradingConfig.value = saved
      gradingConfig.value = deepClone(saved)
    }
    if (knowledgeGrading) {
      const saved = await taskManageApi.saveKnowledgeQaGrading(task.value.id, knowledgeGrading)
      savedKnowledgeGradingConfig.value = saved
      knowledgeGradingConfig.value = deepClone(saved)
    }
    if (genericGrading) {
      const saved = await taskManageApi.saveGenericGrading(task.value.id, genericGrading)
      savedGenericGradingConfig.value = saved
      genericGradingConfig.value = deepClone(saved)
    }
    if (!opts?.silent) ElMessage.success('草稿已保存，发布后对学生生效')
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
  if (!task.value || saveLoading.value || publishLoading.value) return
  publishLoading.value = true
  try {
    if (task.value.publishStatus === 'PUBLISHED') {
      try {
        await ElMessageBox.confirm('发布有改动的新版本后，学生需要重置进度才能继续；历史运行记录会保留。',
          '发布更新', { confirmButtonText: '发布更新', cancelButtonText: '取消', type: 'warning' })
      } catch { return }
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
    void fetchTaskList()
    ElMessage.success('发布成功')
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  } finally {
    publishLoading.value = false
  }
}

const unpublishTask = async () => {
  if (!task.value) return
  try {
    await ElMessageBox.confirm('取消发布后学生将无法使用该任务，历史版本和运行记录仍保留。',
      '取消发布', { confirmButtonText: '取消发布', cancelButtonText: '返回', type: 'warning' })
  } catch { return }
  publishLoading.value = true
  try {
    // 只更新发布状态，不覆盖尚未保存的编辑内容。
    const updated = await taskManageApi.unpublish(task.value.id)
    task.value.publishStatus = updated.publishStatus
    ElMessage.success('已取消发布')
  } catch (error: any) { ElMessage.error(error?.message || '操作失败') }
  finally { publishLoading.value = false }
}

</script>

<style scoped>
.task-manage-container {
  --tm-primary: var(--student-accent);
  --tm-primary-hover: var(--student-accent-hover);
  --tm-text: var(--text-color);
  --tm-muted: var(--text-color-secondary);
  --tm-border: var(--card-border);
  --tm-bg: var(--card-bg);
  --tm-bg-soft: var(--panel-bg);
  --tm-shadow: var(--workbench-control-shadow);
  --tm-shadow-hover: var(--workbench-control-shadow);
  --tm-transition: 180ms ease;
  position: relative;
  padding: 14px;
  box-sizing: border-box;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--bg-color);
  min-height: 0;
  overflow: hidden;
  font-family: var(--font-body);
}

.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(234px, 25%) minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  gap: 14px;
  flex: 1;
  min-height: 0;
  padding: 0;
  height: 100%;
  overflow: hidden;
}

.dashboard-grid.task-list-collapsed {
  grid-template-columns: minmax(0, 1fr);
}

.dashboard-grid.task-list-collapsed .left-column { display: none; }

.task-list-toggle-btn {
  flex-shrink: 0;
  width: 28px;
  padding: 0 4px;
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

.task-list-card { height: 100%; box-sizing: border-box; }

.task-list-card__header {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  background: var(--tm-bg);
  border-bottom: 1px solid var(--tm-border);
}

.card-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.card-header-actions :deep(.el-button + .el-button:not(.task-list-refresh-btn)) {
  margin-left: 0;
}

.card-header-actions .task-list-refresh-btn {
  margin-left: auto;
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
  flex: 1;
  min-height: 0;
  padding: 10px 12px 12px;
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
  gap: 2px;
}

.task-cell {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid transparent;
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
  border-color: var(--primary-border);
  background: var(--student-accent-soft);
  box-shadow: inset 3px 0 var(--tm-primary);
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
  border: 1px solid var(--tm-border);
}

.app-icon {
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  margin-right: 12px;
  background: var(--tm-bg-soft);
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

/* 基础信息：全宽编辑区，减少说明性内容占位 */
.step-scroll--form {
  padding: 0;
}

.basic-info-layout {
  min-height: 100%;
  padding: 2px 0;
}

.basic-info-main {
  background: var(--tm-bg);
  padding: 18px clamp(8px, 2vw, 26px);
  min-width: 0;
}

.basic-info-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--tm-border);
}

.basic-info__title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--tm-text);
  letter-spacing: -0.02em;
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
  gap: 18px;
}

.basic-info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 20px;
}

.basic-info-grid :deep(.el-form-item),
.basic-info-description :deep(.el-form-item) {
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
  width: 100%;
  box-sizing: border-box;
  position: relative;
  min-height: 168px;
  max-height: 360px;
  overflow-y: auto;
  border: 1px solid var(--tm-border);
  border-radius: 10px;
  background: var(--tm-bg);
  cursor: pointer;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.desc-preview-card:hover {
  border-color: var(--tm-primary);
  box-shadow: 0 0 0 3px var(--student-accent-soft);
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
  background: var(--student-accent-soft);
  border-radius: 0 4px 4px 0;
  color: var(--text-color-secondary);
}

.desc-preview-card__body :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
  font-size: 0.9em;
  padding: 1px 5px;
  border-radius: 3px;
  background: var(--panel-bg);
  color: var(--el-color-danger);
}

.desc-preview-card__body :deep(pre) {
  margin: 0 0 10px;
  padding: 12px;
  border-radius: 6px;
  background: var(--code-bg-dark);
  overflow-x: auto;
}

.desc-preview-card__body :deep(pre code) {
  background: none;
  color: var(--code-text-dark);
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

@media (max-width: 900px) {
  .basic-info-grid {
    grid-template-columns: 1fr;
  }

  .basic-info-main {
    padding: 18px;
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
  position: relative;
  min-height: min(42vh, 340px);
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
  box-shadow: var(--tm-shadow);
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
  background: var(--student-accent-soft);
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

/* 发布前有多个配置卡片，由外层统一滚动，保留隐藏用例的完整控件。 */
.step-scroll--preview > * {
  flex-shrink: 0;
}

/* ── Block card ── */
.pv-block {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  overflow: hidden;
}

.pv-block--answer {
  border-left: 3px solid var(--tm-primary);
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
  color: var(--tm-primary);
  background: var(--student-accent-soft);
}

.pv-block-hd__icon--test {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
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
  background: var(--el-color-danger-light-9);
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
  color: var(--tm-primary);
  background: transparent;
  border: 1px dashed var(--tm-primary);
  border-radius: 7px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.tc-add:hover {
  background: var(--student-accent-soft);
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
  border-color: var(--tm-primary);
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

.task-list-heading { display: flex; align-items: baseline; gap: 8px; margin: 0; font-size: 18px; color: var(--tm-text); }
.task-list-heading span { color: var(--tm-muted); font-size: 13px; font-weight: 500; font-variant-numeric: tabular-nums; }
.reopen-task-list, .template-library-toggle, .drawer-header button {
  display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  min-height: 32px; padding: 4px 10px; border-radius: 6px; border: 1px solid var(--tm-border);
  background: var(--tm-bg); color: var(--tm-primary); font: inherit; font-size: 13px; cursor: pointer;
}
.reopen-task-list { flex: none; align-self: start; margin-bottom: 8px; }
.template-library-toggle { display: none; }
.dify-app-option { width: 100%; font: inherit; text-align: left; }
.card-header-actions { flex-wrap: wrap; }
.card-header-actions :deep(.el-button) { min-height: 30px; }
.template-property-inner { max-width: 100%; }
@media (max-width: 1180px) {
  .template-library-toggle { display: inline-flex; }
  .template-toolbar { align-items: center; flex-wrap: wrap; }
  .template-node-library-wrap { display: none; position: absolute; z-index: 3; inset: 0 auto 0 0; max-width: 85%; }
  .library-open .template-node-library-wrap { display: flex; }
  .template-property.is-open { position: absolute; z-index: 4; inset: 0 0 0 auto; max-width: 100%; }
}
@media (max-width: 820px) {
  .task-manage-container { padding: 8px; }
  .dashboard-grid { grid-template-columns: minmax(0, 1fr); }
  .dashboard-grid:not(.task-list-collapsed) .right-column { display: none; }
  .task-list-card__header { padding: 14px; }
  .task-list-toggle-btn { display: none; }
  .right-panel__body { padding: 10px 8px; }
  .basic-info-main { padding: 12px 4px; }
}
</style>
