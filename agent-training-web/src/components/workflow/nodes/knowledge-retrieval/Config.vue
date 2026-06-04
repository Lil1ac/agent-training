<template>
  <div class="kr-node-config">
    <div v-if="showDatasetSection" class="section">
      <div class="dataset-head">
        <div class="dataset-head__text">
          <h4>Dataset / 资料集</h4>
          <p>选择当前知识检索节点要使用的资料来源</p>
        </div>
        <el-tooltip content="刷新 Dataset 列表" placement="top">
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
          <el-button type="primary" plain size="small" :icon="Plus" :disabled="!currentUserId" @click="openCreateDatasetDialog">
            新建
          </el-button>
          <el-button plain size="small" :icon="Upload" :disabled="!currentUserId || datasetOptions.length === 0" @click="openUploadDialog">
            上传
          </el-button>
          <el-button plain size="small" :icon="View" :disabled="selectedDatasetIds.length === 0" @click="openContentDialog">
            查看内容
          </el-button>
          <el-button plain size="small" type="danger" :icon="Delete" :disabled="!canDeleteSelectedDataset" @click="confirmDeleteSelectedDataset">
            删除
          </el-button>
      </div>
      <el-select
        v-model="selectedDatasetIds"
        multiple
        filterable
        collapse-tags
        collapse-tags-tooltip
        :max-collapse-tags="1"
        placeholder="选择 Dataset / 资料集"
        :disabled="!canEdit('data.dataset_ids')"
        :loading="datasetsLoading"
        style="width: 100%"
        clearable
        @change="onDatasetIdsChange"
      >
        <el-option
          v-for="ds in datasetOptions"
          :key="ds.id"
          :label="ds.name"
          :value="ds.id"
        >
          <div class="dataset-option">
            <span class="dataset-option__name">{{ ds.name }}</span>
            <span class="dataset-option__meta">
              {{ ds.visibility === 'TEACHER_SHARED' ? '教师共享' : '我的 Dataset' }}
              <template v-if="ds.document_count != null"> · {{ ds.document_count }} 文档</template>
            </span>
          </div>
        </el-option>
      </el-select>
      <div class="form-tip">
        {{ currentUserId ? '学生端仅展示我的 Dataset 与教师共享 Dataset' : '未检测到学生身份，使用系统全局 Dataset 列表' }}
      </div>
      <div v-if="currentUserId && selectedDatasetIds.length > 0" v-loading="uploadsLoading" class="upload-status-list">
        <div v-if="recentUploads.length === 0 && !uploadsLoading" class="upload-status-empty">
          当前已选 Dataset 暂无上传记录
        </div>
        <div v-for="item in recentUploads" :key="item.batch || item.fileName" class="upload-status-item">
          <span class="upload-status-item__name">{{ item.fileName }}</span>
          <el-tag size="small" effect="plain" :type="uploadStatusTagType(item.indexingStatus)">
            {{ uploadStatusLabel(item.indexingStatus) }}
          </el-tag>
          <el-button
            v-if="item.batch"
            link
            type="primary"
            size="small"
            :loading="indexingStatusLoading[item.batch]"
            @click="refreshUploadStatus(item)"
          >
            刷新状态
          </el-button>
          <el-button
            v-if="item.documentId"
            link
            type="danger"
            size="small"
            @click="confirmDeleteDocument(item)"
          >
            删除
          </el-button>
        </div>
      </div>
    </div>

    <!-- 查询文本：选择作为检索 query 的变量（通常选 Start 节点的输入变量） -->
    <div v-if="showSettingsSection" class="section">
      <h4>查询文本</h4>
      <div class="form-tip section-tip">选择用于知识库检索的查询变量，一般选择「用户输入」节点中的文本变量</div>
      <VariableSelector
        :model-value="queryVariableSelector"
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
      <p class="form-tip dialog-tip">选择要预览的知识库，可查看其文档与段落内容（只读）</p>
      <el-select
        v-model="previewDatasetId"
        placeholder="选择要预览的知识库"
        style="width: 100%"
        clearable
        class="preview-dataset-select"
        @change="onPreviewDatasetChange"
      >
        <el-option
          v-for="id in selectedDatasetIds"
          :key="id"
          :label="getDatasetNameById(id)"
          :value="id"
        />
      </el-select>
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
                <span class="doc-meta">{{ doc.display_status || doc.indexing_status || '' }} · {{ doc.word_count ?? 0 }} 字</span>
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
          <div class="segments-header">段落内容</div>
          <div v-loading="segmentsLoading" class="segments-box">
            <div v-if="segmentList.length === 0 && !segmentsLoading" class="content-empty">该文档暂无段落</div>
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
                <span v-if="seg.word_count != null" class="segment-meta">{{ seg.word_count }} 字</span>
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

    <el-dialog
      v-if="showDatasetSection"
      v-model="createDatasetDialogVisible"
      title="新建 Dataset / 资料集"
      width="min(460px, 92vw)"
      append-to-body
      destroy-on-close
    >
      <el-form label-position="top" class="dataset-dialog-form">
        <el-form-item label="名称">
          <el-input v-model="createDatasetForm.name" placeholder="例如：我的课程笔记" maxlength="80" show-word-limit />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createDatasetForm.description" type="textarea" :rows="3" placeholder="可选，说明这个 Dataset 存放哪些资料" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDatasetDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="createDatasetLoading" @click="submitCreateDataset">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-if="showDatasetSection"
      v-model="uploadDialogVisible"
      title="上传文档到 Dataset"
      width="min(680px, 92vw)"
      append-to-body
      destroy-on-close
      @closed="resetUploadDialog"
    >
      <el-form label-position="top" class="dataset-dialog-form">
        <el-form-item label="目标 Dataset">
          <el-select v-model="uploadDatasetId" filterable placeholder="选择要上传到的 Dataset" style="width: 100%">
            <el-option v-for="ds in datasetOptions" :key="ds.id" :label="ds.name" :value="ds.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="文档文件">
          <el-upload
            :auto-upload="false"
            :limit="1"
            :on-change="onUploadFileChange"
            :on-remove="onUploadFileRemove"
            :accept="SUPPORTED_UPLOAD_ACCEPT"
          >
            <el-button>选择文件</el-button>
            <template #tip>
              <div class="form-tip">支持 pdf、docx、txt、md，单文件不超过 10MB</div>
            </template>
          </el-upload>
        </el-form-item>
        <div class="upload-advanced">
          <div class="upload-advanced__head">
            <div>
              <div class="upload-advanced__title">高级配置</div>
              <div class="form-tip">可选；关闭时使用高质量索引与自动分段</div>
            </div>
            <el-switch v-model="uploadAdvancedEnabled" />
          </div>
          <div v-if="uploadAdvancedEnabled" class="upload-advanced__body">
            <div class="upload-config-grid">
              <el-form-item label="索引方式">
                <el-select v-model="uploadOptions.indexingTechnique">
                  <el-option label="高质量" value="high_quality" />
                  <el-option label="经济" value="economy" />
                </el-select>
              </el-form-item>
              <el-form-item label="文档形态">
                <el-select v-model="uploadOptions.docForm" @change="onUploadDocFormChange">
                  <el-option label="普通文本" value="text_model" />
                  <el-option label="父子分段" value="hierarchical_model" />
                  <el-option label="问答对" value="qa_model" />
                </el-select>
              </el-form-item>
              <el-form-item label="文档语言">
                <el-select v-model="uploadOptions.docLanguage">
                  <el-option label="中文" value="Chinese" />
                  <el-option label="英文" value="English" />
                </el-select>
              </el-form-item>
              <el-form-item label="处理规则">
                <el-select v-model="uploadOptions.processRuleMode" @change="onUploadProcessRuleModeChange">
                  <el-option label="自动分段" value="automatic" />
                  <el-option label="自定义分段" value="custom" />
                  <el-option label="父子分段" value="hierarchical" />
                </el-select>
              </el-form-item>
            </div>

            <template v-if="uploadOptions.processRuleMode !== 'automatic'">
              <div class="upload-config-subtitle">文本预处理</div>
              <div class="upload-switches">
                <el-checkbox v-model="uploadOptions.removeExtraSpaces">合并多余空格</el-checkbox>
                <el-checkbox v-model="uploadOptions.removeUrlsEmails">移除 URL 和邮箱</el-checkbox>
                <el-checkbox v-model="uploadOptions.removeStopwords">移除停用词</el-checkbox>
              </div>
              <div class="upload-config-subtitle">
                {{ uploadOptions.processRuleMode === 'hierarchical' ? '父分段规则' : '分段规则' }}
              </div>
              <div class="upload-config-grid upload-config-grid--three">
                <el-form-item label="分隔符">
                  <el-input v-model="uploadOptions.separator" placeholder="\n" />
                </el-form-item>
                <el-form-item label="最大长度">
                  <el-input-number v-model="uploadOptions.maxTokens" :min="1" :max="4000" controls-position="right" />
                </el-form-item>
                <el-form-item label="重叠长度">
                  <el-input-number v-model="uploadOptions.chunkOverlap" :min="0" :max="3999" controls-position="right" />
                </el-form-item>
              </div>
            </template>

            <template v-if="uploadOptions.processRuleMode === 'hierarchical'">
              <div class="upload-config-grid">
                <el-form-item label="父分段模式">
                  <el-select v-model="uploadOptions.parentMode">
                    <el-option label="按段落" value="paragraph" />
                    <el-option label="全文" value="full-doc" />
                  </el-select>
                </el-form-item>
              </div>
              <div class="upload-config-subtitle">子分段规则</div>
              <div class="upload-config-grid upload-config-grid--three">
                <el-form-item label="分隔符">
                  <el-input v-model="uploadOptions.subchunkSeparator" placeholder="\n" />
                </el-form-item>
                <el-form-item label="最大长度">
                  <el-input-number v-model="uploadOptions.subchunkMaxTokens" :min="1" :max="4000" controls-position="right" />
                </el-form-item>
                <el-form-item label="重叠长度">
                  <el-input-number v-model="uploadOptions.subchunkOverlap" :min="0" :max="3999" controls-position="right" />
                </el-form-item>
              </div>
            </template>
            <div class="form-tip">现有 Dataset 的文档形态应保持一致；不兼容的配置会被 Dify 拒绝。</div>
          </div>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploadLoading" @click="submitUploadDocument">上传并绑定</el-button>
      </template>
    </el-dialog>

    <div v-if="showSettingsSection" class="section">
      <h4>检索模式</h4>
      <el-radio-group
        v-model="retrievalMode"
        :disabled="!canEdit('data.retrieval_mode')"
        @change="onRetrievalModeChange"
      >
        <el-radio value="single">单路检索</el-radio>
        <el-radio value="multiple">多路检索</el-radio>
      </el-radio-group>
    </div>

    <!-- 多路检索参数（Dify DSL: multiple_retrieval_config） -->
    <div v-if="showSettingsSection && retrievalMode === 'multiple'" class="section">
      <h4>多路检索参数</h4>
      <el-form label-position="top" class="retrieval-params">
        <el-form-item label="Top K">
          <el-input-number
            v-model="multiTopK"
            :min="1"
            :max="20"
            :disabled="!canEdit('data.multiple_retrieval_config.top_k')"
            @change="onMultiTopKChange"
          />
        </el-form-item>
        <el-form-item label="重排序">
          <el-switch
            v-model="rerankingEnable"
            :disabled="!canEdit('data.multiple_retrieval_config.reranking_enable')"
            @change="onRerankingEnableChange"
          />
        </el-form-item>
        <div v-if="rerankingEnable" class="rerank-model-select">
          <ModelSelectAndConfig
            :model-id="rerankModelId"
            :temperature="0"
            :model-meta="rerankModelMetaForSelect"
            :open-keys="[]"
            :disabled="!canEdit('data.multiple_retrieval_config.reranking_model')"
            :hide-config-collapse="true"
            select-label="重排模型"
            @update:model-id="onRerankModelIdChange"
          />
        </div>
      </el-form>
    </div>

    <!-- 单路检索参数（兼容旧 DSL） -->
    <div v-else-if="showSettingsSection" class="section">
      <h4>单路检索参数</h4>
      <el-form label-position="top" class="retrieval-params">
        <el-form-item label="Top K">
          <el-input-number
            v-model="singleTopK"
            :min="1"
            :max="20"
            :disabled="!canEdit('data.single_retrieval_config.top_k')"
            @change="onSingleTopKChange"
          />
        </el-form-item>
        <el-form-item label="Score Threshold">
          <el-switch
            v-model="scoreThresholdEnabled"
            :disabled="!canEdit('data.single_retrieval_config.score_threshold_enabled')"
            @change="onScoreThresholdEnabledChange"
          />
        </el-form-item>
        <el-form-item v-if="scoreThresholdEnabled" label="阈值">
          <el-slider
            v-model="scoreThreshold"
            :min="0"
            :max="1"
            :step="0.01"
            :disabled="!canEdit('data.single_retrieval_config.score_threshold')"
            show-input
            @change="onScoreThresholdChange"
          />
        </el-form-item>
      </el-form>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import knowledgeApi, {
  type DatasetItem,
  type DocumentItem,
  type SegmentItem,
  type StudentDatasetDocumentRecord,
  type StudentDocumentUploadOptions
} from '@/api/knowledgeApi'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Plus, Refresh, Upload, View } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import { RERANK_MODEL_META } from '@/config/defaultModel'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  taskId?: string
  sourceNodes?: any[]
  /** all: 兼容旧面板；dataset/settings: 供属性面板拆分标签页显示 */
  configSection?: 'all' | 'dataset' | 'settings'
}>()

const sourceNodes = computed(() => props.sourceNodes ?? [])
const configSection = computed(() => props.configSection ?? 'all')
const showDatasetSection = computed(() => configSection.value === 'all' || configSection.value === 'dataset')
const showSettingsSection = computed(() => configSection.value === 'all' || configSection.value === 'settings')

/** 查询变量 selector：知识检索用该变量值作为 query，格式 [nodeId, variableKey]，系统节点为 [sys, query] 而非 [sys, sys.query] */
const queryVariableSelector = computed<[string, string]>(() => {
  const sel = props.formData?.query_variable_selector
  if (!Array.isArray(sel) || sel.length < 2) return ['', '']
  let nodeId = String(sel[0]), varKey = String(sel[1])
  if (nodeId === 'sys' && varKey.startsWith('sys.')) varKey = varKey.slice(4)
  return [nodeId, varKey]
})

function onQueryVariableSelectorChange(value: [string, string]) {
  if (value && value.length >= 2) {
    props.updateField('data.query_variable_selector', [value[0], value[1]])
  }
}

const datasetsLoading = ref(false)
const datasetOptions = ref<DatasetItem[]>([])
const SUPPORTED_UPLOAD_ACCEPT = '.pdf,.docx,.txt,.md'

const selectedDatasetIds = ref<string[]>([])
const retrievalMode = ref<string>('multiple')
const multiTopK = ref(4)
const rerankingEnable = ref(true)
const singleTopK = ref(3)
const scoreThresholdEnabled = ref(false)
const scoreThreshold = ref(0.5)

// 查看知识库内容（弹窗）
const contentDialogVisible = ref(false)
const previewDatasetId = ref('')
const documentList = ref<DocumentItem[]>([])
const documentsLoading = ref(false)
const documentTotal = ref(0)
const documentPage = ref(1)
const documentLimit = 10
const selectedDocumentId = ref<string | null>(null)
const segmentList = ref<SegmentItem[]>([])
const segmentsLoading = ref(false)
const segmentTotal = ref(0)
const segmentPage = ref(1)
const segmentLimit = 10
const expandedSegmentIds = ref<Set<string>>(new Set())
const createDatasetDialogVisible = ref(false)
const createDatasetLoading = ref(false)
const createDatasetForm = ref({ name: '', description: '' })
const uploadDialogVisible = ref(false)
const uploadDatasetId = ref('')
const uploadFile = ref<File | null>(null)
const uploadLoading = ref(false)
const uploadAdvancedEnabled = ref(false)
const createDefaultUploadOptions = (): StudentDocumentUploadOptions => ({
  indexingTechnique: 'high_quality',
  docForm: 'text_model',
  docLanguage: 'Chinese',
  processRuleMode: 'automatic',
  removeExtraSpaces: true,
  removeUrlsEmails: false,
  removeStopwords: false,
  separator: '\\n',
  maxTokens: 500,
  chunkOverlap: 50,
  parentMode: 'paragraph',
  subchunkSeparator: '\\n',
  subchunkMaxTokens: 200,
  subchunkOverlap: 20
})
const uploadOptions = ref<StudentDocumentUploadOptions>(createDefaultUploadOptions())
const recentUploads = ref<StudentDatasetDocumentRecord[]>([])
const uploadsLoading = ref(false)
const indexingStatusLoading = ref<Record<string, boolean>>({})

const currentUserId = computed(() => {
  try {
    const raw = localStorage.getItem('custom_user')
    const user = raw ? JSON.parse(raw) : null
    return String(user?.id || user?.userId || '')
  } catch {
    return ''
  }
})

const selectedDataset = computed(() => {
  if (selectedDatasetIds.value.length !== 1) return null
  return datasetOptions.value.find((item) => item.id === selectedDatasetIds.value[0]) ?? null
})
const canDeleteSelectedDataset = computed(() =>
  !!currentUserId.value && !!selectedDataset.value && selectedDataset.value.visibility !== 'TEACHER_SHARED'
)

watch(
  () => [currentUserId.value, selectedDatasetIds.value.join(',')],
  () => {
    if (showDatasetSection.value) loadUploadRecords()
  }
)

const formData = computed(() => props.formData ?? {})

watch(formData, (fd) => {
  selectedDatasetIds.value = Array.isArray(fd.dataset_ids) ? [...fd.dataset_ids] : []
  if (contentDialogVisible.value && previewDatasetId.value && !selectedDatasetIds.value.includes(previewDatasetId.value)) {
    previewDatasetId.value = ''
    documentList.value = []
    selectedDocumentId.value = null
    segmentList.value = []
  }
  retrievalMode.value = fd.retrieval_mode || 'multiple'
  const multiCfg = fd.multiple_retrieval_config || {}
  multiTopK.value = multiCfg.top_k ?? 4
  rerankingEnable.value = multiCfg.reranking_enable ?? true
  const singleCfg = fd.single_retrieval_config || {}
  singleTopK.value = singleCfg.top_k ?? 3
  scoreThresholdEnabled.value = singleCfg.score_threshold_enabled ?? false
  scoreThreshold.value = singleCfg.score_threshold ?? 0.5
}, { immediate: true })

async function fetchDatasets() {
  datasetsLoading.value = true
  try {
    const list = currentUserId.value
      ? await knowledgeApi.listStudentDatasets({ userId: currentUserId.value, taskId: props.taskId })
      : await knowledgeApi.listDatasets()
    datasetOptions.value = Array.isArray(list) ? list : []
  } catch (e) {
    console.warn('获取知识库列表失败', e)
    datasetOptions.value = []
  } finally {
    datasetsLoading.value = false
  }
}

onMounted(() => {
  if (showDatasetSection.value) fetchDatasets()
})

function onDatasetIdsChange(val: string[]) {
  props.updateField('data.dataset_ids', val)
  loadUploadRecords(val)
}

function openCreateDatasetDialog() {
  createDatasetForm.value = { name: '', description: '' }
  createDatasetDialogVisible.value = true
}

async function submitCreateDataset() {
  const name = createDatasetForm.value.name.trim()
  if (!currentUserId.value) {
    ElMessage.warning('请先登录后再创建 Dataset')
    return
  }
  if (!name) {
    ElMessage.warning('请填写 Dataset 名称')
    return
  }
  createDatasetLoading.value = true
  try {
    await knowledgeApi.createStudentDataset(currentUserId.value, {
      name,
      description: createDatasetForm.value.description.trim(),
      sourceTaskId: props.taskId
    })
    createDatasetDialogVisible.value = false
    await fetchDatasets()
    ElMessage.success('Dataset 已创建')
  } catch (e: any) {
    ElMessage.error(e?.message || '创建 Dataset 失败')
  } finally {
    createDatasetLoading.value = false
  }
}

function openUploadDialog() {
  uploadDatasetId.value = selectedDatasetIds.value[0] || datasetOptions.value[0]?.id || ''
  uploadFile.value = null
  uploadDialogVisible.value = true
}

function resetUploadDialog() {
  uploadFile.value = null
  uploadDatasetId.value = ''
  uploadAdvancedEnabled.value = false
  uploadOptions.value = createDefaultUploadOptions()
}

function onUploadProcessRuleModeChange(mode: StudentDocumentUploadOptions['processRuleMode']) {
  if (mode === 'hierarchical') {
    uploadOptions.value.docForm = 'hierarchical_model'
  } else if (uploadOptions.value.docForm === 'hierarchical_model') {
    uploadOptions.value.docForm = 'text_model'
  }
}

function onUploadDocFormChange(docForm: StudentDocumentUploadOptions['docForm']) {
  if (docForm === 'hierarchical_model') {
    uploadOptions.value.processRuleMode = 'hierarchical'
  } else if (uploadOptions.value.processRuleMode === 'hierarchical') {
    uploadOptions.value.processRuleMode = 'automatic'
  }
}

function onUploadFileChange(file: any) {
  const raw = file?.raw as File | undefined
  if (!raw) return
  if (!isSupportedUploadFile(raw)) {
    ElMessage.warning('仅支持 pdf、docx、txt、md，且不超过 10MB')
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
  return ['pdf', 'docx', 'txt', 'md'].includes(ext) && file.size <= 10 * 1024 * 1024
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
  if (uploadAdvancedEnabled.value && !validateUploadAdvancedOptions()) return
  uploadLoading.value = true
  try {
    const record = await knowledgeApi.uploadStudentDocument(
      currentUserId.value,
      uploadDatasetId.value,
      uploadFile.value,
      uploadAdvancedEnabled.value ? uploadOptions.value : undefined
    )
    if (!selectedDatasetIds.value.includes(uploadDatasetId.value)) {
      const next = [...selectedDatasetIds.value, uploadDatasetId.value]
      selectedDatasetIds.value = next
      props.updateField('data.dataset_ids', next)
    }
    uploadDialogVisible.value = false
    ElMessage.success('文档已上传，索引完成后即可稳定检索')
    await loadUploadRecords(selectedDatasetIds.value)
    if (record.batch) await refreshUploadStatus(record)
  } catch (e: any) {
    ElMessage.error(e?.message || '上传文档失败')
  } finally {
    uploadLoading.value = false
  }
}

function validateUploadAdvancedOptions() {
  if (uploadOptions.value.processRuleMode === 'automatic') return true
  const maxTokens = uploadOptions.value.maxTokens ?? 0
  const overlap = uploadOptions.value.chunkOverlap ?? 0
  if (overlap >= maxTokens) {
    ElMessage.warning('分段重叠长度必须小于最大长度')
    return false
  }
  if (uploadOptions.value.processRuleMode === 'hierarchical') {
    const childMaxTokens = uploadOptions.value.subchunkMaxTokens ?? 0
    const childOverlap = uploadOptions.value.subchunkOverlap ?? 0
    if (childOverlap >= childMaxTokens) {
      ElMessage.warning('子分段重叠长度必须小于最大长度')
      return false
    }
  }
  return true
}

async function confirmDeleteSelectedDataset() {
  const ds = selectedDataset.value
  if (!currentUserId.value || !ds) return
  try {
    await ElMessageBox.confirm(
      `删除后会移除 Dataset「${ds.name}」及其中的文档，当前知识检索节点也会自动解绑。确定删除吗？`,
      '删除 Dataset / 资料集',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
    await knowledgeApi.deleteStudentDataset(currentUserId.value, ds.id)
    const next = selectedDatasetIds.value.filter((id) => id !== ds.id)
    selectedDatasetIds.value = next
    props.updateField('data.dataset_ids', next)
    recentUploads.value = []
    await fetchDatasets()
    ElMessage.success('Dataset 已删除')
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '删除 Dataset 失败')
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

async function loadUploadRecords(datasetIds = selectedDatasetIds.value) {
  if (!currentUserId.value || datasetIds.length === 0) {
    recentUploads.value = []
    return
  }
  uploadsLoading.value = true
  try {
    const lists = await Promise.all(
      datasetIds.map((datasetId) => knowledgeApi.listStudentUploadRecords(currentUserId.value, datasetId))
    )
    recentUploads.value = lists.flat().filter(Boolean)
  } catch (e) {
    console.warn('获取上传记录失败', e)
    recentUploads.value = []
  } finally {
    uploadsLoading.value = false
  }
}

async function refreshUploadStatus(item: StudentDatasetDocumentRecord) {
  if (!currentUserId.value || !item.batch) return
  indexingStatusLoading.value[item.batch] = true
  try {
    const res = await knowledgeApi.getStudentDocumentIndexingStatus(currentUserId.value, item.datasetId, item.batch)
    const status = res?.data?.[0]?.indexing_status
    if (status) item.indexingStatus = status
  } catch (e: any) {
    ElMessage.error(e?.message || '刷新索引状态失败')
  } finally {
    indexingStatusLoading.value[item.batch] = false
  }
}

function uploadStatusLabel(status?: string) {
  if (status === 'completed') return '已完成'
  if (status === 'error' || status === 'failed') return '失败'
  if (status === 'indexing' || status === 'parsing' || status === 'splitting') return '索引中'
  if (status === 'waiting') return '等待中'
  return status || '未知'
}

function uploadStatusTagType(status?: string) {
  if (status === 'completed') return 'success'
  if (status === 'error' || status === 'failed') return 'danger'
  if (status === 'waiting') return 'info'
  return 'warning'
}

function onRetrievalModeChange(val: string) {
  props.updateField('data.retrieval_mode', val)
}

function onMultiTopKChange(val: number) {
  const fd = props.formData
  if (!fd.multiple_retrieval_config) fd.multiple_retrieval_config = {}
  fd.multiple_retrieval_config.top_k = val
  props.updateField('data.multiple_retrieval_config.top_k', val)
}

function onRerankingEnableChange(val: boolean) {
  const fd = props.formData
  if (!fd.multiple_retrieval_config) fd.multiple_retrieval_config = {}
  fd.multiple_retrieval_config.reranking_enable = val
  props.updateField('data.multiple_retrieval_config.reranking_enable', val)
}

/** 当前重排模型复合 id（provider__model），用于下拉回显 */
const rerankModelId = computed(() => {
  const rm = props.formData?.multiple_retrieval_config?.reranking_model
  if (!rm?.provider || !rm?.model) return ''
  const id = `${rm.provider}__${rm.model}`
  return id in RERANK_MODEL_META ? id : ''
})

/** ModelSelectAndConfig 需要的 modelMeta 形状（仅 label + params） */
const rerankModelMetaForSelect = computed(() => {
  const out: Record<string, { label: string; params: string[] }> = {}
  for (const [id, meta] of Object.entries(RERANK_MODEL_META)) {
    out[id] = { label: meta.label, params: meta.params ?? [] }
  }
  return out
})

function onRerankModelIdChange(id: string) {
  if (!id || !(id in RERANK_MODEL_META)) return
  const meta = RERANK_MODEL_META[id]
  const fd = props.formData
  if (!fd.multiple_retrieval_config) fd.multiple_retrieval_config = {}
  fd.multiple_retrieval_config.reranking_model = { provider: meta.provider, model: meta.model }
  props.updateField('data.multiple_retrieval_config.reranking_model', { provider: meta.provider, model: meta.model })
}

function onSingleTopKChange(val: number) {
  const fd = props.formData
  if (fd?.single_retrieval_config) fd.single_retrieval_config.top_k = val
  props.updateField('data.single_retrieval_config.top_k', val)
}

function onScoreThresholdEnabledChange(val: boolean) {
  const fd = props.formData
  if (fd?.single_retrieval_config) fd.single_retrieval_config.score_threshold_enabled = val
  props.updateField('data.single_retrieval_config.score_threshold_enabled', val)
}

function onScoreThresholdChange(val: number) {
  const fd = props.formData
  if (fd?.single_retrieval_config) fd.single_retrieval_config.score_threshold = val
  props.updateField('data.single_retrieval_config.score_threshold', val)
}

function openContentDialog() {
  contentDialogVisible.value = true
  if (selectedDatasetIds.value.length === 1) {
    previewDatasetId.value = selectedDatasetIds.value[0]
    onPreviewDatasetChange()
  } else {
    previewDatasetId.value = ''
    documentList.value = []
    selectedDocumentId.value = null
    segmentList.value = []
  }
}

function onContentDialogClosed() {
  previewDatasetId.value = ''
  documentList.value = []
  selectedDocumentId.value = null
  segmentList.value = []
  expandedSegmentIds.value = new Set()
}

function getDatasetNameById(id: string): string {
  const ds = datasetOptions.value.find((d) => d.id === id)
  return ds?.name ?? id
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
      limit: documentLimit
    })
    documentList.value = res?.data ?? []
    documentTotal.value = res?.total ?? 0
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
      { userId: currentUserId.value || undefined, page: segmentPage.value, limit: segmentLimit }
    )
    segmentList.value = res?.data ?? []
    segmentTotal.value = res?.total ?? 0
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

.upload-advanced {
  border-top: 1px solid var(--config-panel-border);
  padding-top: var(--config-gap-md);
}

.upload-advanced__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--config-gap-md);
}

.upload-advanced__title,
.upload-config-subtitle {
  font-size: var(--config-label-size);
  font-weight: 600;
  color: var(--config-title-color);
}

.upload-advanced__body {
  margin-top: var(--config-gap-md);
}

.upload-config-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--config-gap-md);
}

.upload-config-grid--three {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.upload-config-grid :deep(.el-select),
.upload-config-grid :deep(.el-input-number) {
  width: 100%;
}

.upload-config-subtitle {
  margin: var(--config-gap-xs) 0 var(--config-gap-sm);
}

.upload-switches {
  display: flex;
  flex-wrap: wrap;
  gap: var(--config-gap-xs) var(--config-gap-md);
  margin-bottom: var(--config-gap-md);
}

.upload-switches :deep(.el-checkbox) {
  margin-right: 0;
}

@media (max-width: 640px) {
  .upload-config-grid,
  .upload-config-grid--three {
    grid-template-columns: 1fr;
  }
}

.content-dialog .dialog-tip {
  margin-top: 0;
  margin-bottom: 12px;
}

.content-dialog .preview-dataset-select {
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
</style>
