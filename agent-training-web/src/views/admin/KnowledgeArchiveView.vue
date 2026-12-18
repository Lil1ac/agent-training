<template>
  <AdminCollection title="归档文档" :total="total" unit="个文件" :loading="loading" @search="search">
    <template #filters>
      <el-input v-model="keyword" clearable class="collection-keyword" :prefix-icon="Search" aria-label="搜索文件名" placeholder="搜索文件名" @clear="search" />
      <el-button type="primary" native-type="submit" :disabled="loading">查询</el-button>
    </template>
    <ResponsiveTable :data="items" :empty-text="appliedKeyword ? '未找到匹配的文件' : '暂无已归档文档'">
      <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="archive-file"><el-icon aria-hidden="true"><Document /></el-icon>{{ row.fileName }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="datasetId" label="知识库 ID" min-width="180" show-overflow-tooltip />
      <el-table-column label="归档状态" width="125">
        <template #default="{ row }"><el-tag size="small" :type="statusType[row.archiveStatus as ArchivedKnowledgeDocument['archiveStatus']]">{{ statusLabel[row.archiveStatus as ArchivedKnowledgeDocument['archiveStatus']] }}</el-tag></template>
      </el-table-column>
      <el-table-column label="文件大小" width="110" align="right">
        <template #default="{ row }">{{ fileSize(row.contentSize) }}</template>
      </el-table-column>
      <el-table-column label="原始文件" width="112" align="center">
        <template #default="{ row }">
          <el-button v-if="row.archiveStatus === 'stored'" type="primary" link
            :loading="downloading === row.id" @click="download(row)">下载原件</el-button>
          <span v-else>—</span>
        </template>
      </el-table-column>
    </ResponsiveTable>
    <template #pagination>
      <el-pagination v-model:current-page="page" :page-size="size" :total="total"
        layout="prev, pager, next" :pager-count="5" @current-change="load" />
    </template>
  </AdminCollection>
</template>

<script setup lang="ts">
import AdminCollection from '@/components/admin/AdminCollection.vue'
import ResponsiveTable from '@/components/common/ResponsiveTable.vue'
import { Document, Search } from '@element-plus/icons-vue'
import { onMounted, ref } from 'vue'
import { downloadKnowledgeOriginal, knowledgeArchiveApi, type ArchivedKnowledgeDocument } from '@/api/knowledgeArchiveApi'

const statusLabel = {
  stored: '原件已归档',
  external_source: '外部来源',
  missing_source: '源文件缺失',
  over_limit: '原件超过容量'
}
const statusType = { stored: 'success', external_source: 'info', missing_source: 'danger', over_limit: 'warning' } as const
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
.archive-file {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  color: var(--student-text);
  font-weight: 600;
}
.archive-file .el-icon { flex: none; color: var(--student-accent); }
</style>
