import { reactive } from 'vue'
import { modelCatalogApi, type ModelCatalog, type ModelSelection, type WorkflowModelType } from '@/api/modelCatalogApi'

interface CatalogState {
  catalog?: ModelCatalog
  loading: boolean
  error: boolean
  loadedAt: number
}

const state = reactive<Record<WorkflowModelType, CatalogState>>({
  llm: { loading: false, error: false, loadedAt: 0 },
  rerank: { loading: false, error: false, loadedAt: 0 }
})
const pending: Partial<Record<WorkflowModelType, Promise<void>>> = {}

export function modelKey(selection: ModelSelection) {
  return JSON.stringify([selection.provider, selection.model])
}

export function useModelCatalog(type: WorkflowModelType) {
  return state[type]
}

export function loadModelCatalog(type: WorkflowModelType, force = false): Promise<void> {
  const current = state[type]
  const inFlight = pending[type]
  if (inFlight) return inFlight
  if (!force && current.catalog && Date.now() - current.loadedAt < 30_000) return Promise.resolve()

  current.loading = true
  current.error = false
  const load = modelCatalogApi.get(type)
    .then(catalog => {
      current.catalog = catalog
      current.loadedAt = Date.now()
    })
    .catch(() => { current.error = true })
    .finally(() => {
      current.loading = false
      delete pending[type]
    })
  pending[type] = load
  return load
}

export async function saveDefaultModel(type: WorkflowModelType, selection: ModelSelection) {
  await modelCatalogApi.setDefault(type, { provider: selection.provider, model: selection.model })
  // 等在途读取结束再刷新，避免旧目录盖掉刚保存的默认值。
  await pending[type]
  await loadModelCatalog(type, true)
}
