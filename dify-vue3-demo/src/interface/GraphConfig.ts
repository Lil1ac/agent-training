export interface GraphConfig {
  nodes: Record<string, NodeConfig>
  defaultRules: Record<string, NodeConfig>
  global: GlobalConfig
}

export interface NodeConfig {
  lockPosition?: boolean
  allowDelete?: boolean
  editableFields?: string[] | null
}

export interface GlobalConfig {
  allowAddNode?: boolean
  allowDeleteNode?: boolean
  allowChangeEdge?: boolean
}
