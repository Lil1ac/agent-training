<template>
  <el-form-item label="判题共享知识库">
    <el-select
      v-model="datasetId"
      aria-label="研习室手册知识库"
      :disabled="busy"
      placeholder="选择已有共享库，或导入下方手册"
    >
      <el-option v-for="row in entries" :key="row.id" :label="row.name" :value="row.id" />
    </el-select>
    <details>
      <summary>查看模板原文</summary>
      <p>{{ material }}</p>
    </details>
    <div class="oj-actions">
      <el-button :loading="busy" @click="prepare">
        {{ pending ? '检查索引进度' : '新建共享库并导入手册' }}
      </el-button>
      <el-button link :disabled="busy" @click="load">刷新</el-button>
    </div>
    <small aria-live="polite">
      {{ status || '全文检索，无需向量模型。选用其他资料后，请同步修改题目和用例。' }}
    </small>
  </el-form-item>
</template>
<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import useAuth from '@/composables/useAuth'
import knowledge, { type DatasetItem } from '@/api/knowledgeApi'

const { user } = useAuth()
const { material } = defineProps<{ material: string }>()
const datasetId = defineModel<string>()
const entries = ref<DatasetItem[]>([])
const pending = ref('')
const status = ref('')
const busy = ref(false)
let closed = false
onBeforeUnmount(() => {
  closed = true
})
async function load() {
  if (!user.value?.id) return
  try {
    const list = await knowledge.listStudentDatasets({ userId: user.value.id })
    entries.value = list.filter(
      (item) =>
        item.visibility === 'TEACHER_SHARED' &&
        !item.rebuilding &&
        item.syncStatus === 'READY' &&
        (item.readyDocuments || 0) > 0 &&
        item.readyDocuments === item.totalDocuments
    )
    if (datasetId.value && !entries.value.some((item) => item.id === datasetId.value)) datasetId.value = undefined
  } catch {
    status.value = '获取共享知识库失败，请刷新。'
  }
}
onMounted(load)
async function prepare() {
  if (busy.value || !user.value?.id) return
  const owner = user.value.id
  busy.value = true
  datasetId.value = undefined
  try {
    if (!pending.value) {
      const row = await knowledge.createStudentDataset(owner, {
        name: '研习室手册',
        sharedForGrading: true,
        settings: { indexingTechnique: 'economy' }
      })
      pending.value = row.datasetId
      await knowledge.uploadStudentDocument(
        owner,
        pending.value,
        new File([material], '研习室手册.txt', { type: 'text/plain' })
      )
    }
    status.value = '正在建立全文索引…'
    // 只轮询已创建文档。网络中断后刷新检查，不重传原件。
    for (let n = 0; n < 30 && !closed; n++) {
      const docs = await knowledge.listStudentUploadRecords(owner, pending.value)
      if (docs.some((d) => d.syncStatus === 'FAILED')) {
        status.value = '解析失败，请在知识库中检查原件。'
        return
      }
      if (docs.length && docs.every((d) => d.syncStatus === 'READY')) {
        await load()
        if (entries.value.some((row) => row.id === pending.value)) {
          datasetId.value = pending.value
          pending.value = ''
          status.value = '手册已可检索，发布时会记录资料版本。'
          return
        }
      }
      await new Promise((resolve) => setTimeout(resolve, 900))
    }
    status.value = '索引还未就绪，可稍后检查进度。'
  } catch {
    status.value = '未能确认导入状态，请在知识库中查看记录。'
  } finally {
    busy.value = false
  }
}
</script>
<style scoped>
details {
  width: 100%;
  margin: 8px 0;
}
summary {
  cursor: pointer;
}
p {
  white-space: pre-line;
  line-height: 1.7;
}
small {
  color: var(--student-muted);
  line-height: 1.6;
  margin-top: 8px;
}
</style>
