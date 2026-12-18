<template>
  <section v-loading="loading" class="knowledge-content">
    <div class="content-toolbar">
      <span class="content-tip">{{ editable ? '编辑分段不会改变上传的原件。' : '当前文档仅可查看。' }}</span>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="warning" :closable="false" />
    <template v-if="view">
      <el-alert v-if="view.syncStatus !== 'READY'" :closable="false" :type="view.syncStatus === 'FAILED' ? 'warning' : 'info'"
        :title="view.syncStatus === 'FAILED' ? '正文已保存，索引构建失败。可返回资料集重试。' : '正文已保存，索引尚未就绪。'" />
      <el-collapse>
        <el-collapse-item title="初次解析正文" name="original">
          <pre class="document-text">{{ view.originalText || '未提取到正文' }}</pre>
        </el-collapse-item>
        <el-collapse-item title="当前分段合并正文" name="current">
          <pre class="document-text">{{ view.text || '暂无分段' }}</pre>
        </el-collapse-item>
      </el-collapse>
      <p class="content-tip">
        共 {{ view.segments.total }} 段，版本 {{ view.revision }}
        <span v-if="editable">。修改分段会重建知识库索引，完成前暂不可检索。</span>
      </p>
      <el-empty v-if="!view.segments.total" description="暂无分段" />
      <article v-for="(segment, index) in view.segments.items" :key="segment.id" class="content-segment">
        <div class="segment-toolbar">
          <span>分段 {{ segment.position ?? (view.segments.page - 1) * view.segments.pageSize + index + 1 }}</span>
          <span v-if="segment.sourcePage" class="content-tip">{{ segmentSource(segment) }}</span>
          <el-tag :type="segment.enabled ? 'success' : 'info'">{{ segment.enabled ? '已启用' : '已停用' }}</el-tag>
          <span class="content-tip">{{ segment.content.length }} 字</span>
          <template v-if="editable">
            <el-button link type="primary" :disabled="saving" @click="beginEdit(segment)">编辑</el-button>
            <el-button link :type="segment.enabled ? 'warning' : 'primary'" :disabled="saving"
              @click="toggle(segment)">{{ segment.enabled ? '停用' : '启用' }}</el-button>
          </template>
        </div>
        <template v-if="editing === segment.id">
          <el-form label-position="top">
            <el-form-item label="分段内容">
              <el-input v-model="draft" type="textarea" :rows="6" :maxlength="4000" show-word-limit />
            </el-form-item>
          </el-form>
          <el-button @click="editing = ''" :disabled="saving">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save(segment)">保存并重建索引</el-button>
        </template>
        <template v-else>
          <pre class="segment-text">{{ segment.content }}</pre>
        </template>
      </article>
      <el-pagination v-if="view.segments.total > 20" layout="prev, pager, next" :page-size="20" :total="view.segments.total"
        v-model:current-page="page" @current-change="load" />
    </template>
  </section>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { knowledgeContentApi, segmentSource, type KnowledgeContent, type KnowledgeSegment, type KnowledgeContentEdit } from '@/api/knowledgeContentApi'
const props = defineProps<{ datasetId: string; documentId: string; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const view = ref<KnowledgeContent | null>(null)
const loading = ref(false), saving = ref(false), error = ref(''), editing = ref(''), page = ref(1)
const draft = ref('')
let requestSequence = 0
async function load() {
  const sequence = ++requestSequence
  loading.value = true; error.value = ''
  try {
    const value = await knowledgeContentApi.get(props.datasetId, props.documentId, page.value)
    if (sequence === requestSequence) { view.value = value; editing.value = '' }
  } catch (reason: any) {
    if (sequence === requestSequence) error.value = reason?.response?.data?.message || reason?.message || '正文尚未保存，请等待解析后刷新'
  } finally { if (sequence === requestSequence) loading.value = false }
}
watch(() => [props.datasetId, props.documentId], () => { page.value = 1; view.value = null; void load() }, { immediate: true })
function beginEdit(segment: KnowledgeSegment) {
  editing.value = segment.id
  draft.value = segment.content
}
async function update(segment: KnowledgeSegment, values: Omit<KnowledgeContentEdit, 'revision'>) {
  if (!view.value || saving.value) return
  saving.value = true
  try {
    await knowledgeContentApi.edit(props.datasetId, props.documentId, segment.id, { ...values, revision: view.value.revision })
    ElMessage.success('正文已保存，正在重建索引')
    await load(); emit('changed')
  } catch (reason: any) {
    ElMessage.error(reason?.response?.data?.message || reason?.message || '保存失败，请检查索引状态或刷新正文版本')
  } finally { saving.value = false }
}
function save(segment: KnowledgeSegment) {
  if (!draft.value.trim()) {
    ElMessage.warning('分段内容不能为空')
    return
  }
  void update(segment, { content: draft.value })
}
async function toggle(segment: KnowledgeSegment) {
  try { await ElMessageBox.confirm(`${segment.enabled ? '停用后该分段不再参与检索' : '启用后该分段重新参与检索'}。将重建索引，是否继续？`, '更新分段状态') }
  catch { return }
  await update(segment, { enabled: !segment.enabled })
}
</script>

<style scoped>
.content-toolbar, .segment-toolbar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.content-toolbar { justify-content: space-between; margin-bottom: 12px; }
.content-tip { color: var(--el-text-color-secondary); font-size: 12px; }
.content-segment { border: 1px solid var(--el-border-color); border-radius: var(--node-card-radius, 8px); padding: 14px; margin: 12px 0; }
.document-text, .segment-text { white-space: pre-wrap; overflow-wrap: anywhere; font-family: inherit; color: var(--el-text-color-primary); line-height: 1.65; }
.document-text { max-height: 320px; overflow: auto; }
.segment-text { max-height: 320px; overflow: auto; }
</style>
