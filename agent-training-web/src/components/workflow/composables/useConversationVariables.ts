/**
 * 工作流会话变量组合逻辑：维护 advanced-chat 的 conversation variables 列表。
 * 供 WorkflowEditor/Workbench 注入到画布布局，不处理节点 DSL 序列化。
 */
import { ref, type Ref } from 'vue'
import { randomUUID } from '@/utils/uuid'

export interface ConversationVariableItem {
  id?: string
  name: string
  value_type?: string
  value?: string
  description?: string
}

export interface UseConversationVariablesOptions {
  /** 主数据源：当前图/进度数据（可能含 conversation_variables） */
  getGraphData: () => unknown
  /** 是否聊天工作流（仅此时同步与展示） */
  isChatWorkflow: Ref<boolean> | (() => boolean)
  /** 可选：无主数据或主数据无 conversation_variables 时的回退源（如任务模板） */
  getFallbackGraphData?: () => unknown
}

function readConversationVariablesFrom(data: unknown): ConversationVariableItem[] {
  if (data == null) return []
  const raw = typeof data === 'string' ? (data ? JSON.parse(data) : null) : data
  const list = (raw as Record<string, unknown>)?.conversation_variables
  if (!Array.isArray(list) || list.length === 0) return []
  return list.map((v: Record<string, unknown>) => {
    const id = v.id as string | undefined
    const name = (v.name ?? '') as string
    return {
      id,
      name: name.trim() || (id ?? ''),
      value_type: (v.value_type ?? 'string') as string,
      value: (v.value ?? '') as string,
      description: (v.description ?? '') as string
    }
  })
}

/**
 * 全局变量（conversation_variables）状态与操作，标准演练与自由实验共用。
 * 由调用方在加载图数据后调用 syncConversationVariablesFromGraph，保存时将 list 合并回图数据。
 */
export function useConversationVariables(options: UseConversationVariablesOptions) {
  const { getGraphData, getFallbackGraphData, isChatWorkflow } = options
  const conversationVariablesList: Ref<ConversationVariableItem[]> = ref([])
  const globalVarsDrawerVisible = ref(false)

  function syncConversationVariablesFromGraph() {
    const isChat = typeof isChatWorkflow === 'function' ? isChatWorkflow() : isChatWorkflow.value
    if (!isChat) return
    let list = readConversationVariablesFrom(getGraphData())
    if (list.length === 0 && getFallbackGraphData) {
      list = readConversationVariablesFrom(getFallbackGraphData())
    }
    conversationVariablesList.value = list
  }

  function addConversationVariable() {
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

  function openDrawer() {
    globalVarsDrawerVisible.value = true
  }

  function setDrawerVisible(v: boolean) {
    globalVarsDrawerVisible.value = v
  }

  return {
    conversationVariablesList,
    globalVarsDrawerVisible,
    syncConversationVariablesFromGraph,
    addConversationVariable,
    removeConversationVariable,
    touchConversationVariables,
    openDrawer,
    setDrawerVisible
  }
}
