<template>
  <el-dialog :model-value="true" title="上传文档" class="library-upload" width="min(510px, 94vw)" align-center append-to-body
    :close-on-click-modal="false" :close-on-press-escape="!uploading" :show-close="!uploading" @closed="emit('close')">
    <div class="destination"><LibraryCover :dataset="dataset" /><span><small>上传至</small>{{ dataset.name }}</span></div>
    <el-alert v-if="failed" type="warning" :closable="false" title="无法读取支持的文档格式">
      <el-button link type="primary" @click="loadFormats">重试</el-button>
    </el-alert>
    <template v-else>
      <input ref="picker" type="file" hidden :accept="formats.map(ext => '.' + ext).join(',')" @change="onSelect" />
      <button type="button" class="drop-zone" :class="{ dragging, chosen: file }" :disabled="uploading || !formats.length"
        @click="picker?.click()" @dragover.prevent="dragging = true" @dragleave="dragging = false" @drop.prevent="onDrop">
        <DocumentIcon v-if="file" :name="file.name" />
        <el-icon v-else><UploadFilled /></el-icon>
        <strong>{{ file ? file.name : '点击选择文件，或拖到这里' }}</strong>
        <span v-if="file">{{ file.size < 1024 ? file.size + ' B' : (file.size / 1024).toFixed(1) + ' KB' }}，点击重新选择</span>
        <span v-else-if="formats.length">{{ formats.join('、').toUpperCase() }}，单个文件不超过 10 MB</span>
        <span v-else>正在读取可用格式…</span>
      </button>
      <p v-if="hint" role="alert" class="file-hint">{{ hint }}</p>
    </template>
    <template #footer>
      <el-button :disabled="uploading" @click="emit('close')">取消</el-button>
      <el-button type="primary" :disabled="!file || dataset.rebuilding" :loading="uploading" @click="upload">开始上传</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { UploadFilled } from '@element-plus/icons-vue'
import LibraryCover from './LibraryCover.vue'
import DocumentIcon from './DocumentIcon.vue'
import knowledgeApi, { type DatasetItem } from '@/api/knowledgeApi'
import { canManage } from './knowledgeState'

const props = defineProps<{ userId: string; dataset: DatasetItem }>()
const emit = defineEmits<{ close: []; uploaded: [] }>()
const formats = ref<string[]>([])
const picker = ref<HTMLInputElement>()
const file = ref<File>()
const hint = ref('')
const failed = ref(false)
const uploading = ref(false)
const dragging = ref(false)

async function loadFormats() {
  failed.value = false
  try {
    // 附件解析器由部署环境决定，文件选择器与拖放共用同一份允许列表。
    formats.value = await knowledgeApi.uploadFormats()
    failed.value = !formats.value.length
  } catch {
    failed.value = true
  }
}

function select(files: FileList | null) {
  if (!files?.length || uploading.value || !formats.value.length) return
  file.value = undefined
  hint.value = ''
  const chosen = files[0]
  const extension = chosen.name.match(/\.([^.]+)$/)?.[1]?.toLowerCase()
  if (files.length > 1) hint.value = '请一次上传一个文件'
  else if (!extension || !formats.value.includes(extension)) hint.value = '暂不支持该文件格式'
  else if (!chosen.size) hint.value = '不能上传空文件'
  else if (chosen.size > 10 * 1024 * 1024) hint.value = '文件大小不能超过 10 MB'
  else file.value = chosen
}

function onSelect(event: Event) {
  const input = event.target as HTMLInputElement
  select(input.files)
  input.value = ''
}

function onDrop(event: DragEvent) {
  dragging.value = false
  select(event.dataTransfer?.files ?? null)
}

async function upload() {
  if (uploading.value || !file.value || !canManage(props.dataset) || props.dataset.rebuilding) return
  uploading.value = true
  try {
    // 使用知识库已有的处理规则，不覆盖分段或索引配置。
    await knowledgeApi.uploadStudentDocument(props.userId, props.dataset.id, file.value)
    ElMessage.success('文档已上传，索引完成后即可检索')
    emit('uploaded')
  } catch {
    hint.value = '上传未成功，请检查文件后重试'
  } finally {
    uploading.value = false
  }
}

onMounted(loadFormats)
</script>

<style scoped>
.destination {
  display: flex; align-items: center; gap: 13px; margin-bottom: 20px;
  font-size: 15px; font-weight: 600; color: var(--student-text); line-height: 1.55; overflow-wrap: anywhere;
}
.destination .library-cover { width: 33px; }
.destination small { display: block; font-size: 13px; color: var(--student-muted); font-weight: 400; }
:global(.library-upload .el-dialog__footer .el-button) { min-width: 78px; height: 38px; }
.drop-zone {
  display: flex; flex-direction: column; align-items: center; gap: 9px; width: 100%; min-height: 188px;
  justify-content: center; padding: 24px; border-radius: 12px; border: 1px dashed var(--portal-control-border);
  font: inherit; color: var(--student-text); background: var(--student-shell-bg); cursor: pointer;
}
.drop-zone.chosen { background: var(--student-surface); border-style: solid; }
.drop-zone > * { pointer-events: none; }
.drop-zone .el-icon { font-size: 36px; color: var(--student-accent); }
.drop-zone strong { max-width: 100%; overflow-wrap: anywhere; }
.drop-zone > span:not(.file-icon) { font-size: 13px; color: var(--student-muted); }
.drop-zone:disabled { cursor: wait; }
.drop-zone.dragging, .drop-zone:focus-visible { border-color: var(--student-accent); background: var(--student-accent-soft); }
@media (hover: hover) {
  .drop-zone:not(:disabled):hover { border-color: var(--student-accent); background: var(--student-accent-soft); }
}
.file-hint { margin-bottom: 0; color: var(--status-fail-color); }
</style>
