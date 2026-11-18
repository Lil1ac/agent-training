<template>
  <div class="archive">
    <div class="archive-actions">
      <el-form inline @submit.prevent="search">
        <el-form-item label="文件名">
          <el-input v-model="keyword" clearable />
        </el-form-item>
        <el-form-item>
          <el-button native-type="submit" :disabled="loading">查询</el-button>
        </el-form-item>
      </el-form>
    </div>
    <el-table v-loading="loading" :data="items" empty-text="暂无已归档文档">
      <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip />
      <el-table-column prop="datasetId" label="知识库 ID" min-width="180" show-overflow-tooltip />
      <el-table-column label="归档状态" width="125">
        <template #default="{ row }">{{ statusLabel[row.archiveStatus as ArchivedKnowledgeDocument['archiveStatus']] }}</template>
      </el-table-column>
      <el-table-column label="文件大小" width="110">
        <template #default="{ row }">{{ fileSize(row.contentSize) }}</template>
      </el-table-column>
      <el-table-column label="原始文件" width="112">
        <template #default="{ row }">
          <el-button v-if="row.archiveStatus === 'stored'" type="primary" link
            :loading="downloading === row.id" @click="download(row)">下载原件</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="size" :total="total"
      layout="prev, pager, next, total" @current-change="load" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { downloadKnowledgeOriginal, knowledgeArchiveApi, type ArchivedKnowledgeDocument } from '@/api/knowledgeArchiveApi'

const statusLabel = {
  stored: '原件已归档',
  external_source: '外部来源',
  missing_source: '源文件缺失',
  over_limit: '原件超过容量'
}
const keyword = ref('')
const appliedKeyword = ref('')
const page = ref(1)
const size = 20
const total = ref(0)
const items = ref<ArchivedKnowledgeDocument[]>([])
const loading = ref(false)
const downloading = ref('')
let loadGeneration = 0

async function load() {
  const generation = ++loadGeneration
  loading.value = true
  try {
    const result = await knowledgeArchiveApi.list(appliedKeyword.value, page.value, size)
    if (generation !== loadGeneration) return
    items.value = result.items
    total.value = result.total
  } catch {
    // 请求层展示错误。
  } finally {
    if (generation === loadGeneration) loading.value = false
  }
}

function search() {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
  void load()
}

async function download(row: ArchivedKnowledgeDocument) {
  downloading.value = row.id
  try {
    await downloadKnowledgeOriginal(row.datasetId, row.documentId, row.fileName)
  } catch {
    // 请求层展示错误。
  } finally {
    downloading.value = ''
  }
}

function fileSize(bytes?: number) {
  if (bytes == null) return '—'
  return bytes < 1024 ? `${bytes} B` : `${(bytes / 1024).toFixed(1)} KB`
}

onMounted(() => { void load() })
</script>

<style scoped>
.archive {
  display: grid;
  gap: 16px;
}
.archive-actions {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
</style>
