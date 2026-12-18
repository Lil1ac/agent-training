<template>
  <div class="documents">
    <router-link class="back" :to="{ name: 'learning-knowledge' }"><el-icon><ArrowLeft /></el-icon>全部知识库</router-link>
    <header class="dataset-heading">
      <LibraryCover :dataset="dataset" />
      <div class="identity" :class="{ folded: longIntro && !expanded }">
        <h2>{{ dataset.name }}</h2>
        <p v-if="dataset.description" class="description">{{ dataset.description }}</p>
        <el-button v-if="longIntro" link type="primary" :aria-expanded="expanded" @click="expanded = !expanded">
          {{ expanded ? '收起' : '展开全部' }}
        </el-button>
        <div class="metadata">
          <span v-if="dataset.visibility === 'TEACHER_SHARED'"><el-icon><Reading /></el-icon>{{ writable ? '教师共享' : '教师共享（只读）' }}</span>
          <span v-else><el-icon><Lock /></el-icon>个人知识库</span>
          <span v-if="indexLabel(dataset)">{{ indexLabel(dataset) }}</span>
          <span v-if="dataset.readyDocuments != null">{{ dataset.readyDocuments }} / {{ records.length }} 份文档就绪</span>
          <LibraryStatus :status="status" />
        </div>
      </div>
      <div v-if="writable" class="dataset-actions">
        <el-button type="primary" :icon="Upload" :disabled="busy || dataset.rebuilding" @click="dialog = 'upload'">上传文档</el-button>
        <el-dropdown trigger="click" :disabled="busy" @command="manage">
          <el-button :icon="MoreFilled" aria-label="管理知识库" title="管理知识库" :disabled="busy" />
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="settings" :icon="Setting">知识库设置</el-dropdown-item>
              <el-dropdown-item command="rebuild" :icon="RefreshRight"
                :disabled="dataset.rebuilding && dataset.syncStatus !== 'FAILED'">重建索引</el-dropdown-item>
              <el-dropdown-item command="delete" divided :icon="Delete"><span class="danger">删除知识库</span></el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>
    <div v-if="dataset.syncError || dataset.syncStatus === 'FAILED' || dataset.rebuilding" class="notice" role="status">
      <span>{{ dataset.syncError || (dataset.rebuilding ? '索引重建期间，检索与上传暂停，原件仍可下载。' : '知识库同步失败') }}</span>
      <el-button v-if="writable && dataset.syncStatus === 'FAILED'" type="primary" link :disabled="busy" @click="retry()">重试同步</el-button>
    </div>

    <section class="document-list" aria-label="文档列表">
      <header class="list-header">
        <h3 aria-live="polite">文档 <span>{{ search.trim() ? filtered.length + ' / ' : '' }}{{ records.length }}</span></h3>
        <div class="filters">
          <el-input v-model="search" clearable :prefix-icon="Search" placeholder="搜索文档" aria-label="搜索文档" />
          <el-button :icon="Refresh" :loading="loading" :disabled="working" title="刷新" aria-label="刷新文档" @click="emit('refresh')" />
        </div>
      </header>
      <el-empty v-if="!filtered.length" :image-size="90" :description="records.length ? '没有匹配的文档' : '暂无文档'">
        <el-button v-if="records.length" @click="search = ''">清空搜索</el-button>
      </el-empty>
      <div v-else>
        <div class="column-labels" aria-hidden="true"><span>文档名称</span><span>索引状态</span><span>操作</span></div>
        <ul>
          <li v-for="doc in filtered" :key="doc.documentId ?? doc.id">
            <div class="file">
              <DocumentIcon :name="doc.fileName" />
              <div>
                <button type="button" class="file-name" :title="doc.fileName" :disabled="!doc.documentId" @click="view(doc)">{{ doc.fileName }}</button>
                <p v-if="doc.syncError" class="file-error">{{ doc.syncError }}</p>
              </div>
            </div>
            <div class="file-state">
              <LibraryStatus :status="doc.syncStatus" />
              <el-button v-if="writable && doc.documentId && doc.syncStatus === 'FAILED'" link type="primary"
                :disabled="busy" @click="retry(doc.documentId)">重试</el-button>
            </div>
            <div v-if="doc.documentId" class="row-actions">
              <el-button link type="primary" @click="view(doc)">查看内容</el-button>
              <el-button link :disabled="busy" @click="download(doc)">下载原件</el-button>
              <el-button v-if="writable" class="delete-action" :icon="Delete" :aria-label="'删除文档 ' + doc.fileName" title="删除文档" link
                :disabled="busy || dataset.rebuilding" @click="removeDocument(doc)" />
            </div>
          </li>
        </ul>
      </div>
    </section>
    <KnowledgeUploadDialog v-if="dialog === 'upload' && writable" :user-id="userId" :dataset="dataset"
      @close="dialog = null" @uploaded="onUploaded" />
    <KnowledgeSettingsDialog v-if="dialog === 'settings' && writable" :user-id="userId" :dataset="dataset"
      @close="dialog = null" @saved="onUpdated" />
    <el-drawer v-model="preview" class="library-preview" size="min(720px, 100vw)" append-to-body destroy-on-close :close-on-click-modal="false">
      <template #header>
        <div v-if="currentDocument" class="preview-title">
          <DocumentIcon :name="currentDocument.fileName" />
          <div><strong :title="currentDocument.fileName">{{ currentDocument.fileName }}</strong><span>{{ dataset.name }}</span></div>
        </div>
      </template>
      <KnowledgeDocumentContent v-if="currentDocument?.documentId" :key="currentDocument.documentId"
        :dataset-id="dataset.id" :document-id="currentDocument.documentId"
        :editable="writable && !dataset.rebuilding" @changed="emit('refresh')" />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Delete, Lock, MoreFilled, Reading, Refresh, RefreshRight, Search, Setting, Upload } from '@element-plus/icons-vue'
import knowledgeApi, { type DatasetItem, type StudentDatasetDocumentRecord as DocumentRecord } from '@/api/knowledgeApi'
import { downloadKnowledgeOriginal } from '@/api/knowledgeArchiveApi'
import KnowledgeDocumentContent from '@/components/workflow/nodes/knowledge-retrieval/KnowledgeDocumentContent.vue'
import KnowledgeSettingsDialog from './KnowledgeSettingsDialog.vue'
import KnowledgeUploadDialog from './KnowledgeUploadDialog.vue'
import LibraryCover from './LibraryCover.vue'
import LibraryStatus from './LibraryStatus.vue'
import DocumentIcon from './DocumentIcon.vue'
import { canManage, datasetStatus, indexLabel } from './knowledgeState'

const props = defineProps<{ dataset: DatasetItem; records: DocumentRecord[]; userId: string; loading: boolean }>()
const emit = defineEmits<{ refresh: []; deleted: [] }>()
const dialog = ref<'settings' | 'upload' | null>(null)
const search = ref('')
const expanded = ref(false)
// 旧库名称可能超过新建时的 40 字限制，长介绍默认收起，避免把文档推到屏幕下方。
const longIntro = computed(() => {
  const { name, description = '' } = props.dataset
  return name.length > 40 || !!description && (description.length > 80 || description.split('\n').length > 3)
})
const preview = ref(false)
const selectedId = ref('')
const working = ref(false)
const writable = computed(() => canManage(props.dataset))
const status = computed(() => datasetStatus(props.dataset))
const busy = computed(() => working.value || props.loading)
const currentDocument = computed(() => props.records.find(item => item.documentId === selectedId.value))
const filtered = computed(() => {
  const query = search.value.trim().toLowerCase()
  return props.records.filter(item => item.fileName.toLowerCase().includes(query))
})

watch(currentDocument, doc => {
  if (!doc) preview.value = false
})

function view(doc: DocumentRecord) {
  if (!doc.documentId) return
  selectedId.value = doc.documentId
  preview.value = true
}

function onUpdated() {
  dialog.value = null
  emit('refresh')
}

function onUploaded() {
  search.value = ''
  onUpdated()
}

async function download(doc: DocumentRecord) {
  if (busy.value || !doc.documentId) return
  working.value = true
  try {
    await downloadKnowledgeOriginal(props.dataset.id, doc.documentId, doc.fileName)
  } catch {
    // 文件接口可能返回二进制错误体，提供可读的失败提示。
    ElMessage.error('原件下载失败，请稍后重试')
  } finally {
    working.value = false
  }
}

async function perform(action: () => Promise<void>, success: string, deleted = false) {
  if (!writable.value || busy.value) return
  working.value = true
  try {
    await action()
    ElMessage.success(success)
    if (deleted) emit('deleted')
    else emit('refresh')
  } catch {
    // 业务错误由统一请求层展示，失败时保留列表供用户重试。
  } finally {
    working.value = false
  }
}

function retry(documentId?: string) {
  const { userId, dataset } = props
  return perform(() => documentId ? knowledgeApi.retryDocument(userId, dataset.id, documentId)
    : knowledgeApi.retryDataset(userId, dataset.id), '已提交重试')
}

async function confirmAction(title: string, message: string, confirmButtonText: string) {
  try {
    await ElMessageBox.confirm(message, title, { type: 'warning', confirmButtonText, cancelButtonText: '取消' })
    return true
  } catch {
    return false
  }
}

async function removeDocument(doc: DocumentRecord) {
  const id = doc.documentId
  if (!id || !writable.value || props.dataset.rebuilding) return
  if (await confirmAction('删除文档', '确定删除「' + doc.fileName + '」？删除后该文档不再参与检索。', '删除')) {
    await perform(() => knowledgeApi.deleteStudentDocument(props.userId, props.dataset.id, id), '文档已删除')
  }
}

async function manage(command: string) {
  if (!writable.value || busy.value) return
  const { userId, dataset } = props
  if (command === 'settings') dialog.value = 'settings'
  if (command === 'rebuild' && await confirmAction('重建索引', '重建期间「' + dataset.name + '」暂时无法检索，原件和工作流引用会保留。', '开始重建')) {
    await perform(() => knowledgeApi.rebuild(userId, dataset.id), '已开始重建索引')
  }
  if (command === 'delete' && await confirmAction('删除知识库', '确定删除「' + dataset.name + '」及全部文档？使用该库的工作流需要重新选择资料集。', '删除')) {
    await perform(() => knowledgeApi.deleteStudentDataset(userId, dataset.id), '知识库已删除', true)
  }
}
</script>

<style scoped>
.back, .metadata, .dataset-actions, .list-header, .filters, .row-actions {
  display: flex; align-items: center; gap: 10px;
}
.back { display: inline-flex; gap: 5px; text-decoration: none; font-size: 14px; color: var(--student-muted); margin-bottom: 20px; }
.list-header { justify-content: space-between; gap: 16px; }
.dataset-heading { display: grid; align-items: center; grid-template-columns: auto minmax(0, 1fr) auto; gap: 24px; padding: 6px 0 10px; }
.dataset-heading .library-cover { width: 70px; }
.metadata > span, .file-state, .preview-title { display: flex; align-items: center; gap: 6px; }
.metadata > .library-status { gap: 7px; }
.file-state { flex-wrap: wrap; gap: 4px 10px; }
.identity { min-width: 0; }
.identity .el-button { margin: 5px 0 0 -3px; }
.folded h2, .folded .description, .file-name {
  display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 3; overflow: hidden;
}
h2 { margin: 0; font-size: var(--portal-title-size); line-height: 1.4; overflow-wrap: anywhere; }
.metadata { gap: 6px 16px; flex-wrap: wrap; font-size: 13px; color: var(--student-muted); margin-top: 10px; }
.description { margin: 6px 0 0; font-size: 14px; line-height: 1.65; color: var(--portal-secondary); white-space: pre-wrap; overflow-wrap: anywhere; }
.notice {
  display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; margin-top: 16px; gap: 8px;
  padding: 12px 16px; color: var(--student-warning); background: color-mix(in srgb, currentColor 7%, var(--student-surface));
  border-radius: 10px; overflow-wrap: anywhere; font-size: 14px;
}
.dataset-actions { flex: none; }
.dataset-actions :deep(.el-button) { height: 38px; }
.dataset-actions :deep(.el-button--primary) { padding-inline: 14px 16px; }
.dataset-actions :deep(.el-dropdown .el-button) { width: 38px; padding: 0; }
.danger, .file-error { color: var(--status-fail-color); }
.document-list {
  margin-top: var(--portal-gap); border: 1px solid var(--student-border); border-radius: var(--portal-radius);
  background: var(--student-surface); box-shadow: var(--portal-shadow); container-type: inline-size;
}
.list-header { padding: 16px 20px; flex-wrap: wrap; }
h3 { margin: 0; font-size: 18px; }
h3 span { font-size: 14px; font-weight: 500; margin-left: 5px; color: var(--student-muted); }
.filters { max-width: 100%; }
.filters .el-input { width: 250px; }
.filters :deep(.el-button) { width: 36px; height: 36px; padding: 0; font-size: 16px; }
.filters :deep(.el-input__wrapper) { min-height: 34px; }
ul { padding: 0; list-style: none; margin: 0; }
.column-labels, li {
  display: grid; grid-template-columns: minmax(0, 1fr) clamp(145px, 22cqw, 250px) 195px;
  align-items: center; gap: 14px; padding: 13px 20px; border-top: 1px solid var(--portal-line);
}
.column-labels {
  background: var(--student-hover); padding-block: 11px; font-size: 13px;
  font-weight: 500; color: var(--student-muted);
}
.column-labels span:last-child { justify-self: end; }
.file { display: flex; min-width: 0; align-items: center; gap: 14px; }
.file > div { min-width: 0; }
.file-name {
  font: 600 14px/1.55 var(--font-body); color: inherit; text-align: left; border: 0; padding: 0;
  background: transparent; cursor: pointer; overflow-wrap: anywhere; max-width: 100%;
}
.file-error { margin: 5px 0 0; font-size: 13px; line-height: 1.6; overflow-wrap: anywhere; }
.row-actions { flex-wrap: wrap; justify-content: flex-end; gap: 8px 15px; }
.row-actions :deep(.el-button) { min-height: 30px; margin: 0; }
.row-actions .delete-action { width: 32px; font-size: 16px; color: var(--student-muted); }
.delete-action:focus-visible { color: var(--status-fail-color); }
.preview-title { gap: 14px; color: var(--student-text); min-width: 0; }
.preview-title strong { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 3; overflow: hidden; font-size: 17px; line-height: 1.5; font-weight: 600; overflow-wrap: anywhere; }
.preview-title div { min-width: 0; }
.preview-title div span { display: block; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; margin-top: 3px; font-size: 13px; color: var(--student-muted); overflow-wrap: anywhere; }
:global(.library-preview .el-drawer__header) { gap: 12px; }
:global(.library-preview .el-drawer__body) { overscroll-behavior: contain; background: var(--student-shell-bg); }
.knowledge-content :deep(.el-collapse) { border: 0; border-radius: var(--portal-radius); overflow: hidden; }
.knowledge-content :deep(.el-collapse-item__header) { padding-inline: 16px; font-size: 14px; }
.knowledge-content :deep(.el-collapse-item__content) { padding: 0 16px 14px; }
.knowledge-content :deep(.el-collapse-item__header), .knowledge-content :deep(.el-collapse-item__wrap) {
  background: var(--student-surface); color: var(--student-text); border-color: var(--student-border);
}
.knowledge-content :deep(.content-segment) {
  background: var(--student-surface); padding: 18px; border: 1px solid var(--student-border);
  box-shadow: var(--portal-shadow); border-radius: var(--portal-radius);
}
.knowledge-content :deep(.segment-toolbar) { gap: 7px 10px; font-size: 14px; }
.knowledge-content :deep(.segment-toolbar .el-button) { margin: 0; }
.knowledge-content :deep(.segment-toolbar .el-button:first-of-type) { margin-left: auto; }
.knowledge-content :deep(.segment-toolbar > span:first-child) { font-weight: 600; }
.knowledge-content :deep(.segment-text), .knowledge-content :deep(.document-text) { overflow-wrap: anywhere; overscroll-behavior: contain; }
.knowledge-content :deep(.segment-text) { font-size: 15px; margin-bottom: 0; line-height: 1.8; }
.knowledge-content :deep(.content-tip) { font-size: 13px; line-height: 1.65; }
.knowledge-content :deep(.content-toolbar .content-tip) { flex: 1 1 160px; }
@media (max-width: 480px) {
  .knowledge-content :deep(.content-segment) { padding: 14px; }
  .knowledge-content :deep(.segment-toolbar) { gap: 7px; font-size: 13px; }
}
@media (hover: hover) {
  .back:hover, .file-name:hover { color: var(--student-accent); }
  .row-actions .delete-action:hover:not(.is-disabled) { color: var(--status-fail-color); background: var(--status-fail-bg); }
  li:hover { background: color-mix(in srgb, var(--student-hover) 48%, transparent); }
}
@container library (max-width: 690px) {
  .dataset-heading { grid-template-columns: auto minmax(0,1fr); align-items: start; gap: 16px; padding: 0 0 4px; }
  .dataset-heading .library-cover { width: 56px; }
  .dataset-actions { grid-column: 1 / -1; }
  .dataset-actions :deep(.el-button--primary) { flex: 1; }
  h2 { font-size: 20px; }
  .metadata { gap: 4px 12px; }
  .description { font-size: 13px; }
}
@container (max-width: 700px) {
  .column-labels { display: none; }
  .list-header { padding: 16px; gap: 12px; }
  .filters { flex: 1 1 175px; }
  .filters .el-input { flex: 1; min-width: 0; }
  li { grid-template-columns: minmax(0, 1fr) auto; gap: 10px; padding: 15px 16px 9px; }
  .file-state { justify-content: end; }
  .file { gap: 10px; }
  .row-actions { grid-column: 1 / -1; }
}
@container (max-width: 475px) {
  .file { grid-column: 1 / -1; }
  .file-state { justify-content: start; column-gap: 5px; }
  .row-actions { grid-column: 2; gap: 8px; }
  .row-actions :deep(.el-button) { font-size: 13px; }
}
</style>
