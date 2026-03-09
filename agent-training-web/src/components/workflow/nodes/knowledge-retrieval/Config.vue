<template>
  <div class="kr-node-config">
    <div class="section">
      <div class="section-header">
        <h4>知识库</h4>
        <span class="section-header-actions">
          <el-button link type="primary" size="small" :disabled="selectedDatasetIds.length === 0" @click="openContentDialog">
            查看知识库内容
          </el-button>
          <el-button link type="primary" size="small" :loading="datasetsLoading" @click="fetchDatasets">
            刷新
          </el-button>
        </span>
      </div>
      <el-select
        v-model="selectedDatasetIds"
        multiple
        filterable
        placeholder="选择知识库"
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
            <span class="dataset-option__meta">{{ ds.document_count ?? 0 }} 文档</span>
          </div>
        </el-option>
      </el-select>
      <div class="form-tip">知识库列表由系统统一 API 拉取，点击「刷新」获取</div>
    </div>

    <!-- 查询文本：选择作为检索 query 的变量（通常选 Start 节点的输入变量） -->
    <div class="section">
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
      v-model="contentDialogVisible"
      title="查看知识库内容"
      width="560px"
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

    <div class="section">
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
    <div v-if="retrievalMode === 'multiple'" class="section">
      <h4>多路检索参数</h4>
      <el-form label-position="left" label-width="140px" class="retrieval-params">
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
    <div v-else class="section">
      <h4>单路检索参数</h4>
      <el-form label-position="left" label-width="140px" class="retrieval-params">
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
  type SegmentItem
} from '@/api/knowledgeApi'
import VariableSelector from '../../VariableSelector.vue'
import ModelSelectAndConfig from '../shared/ModelSelectAndConfig.vue'
import { RERANK_MODEL_META } from '@/config/defaultModel'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  taskId?: string
  sourceNodes?: any[]
}>()

const sourceNodes = computed(() => props.sourceNodes ?? [])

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
    const list = await knowledgeApi.listDatasets()
    datasetOptions.value = Array.isArray(list) ? list : []
  } catch (e) {
    console.warn('获取知识库列表失败', e)
    datasetOptions.value = []
  } finally {
    datasetsLoading.value = false
  }
}

onMounted(() => {
  fetchDatasets()
})

function onDatasetIdsChange(val: string[]) {
  props.updateField('data.dataset_ids', val)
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
      { page: segmentPage.value, limit: segmentLimit }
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

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.section-header-actions {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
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
  font-size: 13px;
}

.dataset-option__meta {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  flex-shrink: 0;
  margin-left: 8px;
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
