<template>
  <div class="native-document-config">
    <DatasetPanel :key="nodeId" config-section="dataset" document-source
      :task-id="taskId" :form-data="formData" :can-edit="canChooseSource" :update-field="chooseSource">
      <template #document="{ dataset, records, busy }">
        <el-form-item class="document-choice" label="读取文档">
          <el-select :model-value="formData.document_id || undefined" filterable
            placeholder="选择已就绪的文档" no-data-text="请先上传文档并等待解析完成" :loading="busy"
            :disabled="!canEdit('data.document_id') || !dataset || dataset.rebuilding"
            @change="updateField('data.document_id', $event)">
            <el-option v-for="item in records" :key="item.documentId"
              :disabled="item.syncStatus !== 'READY'" :value="item.documentId"
              :label="item.fileName + (item.syncStatus === 'READY' ? '' : '（未就绪）')" />
          </el-select>
          <p v-if="formData.document_id && !busy && !usable(records)" role="alert" class="warning">
            当前文档未就绪或已不可用，请核对资料和解析状态。
          </p>
        </el-form-item>
        <p>按原顺序读取启用的段落，上限 64000 字符。自动判题不开放全文读取。</p>
      </template>
    </DatasetPanel>
  </div>
</template>

<script setup lang="ts">
import type { StudentDatasetDocumentRecord } from '@/api/knowledgeApi'
import DatasetPanel from '../knowledge-retrieval/Config.vue'

defineOptions({ inheritAttrs: false })
const props = defineProps<{
  nodeId?: string
  taskId?: string
  formData: Record<string, any>
  canEdit: (path: string) => boolean
  updateField: (path: string, value: any) => void
}>()

// 复用资料管理和状态轮询，文档节点只保存一对标识，不能写入检索参数或自动换掉文档。
const canChooseSource = () => props.canEdit('data.dataset_id') && props.canEdit('data.document_id')
function chooseSource(path: string, value: unknown) {
  if (path !== 'data.dataset_id' || typeof value !== 'string' || !canChooseSource()) return
  const next = value
  if (next === props.formData.dataset_id) return
  props.updateField('data.document_id', '')
  props.updateField('data.dataset_id', next)
}
function usable(records: StudentDatasetDocumentRecord[]) {
  return records.some(item => item.documentId === props.formData.document_id && item.syncStatus === 'READY')
}
</script>

<style scoped>
p { margin: 6px 0; font-size: var(--config-tip-size, 12px); color: var(--config-tip-color); line-height: 1.6; }
.warning { color: var(--el-color-warning); }
</style>
