import request from '@/utils/request'

export type WorkflowModelType = 'llm' | 'rerank'
export type PlatformModelType = WorkflowModelType | 'text-embedding'

export interface ModelSelection {
  provider: string
  model: string
}

export interface WorkflowModel extends ModelSelection {
  id?: string
  providerLabel: string
  label: string
  mode: string
}

export interface ModelCatalog {
  models: WorkflowModel[]
  defaultModel: WorkflowModel | null
  configuredDefault: ModelSelection | null
}

export const modelCatalogApi = {
  get: (type: PlatformModelType) =>
    request.get<unknown, ModelCatalog>(`/models/catalog/${type}`),
  setDefault: (type: WorkflowModelType, model: ModelSelection) =>
    request.put<unknown, void>(`/models/catalog/${type}/default`, model)
}
