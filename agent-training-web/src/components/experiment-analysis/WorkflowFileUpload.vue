<template>
  <div class="workflow-file-upload">
    <input
      ref="fileInputRef"
      type="file"
      class="workflow-file-upload__input--hidden"
      :accept="formats"
      :disabled="loading"
      @change="onInputChange"
    />
    <el-button size="small" plain :disabled="loading" @click="triggerFileInput">
      <el-icon class="workflow-file-upload__btn-icon"><FolderOpened /></el-icon>
      选择文件
    </el-button>
    <span class="workflow-file-upload__name" :class="{ 'is-uploaded': uploadedFileName }"
      :title="selectedFile?.name || uploadedFileName" aria-live="polite">
      {{ selectedFile?.name || uploadedFileName || (loading ? '上传中' : '未选择文件') }}
    </span>
    <el-button
      v-if="selectedFile || loading"
      type="primary"
      size="small"
      :loading="loading"
      :disabled="!selectedFile"
      @click="onUploadClick"
    >
      <el-icon v-if="!loading" class="workflow-file-upload__btn-icon"><Upload /></el-icon>
      上传
    </el-button>
    <el-button v-if="uploadedFileName || selectedFile" link size="small" @click="onClearClick">清除</el-button>
    <div class="workflow-file-upload__hint">
      <template v-if="uploadedFileName">已上传，24 小时内可用</template>
      <template v-else>
        <span>{{ formatNames }}</span>
        <span>不超过 10 MB</span>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import knowledgeApi from '@/api/knowledgeApi'
import { ElMessage } from 'element-plus'
import { Upload, FolderOpened } from '@element-plus/icons-vue'

withDefaults(
  defineProps<{
    uploadedFileName?: string
    loading?: boolean
  }>(),
  {
    uploadedFileName: '',
    loading: false,
  }
)

const emit = defineEmits<{
  (e: 'upload', file: File): void
  (e: 'clear'): void
}>()

const fileInputRef = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)

const formats = ref('.txt,.md')
const formatNames = computed(() => formats.value.split(',')
  .filter(ext => ext !== '.jpeg' || !formats.value.includes('.jpg'))
  .map(ext => ext.slice(1).toUpperCase()).join('、'))
onMounted(async () => {
  try {
    const list = await knowledgeApi.uploadFormats()
    if (list?.length) formats.value = list.map(ext => '.' + ext).join(',')
  } catch { /* 解析能力未知时只开放内置格式。 */ }
})

function onInputChange(e: Event) {
  const target = e.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) return
  // 切换文件立即清空旧引用，上传新文件失败时不会误用上一次的正文。
  emit('clear')
  if (!file.size || file.size > 10 * 1024 * 1024
    || !formats.value.split(',').some(ext => file.name.toLowerCase().endsWith(ext))) {
    ElMessage.warning('请按提示选择支持的非空文件')
    selectedFile.value = null
    target.value = ''
    return
  }
  selectedFile.value = file
}

function onUploadClick() {
  const file = selectedFile.value
  if (!file) return
  emit('upload', file)
  selectedFile.value = null
  if (fileInputRef.value) fileInputRef.value.value = ''
}

function triggerFileInput() {
  fileInputRef.value?.click()
}

function onClearClick() {
  selectedFile.value = null
  if (fileInputRef.value) fileInputRef.value.value = ''
  emit('clear')
}
</script>

<style scoped>
.workflow-file-upload {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.workflow-file-upload .el-button {
  margin: 0;
}

/* 用按钮打开选择器，保留 input 以接收本地文件。 */
.workflow-file-upload__input--hidden {
  display: none;
}

.workflow-file-upload__btn-icon {
  margin-right: 4px;
}

.workflow-file-upload__name {
  flex: 1 1 0;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-color-secondary);
  font-size: 13px;
}

.workflow-file-upload__name.is-uploaded {
  color: var(--text-color);
  font-weight: 500;
}

.workflow-file-upload__hint {
  flex: 1 1 100%;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 10px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color-secondary);
}
</style>
