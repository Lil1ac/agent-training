<template>
  <div class="protocol">
    <ProtocolTopbar
      :version="localProtocol.version"
      :issues="issues"
      @update:version="setVersion"
      @tool-command="applyTemplate"
      @open-json="openJsonDialog"
      @add-step="addStep"
    />

    <JsonFieldModal
      :visible="jsonFieldModalVisible"
      :text="jsonFieldModalText"
      @update:visible="jsonFieldModalVisible = $event"
      @update:text="jsonFieldModalText = $event"
      @format="formatJsonFieldModal"
      @apply="applyJsonFieldModal"
    />

    <JsonImportExportDialog
      :visible="jsonDialogVisible"
      :mode="jsonDialogMode"
      :title="jsonDialogTitle"
      :text="jsonDialogText"
      @update:visible="jsonDialogVisible = $event"
      @update:text="jsonDialogText = $event"
      @apply-import="applyImportedJson"
      @copy-export="copyExportJson"
    />

    <div class="layout">
      <ProtocolCanvasTabs
        :graph-tab="graphTab"
        :pick-mode="pickMode"
        :answer-graph-for-canvas="answerGraphForCanvas"
        :preview-state="previewState"
        :answer-selected-node="answerSelectedNode"
        :preview-selected-node="previewSelectedNode"
        @update:graph-tab="(v) => (graphTab = v as 'answer' | 'preview')"
        @update:answer-selected-node="answerSelectedNode = $event"
        @update:preview-selected-node="onPreviewNodeClick"
        @answer-node-click="onAnswerNodeClick"
        @preview-node-click="onPreviewNodeClick"
      />

      <div class="column-steps">
        <template v-if="!showStepDetailView">
          <ProtocolStepList
            :steps="localProtocol.steps"
            :active-index="activeIndex"
            :short-guide="shortGuide"
            @select-step="openStepDetail"
            @drag-start="onDragStart"
            @drop="onDrop"
            @step-command="onStepCommand"
          />
        </template>

        <template v-else>
          <div class="detail-header">
            <button type="button" class="back-link" @click="showStepDetailView = false">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"/></svg>
              <span>返回列表</span>
            </button>
            <div class="detail-header-right">
              <span class="detail-step-badge">第 {{ activeIndex + 1 }} 步</span>
              <span v-if="activeStep" class="detail-step-id">{{ activeStep.stepId }}</span>
            </div>
          </div>
          <div class="detail-scroll">
            <div v-if="!activeStep" class="empty-editor">
              <div class="empty-editor-icon">
                <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1" stroke-linecap="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/></svg>
              </div>
              <p class="empty-editor-text">请选择一个步骤进行编辑</p>
            </div>
            <div v-else class="editor">
              <!-- 引导信息 -->
              <section class="editor-block">
                <div class="editor-block-head">
                  <span class="editor-block-icon">
                    <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/></svg>
                  </span>
                  <span class="editor-block-title">引导信息</span>
                </div>
                <div class="editor-block-body">
                  <el-form label-position="top" class="compact-form">
                    <div class="form-row form-row--pair">
                      <el-form-item label="Step ID">
                        <el-input v-model="activeStep.stepId" placeholder="step_01" size="small" @change="emitIfChanged" />
                      </el-form-item>
                      <el-form-item label="序号">
                        <el-input-number v-model="activeStep.index" :min="1" :step="1" size="small" controls-position="right" style="width: 100%" @change="syncIndex" />
                      </el-form-item>
                    </div>
                    <el-form-item label="标题">
                      <el-input v-model="activeStep.title" placeholder="例如：添加 LLM 节点" size="small" @input="emitIfChanged" />
                    </el-form-item>
                    <el-form-item label="指引文本">
                      <el-input v-model="activeStep.guide" type="textarea" :rows="4" placeholder="写给学生的操作指引，支持 Markdown" @input="emitIfChanged" />
                    </el-form-item>
                  </el-form>
                </div>
              </section>

              <!-- 本步动作 -->
              <section class="editor-block">
                <div class="editor-block-head">
                  <span class="editor-block-icon editor-block-icon--action">
                    <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg>
                  </span>
                  <span class="editor-block-title">本步动作</span>
                  <span class="editor-block-badge" v-if="stepActions.length">{{ stepActions.length }}</span>
                </div>
                <div class="editor-block-body">
                  <p class="block-desc">本步可包含多个原子动作，按顺序校验。左侧答案图可点选节点填入。</p>
                  <div class="block-toolbar">
                    <el-button type="primary" size="small" @click="openActionDrawerForAdd">
                      <el-icon><Plus /></el-icon>
                      添加动作
                    </el-button>
                    <el-button v-if="stepActions.length > 0" size="small" text type="danger" @click="clearStepActions">
                      清空本步
                    </el-button>
                  </div>

                  <div v-if="stepActions.length > 0" class="action-cards">
                    <div
                      v-for="(action, idx) in stepActions"
                      :key="action.id"
                      class="action-card"
                      :class="{
                        'action-card--add': action.type === 'ADD_NODE',
                        'action-card--edge': action.type === 'CONNECT_EDGE',
                        'action-card--field': action.type === 'CONFIGURE_FIELD'
                      }"
                    >
                      <div class="action-card-left">
                        <span class="action-card-num">{{ idx + 1 }}</span>
                      </div>
                      <div class="action-card-main">
                        <span class="action-card-label">
                          {{ action.type === 'ADD_NODE' ? '添加节点' : action.type === 'CONNECT_EDGE' ? '连线' : '配置字段' }}
                        </span>
                        <span class="action-card-detail">
                          <template v-if="action.type === 'ADD_NODE'">
                            {{ action.nodeId }}<template v-if="action.nodeType"> · {{ action.nodeType }}</template>
                          </template>
                          <template v-else-if="action.type === 'CONNECT_EDGE'">
                            {{ action.sourceNodeId }} {{ exitsFor(action.sourceNodeId).find(exit => exit.id === action.sourceHandle)?.label }} → {{ action.targetNodeId }}
                          </template>
                          <template v-else-if="action.type === 'CONFIGURE_FIELD'">
                            {{ action.fieldNodeId }} · {{ action.fieldPath }}
                          </template>
                        </span>
                      </div>
                      <div class="action-card-ops">
                        <button type="button" class="op-btn" @click="openActionDrawerForEdit(idx)">编辑</button>
                        <button type="button" class="op-btn op-btn--danger" @click="removeStepAction(idx)">删除</button>
                      </div>
                    </div>
                  </div>

                  <div v-else class="block-empty">
                    <p class="block-empty-text">暂无动作</p>
                    <p class="block-empty-hint">点击「添加动作」配置本步需完成的操作</p>
                  </div>

                  <!-- 内联动作编辑表单 -->
                  <transition name="action-panel-fade">
                    <div v-if="actionDrawerVisible" class="action-panel">
                      <div class="action-panel-head">
                        <span class="action-panel-title">{{ actionDrawerTitle }}</span>
                        <button type="button" class="action-panel-close" @click="onActionDrawerClose" aria-label="关闭">
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
                        </button>
                      </div>
                      <el-form label-position="top" class="compact-form">
                        <el-form-item label="动作类型">
                          <el-radio-group v-model="stepActionType" @change="onStepActionTypeChange" class="action-type-group">
                            <el-radio-button value="ADD_NODE">添加节点</el-radio-button>
                            <el-radio-button value="CONNECT_EDGE">连线</el-radio-button>
                            <el-radio-button value="CONFIGURE_FIELD">配置字段</el-radio-button>
                          </el-radio-group>
                        </el-form-item>

                        <template v-if="stepActionType === 'ADD_NODE'">
                          <el-form-item label="节点 ID">
                            <el-select
                              v-model="stepActionForm.nodeId"
                              filterable
                              clearable
                              placeholder="从答案图选择或下拉选择"
                              style="width: 100%"
                              size="small"
                              @change="onAddNodeIdChange"
                              @focus="graphTab = 'answer'; pickMode = true"
                            >
                              <el-option v-for="n in nodesForAddNode" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
                            </el-select>
                            <el-text v-if="nodesForAddNode.length === 0" type="warning" size="small">请先保存任务并刷新答案图。</el-text>
                          </el-form-item>
                          <el-form-item label="节点类型">
                            <el-select
                              v-model="stepActionForm.nodeType"
                              filterable
                              allow-create
                              placeholder="先选择节点，将自动带出类型"
                              style="width: 100%"
                              size="small"
                              clearable
                              :disabled="!!stepActionForm.nodeId"
                            >
                              <el-option v-for="opt in nodeTypeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
                            </el-select>
                          </el-form-item>
                        </template>

                        <template v-else-if="stepActionType === 'CONNECT_EDGE'">
                          <el-form-item label="源节点">
                            <el-select
                              v-model="stepActionForm.sourceNodeId"
                              @change="stepActionForm.sourceHandle = undefined"
                              filterable
                              clearable
                              placeholder="可点选答案图"
                              style="width: 100%"
                              size="small"
                              @focus="graphTab = 'answer'; pickMode = true"
                            >
                              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
                            </el-select>
                          </el-form-item>
                          <el-form-item v-if="exitsFor(stepActionForm.sourceNodeId).length" label="条件出口">
                            <el-select v-model="stepActionForm.sourceHandle" size="small" placeholder="选择出口">
                              <el-option v-for="exit in exitsFor(stepActionForm.sourceNodeId)" :key="exit.id"
                                :value="exit.id" :label="exit.label" />
                            </el-select>
                          </el-form-item>
                          <el-form-item label="目标节点">
                            <el-select
                              v-model="stepActionForm.targetNodeId"
                              filterable
                              clearable
                              placeholder="可点选答案图"
                              style="width: 100%"
                              size="small"
                              @focus="graphTab = 'answer'; pickMode = true"
                            >
                              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
                            </el-select>
                          </el-form-item>
                        </template>

                        <template v-else-if="stepActionType === 'CONFIGURE_FIELD'">
                          <el-form-item label="节点">
                            <el-select
                              v-model="stepActionForm.fieldNodeId"
                              filterable
                              clearable
                              placeholder="可点选答案图"
                              style="width: 100%"
                              size="small"
                              @change="onConfigFieldNodeChange"
                              @focus="graphTab = 'answer'; pickMode = true"
                            >
                              <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
                            </el-select>
                          </el-form-item>
                          <el-form-item label="字段路径">
                            <el-select
                              v-model="stepActionForm.fieldPath"
                              filterable
                              default-first-option
                              placeholder="先选节点"
                              style="width: 100%"
                              size="small"
                              :disabled="!stepActionForm.fieldNodeId"
                              clearable
                              @change="onFieldPathChange"
                            >
                              <el-option v-for="fp in fieldPathOptionsForConfigStep" :key="fp.value" :label="fp.label" :value="fp.value" />
                            </el-select>
                            <div v-if="selectedFieldNode && fieldPathOptionsForConfigStep.length" class="field-path-tags">
                              <el-tag
                                v-for="fp in fieldPathOptionsForConfigStep"
                                :key="fp.value"
                                class="field-path-tag"
                                :type="stepActionForm.fieldPath === fp.value ? 'primary' : 'info'"
                                effect="plain"
                                size="small"
                                @click="stepActionForm.fieldPath = fp.value; onFieldPathChange()"
                              >
                                {{ fp.label }}
                              </el-tag>
                            </div>
                          </el-form-item>
                          <el-form-item label="期望值（可选）">
                            <el-input
                              v-model="stepActionForm.equalsToText"
                              type="textarea"
                              :rows="2"
                              placeholder="留空不校验"
                              size="small"
                              clearable
                            />
                            <div class="expected-hint">
                              <el-button v-if="selectedFieldNode && stepActionForm.fieldPath" type="primary" link size="small" @click="fillExpectedFromCurrentNode">
                                使用该节点当前值
                              </el-button>
                              <el-button type="primary" link size="small" @click="openJsonFieldModal">弹窗编辑</el-button>
                            </div>
                          </el-form-item>
                        </template>

                        <div class="action-panel-footer">
                          <el-button size="small" @click="onActionDrawerClose">取消</el-button>
                          <el-button type="primary" size="small" @click="onActionDrawerOk">确定</el-button>
                        </div>
                      </el-form>
                    </div>
                  </transition>

                  <p class="block-note">校验规则由上方动作自动生成，可在下方「校验规则」中微调。</p>
                </div>
              </section>

              <!-- 校验规则 -->
              <section class="editor-block">
                <div class="editor-block-head">
                  <span class="editor-block-icon editor-block-icon--check">
                    <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M9 11l3 3L22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/></svg>
                  </span>
                  <span class="editor-block-title">校验规则</span>
                  <span class="editor-block-badge" v-if="activeValidators.length">{{ activeValidators.length }}</span>
                </div>
                <div class="editor-block-body">
                  <el-alert type="info" :closable="false" show-icon class="block-alert">
                    校验规则通常由上方「本步动作」自动生成，你也可以新增或编辑多条校验，使一步任务包含多个动作。
                  </el-alert>
                  <div class="block-toolbar">
                    <el-button size="small" type="primary" @click="openValidatorDialog()">新增校验</el-button>
                    <el-button size="small" @click="copyValidatorsFromPrev" :disabled="activeIndex <= 0">从上一步复制</el-button>
                    <el-button size="small" type="danger" text @click="clearValidators" :disabled="activeValidators.length === 0">清空</el-button>
                  </div>

                  <div v-if="activeValidators.length > 0" class="validators-list">
                    <div v-for="(row, vi) in activeValidators" :key="vi" class="validator-card">
                      <div class="validator-card-left">
                        <el-tag size="small" effect="plain" :type="validatorTagType(row.type)">{{ row.type }}</el-tag>
                      </div>
                      <div class="validator-card-main">
                        <span class="validator-card-summary">{{ summarizeValidator(row) }}</span>
                        <span v-if="row.message" class="validator-card-hint">{{ row.message }}</span>
                      </div>
                      <div class="validator-card-ops">
                        <button type="button" class="op-btn" @click="openValidatorDialog(vi)">编辑</button>
                        <button type="button" class="op-btn op-btn--danger" @click="removeValidator(vi)">删除</button>
                      </div>
                    </div>
                  </div>

                  <div v-else class="block-empty">
                    <p class="block-empty-text">暂无校验规则</p>
                    <p class="block-empty-hint">可在「本步动作」中添加动作自动生成，或点击「新增校验」手动添加</p>
                  </div>
                </div>
              </section>
            </div>
          </div>
        </template>
      </div>
    </div>

    <ValidatorDialog
      :visible="validatorDialogVisible"
      :validator-dialog-title="validatorDialogTitle"
      :editing-validator="editingValidator"
      :editing-equals-mode="editingEqualsMode"
      :editing-equals-number="editingEqualsNumber"
      :editing-equals-string="editingEqualsString"
      :editing-equals-boolean="editingEqualsBoolean"
      :editing-equals-text="editingEqualsText"
      :node-type-options="nodeTypeOptions"
      :template-nodes="templateNodesList"
      :nodes-for-select="nodesForSelect"
      :editing-validator-field-path-options="editingValidatorFieldPathOptions"
      @update:visible="validatorDialogVisible = $event"
      @update:editing-validator="setEditingValidator"
      @update:editing-equals-mode="setEditingEqualsMode"
      @update:editing-equals-number="setEditingEqualsNumber"
      @update:editing-equals-string="setEditingEqualsString"
      @update:editing-equals-boolean="setEditingEqualsBoolean"
      @update:editing-equals-text="setEditingEqualsText"
      @validator-type-change="(type: string) => { setEditingValidator({ ...editingValidator.value, type }); onValidatorTypeChange(); }"
      @format-equals-json="formatEqualsJson"
      @save="saveValidator"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { workflowExits } from '@/utils/workflowGraphSpec'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import type { StandardStepProtocol } from '@/api/types'
import ProtocolTopbar from './protocol/ProtocolTopbar.vue'
import ProtocolStepList from './protocol/ProtocolStepList.vue'
import ProtocolCanvasTabs from './protocol/ProtocolCanvasTabs.vue'
import ValidatorDialog from './protocol/ValidatorDialog.vue'
import JsonImportExportDialog from './protocol/JsonImportExportDialog.vue'
import JsonFieldModal from './protocol/JsonFieldModal.vue'
import { useProtocolState, defaultPolicy } from './protocol/useProtocolState'
import { useStepActions } from './protocol/useStepActions'
import { useStepPolicy } from './protocol/useStepPolicy'
import { useValidators } from './protocol/useValidators'
import { useProtocolCanvas } from './protocol/useProtocolCanvas'

const props = defineProps<{
  modelValue: StandardStepProtocol | null | undefined
  taskId: string
  templateNodes?: Array<{ id: string; type: string; title: string; data: any }>
  answerNodes?: Array<{ id: string; type: string; title: string; data: any }>
  templateGraph?: any
  answerGraph?: any
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: StandardStepProtocol): void
}>()

const templateNodesList = computed(() => Array.isArray(props.templateNodes) ? props.templateNodes : [])
const answerNodesList = computed(() => Array.isArray(props.answerNodes) ? props.answerNodes : [])

const {
  localProtocol,
  normalizeProtocol,
  normalizeForEmit,
  emitIfChanged,
  issues,
  createId: createIdFn
} = useProtocolState(
  props.taskId,
  () => props.modelValue,
  (v) => emit('update:modelValue', v)
)

const showStepDetailView = ref(false)
const graphTab = ref<'answer' | 'preview'>('preview')
const pickMode = ref(false)

const {
  activeIndex,
  activeStep,
  addStep,
  onDragStart,
  onDrop,
  syncIndex,
  dedupeStepIds,
  handleStepCommand,
  shortGuide
} = useStepActions(
  localProtocol,
  defaultPolicy,
  createIdFn,
  { showStepDetailView, graphTab, pickMode }
)

const {
  stepActionType,
  stepActionForm,
  stepActions,
  editingActionId,
  nodeTypeOptions,
  fieldPathOptions,
  nodesForAddNode,
  nodesForSelect,
  selectedFieldNode,
  fieldPathOptionsForConfigStep,
  saveCurrentAction,
  cancelEdit,
  editStepAction,
  removeStepAction,
  clearStepActions,
  onStepActionTypeChange,
  onAddNodeIdChange,
  onConfigFieldNodeChange,
  onFieldPathChange,
  fillExpectedFromCurrentNode,
  syncFormFromValidators
} = useStepPolicy(
  () => templateNodesList.value,
  () => answerNodesList.value,
  localProtocol,
  activeStep,
  activeIndex,
  emitIfChanged,
  defaultPolicy,
  createIdFn
)

const {
  activeValidators,
  summarizeValidator,
  validatorDialogVisible,
  validatorDialogTitle,
  openValidatorDialog,
  editingValidator,
  editingEqualsText,
  editingEqualsMode,
  editingEqualsNumber,
  editingEqualsString,
  editingEqualsBoolean,
  editingValidatorFieldPathOptions,
  onValidatorTypeChange,
  formatEqualsJson,
  saveValidator,
  removeValidator,
  clearValidators,
  copyValidatorsFromPrev
} = useValidators(
  localProtocol,
  activeStep,
  activeIndex,
  emitIfChanged,
  defaultPolicy,
  fieldPathOptions,
  nodesForSelect,
  syncFormFromValidators
)

const {
  answerGraphForCanvas,
  previewState,
  answerSelectedNode,
  previewSelectedNode,
  onPreviewNodeClick
} = useProtocolCanvas(
  localProtocol,
  activeIndex,
  () => props.answerGraph,
  () => props.templateGraph
)

const actionDrawerVisible = ref(false)

const actionDrawerTitle = computed(() => {
  if (editingActionId.value) {
    const idx = stepActions.value.findIndex((a) => a.id === editingActionId.value)
    return idx >= 0 ? `编辑动作 ${idx + 1}` : '编辑动作'
  }
  return '新增动作'
})

function validatorTagType(type: string) {
  if (type === 'NODE_EXISTS') return 'primary'
  if (type === 'EDGE_EXISTS') return 'success'
  if (type === 'FIELD_EQUALS') return 'warning'
  return 'info'
}

function openActionDrawerForAdd() {
  cancelEdit()
  actionDrawerVisible.value = true
}

function openActionDrawerForEdit(index: number) {
  editStepAction(index)
  actionDrawerVisible.value = true
}

function onActionDrawerOk() {
  if (saveCurrentAction()) actionDrawerVisible.value = false
}

function onActionDrawerClose() {
  cancelEdit()
  actionDrawerVisible.value = false
}

function setVersion(v: string) {
  localProtocol.value = { ...localProtocol.value, version: v }
}

function applyTemplate(cmd: string) {
  if (cmd === 'blank') {
    localProtocol.value = { mode: 'STANDARD', taskId: props.taskId, version: '1.0.0', steps: [] }
    activeIndex.value = 0
    return
  }
  if (cmd === 'dedupe') {
    dedupeStepIds()
    ElMessage.success('已修复重复 StepId')
    return
  }
  if (cmd === 'reindex') {
    syncIndex()
    ElMessage.success('已按 Index 重新排序')
  }
}

const jsonFieldModalVisible = ref(false)
const jsonFieldModalText = ref('')
function openJsonFieldModal() {
  jsonFieldModalText.value = stepActionForm.value.equalsToText || ''
  jsonFieldModalVisible.value = true
}
function formatJsonFieldModal() {
  try {
    const parsed = JSON.parse(jsonFieldModalText.value || 'null')
    jsonFieldModalText.value = JSON.stringify(parsed, null, 2)
  } catch {
    ElMessage.warning('当前内容不是合法 JSON，无法格式化')
  }
}
function applyJsonFieldModal() {
  stepActionForm.value.equalsToText = jsonFieldModalText.value
  saveCurrentAction()
  jsonFieldModalVisible.value = false
}

const jsonDialogVisible = ref(false)
const jsonDialogMode = ref<'import' | 'export'>('import')
const jsonDialogTitle = computed(() => (jsonDialogMode.value === 'import' ? '导入协议 JSON' : '导出协议 JSON'))
const jsonDialogText = ref('')

function openJsonDialog(mode: 'import' | 'export') {
  jsonDialogMode.value = mode
  jsonDialogVisible.value = true
  if (mode === 'export') {
    jsonDialogText.value = JSON.stringify(normalizeForEmit(localProtocol.value), null, 2)
  } else {
    jsonDialogText.value = ''
  }
}

function applyImportedJson() {
  try {
    const parsed = JSON.parse((jsonDialogText.value || '').trim())
    localProtocol.value = normalizeProtocol(parsed)
    jsonDialogVisible.value = false
    ElMessage.success('已导入协议')
  } catch (e: any) {
    ElMessage.error(e?.message || 'JSON 解析失败')
  }
}

async function copyExportJson() {
  try {
    await navigator.clipboard.writeText(jsonDialogText.value || '')
    ElMessage.success('已复制到剪贴板')
  } catch (e: any) {
    ElMessage.error(e?.message || '复制失败')
  }
}

function openStepDetail(idx: number) {
  activeIndex.value = idx
  showStepDetailView.value = true
  pickMode.value = false
}

function onStepCommand(cmd: unknown, idx: number) {
  handleStepCommand(String(cmd), idx)
  if (String(cmd) === 'duplicate') ElMessage.success('已复制步骤')
}

function onAnswerNodeClick(node: { id: string; data?: any; [k: string]: any }) {
  if (node?.id) answerSelectedNode.value = node
  if (!pickMode.value || !node?.id) return
  if (stepActionType.value === 'ADD_NODE') {
    stepActionForm.value.nodeId = String(node.id)
    const nodeType = (node.data && (node.data.type || node.data.originalType)) || (node as any).type || ''
    if (nodeType) stepActionForm.value.nodeType = String(nodeType)
    pickMode.value = false
    ElMessage.success(`已选择节点：${node.id}`)
    return
  }
  if (stepActionType.value === 'CONFIGURE_FIELD') {
    stepActionForm.value.fieldNodeId = String(node.id)
    pickMode.value = false
    ElMessage.success(`已选择节点：${node.id}`)
    return
  }
  if (stepActionType.value === 'CONNECT_EDGE') {
    if (!stepActionForm.value.sourceNodeId) {
      stepActionForm.value.sourceNodeId = String(node.id)
      ElMessage.success(`已选源节点：${node.id}，请再点选目标节点`)
    } else {
      stepActionForm.value.targetNodeId = String(node.id)
      pickMode.value = false
      ElMessage.success(`已选择目标节点：${node.id}`)
    }
    return
  }
}

watch(
  () => stepActionForm.value.nodeId,
  (id) => {
    if (id) pickMode.value = false
  }
)

function setEditingValidator(v: any) { editingValidator.value = v }
function setEditingEqualsMode(v: string) { editingEqualsMode.value = v as 'none' | 'number' | 'string' | 'boolean' | 'json' }
function setEditingEqualsNumber(v: number) { editingEqualsNumber.value = v }
function setEditingEqualsString(v: string) { editingEqualsString.value = v }
function setEditingEqualsBoolean(v: boolean) { editingEqualsBoolean.value = v }
function setEditingEqualsText(v: string) { editingEqualsText.value = v }
function exitsFor(sourceId?: string) {
  const source = nodesForSelect.value.find(n => n.id === sourceId)
  return workflowExits(source)
}
</script>

<style scoped>
.protocol {
  container: protocol / inline-size;
  display: flex;
  flex-direction: column;
  gap: 12px;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

.layout {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: grid;
  grid-template-columns: minmax(0, 1fr) clamp(290px, 38%, 420px);
  gap: 0;
  border: 1px solid var(--card-border);
  border-radius: 10px;
  overflow: hidden;
  background: var(--card-bg);
}

/* Right column: step list / detail */
.column-steps {
  overflow: hidden;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--card-bg);
}

/* Detail header */
.detail-header {
  flex-shrink: 0;
  padding: 10px 14px;
  border-bottom: 1px solid var(--card-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  background: var(--card-bg);
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 8px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
  background: transparent;
  border: none;
  border-radius: 6px;
  cursor: pointer;
  transition: color 0.15s ease, background 0.15s ease;
}

.back-link:hover {
  color: var(--text-color);
  background: var(--panel-bg);
}

.detail-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.detail-step-badge {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  padding: 2px 8px;
  background: var(--panel-bg);
  border-radius: 4px;
}

.detail-step-id {
  font-size: 11px;
  font-family: ui-monospace, monospace;
  color: var(--text-color-secondary);
}

/* Detail scroll */
.detail-scroll {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
  padding: 14px;
}

/* Empty editor */
.empty-editor {
  padding: 40px 20px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.empty-editor-icon {
  color: var(--text-color-secondary);
  opacity: 0.3;
}

.empty-editor-text {
  margin: 0;
  font-size: 13px;
  color: var(--text-color-secondary);
}

/* Editor sections */
.editor {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.editor-block {
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 10px;
  overflow: hidden;
  transition: box-shadow 0.15s ease;
}

.editor-block:hover {
  box-shadow: var(--workbench-control-shadow);
}

.editor-block-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 14px;
  background: var(--panel-bg);
  border-bottom: 1px solid var(--card-border);
}

.editor-block-icon {
  display: flex;
  align-items: center;
  color: var(--text-color-secondary);
  flex-shrink: 0;
}

.editor-block-icon--action { color: var(--el-color-primary); }
.editor-block-icon--check { color: var(--el-color-success); }

.editor-block-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
  flex: 1;
}

.editor-block-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  font-size: 10px;
  font-weight: 600;
  color: var(--text-color-secondary);
  background: var(--card-bg);
  border-radius: 9px;
  border: 1px solid var(--card-border);
}

.editor-block-body {
  padding: 12px 14px;
}

/* Form */
.compact-form :deep(.el-form-item) {
  margin-bottom: 12px;
}

.compact-form :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}

.compact-form :deep(.el-form-item__label) {
  font-size: 11px;
  font-weight: 500;
  color: var(--text-color-secondary);
  margin-bottom: 4px;
}

.form-row {
  display: grid;
  gap: 12px;
}

.form-row--pair {
  grid-template-columns: 1fr 1fr;
}

/* Block shared */
.block-desc {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
}

.block-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.block-alert {
  margin-bottom: 12px;
  border-radius: 8px;
}

.block-note {
  margin: 10px 0 0;
  font-size: 11px;
  color: var(--text-color-placeholder);
  line-height: 1.4;
}

.block-empty {
  padding: 20px 14px;
  text-align: center;
  border: 1px dashed var(--card-border);
  border-radius: 8px;
  background: var(--panel-bg);
}

.block-empty-text {
  margin: 0 0 4px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-color-secondary);
}

.block-empty-hint {
  margin: 0;
  font-size: 11px;
  color: var(--text-color-placeholder);
}

/* Action cards */
.action-cards {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.action-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  border-left: 3px solid var(--card-border);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.action-card:hover {
  box-shadow: var(--workbench-control-shadow);
}

.action-card--add { border-left-color: var(--el-color-primary); }
.action-card--edge { border-left-color: var(--el-color-success); }
.action-card--field { border-left-color: var(--el-color-warning); }

.action-card-left {
  flex-shrink: 0;
}

.action-card-num {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  font-size: 10px;
  font-weight: 700;
  color: var(--text-color-secondary);
  background: var(--panel-bg);
  border-radius: 6px;
}

.action-card-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.action-card-label {
  font-size: 10px;
  font-weight: 600;
  color: var(--text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.action-card-detail {
  font-size: 12px;
  color: var(--text-color);
  font-family: ui-monospace, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.action-card-ops {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 4px;
}

.op-btn {
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 500;
  color: var(--el-color-primary);
  background: transparent;
  border: none;
  border-radius: 4px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.op-btn:hover {
  background: var(--student-accent-soft);
}

.op-btn--danger {
  color: var(--el-color-danger);
}

.op-btn--danger:hover {
  background: var(--el-color-danger-light-9);
}

/* Action panel */
.action-panel {
  margin-top: 10px;
  padding: 14px;
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.action-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--card-border);
}

.action-panel-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
}

.action-panel-close {
  display: flex;
  align-items: center;
  border: none;
  background: transparent;
  color: var(--text-color-secondary);
  cursor: pointer;
  padding: 4px;
  border-radius: 4px;
}

.action-panel-close:hover {
  color: var(--text-color);
  background: var(--card-bg);
}

.action-panel-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--card-border);
}

.action-panel-fade-enter-active,
.action-panel-fade-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.action-panel-fade-enter-from,
.action-panel-fade-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

.action-type-group {
  width: 100%;
}

.action-type-group :deep(.el-radio-button__inner) {
  padding: 5px 10px;
  font-size: 11px;
}

.field-path-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 6px;
}

.field-path-tag {
  cursor: pointer;
  font-size: 10px;
}

.expected-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}

/* Validators */
.validators-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.validator-card {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  background: var(--card-bg);
  border: 1px solid var(--card-border);
  border-radius: 8px;
  transition: box-shadow 0.15s ease;
}

.validator-card:hover {
  box-shadow: var(--workbench-control-shadow);
}

.validator-card-left {
  flex-shrink: 0;
  padding-top: 1px;
}

.validator-card-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.validator-card-summary {
  font-size: 12px;
  color: var(--text-color);
  font-family: ui-monospace, monospace;
}

.validator-card-hint {
  font-size: 11px;
  color: var(--text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.validator-card-ops {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 4px;
}
@container protocol (max-width: 680px) {
  .layout { overflow-y: auto; grid-template-columns: minmax(0, 1fr); grid-template-rows: minmax(170px, 34%) minmax(250px, 1fr); }
  .column-steps { border-top: 1px solid var(--student-border); }
}
</style>
