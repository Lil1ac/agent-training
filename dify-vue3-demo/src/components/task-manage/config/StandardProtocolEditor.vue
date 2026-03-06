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

    <div class="layout layout-refactor">
      <ProtocolCanvasTabs
        :graph-tab="graphTab"
        :pick-mode="pickMode"
        :answer-graph-for-canvas="answerGraphForCanvas"
        :preview-state="previewState"
        :answer-selected-node="answerSelectedNode"
        :preview-selected-node="previewSelectedNode"
        @update:graph-tab="(v) => (graphTab = v as 'answer' | 'preview')"
        @update:answer-selected-node="answerSelectedNode = $event"
        @update:preview-selected-node="previewSelectedNode = $event"
        @answer-node-click="onAnswerNodeClick"
        @preview-node-click="onPreviewNodeClick"
      />

      <div class="column-steps">
        <template v-if="!showStepDetailView">
          <el-collapse class="hooks-collapse">
            <el-collapse-item name="hooks" title="实训 Hook（执行前/后注入与质检）">
              <el-form label-position="top" class="form-tight">
                <el-form-item label="Hook 配置 JSON（pre: 执行前注入，post: 执行后质检）">
                  <el-input
                    v-model="hooksJson"
                    type="textarea"
                    :rows="6"
                    placeholder='{"pre":[{"type":"INJECT_CONSTRAINT","params":{"suffix":"请在回答中包含关键词：{keyword}"}}],"post":[{"type":"SUMMARY_RATIO_CHECK","params":{"maxRatio":0.3,"warningMessage":"摘要过长"}}]}'
                    @blur="applyHooksJson"
                  />
                  <el-text type="info" size="small">pre 会修改发给工作流的 inputs；post 会检查 outputs 并可能弹出警告。</el-text>
                </el-form-item>
              </el-form>
            </el-collapse-item>
          </el-collapse>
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
          <div class="steps-header steps-header--detail">
            <el-button text type="primary" class="back-btn" @click="showStepDetailView = false">
              <el-icon><ArrowLeft /></el-icon>
              返回列表
            </el-button>
            <el-tag v-if="activeStep" size="small" type="info">第 {{ activeIndex + 1 }} 步</el-tag>
          </div>
          <div class="step-detail-scroll">
            <div v-if="!activeStep" class="empty-editor">
              <el-empty description="请选择步骤" :image-size="60" />
            </div>
            <div v-else class="editor">
              <el-collapse v-model="editorCollapseActive" class="editor-collapse">
                <el-collapse-item name="base" title="引导信息">
                  <el-form label-position="top" class="form-tight">
                    <div class="form-grid-2">
                      <el-form-item label="Step ID">
                        <el-input v-model="activeStep.stepId" placeholder="例如：step_01" @change="emitIfChanged" />
                      </el-form-item>
                      <el-form-item label="序号（Index）">
                        <el-input-number v-model="activeStep.index" :min="1" :step="1" style="width: 100%" @change="syncIndex" />
                      </el-form-item>
                    </div>
                    <el-form-item label="标题">
                      <el-input v-model="activeStep.title" placeholder="例如：添加 LLM 节点" @input="emitIfChanged" />
                    </el-form-item>
                    <el-form-item label="指引文本">
                      <el-input v-model="activeStep.guide" type="textarea" :rows="6" placeholder="写给学生的操作指引" @input="emitIfChanged" />
                    </el-form-item>
                  </el-form>
                </el-collapse-item>

                <el-collapse-item name="policy" title="本步动作">
                  <div class="step-actions-block">
                    <p class="step-actions-desc">本步可包含多个原子动作，按顺序校验。左侧答案图可点选节点。</p>
                    <div class="step-actions-toolbar">
                      <el-button type="primary" size="small" @click="openActionDrawerForAdd">
                        <el-icon class="btn-icon"><Plus /></el-icon>
                        添加动作
                      </el-button>
                      <el-button
                        v-if="stepActions.length > 0"
                        size="small"
                        text
                        type="danger"
                        @click="clearStepActions"
                      >
                        清空本步
                      </el-button>
                    </div>

                    <div v-if="stepActions.length > 0" class="action-list">
                      <div
                        v-for="(action, idx) in stepActions"
                        :key="action.id"
                        class="action-card"
                        :class="{ 'action-card--add': action.type === 'ADD_NODE', 'action-card--edge': action.type === 'CONNECT_EDGE', 'action-card--field': action.type === 'CONFIGURE_FIELD' }"
                      >
                        <span class="action-card__ordinal">{{ idx + 1 }}</span>
                        <div class="action-card__main">
                          <span class="action-card__type">
                            {{ action.type === 'ADD_NODE' ? '添加节点' : action.type === 'CONNECT_EDGE' ? '连线' : '配置字段' }}
                          </span>
                          <span class="action-card__summary">
                            <template v-if="action.type === 'ADD_NODE'">
                              {{ action.nodeId }}<template v-if="action.nodeType"> · {{ action.nodeType }}</template>
                            </template>
                            <template v-else-if="action.type === 'CONNECT_EDGE'">
                              {{ action.sourceNodeId }} → {{ action.targetNodeId }}
                            </template>
                            <template v-else-if="action.type === 'CONFIGURE_FIELD'">
                              {{ action.fieldNodeId }} · {{ action.fieldPath }}
                            </template>
                          </span>
                        </div>
                        <div class="action-card__ops">
                          <el-button size="small" text type="primary" @click="openActionDrawerForEdit(idx)">编辑</el-button>
                          <el-button size="small" text type="danger" @click="removeStepAction(idx)">删除</el-button>
                        </div>
                      </div>
                    </div>

                    <div v-else class="action-list-empty">
                      <div class="action-list-empty__icon" aria-hidden="true" />
                      <p class="action-list-empty__text">暂无动作</p>
                      <p class="action-list-empty__hint">点击「添加动作」配置本步需完成的操作，可从左侧答案图点选节点。</p>
                    </div>

                    <!-- 内联表单：新增/编辑动作（不遮挡画布） -->
                    <transition name="action-form-fade">
                      <div v-if="actionDrawerVisible" class="action-form-panel">
                        <div class="action-form-panel__head">
                          <span class="action-form-panel__title">{{ actionDrawerTitle }}</span>
                          <el-button size="small" text @click="onActionDrawerClose" aria-label="关闭">
                            <el-icon><Close /></el-icon>
                          </el-button>
                        </div>
                        <el-form label-position="top" class="form-tight action-form-panel__form">
                          <el-form-item label="动作类型">
                            <el-radio-group v-model="stepActionType" @change="onStepActionTypeChange" class="action-type-radios">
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
                                clearable
                                :disabled="!!stepActionForm.nodeId"
                              >
                                <el-option v-for="opt in nodeTypeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
                              </el-select>
                              <el-text v-if="stepActionForm.nodeId" type="info" size="small">根据所选节点自动填充，不可修改</el-text>
                            </el-form-item>
                          </template>

                          <template v-else-if="stepActionType === 'CONNECT_EDGE'">
                            <el-form-item label="源节点">
                              <el-select
                                v-model="stepActionForm.sourceNodeId"
                                filterable
                                clearable
                                placeholder="可点选答案图"
                                style="width: 100%"
                                @focus="graphTab = 'answer'; pickMode = true"
                              >
                                <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.id} (${n.type})`" :value="n.id" />
                              </el-select>
                            </el-form-item>
                            <el-form-item label="目标节点">
                              <el-select
                                v-model="stepActionForm.targetNodeId"
                                filterable
                                clearable
                                placeholder="可点选答案图"
                                style="width: 100%"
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
                                @change="onConfigFieldNodeChange"
                                @focus="graphTab = 'answer'; pickMode = true"
                              >
                                <el-option v-for="n in nodesForSelect" :key="n.id" :label="`${n.title || n.id} (${n.type})`" :value="n.id" />
                              </el-select>
                            </el-form-item>
                            <el-form-item label="字段路径">
                              <el-select
                                v-model="stepActionForm.fieldPath"
                                filterable
                                default-first-option
                                placeholder="先选节点"
                                style="width: 100%"
                                :disabled="!stepActionForm.fieldNodeId"
                                clearable
                                @change="onFieldPathChange"
                              >
                                <el-option v-for="fp in fieldPathOptionsForConfigStep" :key="fp.value" :label="fp.label" :value="fp.value" />
                              </el-select>
                              <div v-if="selectedFieldNode && fieldPathOptionsForConfigStep.length" class="field-path-pick">
                                <span class="field-path-pick-label">点选：</span>
                                <div class="field-path-tags">
                                  <el-tag
                                    v-for="fp in fieldPathOptionsForConfigStep"
                                    :key="fp.value"
                                    class="field-path-tag"
                                    :type="stepActionForm.fieldPath === fp.value ? 'primary' : 'info'"
                                    effect="plain"
                                    @click="stepActionForm.fieldPath = fp.value; onFieldPathChange()"
                                  >
                                    {{ fp.label }}
                                  </el-tag>
                                </div>
                              </div>
                              <div v-else-if="selectedFieldNode && !stepActionForm.fieldPath" class="form-tip">根据节点列出可配置项</div>
                            </el-form-item>
                            <el-form-item label="期望值（可选）">
                              <div class="expected-value-row">
                                <el-input
                                  v-model="stepActionForm.equalsToText"
                                  type="textarea"
                                  :rows="2"
                                  placeholder="留空不校验"
                                  clearable
                                />
                                <div class="expected-value-actions">
                                  <el-button
                                    v-if="selectedFieldNode && stepActionForm.fieldPath"
                                    type="primary"
                                    link
                                    size="small"
                                    @click="fillExpectedFromCurrentNode"
                                  >
                                    使用该节点当前值
                                  </el-button>
                                  <el-button type="primary" link size="small" @click="openJsonFieldModal">弹窗编辑</el-button>
                                </div>
                              </div>
                            </el-form-item>
                          </template>

                          <div class="action-form-panel__footer">
                            <el-button size="small" @click="onActionDrawerClose">取消</el-button>
                            <el-button type="primary" size="small" @click="onActionDrawerOk">确定</el-button>
                          </div>
                        </el-form>
                      </div>
                    </transition>

                    <p class="step-actions-note">校验规则由上方动作自动生成，可在下方「校验规则」中微调。</p>
                  </div>
                </el-collapse-item>

                <el-collapse-item name="validators" title="校验规则">
                  <div class="validators-shell">
                    <el-alert type="info" :closable="false" show-icon class="mb-3">
                      校验规则通常由上方「本步动作」自动生成，你也可以在这里新增或编辑多条校验，使一步任务包含多个动作。
                    </el-alert>
                    <div class="validators-toolbar">
                      <el-button size="small" type="primary" @click="openValidatorDialog()">新增校验</el-button>
                      <el-button size="small" @click="copyValidatorsFromPrev" :disabled="activeIndex <= 0">
                        复制上一条步骤校验
                      </el-button>
                      <el-button
                        size="small"
                        type="danger"
                        text
                        @click="clearValidators"
                        :disabled="activeValidators.length === 0"
                      >
                        清空本步校验
                      </el-button>
                    </div>
                    <el-table :data="activeValidators" size="small" style="width: 100%">
                      <el-table-column label="类型" width="140">
                        <template #default="{ row }">
                          <el-tag size="small" effect="plain">{{ row.type }}</el-tag>
                        </template>
                      </el-table-column>
                      <el-table-column label="规则摘要">
                        <template #default="{ row }">
                          <span class="validator-summary">{{ summarizeValidator(row) }}</span>
                        </template>
                      </el-table-column>
                      <el-table-column label="提示信息" width="260">
                        <template #default="{ row }">
                          <span class="validator-message">{{ row.message || '-' }}</span>
                        </template>
                      </el-table-column>
                      <el-table-column label="操作" width="160">
                        <template #default="scope">
                          <el-button size="small" text type="primary" @click="openValidatorDialog(scope.$index)">
                            编辑
                          </el-button>
                          <el-button size="small" text type="danger" @click="removeValidator(scope.$index)">
                            删除
                          </el-button>
                        </template>
                      </el-table-column>
                    </el-table>
                    <div v-if="activeValidators.length === 0" class="empty-hint">
                      <el-text type="info">
                        请在「本步动作」中选择动作类型并填写配置，或点击「新增校验」手动添加其他动作校验。
                      </el-text>
                    </div>
                  </div>
                </el-collapse-item>
              </el-collapse>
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
import { ElMessage } from 'element-plus'
import { ArrowLeft, Close, Plus } from '@element-plus/icons-vue'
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

const hooksJson = ref('')
watch(
  () => localProtocol.value.hooks,
  (h) => {
    try {
      hooksJson.value = h && Object.keys(h).length > 0 ? JSON.stringify(h, null, 2) : ''
    } catch {
      hooksJson.value = ''
    }
  },
  { immediate: true, deep: true }
)
function applyHooksJson() {
  const raw = hooksJson.value?.trim()
  if (!raw) {
    if (localProtocol.value.hooks) {
      localProtocol.value = { ...localProtocol.value, hooks: undefined }
    }
    return
  }
  try {
    const parsed = JSON.parse(raw)
    if (parsed && typeof parsed === 'object') {
      localProtocol.value = { ...localProtocol.value, hooks: parsed }
    }
  } catch (e) {
    ElMessage.warning('Hook JSON 格式错误')
  }
}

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
  emitIfChanged,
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

const editorCollapseActive = ref<string[]>(['base', 'policy'])
const actionDrawerVisible = ref(false)

const actionDrawerTitle = computed(() => {
  if (editingActionId.value) {
    const idx = stepActions.value.findIndex((a) => a.id === editingActionId.value)
    return idx >= 0 ? `编辑动作 ${idx + 1}` : '编辑动作'
  }
  return '新增动作'
})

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

function setEditingValidator(v: any) {
  editingValidator.value = v
}
function setEditingEqualsMode(v: string) {
  editingEqualsMode.value = v as 'none' | 'number' | 'string' | 'boolean' | 'json'
}
function setEditingEqualsNumber(v: number) {
  editingEqualsNumber.value = v
}
function setEditingEqualsString(v: string) {
  editingEqualsString.value = v
}
function setEditingEqualsBoolean(v: boolean) {
  editingEqualsBoolean.value = v
}
function setEditingEqualsText(v: string) {
  editingEqualsText.value = v
}
</script>

<style scoped>
.protocol {
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

.layout {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: grid;
  grid-template-columns: 360px 1fr;
}
.layout-refactor {
  grid-template-columns: minmax(60%, 1fr) minmax(280px, 400px);
  gap: 0;
}

.column-steps {
  overflow: hidden;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}
.steps-header {
  flex-shrink: 0;
  padding: 12px 14px;
  border-bottom: 1px solid #e8e8e8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.steps-header--detail {
  padding: 8px 14px;
}
.back-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.step-detail-scroll {
  flex: 1;
  overflow-y: auto;
  min-height: 0;
  padding: 12px;
}
.editor-collapse {
  border: none;
}
.editor-collapse :deep(.el-collapse-item__header) {
  height: 40px;
  font-weight: 600;
}
.editor-collapse :deep(.el-collapse-item__wrap) {
  border-bottom: none;
  overflow: visible;
}
.editor-collapse :deep(.el-collapse-item__content) {
  overflow: visible;
}
.empty-editor {
  padding: 40px 0;
}
.editor {
  flex: 1 1 auto;
  min-height: 0;
  overflow: visible;
}
.mb-3 {
  margin-bottom: 12px;
}
.form-tight :deep(.el-form-item) {
  margin-bottom: 10px;
}
.form-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 4px;
  line-height: 1.4;
}
.field-path-pick {
  margin-top: 8px;
}
.field-path-pick-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  display: block;
  margin-bottom: 6px;
}
.field-path-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.field-path-tag {
  cursor: pointer;
}
.expected-value-row {
  width: 100%;
}
.expected-value-row :deep(.el-textarea__inner) {
  min-height: 56px;
}
.expected-value-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.validators-shell {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.validators-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.validator-summary {
  color: var(--el-text-color-regular);
}
.validator-message {
  color: var(--el-text-color-secondary);
  display: inline-block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 240px;
}
.empty-hint {
  padding: 10px 0 0;
}

/* 本步动作：动作列表 + 内联表单（不遮挡画布） */
.step-actions-block {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.step-actions-desc {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}
.step-actions-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.step-actions-toolbar .btn-icon {
  margin-right: 4px;
  font-size: 14px;
}
.action-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.action-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: var(--el-fill-color-blank);
  border-radius: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-left: 3px solid var(--el-border-color);
  transition: border-color 0.15s ease, background 0.15s ease;
}
.action-card:hover {
  background: var(--el-fill-color-light);
}
.action-card--add { border-left-color: var(--el-color-primary); }
.action-card--edge { border-left-color: var(--el-color-success); }
.action-card--field { border-left-color: var(--el-color-warning); }
.action-card__ordinal {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
  border-radius: 6px;
}
.action-card__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.action-card__type {
  font-size: 11px;
  font-weight: 500;
  color: var(--el-text-color-secondary);
  text-transform: uppercase;
  letter-spacing: 0.02em;
}
.action-card__summary {
  font-size: 13px;
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.action-card__ops {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 2px;
}
.action-list-empty {
  padding: 24px 16px;
  text-align: center;
  background: var(--el-fill-color-lighter);
  border-radius: 10px;
  border: 1px dashed var(--el-border-color-lighter);
}
.action-list-empty__icon {
  width: 40px;
  height: 40px;
  margin: 0 auto 10px;
  background: var(--el-border-color-lighter);
  border-radius: 50%;
  opacity: 0.8;
}
.action-list-empty__text {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--el-text-color-regular);
}
.action-list-empty__hint {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.4;
}
.step-actions-note {
  margin: 6px 0 0;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  line-height: 1.4;
}

/* 内联表单面板 */
.action-form-panel {
  margin-top: 4px;
  padding: 14px;
  background: var(--el-fill-color-light);
  border-radius: 10px;
  border: 1px solid var(--el-border-color-lighter);
}
.action-form-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.action-form-panel__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.action-form-panel__form :deep(.el-form-item) {
  margin-bottom: 12px;
}
.action-form-panel__form .action-type-radios {
  width: 100%;
}
.action-form-panel__form .action-type-radios :deep(.el-radio-button__inner) {
  padding: 6px 12px;
  font-size: 12px;
}
.action-form-panel__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.action-form-fade-enter-active,
.action-form-fade-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}
.action-form-fade-enter-from,
.action-form-fade-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}
</style>
