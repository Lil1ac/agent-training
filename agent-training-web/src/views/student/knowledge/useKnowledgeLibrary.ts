import { computed, onUnmounted, ref, watch, type Ref } from 'vue'
import knowledgeApi, { type DatasetItem, type StudentDatasetDocumentRecord } from '@/api/knowledgeApi'
import { isProcessing } from './knowledgeState'

export function useKnowledgeLibrary(userId: Ref<string>, datasetId: Ref<string>) {
  const datasets = ref<DatasetItem[]>([])
  const records = ref<StudentDatasetDocumentRecord[]>([])
  const selected = computed(() => datasets.value.find(item => item.id === datasetId.value))
  const loaded = ref(false)
  const loading = ref(false)
  const error = ref('')
  let sequence = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  async function refresh(background = false) {
    clearTimeout(timer)
    const current = ++sequence
    const owner = userId.value
    error.value = ''
    loading.value = !background
    try {
      if (!owner) {
        error.value = '无法确认当前账号，请重新登录'
        return
      }
      const list = await knowledgeApi.listStudentDatasets({ userId: owner })
      if (current !== sequence) return
      datasets.value = list
      // 地址中的编号只负责定位。先读取当前账号的可见列表，避免把任意编号直接传给文档接口。
      const dataset = selected.value
      if (dataset) {
        const documents = await knowledgeApi.listStudentUploadRecords(owner, dataset.id)
        if (current !== sequence) return
        records.value = documents
      } else {
        records.value = []
      }
      loaded.value = true

      // 只读列表刷新进度，不触发重试或重建。离开页面、切换身份和失败后都停止。
      const pending = dataset
        ? isProcessing(dataset.syncStatus) || records.value.some(item => isProcessing(item.syncStatus))
        : !datasetId.value && list.some(item => isProcessing(item.syncStatus))
      if (pending) {
        timer = setTimeout(() => refresh(true), 4000)
      }
    } catch {
      // 自动刷新失败时保留当前视图，避免丢失用户正在编辑的分段或设置。
      if (current === sequence && !background) error.value = '加载失败，请稍后重试'
    } finally {
      if (current === sequence) loading.value = false
    }
  }

  watch([userId, datasetId], ([owner], [previousOwner]) => {
    if (owner !== previousOwner) datasets.value = []
    records.value = []
    loaded.value = false
    void refresh()
  }, { immediate: true })

  onUnmounted(() => {
    sequence++
    clearTimeout(timer)
  })
  return { datasets, selected, records, loaded, loading, error, refresh }
}
