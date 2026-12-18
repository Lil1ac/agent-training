import { processGraphData } from '@/utils/workflowSerializer'

export interface TaskGraphNodeOption {
  id: string
  type: string
  title: string
  data: Record<string, any>
}

export function parseTaskGraphData(data: any): any {
  if (typeof data !== 'string') return data || {}
  const text = data.trim()
  return text ? JSON.parse(text) : {}
}

export function getGraphPayload(data: any): { nodes?: any[]; edges?: any[] } | null {
  const raw = processGraphData(data)
  return Array.isArray(raw?.nodes) && Array.isArray(raw?.edges) ? raw : null
}

export function toGraphNodeOptions(graphPayload: { nodes?: any[] } | null | undefined): TaskGraphNodeOption[] {
  const nodes: any[] = Array.isArray(graphPayload?.nodes) ? graphPayload.nodes : []
  return nodes.map((n: any) => {
    const data = n?.data || {}
    const type = data.type || ''
    const title = data.title || data.label || ''
    return { id: String(n.id), type: String(type), title: String(title), data }
  })
}
