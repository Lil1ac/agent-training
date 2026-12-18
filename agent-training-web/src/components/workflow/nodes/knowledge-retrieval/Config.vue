<template>
  <div class="kr-node-config">
    <div v-if="showDatasetSection" class="section">
      <div class="dataset-head">
        <div class="dataset-head__text">
          <h4>资料集</h4>
          <p v-if="gradedStudent">只列出本题指定的共享知识库。请在循环和迭代外使用。</p>
          <p v-else-if="documentSource">选择本人或教师共享的资料。上传新文档后，等解析完成再选择。</p>
          <p v-else>选择自己的资料或教师共享资料，每个节点检索一个库。</p>
        </div>
        <el-tooltip content="刷新资料集列表" placement="top">
          <el-button
            circle
            size="small"
            :icon="Refresh"
            :loading="datasetsLoading"
            @click="fetchDatasets"
          />
        </el-tooltip>
      </div>
      <div class="dataset-actions">
          <el-button v-if="!gradedStudent && canEdit('data.dataset_id')" type="primary" plain size="small" :icon="Plus" :disabled="!currentUserId" @click="openCreateDatasetDialog">
            新建
          </el-button>
          <el-button v-if="!gradedStudent && canEdit('data.dataset_id')" plain size="small" :icon="Upload" :disabled="!currentUserId || !datasetOptions.some(ds => canManageDataset(ds.id))" @click="openUploadDialog">
            上传
          </el-button>
          <el-button plain size="small" :icon="View" :disabled="!selectedDatasetId" @click="openContentDialog">
            查看内容
          </el-button>
          <el-button v-if="!gradedStudent && canEdit('data.dataset_id')" plain size="small" type="danger" :icon="Delete" :disabled="!canDeleteSelectedDataset" @click="confirmDeleteSelectedDataset">
            删除
          </el-button>
      </div>
      <el-select
        :model-value="selectedDatasetId"
        placeholder="选择资料集"
        :disabled="!canEdit('data.dataset_id')"
        :loading="datasetsLoading"
        style="width: 100%"
        clearable
        @change="onDatasetIdChange"
      >
        <el-option
          v-for="ds in availableDatasets"
          :key="ds.id"
          :label="ds.name"
          :value="ds.id"
        >
          <div class="dataset-option">
            <span class="dataset-option__name">{{ ds.name }}</span>
            <span class="dataset-option__meta">
              {{ ds.visibility === 'TEACHER_SHARED' ? '教师共享' : '我的资料集' }}
              <template v-if="ds.totalDocuments != null"> · {{ ds.totalDocuments }} 文档</template>
              <template v-if="ds.syncStatus && ds.syncStatus !== 'READY'"> · {{ statusLabel(ds.syncStatus) }}</template>
            </span>
          </div>
        </el-option>
      </el-select>
      <slot v-if="documentSource" name="document" :dataset="selectedDataset" :records="documentsForSource"
        :busy="datasetsLoading || uploadsLoading" />
      <ExperimentKnowledgeTrial
        v-if="!documentSource && selectedDataset?.visibility === 'TEACHER_SHARED' && selectedDataset.syncStatus === 'READY'
          && !selectedDataset.rebuilding && selectedDataset.indexingTechnique !== 'economy'"
        :key="selectedDataset.id"
        :dataset="selectedDataset"
      />
      <div v-if="currentUserId && selectedDatasetId" v-loading="uploadsLoading" class="upload-status-list">
        <div v-if="selectedDataset" class="sync-dataset-status">
          <span>{{ selectedDataset.name }}</span>
          <el-tag size="small" :type="statusTone(selectedDataset.syncStatus)">{{ statusLabel(selectedDataset.syncStatus || 'READY') }}</el-tag>
          <span v-if="selectedDataset.rebuilding" class="form-tip">{{ selectedDataset.readyDocuments || 0 }} / {{ selectedDataset.totalDocuments || 0 }} 份文档就绪</span>
          <el-button v-if="canManageDataset(selectedDataset.id)" link type="primary" @click="openDatasetSettings(selectedDataset.id)">知识库设置</el-button>
          <el-button v-if="canManageDataset(selectedDataset.id)" link type="primary" :loading="rebuilding[selectedDataset.id]"
            :disabled="selectedDataset.rebuilding && selectedDataset.syncStatus !== 'FAILED'" @click="rebuildDataset(selectedDataset.id)">重建索引</el-button>
          <el-button v-if="selectedDataset.syncStatus === 'FAILED' && canManageDataset(selectedDataset.id)" link type="primary"
            :loading="retrying[selectedDataset.id]" @click="retrySync(selectedDataset.id)">重试同步</el-button>
          <span v-if="selectedDataset.syncError" class="sync-error">{{ selectedDataset.syncError }}</span>
        </div>
        <div v-if="recentUploads.length === 0 && !uploadsLoading" class="upload-status-empty">
          当前已选资料集暂无上传记录
        </div>
        <div v-for="item in recentUploads" :key="item.documentId" class="upload-status-item">
          <span class="upload-status-item__name">{{ item.fileName }}</span>
          <el-tag size="small" effect="plain" :type="statusTone(item.syncStatus)">
            {{ statusLabel(item.syncStatus) }}
          </el-tag>
          <el-button v-if="item.syncStatus === 'FAILED' && canManageDataset(item.datasetId)" link type="primary" size="small"
            :loading="retrying[item.documentId || '']" @click="retrySync(item.datasetId, item.documentId)">重试同步</el-button>
          <el-button v-if="item.documentId" link type="primary" size="small" @click="downloadUploadOriginal(item)">下载原件</el-button>
          <el-button
            v-if="item.documentId && canManageDataset(item.datasetId)"
            link
            type="danger"
            size="small"
            @click="confirmDeleteDocument(item)"
          >
            删除
          </el-button>
          <span v-if="item.syncError" class="sync-error">{{ item.syncError }}</span>
        </div>
      </div>
    </div>

    <!-- 查询文本：选择作为检索 query 的变量（通常选 Start 节点的输入变量） -->
    <div v-if="showSettingsSection" class="section">
      <h4>查询文本</h4>
      <div class="form-tip section-tip">选择用于知识库检索的查询变量，一般选择「用户输入」节点中的文本变量</div>
      <VariableSelector
        :model-value="queryVariableSelector"
        :disabled="!canEdit('data.query_variable_selector')"
        :source-nodes="sourceNodes"
        @update:model-value="onQueryVariableSelectorChange"
      />
    </div>

    <!-- 查看知识库内容弹窗：append-to-body 避免被属性配置浮动抽屉裁切 -->
    <el-dialog
      v-if="showDatasetSection"
      v-model="contentDialogVisible"
      title="查看知识库内容"
      width="min(560px, 92vw)"
      class="content-dialog"
      append-to-body
      destroy-on-close
      @closed="onContentDialogClosed"
    >
      <p class="form-tip dialog-tip">{{ selectedDataset?.name }} · 自己的资料可进入“管理正文与分段”编辑。</p>
      <template v-if="previewDatasetId">
        <div v-loading="documentsLoading" class="documents-box">
          <div v-if="documentList.length === 0 && !documentsLoading" class="content-empty">暂无文档</div>
          <template v-else>
            <div class="doc-list">
              <div
                v-for="doc in documentList"
                :key="doc.id"
                class="doc-item"
                :class="{ active: selectedDocumentId === doc.id }"
                @click="selectDocument(doc.id)"
              >
                <span class="doc-name">{{ doc.name || doc.id }}</span>
                <span class="doc-meta">{{ statusLabel(doc.syncStatus) }}</span>
              </div>
            </div>
            <div v-if="documentTotal > documentLimit" class="pagination-row">
              <el-button
                size="small"
                :disabled="documentPage <= 1"
                @click="documentPage--; loadDocuments()"
              >
                上一页
              </el-button>
              <span class="page-info">第 {{ documentPage }} 页 / 共 {{ documentTotal }} 条</span>
              <el-button
                size="small"
                :disabled="documentPage * documentLimit >= documentTotal"
                @click="documentPage++; loadDocuments()"
              >
                下一页
              </el-button>
            </div>
          </template>
        </div>
        <template v-if="selectedDocumentId">
          <div class="segments-header">
            段落内容
            <el-button type="primary" size="small" link @click="contentEditorVisible = true">管理正文与分段</el-button>
            <el-button type="primary" size="small" link :loading="originalDownloading" @click="downloadSelectedOriginal">
              下载原件
            </el-button>
          </div>
          <div v-loading="segmentsLoading" class="segments-box">
            <div v-if="segmentList.length === 0 && !segmentsLoading" class="content-empty">暂无可预览段落，解析完成后可查看。</div>
            <div v-else class="segment-list">
              <div v-for="seg in segmentList" :key="seg.id" class="segment-item">
                <div class="segment-content">
                  {{ isSegmentExpanded(seg.id) ? (seg.content || '(无内容)') : truncateContent(seg.content, 200) }}
                </div>
                <el-button
                  v-if="(seg.content?.length ?? 0) > 200"
                  link
                  type="primary"
                  size="small"
                  class="expand-btn"
                  @click="toggleSegmentExpand(seg.id)"
                >
                  {{ isSegmentExpanded(seg.id) ? '收起' : '展开' }}
                </el-button>
                <span v-if="seg.sourcePage" class="segment-meta">{{ segmentSource(seg) }}</span>
                <span class="segment-meta">{{ seg.content.length }} 字</span>
              </div>
            </div>
            <div v-if="segmentTotal > segmentLimit" class="pagination-row">
              <el-button
                size="small"
                :disabled="segmentPage <= 1"
                @click="segmentPage--; loadSegments()"
              >
                上一页
              </el-button>
              <span class="page-info">第 {{ segmentPage }} 页 / 共 {{ segmentTotal }} 条</span>
              <el-button
                size="small"
                :disabled="segmentPage * segmentLimit >= segmentTotal"
                @click="segmentPage++; loadSegments()"
              >
                下一页
              </el-button>
            </div>
          </div>
        </template>
      </template>
      <template #footer>
        <el-button @click="contentDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="contentEditorVisible" title="正文与分段" width="min(880px, 94vw)" append-to-body destroy-on-close>
      <KnowledgeDocumentContent v-if="contentEditorVisible && selectedDocumentId" :dataset-id="previewDatasetId"
        :document-id="selectedDocumentId" :editable="canManageDataset(previewDatasetId)" @changed="onContentChanged" />
    </el-dialog>

    <el-dialog
      v-if="showDatasetSection"
      v-model="createDatasetDialogVisible"
      title="新建资料集"
      width="min(720px, 92vw)"
      append-to-body
      destroy-on-close
    >
      <el-form label-position="top" class="dataset-dialog-form">
        <el-form-item label="名称">
          <el-input v-model="createDatasetForm.name" placeholder="例如：产品使用手册" maxlength="40" show-word-limit />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createDatasetForm.description" type="textarea" :rows="3" placeholder="可选，说明这个资料集存放哪些资料" />
        </el-form-item>
        <el-form-item v-if="canCreateSharedDataset">
          <el-checkbox v-model="createDatasetForm.sharedForGrading">设为判题共享知识库</el-checkbox>
        </el-form-item>
        <KnowledgeDatasetSettingsForm v-model="createSettings" />
      </el-form>
      <template #footer>
        <el-button @click="createDatasetDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="createDatasetLoading" @click="submitCreateDataset">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="settingsDialogVisible" title="知识库设置" width="min(720px, 92vw)" append-to-body destroy-on-close>
      <p class="form-tip">保存后将按新配置重建全部文件索引。重建期间暂停该库检索，原件仍可下载。</p>
      <el-form label-position="top" class="dataset-dialog-form">
        <KnowledgeDatasetSettingsForm v-model="editingSettings" />
      </el-form>
      <template #footer>
        <el-button @click="settingsDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="settingsSaving" :disabled="settingsBusy" @click="saveDatasetSettings">保存并重建</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-if="showDatasetSection"
      v-model="uploadDialogVisible"
      title="上传文档到资料集"
      width="min(680px, 92vw)"
      append-to-body
      destroy-on-close
      @closed="resetUploadDialog"
    >
      <el-form label-position="top" class="dataset-dialog-form">
        <el-form-item label="目标 Dataset">
          <el-select v-model="uploadDatasetId" filterable placeholder="选择要上传到的 Dataset" style="width: 100%">
            <el-option v-for="ds in datasetOptions.filter(item => canManageDataset(item.id))" :key="ds.id" :label="ds.name" :value="ds.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="文档文件">
          <el-upload
            :auto-upload="false"
            :limit="1"
            :on-change="onUploadFileChange"
            :on-remove="onUploadFileRemove"
            :accept="uploadFormats.map(ext => '.' + ext).join(',')"
          >
            <el-button>选择文件</el-button>
            <template #tip>
              <div class="form-tip">
                支持 {{ uploadFormats.join('、') }}，单份不超过 10 MB。文本请使用 UTF-8。
                每份最多 256 段，每库最多 1024 个启用段。
                <template v-if="uploadFormats.includes('pdf')">PDF 最多 32 页，其中扫描页最多 12 页。图片和扫描页使用中英文 OCR。</template>
              </div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploadLoading" :disabled="!uploadFile || !uploadDatasetId" @click="submitUploadDocument">上传并绑定</el-button>
      </template>
    </el-dialog>

    <div v-if="showSettingsSection" class="section">
      <h4>检索设置</h4>
      <el-select aria-label="检索方式"
        :model-value="formData.retrieval?.search_method ?? 'semantic_search'"
        :disabled="!canEdit('data.retrieval.search_method')"
        @change="updateField('data.retrieval.search_method', $event)">
        <el-option label="全文检索" value="full_text_search" />
        <el-option label="语义检索" value="semantic_search" :disabled="selectedDataset?.indexingTechnique === 'economy'" />
        <el-option label="混合检索" value="hybrid_search" :disabled="selectedDataset?.indexingTechnique === 'economy'" />
      </el-select>
      <p v-if="formData.retrieval?.search_method === 'hybrid_search'" class="form-tip">
        全文和向量分别召回，再按排名合并。
      </p>
      <el-form label-position="top" class="retrieval-params">
        <el-form-item label="Top K">
          <el-input-number
            :model-value="formData.retrieval?.top_k"
            :min="1"
            :max="10"
            :disabled="!canEdit('data.retrieval.top_k')"
            @change="onTopKChange"
          />
        </el-form-item>
        <el-form-item label="重排序">
          <el-switch
            :model-value="rerankingEnable"
            :disabled="!canEdit('data.retrieval.reranking_enable')"
            @change="onRerankingEnableChange"
          />
        </el-form-item>
        <div v-if="rerankingEnable" class="rerank-model-select">
          <p class="form-tip">问题和最多 16 个候选段落会发送给所选重排模型。</p>
          <el-form-item label="重排模型" required>
            <WorkflowModelSelect
              type="rerank"
              :selection="selectedReranker"
              :disabled="!canEdit('data.retrieval.reranking_model')"
              @select="onRerankModelChange"
            />
          </el-form-item>
        </div>
      </el-form>
    </div>

  </div>
</template>

<script setup lang="ts">
import KnowledgeDocumentContent from './KnowledgeDocumentContent.vue'
import { ref, computed, watch, onMounted, onUnmounted, inject } from 'vue'
import { usePracticeContext } from '../../composables/usePracticeContext'
import { workflowDatasetsKey } from '@/utils/workflowGraphSpec'
import { segmentSource, type KnowledgeSegment } from '@/api/knowledgeContentApi'
import { statusLabel, statusTone } from '@/views/student/knowledge/knowledgeState'
import { downloadKnowledgeOriginal } from '@/api/knowledgeArchiveApi'
import knowledgeApi, {
  defaultKnowledgeSettings,
  type DatasetItem,
  type DocumentItem,
  type StudentDatasetDocumentRecord,
} from '@/api/knowledgeApi'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Plus, Refresh, Upload, View } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import WorkflowModelSelect from '../shared/WorkflowModelSelect.vue'
import KnowledgeDatasetSettingsForm from './KnowledgeDatasetSettingsForm.vue'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import ExperimentKnowledgeTrial from '../../trial/ExperimentKnowledgeTrial.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  taskId?: string
  sourceNodes?: any[]
  configSection?: 'all' | 'dataset' | 'settings'
  /** 文档提取复用资料管理，具体文档由插槽选择。 */
  documentSource?: boolean
}>()

const sourceNodes = computed(() => props.sourceNodes ?? [])
const configSection = computed(() => props.configSection ?? 'all')
const showDatasetSection = computed(() => configSection.value === 'all' || configSection.value === 'dataset')
const showSettingsSection = computed(() => configSection.value === 'all' || configSection.value === 'settings')

const queryVariableSelector = computed<[string, string]>(() => {
  const sel = props.formData?.query_variable_selector
  if (!Array.isArray(sel) || sel.length < 2) return ['', '']
  return [sel[0], sel[1]]
})

function onQueryVariableSelectorChange(value: [string, string]) {
  if (value && value.length >= 2) {
    props.updateField('data.query_variable_selector', [value[0], value[1]])
  }
}

const datasetsLoading = ref(false)
const panelDatasets = inject(workflowDatasetsKey, null)
const datasetOptions = panelDatasets && configSection.value !== 'all' ? panelDatasets : ref<DatasetItem[]>([])
const practice = usePracticeContext()
const gradedStudent = computed(() => !!practice.value?.student)
const availableDatasets = computed(() => gradedStudent.value
  ? datasetOptions.value.filter(ds => ds.id === practice.value?.datasetId && ds.visibility === 'TEACHER_SHARED')
  : datasetOptions.value)
const uploadFormats = ref(['txt', 'md'])

const selectedDatasetId = computed<string>(() => props.formData.dataset_id || '')
const rerankingEnable = computed(() => !!props.formData.retrieval?.reranking_enable)

// 查看知识库内容（弹窗）
const contentDialogVisible = ref(false)
const previewDatasetId = ref('')
const documentList = ref<DocumentItem[]>([])
const documentsLoading = ref(false)
const documentTotal = ref(0)
const documentPage = ref(1)
const documentLimit = 10
const selectedDocumentId = ref<string | null>(null)
const segmentList = ref<KnowledgeSegment[]>([])
const segmentsLoading = ref(false)
const segmentTotal = ref(0)
const segmentPage = ref(1)
const segmentLimit = 10
const expandedSegmentIds = ref<Set<string>>(new Set())
const createDatasetDialogVisible = ref(false)
const createDatasetLoading = ref(false)
const createDatasetForm = ref({ name: '', description: '', sharedForGrading: false })
const createSettings = ref(defaultKnowledgeSettings())
const editingSettings = ref(defaultKnowledgeSettings())
const settingsDialogVisible = ref(false)
const settingsDatasetId = ref('')
const settingsSaving = ref(false)
const rebuilding = ref<Record<string, boolean>>({})
const settingsBusy = computed(() => datasetOptions.value.some(ds => ds.id === settingsDatasetId.value && ds.rebuilding && ds.syncStatus !== 'FAILED'))
const uploadDialogVisible = ref(false)
const uploadDatasetId = ref('')
const uploadFile = ref<File | null>(null)
const uploadLoading = ref(false)
const recentUploads = ref<StudentDatasetDocumentRecord[]>([])
const documentsForSource = computed(() => recentUploads.value.filter(
  (item): item is StudentDatasetDocumentRecord & { documentId: string } =>
    Boolean(item.documentId) && item.datasetId === selectedDatasetId.value
))
let lastRecordRequest = 0
const retrying = ref<Record<string, boolean>>({})
const canManageDataset = (id: string) => datasetOptions.value.some(ds =>
  ds.id === id && (ds.manageable ?? ds.visibility !== 'TEACHER_SHARED'))
let syncPoll: ReturnType<typeof setTimeout> | undefined
let disposed = false

// 串行轮询，组件关闭即停止；失败状态保留，便于用户检查配置后重试。
async function pollSync() {
  try {
    const pending = (status?: string) => !!status && !['READY', 'DELETED'].includes(status)
    if (showDatasetSection.value && !datasetsLoading.value && !uploadsLoading.value &&
        (datasetOptions.value.some(ds => pending(ds.syncStatus)) || recentUploads.value.some(doc => pending(doc.syncStatus)))) {
      await fetchDatasets()
      if (!disposed) await loadUploadRecords()
    }
  } finally {
    if (!disposed) syncPoll = setTimeout(pollSync, 5000)
  }
}

async function retrySync(datasetId: string, documentId?: string) {
  const key = documentId || datasetId
  retrying.value[key] = true
  try {
    if (documentId) await knowledgeApi.retryDocument(currentUserId.value, datasetId, documentId)
    else await knowledgeApi.retryDataset(currentUserId.value, datasetId)
    await fetchDatasets()
    await loadUploadRecords()
    ElMessage.success('已重新加入同步队列')
  } catch (error: any) {
    ElMessage.error(error?.message || '重试失败')
  } finally {
    retrying.value[key] = false
  }
}

async function downloadUploadOriginal(item: StudentDatasetDocumentRecord) {
  if (!item.documentId) return
  try { await downloadKnowledgeOriginal(item.datasetId, item.documentId, item.fileName) }
  catch (error: any) { ElMessage.error(error?.message || '下载原件失败') }
}
const uploadsLoading = ref(false)

const currentUser = computed(() => {
  try {
    const raw = localStorage.getItem('custom_user')
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
})
const currentUserId = computed(() => String(currentUser.value?.id || currentUser.value?.userId || ''))
const canCreateSharedDataset = computed(() => ['teacher', 'admin'].includes(String(currentUser.value?.role ?? '').toLowerCase()))

const selectedDataset = computed(() => {
  return datasetOptions.value.find((item) => item.id === selectedDatasetId.value) ?? null
})
const canDeleteSelectedDataset = computed(() =>
  !!currentUserId.value && !!selectedDataset.value && canManageDataset(selectedDataset.value.id)
)

watch(
  [currentUserId, selectedDatasetId],
  () => {
    if (showDatasetSection.value) loadUploadRecords()
  }, { immediate: true }
)

const formData = computed(() => props.formData ?? {})

watch(selectedDatasetId, () => {
  if (contentDialogVisible.value && previewDatasetId.value !== selectedDatasetId.value) {
    contentDialogVisible.value = false
    previewDatasetId.value = ''
    documentList.value = []
    selectedDocumentId.value = null
    segmentList.value = []
  }
})

async function fetchDatasets() {
  datasetsLoading.value = true
  try {
    // 可见资料只按当前登录身份读取，身份未就绪时不请求其他目录。
    const list = currentUserId.value
      ? await knowledgeApi.listStudentDatasets({ userId: currentUserId.value, taskId: props.taskId })
      : []
    if (!disposed) datasetOptions.value = list
  } catch (e) {
    if (disposed) return
    console.warn('获取知识库列表失败', e)
    datasetOptions.value = []
  } finally {
    datasetsLoading.value = false
  }
}

onMounted(() => {
  if (!showDatasetSection.value) return
  void knowledgeApi.uploadFormats().then(formats => {
    if (Array.isArray(formats) && formats.length) uploadFormats.value = formats
  }).catch(() => {})
  void fetchDatasets()
  syncPoll = setTimeout(pollSync, 5000)
})
onUnmounted(() => { disposed = true; if (syncPoll) clearTimeout(syncPoll) })

function onDatasetIdChange(id = '') {
  if (disposed || !props.canEdit('data.dataset_id')) return
  props.updateField('data.dataset_id', id)
  // 经济索引不生成向量。标准演练锁定的字段由教师控制。
  if (!props.documentSource && props.canEdit('data.retrieval.search_method')
      && datasetOptions.value.find(item => item.id === id)?.indexingTechnique === 'economy') {
    props.updateField('data.retrieval.search_method', 'full_text_search')
  }
}

function openCreateDatasetDialog() {
  createDatasetForm.value = { name: '', description: '', sharedForGrading: false }
  createSettings.value = defaultKnowledgeSettings()
  createDatasetDialogVisible.value = true
}

async function submitCreateDataset() {
  const name = createDatasetForm.value.name.trim()
  if (!currentUserId.value) {
    ElMessage.warning('请先登录后再创建资料集')
    return
  }
  if (!name) {
    ElMessage.warning('请填写资料集名称')
    return
  }
  createDatasetLoading.value = true
  try {
    const created = await knowledgeApi.createStudentDataset(currentUserId.value, {
      name,
      description: createDatasetForm.value.description.trim(),
      settings: createSettings.value,
      sourceTaskId: props.taskId,
      ...(canCreateSharedDataset.value && createDatasetForm.value.sharedForGrading ? { sharedForGrading: true } : {})
    })
    createDatasetDialogVisible.value = false
    await fetchDatasets()
    onDatasetIdChange(created.datasetId)
    ElMessage.success('资料集已创建')
  } catch (e: any) {
    ElMessage.error(e?.message || '创建资料集失败')
  } finally {
    createDatasetLoading.value = false
  }
}

function openUploadDialog() {
  uploadDatasetId.value = canManageDataset(selectedDatasetId.value) ? selectedDatasetId.value
    : datasetOptions.value.find(ds => canManageDataset(ds.id))?.id || ''
  uploadFile.value = null
  uploadDialogVisible.value = true
}

async function openDatasetSettings(datasetId: string) {
  try {
    const view = await knowledgeApi.getSettings(currentUserId.value, datasetId)
    editingSettings.value = view.settings
    settingsDatasetId.value = datasetId
    settingsDialogVisible.value = true
  } catch (error: any) { ElMessage.error(error?.message || '读取知识库配置失败') }
}

async function saveDatasetSettings() {
  settingsSaving.value = true
  try {
    await knowledgeApi.saveSettings(currentUserId.value, settingsDatasetId.value, editingSettings.value)
    settingsDialogVisible.value = false
    await fetchDatasets()
    await loadUploadRecords()
    ElMessage.success('配置已保存，正在重建索引')
  } catch (error: any) { ElMessage.error(error?.message || '保存知识库配置失败') }
  finally { settingsSaving.value = false }
}

async function rebuildDataset(datasetId: string) {
  try {
    await ElMessageBox.confirm('将根据平台原件重新生成检索索引，期间该库暂不可检索。文档和工作流编号保持不变。', '重建索引', {
      confirmButtonText: '开始重建', cancelButtonText: '取消', type: 'warning'
    })
  } catch { return }
  rebuilding.value[datasetId] = true
  try {
    await knowledgeApi.rebuild(currentUserId.value, datasetId)
    await fetchDatasets()
    await loadUploadRecords()
    ElMessage.success('已开始重建，可在资料列表查看进度')
  } catch (error: any) { ElMessage.error(error?.message || '重建失败') }
  finally { rebuilding.value[datasetId] = false }
}

function resetUploadDialog() {
  uploadFile.value = null
  uploadDatasetId.value = ''
}

function onUploadFileChange(file: any) {
  const raw = file?.raw as File | undefined
  if (!raw) return
  if (!isSupportedUploadFile(raw)) {
    ElMessage.warning('请选择 ' + uploadFormats.value.join('、') + ' 文件，单份不超过 10 MB')
    uploadFile.value = null
    return
  }
  uploadFile.value = raw
}

function onUploadFileRemove() {
  uploadFile.value = null
}

function isSupportedUploadFile(file: File) {
  const ext = file.name.split('.').pop()?.toLowerCase() || ''
  return uploadFormats.value.includes(ext) && file.size <= 10 * 1024 * 1024
}

async function submitUploadDocument() {
  if (!currentUserId.value) {
    ElMessage.warning('请先登录后再上传文档')
    return
  }
  if (!uploadDatasetId.value) {
    ElMessage.warning('请选择目标 Dataset')
    return
  }
  if (!uploadFile.value) {
    ElMessage.warning('请选择要上传的文档')
    return
  }
  uploadLoading.value = true
  try {
    const datasetId = uploadDatasetId.value
    await knowledgeApi.uploadStudentDocument(currentUserId.value, datasetId, uploadFile.value)
    if (disposed) return
    if (selectedDatasetId.value === datasetId) await loadUploadRecords()
    else onDatasetIdChange(datasetId)
    uploadDialogVisible.value = false
    ElMessage.success('原件已保存，索引完成后可检索')
  } catch (e: any) {
    ElMessage.error(e?.message || '上传文档失败')
  } finally {
    uploadLoading.value = false
  }
}

async function confirmDeleteSelectedDataset() {
  const ds = selectedDataset.value
  if (!currentUserId.value || !ds) return
  try {
    await ElMessageBox.confirm(
      `删除后会移除 Dataset「${ds.name}」及其中的文档，当前节点也会自动解绑。确定删除吗？`,
      '删除资料集',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
    await knowledgeApi.deleteStudentDataset(currentUserId.value, ds.id)
    if (selectedDatasetId.value === ds.id) onDatasetIdChange()
    recentUploads.value = []
    await fetchDatasets()
    ElMessage.success('资料集已删除')
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '删除资料集失败')
  }
}

async function confirmDeleteDocument(item: StudentDatasetDocumentRecord) {
  if (!currentUserId.value || !item.documentId) return
  try {
    await ElMessageBox.confirm(
      `确定删除文档「${item.fileName}」吗？删除后该文档不会再参与检索。`,
      '删除文档',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
    await knowledgeApi.deleteStudentDocument(currentUserId.value, item.datasetId, item.documentId)
    await loadUploadRecords()
    if (previewDatasetId.value === item.datasetId) {
      await loadDocuments()
    }
    ElMessage.success('文档已删除')
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '删除文档失败')
  }
}

async function loadUploadRecords() {
  // 选择另一资料集后，旧请求的结果和 loading 都不能影响新选择。
  const ticket = ++lastRecordRequest
  const datasetId = selectedDatasetId.value
  if (!currentUserId.value || !datasetId) {
    uploadsLoading.value = false
    recentUploads.value = []
    return
  }
  uploadsLoading.value = true
  try {
    const list = await knowledgeApi.listStudentUploadRecords(currentUserId.value, datasetId)
    if (!disposed && ticket === lastRecordRequest) recentUploads.value = list
  } catch {
    if (!disposed && ticket === lastRecordRequest) recentUploads.value = []
  } finally {
    if (ticket === lastRecordRequest) uploadsLoading.value = false
  }
}

function onTopKChange(val: number) {
  props.updateField('data.retrieval.top_k', val)
}

const selectedReranker = computed(() => {
  const model = formData.value.retrieval?.reranking_model
  return model?.id ? model : null
})

function onRerankingEnableChange(val: boolean) {
  props.updateField('data.retrieval.reranking_enable', val)
}

function onRerankModelChange(selection: WorkflowModel) {
  props.updateField('data.retrieval.reranking_model', {
    id: selection.id,
    provider: selection.provider,
    model: selection.model
  })
}

function openContentDialog() {
  if (!selectedDatasetId.value) return
  contentDialogVisible.value = true
  previewDatasetId.value = selectedDatasetId.value
  onPreviewDatasetChange()
}

const originalDownloading = ref(false)
const contentEditorVisible = ref(false)
async function onContentChanged() {
  await loadSegments()
  await fetchDatasets()
  await loadUploadRecords()
}

async function downloadSelectedOriginal() {
  const document = documentList.value.find(item => item.id === selectedDocumentId.value)
  if (!previewDatasetId.value || !document || originalDownloading.value) return
  originalDownloading.value = true
  try {
    await downloadKnowledgeOriginal(previewDatasetId.value, document.id, document.name || document.id)
  } catch {
    // 请求层展示未归档或无权限信息。
  } finally {
    originalDownloading.value = false
  }
}

function onContentDialogClosed() {
  contentEditorVisible.value = false
  previewDatasetId.value = ''
  documentList.value = []
  selectedDocumentId.value = null
  segmentList.value = []
  expandedSegmentIds.value = new Set()
}

function onPreviewDatasetChange() {
  selectedDocumentId.value = null
  segmentList.value = []
  documentPage.value = 1
  if (previewDatasetId.value) loadDocuments()
  else documentList.value = []
}

async function loadDocuments() {
  if (!previewDatasetId.value) return
  documentsLoading.value = true
  try {
    const res = await knowledgeApi.listDocuments(previewDatasetId.value, {
      userId: currentUserId.value || undefined,
      page: documentPage.value,
      size: documentLimit
    })
    documentList.value = res.items
    documentTotal.value = res.total
  } catch (e) {
    console.warn('获取文档列表失败', e)
    documentList.value = []
    documentTotal.value = 0
  } finally {
    documentsLoading.value = false
  }
}

function selectDocument(docId: string) {
  if (selectedDocumentId.value === docId) {
    selectedDocumentId.value = null
    segmentList.value = []
    return
  }
  selectedDocumentId.value = docId
  segmentPage.value = 1
  expandedSegmentIds.value = new Set()
  loadSegments()
}

async function loadSegments() {
  if (!previewDatasetId.value || !selectedDocumentId.value) return
  segmentsLoading.value = true
  try {
    const res = await knowledgeApi.listSegments(
      previewDatasetId.value,
      selectedDocumentId.value,
      { userId: currentUserId.value || undefined, page: segmentPage.value, size: segmentLimit }
    )
    segmentList.value = res.items
    segmentTotal.value = res.total
  } catch (e) {
    console.warn('获取段落列表失败', e)
    segmentList.value = []
    segmentTotal.value = 0
  } finally {
    segmentsLoading.value = false
  }
}

function truncateContent(text: string | undefined, max: number): string {
  if (!text) return '(无内容)'
  if (text.length <= max) return text
  return text.slice(0, max) + '…'
}

function isSegmentExpanded(segId: string): boolean {
  return expandedSegmentIds.value.has(segId)
}

function toggleSegmentExpand(segId: string) {
  const next = new Set(expandedSegmentIds.value)
  if (next.has(segId)) next.delete(segId)
  else next.add(segId)
  expandedSegmentIds.value = next
}
</script>

<style scoped>
.kr-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}

.kr-node-config .section {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
  margin-bottom: var(--config-gap-lg);
}
.kr-node-config .section:last-child {
  margin-bottom: 0;
}

.dataset-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: var(--config-gap-md);
}

.dataset-head__text {
  min-width: 0;
}

.dataset-head__text p {
  margin: 4px 0 0;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.5;
}

.dataset-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--config-gap-sm);
}

.dataset-actions :deep(.el-button) {
  width: 100%;
  margin-left: 0;
  justify-content: center;
}

.section h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}

.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.5;
}

.form-tip.warn {
  color: var(--el-color-warning);
}

.retrieval-params {
  margin-top: var(--config-gap-xs);
}

.rerank-model-select {
  margin-top: var(--config-gap-sm);
}

.retrieval-params :deep(.el-form-item) {
  margin-bottom: var(--config-gap-md);
}

.retrieval-params :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}

.dataset-option {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.dataset-option__name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
}

.dataset-option__meta {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  flex-shrink: 0;
  margin-left: 8px;
}

.upload-status-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-xs);
  padding: var(--config-gap-sm);
  border: 1px solid var(--config-panel-border);
  border-radius: var(--node-card-radius);
  background: var(--config-panel-bg);
}

.upload-status-item {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  min-width: 0;
}

.upload-status-item__name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}

.upload-status-empty {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.5;
}

.dataset-dialog-form :deep(.el-form-item) {
  margin-bottom: var(--config-gap-md);
}

.content-dialog .dialog-tip {
  margin-top: 0;
  margin-bottom: 12px;
}

.documents-box,
.segments-box {
  min-height: 40px;
  margin-top: 8px;
}

.content-dialog .documents-box {
  max-height: 220px;
  overflow-y: auto;
}

.content-dialog .segments-box {
  max-height: 280px;
  overflow-y: auto;
}

.doc-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.doc-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 10px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  border: 1px solid transparent;
}

.doc-item:hover {
  background: var(--el-fill-color-light);
}

.doc-item.active {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-5);
}

.doc-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc-meta {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  flex-shrink: 0;
  margin-left: 8px;
}

.segments-header {
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-regular);
  margin-top: 12px;
  margin-bottom: 6px;
}

.segment-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.segment-item {
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
  font-size: 12px;
}

.segment-content {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
  color: var(--el-text-color-regular);
}

.segment-meta {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  margin-top: 4px;
  display: block;
}

.expand-btn {
  margin-top: 4px;
}

.content-empty {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding: 12px 0;
  text-align: center;
}

.pagination-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  flex-wrap: wrap;
}

.page-info {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.sync-dataset-status { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.upload-status-item { flex-wrap: wrap; }
.sync-error { flex-basis: 100%; color: var(--el-color-danger); font-size: 12px; }
</style>
