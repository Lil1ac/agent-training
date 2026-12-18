import type { StandardStep, WorkflowEdge, WorkflowGraph, WorkflowNode } from '@/types'
import { deepClone, setByPath } from './workflowGraph.ts'

type GraphInput = Partial<WorkflowGraph> | { graph: WorkflowGraph } | null | undefined

/** 发布快照用 graph 保存画布，编辑中的草稿直接传入画布。 */
export function extractGraphForCanvas(input: GraphInput): WorkflowGraph {
  const graph = input && 'graph' in input ? input.graph : input
  return { nodes: graph?.nodes ?? [], edges: graph?.edges ?? [] }
}

function edgeKey(edge: WorkflowEdge) {
  return JSON.stringify([edge.source, edge.port ?? 'source', edge.target])
}

/** 编辑中的步骤尚未经过服务端校验，按 TaskConfigProtocol 的规则只允许 data 下的字段。 */
function validPath(path?: string): path is string {
  return !!path && /^data(?:\.[A-Za-z0-9_-]+)+$/.test(path)
    && !path.split('.').some(key => ['constructor', 'prototype', '__proto__'].includes(key))
}

function readField(node: WorkflowNode | undefined, path: string): unknown {
  let value: unknown = node
  for (const key of path.split('.')) {
    if (!value || typeof value !== 'object' || !Object.prototype.hasOwnProperty.call(value, key)) return undefined
    value = (value as Record<string, unknown>)[key]
  }
  return value
}

/** 与发布校验顺序一致，每一步先加入节点，再校验连线和字段。预览只修改副本。 */
export function generatePreview(
  steps: StandardStep[],
  templateGraph: GraphInput,
  answerGraph: GraphInput,
  selectedStepIndex: number
) {
  const template = deepClone(extractGraphForCanvas(templateGraph))
  const answer = extractGraphForCanvas(answerGraph)
  const reference = new Map(answer.nodes.map(node => [node.id, node]))
  const nodes = new Map(template.nodes.map(node => [node.id, node]))
  const edges = new Map(template.edges.map(edge => [edgeKey(edge), edge]))
  const warnings: string[] = []
  const highlightNodeIds = new Set<string>()
  const highlightEdgeIds = new Set<string>()

  const end = Math.min(selectedStepIndex, steps.length - 1)
  for (let index = 0; index <= end; index++) {
    const validators = steps[index]?.validators ?? []
    const warn = (detail: string) => warnings.push(`步骤 ${index + 1}：${detail}`)
    for (const rule of validators) {
      if (rule.type !== 'NODE_EXISTS') continue
      const node = rule.nodeId && reference.get(rule.nodeId)
      if (!node) {
        warn('参考图中找不到要添加的节点')
        continue
      }
      if (!nodes.has(node.id)) {
        // 只展示节点本身，尚未要求填写的提示词、文档及工具参数不能提前出现在进度图。
        const { type, title } = node.data
        nodes.set(node.id, { ...deepClone(node), data: { type, title } })
      }
      if (index === end) highlightNodeIds.add(node.id)
    }

    for (const rule of validators) {
      if (rule.type === 'EDGE_EXISTS') {
        const { sourceNodeId: source, targetNodeId: target, sourceHandle } = rule
        if (!source || !target || !nodes.has(source) || !nodes.has(target)) {
          warn('连线前需要先添加起点和终点')
          continue
        }
        const matches = answer.edges.filter(e => e.source === source && e.target === target
          && (!sourceHandle || (e.port ?? 'source') === sourceHandle))
        const [edge] = matches
        if (matches.length > 1) {
          warn(`${source} → ${target} 有多个出口，请指定连线出口`)
          continue
        }
        if (!edge) {
          warn(`参考图中找不到连线 ${source} → ${target}`)
          continue
        }
        const key = edgeKey(edge)
        if (!edges.has(key)) edges.set(key, deepClone(edge))
        if (index === end) {
          highlightEdgeIds.add(edges.get(key)!.id || [source, edge.port ?? 'source', target, 'target'].join('-'))
          highlightNodeIds.add(source)
          highlightNodeIds.add(target)
        }
      } else if (rule.type === 'FIELD_EQUALS') {
        const { nodeId, fieldPath } = rule
        const node = nodeId && nodes.get(nodeId)
        if (!node || !validPath(fieldPath)) {
          warn('字段配置缺少有效的节点或字段路径')
          continue
        }
        const value = readField(reference.get(node.id), fieldPath)
        // 尚未在教学环境绑定的资源字段可以留空。
        if (value !== undefined) setByPath(node, fieldPath, deepClone(value))
        if (index === end) highlightNodeIds.add(node.id)
      }
    }
  }

  return {
    nodes: [...nodes.values()],
    edges: [...edges.values()],
    warnings,
    highlightNodeIds: [...highlightNodeIds],
    highlightEdgeIds: [...highlightEdgeIds],
  }
}
