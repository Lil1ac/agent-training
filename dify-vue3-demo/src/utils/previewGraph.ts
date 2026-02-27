import type { StandardStep, StandardStepPolicy, StandardStepValidator, DifyGraph } from '@/types'

export interface PreviewGraphResult {
  nodes: DifyGraph['nodes']
  edges: DifyGraph['edges']
  warnings: string[]
  highlightNodeIds: string[]
  highlightEdgeIds: string[]
}

function extractGraph(obj: any): { nodes: any[]; edges: any[] } {
  if (!obj || typeof obj !== 'object') return { nodes: [], edges: [] }
  let g = obj
  if (obj.workflow?.graph) g = obj.workflow.graph
  else if (obj.graph) g = obj.graph
  const nodes = Array.isArray(g?.nodes) ? g.nodes : []
  const edges = Array.isArray(g?.edges) ? g.edges : []
  return { nodes, edges }
}

function findNodeById(nodes: any[], id: string) {
  return nodes.find(n => String(n?.id) === String(id))
}

function findEdgeByEndpoints(edges: any[], source: string, target: string) {
  return edges.find(
    e => String(e?.source) === String(source) && String(e?.target) === String(target)
  )
}

/**
 * 剥离节点的可配置内容，仅保留结构/展示用字段。
 * 未在步骤 1..K 中被「配置字段」的节点使用空参数/Prompt。
 */
function stripNodeContentForPreview(node: any): any {
  if (!node) return node
  const clone = JSON.parse(JSON.stringify(node))
  const data = clone?.data
  if (data && typeof data === 'object') {
    data.variables = []
    data.prompt_template = []
  }
  return clone
}

function normalizeFieldPath(p: string): string {
  return (p && String(p).startsWith('data.')) ? String(p).slice(5) : (p || '')
}

/** 从答案节点的 prompt_template 中取首个指定 role 的消息（用于回填） */
function getMessageByRole(pt: any[], role: string): { text?: string; id?: string } | null {
  if (!Array.isArray(pt)) return null
  for (const item of pt) {
    if (item && typeof item === 'object' && String(item.role) === role) return item
  }
  return null
}

/** 将答案节点中指定 role 的消息合并进预览节点的 prompt_template，只更新该 role 的 text */
function mergePromptRole(previewData: Record<string, any>, answerData: Record<string, any>, role: string) {
  const ansPt = answerData.prompt_template
  const msg = getMessageByRole(Array.isArray(ansPt) ? ansPt : [], role)
  if (!msg) return
  if (!Array.isArray(previewData.prompt_template)) previewData.prompt_template = []
  const list = previewData.prompt_template
  let found = list.find((m: any) => m && String(m.role) === role)
  if (found) {
    found.text = msg.text != null ? String(msg.text) : ''
    if (msg.id != null) found.id = msg.id
  } else {
    list.push({ role, text: msg.text != null ? String(msg.text) : '', id: msg.id || (typeof crypto !== 'undefined' && crypto.randomUUID ? crypto.randomUUID() : `pt-${role}`) })
  }
}

/**
 * 按「步骤 1..maxIndex 中已配置的字段路径」回填预览节点内容，支持分步回填 prompt_template.system / .user / .assistant。
 */
function fillConfiguredContent(
  nodeMap: Map<string, any>,
  answerNodes: any[],
  configuredFieldsByNode: Map<string, Set<string>>
) {
  for (const [nodeId, paths] of configuredFieldsByNode) {
    const previewNode = nodeMap.get(nodeId)
    const answerNode = findNodeById(answerNodes, nodeId)
    if (!previewNode?.data || !answerNode?.data) continue
    const ansData = answerNode.data as Record<string, any>
    const prevData = previewNode.data as Record<string, any>
    for (const rawPath of paths) {
      const path = normalizeFieldPath(rawPath)
      if (path === 'variables') {
        if (Array.isArray(ansData.variables)) {
          prevData.variables = JSON.parse(JSON.stringify(ansData.variables))
        }
      } else if (path === 'prompt_template') {
        if (Array.isArray(ansData.prompt_template)) {
          prevData.prompt_template = JSON.parse(JSON.stringify(ansData.prompt_template))
        }
      } else if (path === 'prompt_template.system' || path === 'prompt_template.user' || path === 'prompt_template.assistant') {
        const role = path.split('.')[1]
        mergePromptRole(prevData, ansData, role)
      }
      // 其他字段路径可在此扩展
    }
  }
}

/**
 * 根据步骤列表与模板图，计算「执行到当前选中步骤」时的预览图状态。
 * 从 templateGraph 出发，按顺序应用 ADD_NODE / CONNECT_EDGE / FIELD_EQUALS，返回节点、边、告警及高亮。
 * 规则：节点先以「空参数」加入；若在步骤 1..K 中有 FIELD_EQUALS(该节点)，则从答案图回填该节点的 parameters/Prompt，使每步的实时图与步骤一一对应。
 */
export function generatePreview(
  steps: StandardStep[],
  templateGraph: any,
  answerGraph: any,
  selectedStepIndex: number
): PreviewGraphResult {
  const template = extractGraph(templateGraph)
  const answer = extractGraph(answerGraph)
  const nodeMap = new Map<string, any>()
  const edgeByKey = new Map<string, any>()
  const warnings: string[] = []
  let highlightNodeIds: string[] = []
  let highlightEdgeIds: string[] = []
  /** 在步骤 1..maxIndex 中因 FIELD_EQUALS 而被配置过的 (nodeId -> 该节点已配置的 fieldPath 集合) */
  const configuredFieldsByNode = new Map<string, Set<string>>()

  const addNode = (node: any) => {
    if (!node?.id) return
    const id = String(node.id)
    if (nodeMap.has(id)) return
    nodeMap.set(id, stripNodeContentForPreview(node))
  }

  const addEdge = (edge: any) => {
    if (!edge?.source || !edge?.target) return
    const key = `${edge.source}-${edge.target}`
    if (edgeByKey.has(key)) return
    edgeByKey.set(key, JSON.parse(JSON.stringify(edge)))
  }

  // 1. 以模板图为起点
  template.nodes.forEach(addNode)
  template.edges.forEach((e: any) => addEdge(e))

  const maxIndex = Math.min(selectedStepIndex, steps.length - 1)
  if (maxIndex < 0) {
    return {
      nodes: Array.from(nodeMap.values()),
      edges: Array.from(edgeByKey.values()),
      warnings: [],
      highlightNodeIds: [],
      highlightEdgeIds: []
    }
  }

  for (let i = 0; i <= maxIndex; i++) {
    const step = steps[i]
    const validators: StandardStepValidator[] = Array.isArray(step?.validators) ? (step!.validators as StandardStepValidator[]) : []
    const policy: StandardStepPolicy | undefined = step?.policy
    const isSelected = i === maxIndex
    if (!validators.length) continue

    for (const validator of validators) {
      if (validator?.type === 'NODE_EXISTS') {
        const nodeId = validator.nodeId || (policy as any)?.targetNodeId
        if (nodeId) {
          const node = findNodeById(answer.nodes, nodeId)
          if (node) {
            addNode(node)
            if (isSelected) highlightNodeIds = [String(nodeId)]
          }
        }
      } else if (validator?.type === 'FIELD_EQUALS') {
        const nodeId = validator.nodeId
        const fieldPath = (validator as any).fieldPath ?? (validator as any).field_path
        if (nodeId) {
          const id = String(nodeId)
          if (!configuredFieldsByNode.has(id)) configuredFieldsByNode.set(id, new Set())
          if (fieldPath) {
            configuredFieldsByNode.get(id)!.add(fieldPath)
          } else {
            // 兼容旧协议：未指定 fieldPath 时按整段回填
            configuredFieldsByNode.get(id)!.add('data.variables').add('data.prompt_template')
          }
          if (isSelected) highlightNodeIds = [id]
        }
      } else if (validator?.type === 'EDGE_EXISTS') {
        const sourceId = validator.sourceNodeId || (policy as any)?.allowConnect?.[0]?.sourceNodeId
        const targetId = validator.targetNodeId || (policy as any)?.allowConnect?.[0]?.targetNodeId
        if (sourceId && targetId) {
          const hasSource = nodeMap.has(String(sourceId))
          const hasTarget = nodeMap.has(String(targetId))
          if (!hasSource) warnings.push(`步骤 ${i + 1}：连线前源节点 "${sourceId}" 尚未添加`)
          if (!hasTarget) warnings.push(`步骤 ${i + 1}：连线前目标节点 "${targetId}" 尚未添加`)
          const edge = findEdgeByEndpoints(answer.edges, sourceId, targetId)
          if (edge) {
            addEdge(edge)
            if (isSelected) {
              const eid = edge.id || `${sourceId}-${targetId}`
              highlightEdgeIds = [eid]
              highlightNodeIds = [String(sourceId), String(targetId)]
            }
          } else {
            if (isSelected && hasSource && hasTarget) {
              highlightNodeIds = [String(sourceId), String(targetId)]
              const eid = `e-${sourceId}-${targetId}`
              highlightEdgeIds = [eid]
              addEdge({ id: eid, source: sourceId, target: targetId })
            }
          }
        }
      }
    }
  }

  fillConfiguredContent(nodeMap, answer.nodes, configuredFieldsByNode)

  const previewNodes = Array.from(nodeMap.values())
  const previewEdges = Array.from(edgeByKey.values())

  return {
    nodes: previewNodes,
    edges: previewEdges,
    warnings,
    highlightNodeIds,
    highlightEdgeIds
  }
}
