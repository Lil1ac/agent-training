import { deepClone } from './workflowGraph.ts'

/**
 * 聊天工作流（advanced-chat）内置输入变量：
 * - 在 Dify DSL 中为 sys.query、sys.files（Start 节点 id=sys 时的变量）
 * - 请求时通过 body 顶层 query/files 传入，不放入 inputs
 */
export const APP_MODE_CHATFLOW = 'advanced-chat'
export const CHAT_START_NODE_ID = 'sys'

/** Start 节点变量名，对应 Dify DSL 的 sys.query、sys.files */
export const CHAT_SYS_QUERY_VAR = 'query'
export const CHAT_SYS_FILES_VAR = 'files'

/** 聊天工作流系统变量（只读，用于变量管理抽屉展示） */
export const CHAT_SYSTEM_VARIABLES = [
  {
    id: 'sys.query',
    name: '用户当轮输入',
    ref: '{{#sys.query#}}',
    type: 'string',
    description: '用户在本轮输入框输入的内容，在 Prompt、回复等节点中引用即可。'
  },
  {
    id: 'sys.files',
    name: '本轮附件',
    ref: '{{#sys.files#}}',
    type: 'Array[File]',
    description: '用户在本轮上传的附件列表，在需要附件的节点中引用即可。'
  }
] as const

export function isChatWorkflow(appMode: string | undefined): boolean {
  return appMode === APP_MODE_CHATFLOW
}

/**
 * 将图中所有「旧 Start 节点变量引用」改为 sys 引用（用于持久化与运行一致）。
 * 例如 {{#1772283445950.query#}} → {{#sys.query#}}，{{#1772283445950.files#}} → {{#sys.files#}}。
 */
function replaceStartNodeRefsInGraph(obj: any, oldStartId: string): any {
  if (obj == null) return obj
  if (typeof obj === 'string') {
    if (oldStartId === CHAT_START_NODE_ID) return obj
    const needle = `{{#${oldStartId}.`
    const sysPrefix = '{{#sys.'
    return obj.split(needle).join(sysPrefix)
  }
  if (Array.isArray(obj)) return obj.map((item) => replaceStartNodeRefsInGraph(item, oldStartId))
  if (typeof obj === 'object') {
    const out: Record<string, any> = {}
    for (const [k, v] of Object.entries(obj)) out[k] = replaceStartNodeRefsInGraph(v, oldStartId)
    return out
  }
  return obj
}

/**
 * 聊天工作流图归一化：Start 节点 id=sys，并把 query、files 从 Start 的 variables 里去掉（只作为 sys 系统变量，由请求顶层传入）。
 * 返回新对象。
 */
export function normalizeStartNodeIdToSys(graph: any): any {
  if (!graph?.nodes?.length) return graph
  const startNode = graph.nodes.find((n: any) => n.data?.type === 'start')
  if (!startNode) return graph
  const oldId = startNode.id
  let graphCopy = deepClone(graph)
  if (oldId !== CHAT_START_NODE_ID) graphCopy = replaceStartNodeRefsInGraph(graphCopy, oldId)
  const startInCopy = graphCopy.nodes.find((n: any) => n.id === oldId)
  if (!startInCopy) return graphCopy
  if (oldId !== CHAT_START_NODE_ID) {
    startInCopy.id = CHAT_START_NODE_ID
    if (Array.isArray(graphCopy.edges)) {
      graphCopy.edges = graphCopy.edges.map((e: any) => ({
        ...e,
        source: e.source === oldId ? CHAT_START_NODE_ID : e.source,
        target: e.target === oldId ? CHAT_START_NODE_ID : e.target
      }))
    }
  }
  const raw = Array.isArray(startInCopy.data?.variables) ? startInCopy.data.variables : []
  const vars = raw.filter((v: any) => {
    const key = (v?.variable ?? '').trim()
    return key !== CHAT_SYS_QUERY_VAR && key !== CHAT_SYS_FILES_VAR
  })
  startInCopy.data = startInCopy.data || {}
  startInCopy.data.variables = vars
  return graphCopy
}
