<template>
  <div class="workflow-file-upload">
    <input
      ref="fileInputRef"
      type="file"
      class="workflow-file-upload__input--hidden"
      :accept="accept"
      @change="onInputChange"
    />
    <el-button size="small" plain @click="triggerFileInput">
      <el-icon class="workflow-file-upload__btn-icon"><FolderOpened /></el-icon>
      选择文件
    </el-button>
    <span class="workflow-file-upload__hint" :class="{ 'workflow-file-upload__hint--filled': selectedFile || uploadedFileName }">
      {{ selectedFile ? selectedFile.name : (uploadedFileName || '未选择文件') }}
    </span>
    <el-button
      type="primary"
      size="small"
      :loading="loading"
      :disabled="!selectedFile"
      @click="onUploadClick"
    >
      <el-icon class="workflow-file-upload__btn-icon"><Upload /></el-icon>
      上传
    </el-button>
    <el-button v-if="uploadedFileName" size="small" @click="onClearClick">清除</el-button>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { Upload, FolderOpened } from '@element-plus/icons-vue'

withDefaults(
  defineProps<{
    uploadedFileName?: string
    loading?: boolean
    accept?: string
  }>(),
  {
    uploadedFileName: '',
    loading: false,
    accept: '.txt,.pdf,.doc,.docx,.md'
  }
)

const emit = defineEmits<{
  (e: 'upload', file: File): void
  (e: 'clear'): void
}>()

const fileInputRef = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)

function onInputChange(e: Event) {
  const target = e.target as HTMLInputElement
  selectedFile.value = target.files?.[0] ?? null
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
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

/* 隐藏原生 file input，由「选择文件」按钮触发 */
.workflow-file-upload__input--hidden {
  position: absolute;
  width: 0;
  height: 0;
  opacity: 0;
  pointer-events: none;
}

.workflow-file-upload__btn-icon {
  margin-right: 4px;
}

.workflow-file-upload__hint {
  font-size: 13px;
  color: #64748b;
  min-width: 80px;
}

.workflow-file-upload__hint--filled {
  color: #475569;
  font-weight: 500;
  padding: 4px 10px;
  background: rgba(0, 181, 120, 0.08);
  border-radius: 6px;
  border: 1px solid rgba(0, 181, 120, 0.2);
}
</style>
