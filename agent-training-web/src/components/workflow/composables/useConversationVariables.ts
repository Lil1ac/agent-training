/**
 * 工作流应用级配置组合逻辑：维护 Dify 顶层 features、环境变量、会话变量。
 * 历史上该文件只处理 conversation_variables；为兼容既有调用，保留原导出名。
 */
import { ref, type Ref } from 'vue'
import { randomUUID } from '@/utils/uuid'
import {
  createDefaultFeatures,
  hasWorkflowTopLevelField,
  readConversationVariablesFrom,
  readEnvironmentVariablesFrom,
  readFeaturesFrom,
  type ConversationVariableItem,
  type EnvironmentVariableItem,
  type WorkflowFeatures
} from '@/utils/workflowDifyNormalize'

export type { ConversationVariableItem, EnvironmentVariableItem, WorkflowFeatures }

export interface UseConversationVariablesOptions {
  /** 主数据源：当前图/进度数据（可能含 features/environment_variables/conversation_variables） */
  getGraphData: () => unknown
  /** 是否聊天工作流（仅此时同步与展示 conversation_variables） */
  isChatWorkflow: Ref<boolean> | (() => boolean)
  /** 可选：无主数据或主数据无变量时的回退源（如任务模板） */
  getFallbackGraphData?: () => unknown
  /** 当前 Dify 应用模式，用于 features 默认值归一化 */
  getAppMode?: () => string | undefined
}

function toEditableValue(value: unknown): string {
  if (value == null) return ''
  if (typeof value === 'object') return JSON.stringify(value, null, 2)
  return String(value)
}

function toEditableEnvironmentVariables(list: EnvironmentVariableItem[]): EnvironmentVariableItem[] {
  return list.map((v) => ({
    ...v,
    value: toEditableValue(v.value)
  }))
}

function toEditableConversationVariables(list: ConversationVariableItem[]): ConversationVariableItem[] {
  return list.map((v) => ({
    ...v,
    value: toEditableValue(v.value)
  }))
}

/**
 * 全局变量（conversation_variables）状态与操作，标准演练与自由实验共用。
 * 由调用方在加载图数据后调用 syncConversationVariablesFromGraph，保存时将 list 合并回图数据。
 */
export function useConversationVariables(options: UseConversationVariablesOptions) {
  const { getGraphData, getFallbackGraphData, isChatWorkflow, getAppMode } = options
  const environmentVariablesList: Ref<EnvironmentVariableItem[]> = ref([])
  const conversationVariablesList: Ref<ConversationVariableItem[]> = ref([])
  const featuresConfig: Ref<WorkflowFeatures> = ref(createDefaultFeatures(getAppMode?.()))
  const globalVarsDrawerVisible = ref(false)

  function isChat() {
    return typeof isChatWorkflow === 'function' ? isChatWorkflow() : isChatWorkflow.value
  }

  function syncAppConfigFromGraph() {
    const isChat = typeof isChatWorkflow === 'function' ? isChatWorkflow() : isChatWorkflow.value
    const appMode = getAppMode?.()
    const primary = getGraphData()
    const fallback = getFallbackGraphData?.()

    let envList = readEnvironmentVariablesFrom(primary)
    if (envList.length === 0 && fallback) envList = readEnvironmentVariablesFrom(fallback)
    environmentVariablesList.value = toEditableEnvironmentVariables(envList)

    let convList = isChat ? readConversationVariablesFrom(primary, appMode) : []
    if (isChat && convList.length === 0 && fallback) convList = readConversationVariablesFrom(fallback, appMode)
    conversationVariablesList.value = toEditableConversationVariables(convList)

    // 只有主数据确实包含 features 时才用它覆盖模板，避免默认值把模板 features 清空。
    const sourceForFeatures = hasWorkflowTopLevelField(primary, 'features') ? primary : fallback
    featuresConfig.value = sourceForFeatures
      ? readFeaturesFrom(sourceForFeatures, appMode)
      : createDefaultFeatures(appMode)
  }

  function syncConversationVariablesFromGraph() {
    syncAppConfigFromGraph()
  }

  function addEnvironmentVariable() {
    environmentVariablesList.value = [
      ...environmentVariablesList.value,
      { id: randomUUID(), name: '', value_type: 'string', value: '', description: '' }
    ]
  }

  function removeEnvironmentVariable(index: number) {
    environmentVariablesList.value = environmentVariablesList.value.filter((_, i) => i !== index)
  }

  function touchEnvironmentVariables() {
    environmentVariablesList.value = [...environmentVariablesList.value]
  }

  function addConversationVariable() {
    if (!isChat()) return
    conversationVariablesList.value = [
      ...conversationVariablesList.value,
      { id: randomUUID(), name: '', value_type: 'string', value: '', description: '' }
    ]
  }

  function removeConversationVariable(index: number) {
    conversationVariablesList.value = conversationVariablesList.value.filter((_, i) => i !== index)
  }

  function touchConversationVariables() {
    conversationVariablesList.value = [...conversationVariablesList.value]
  }

  function touchFeatures(next?: WorkflowFeatures) {
    featuresConfig.value = { ...featuresConfig.value, ...(next || {}) }
  }

  function openDrawer() {
    globalVarsDrawerVisible.value = true
  }

  function setDrawerVisible(v: boolean) {
    globalVarsDrawerVisible.value = v
  }

  return {
    environmentVariablesList,
    conversationVariablesList,
    featuresConfig,
    globalVarsDrawerVisible,
    syncAppConfigFromGraph,
    syncConversationVariablesFromGraph,
    addEnvironmentVariable,
    removeEnvironmentVariable,
    touchEnvironmentVariables,
    addConversationVariable,
    removeConversationVariable,
    touchConversationVariables,
    touchFeatures,
    openDrawer,
    setDrawerVisible
  }
}
