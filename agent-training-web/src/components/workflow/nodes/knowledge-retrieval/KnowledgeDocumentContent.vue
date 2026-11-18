<template>
  <section v-loading="loading" class="knowledge-content">
    <div class="content-toolbar">
      <span class="content-tip">内容保存在平台，检索副本离线时仍可查看和编辑。</span>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="warning" :closable="false" />
    <template v-if="view">
      <el-alert v-if="view.parseStage === 'EXTRACTED'" :closable="false" :type="view.syncStatus === 'FAILED' ? 'warning' : 'info'"
        :title="view.syncStatus === 'FAILED' ? '正文已保存到平台，分段处理失败；可查看正文，返回资料集重试。' : '正文已保存到平台，Dify 正在生成分段，稍后刷新查看。'" />
      <el-alert v-else-if="view.syncStatus !== 'READY'" :closable="false" :type="view.syncStatus === 'FAILED' ? 'warning' : 'info'"
        :title="view.syncStatus === 'FAILED' ? '正文与分段已保存到平台，检索索引失败；可查看内容并返回资料集重试。' : '正文与分段已保存到平台，检索副本尚未就绪。'" />
      <el-collapse>
        <el-collapse-item title="初次解析正文" name="original">
          <pre class="document-text">{{ view.originalText || '未提取到正文' }}</pre>
        </el-collapse-item>
        <el-collapse-item title="当前分段合并正文" name="current">
          <pre class="document-text">{{ view.text || '暂无分段' }}</pre>
        </el-collapse-item>
      </el-collapse>
      <p class="content-tip">共 {{ view.segments.total }} 段 · 内容版本 {{ view.revision }}。编辑或启停会重新同步整个知识库，完成前暂不可检索。</p>
      <el-empty v-if="!view.segments.total" :description="view.parseStage === 'EXTRACTED' ? '分段尚未生成，可展开查看已保存正文' : '暂无分段，仍可查看原件'" />
      <article v-for="segment in view.segments.items" :key="segment.id" class="content-segment">
        <div class="segment-toolbar">
          <span>分段 {{ segment.position }}</span>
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
            <el-form-item :label="view.docForm === 'qa_model' ? '问题' : '分段内容'">
              <el-input v-model="draft.content" type="textarea" :rows="6" :maxlength="100000" />
            </el-form-item>
            <el-form-item v-if="view.docForm === 'qa_model'" label="答案">
              <el-input v-model="draft.answer" type="textarea" :rows="4" :maxlength="100000" />
            </el-form-item>
            <template v-if="view.docForm === 'hierarchical_model'">
              <el-form-item v-for="(_, index) in draft.children" :key="index" :label="`子分段 ${index + 1}`">
                <el-input v-model="draft.children[index]" type="textarea" :rows="3" :maxlength="100000" />
              </el-form-item>
              <p class="content-tip">检索使用子分段，修改父段时请同时更新相关子段。</p>
            </template>
          </el-form>
          <el-button @click="editing = ''" :disabled="saving">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save(segment)">保存并同步</el-button>
        </template>
        <template v-else>
          <pre class="segment-text">{{ segment.content }}</pre>
          <pre v-if="segment.answer" class="segment-text">答案：{{ segment.answer }}</pre>
          <el-collapse v-if="segment.children?.length">
            <el-collapse-item :title="`${segment.children.length} 个子分段`">
              <pre v-for="child in segment.children" :key="child.id" class="segment-text">{{ child.content }}</pre>
            </el-collapse-item>
          </el-collapse>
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
import { knowledgeContentApi, type KnowledgeContent, type KnowledgeSegment, type KnowledgeContentEdit } from '@/api/knowledgeContentApi'
const props = defineProps<{ datasetId: string; documentId: string; editable: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const view = ref<KnowledgeContent | null>(null)
const loading = ref(false), saving = ref(false), error = ref(''), editing = ref(''), page = ref(1)
const draft = ref({ content: '', answer: '', children: [] as string[] })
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
  draft.value = { content: segment.content, answer: segment.answer || '', children: (segment.children || []).map(child => child.content) }
}
async function update(segment: KnowledgeSegment, values: Omit<KnowledgeContentEdit, 'revision'>) {
  if (!view.value || saving.value) return
  saving.value = true
  try {
    await knowledgeContentApi.edit(props.datasetId, props.documentId, segment.id, { ...values, revision: view.value.revision })
    ElMessage.success('内容已保存在平台，正在同步检索副本')
    await load(); emit('changed')
  } catch (reason: any) {
    ElMessage.error(reason?.response?.data?.message || reason?.message || '保存失败，请检查同步状态或刷新正文版本')
  } finally { saving.value = false }
}
function save(segment: KnowledgeSegment) {
  if (!draft.value.content.trim() || (view.value?.docForm === 'qa_model' && !draft.value.answer.trim())
      || (view.value?.docForm === 'hierarchical_model' && draft.value.children.some(child => !child.trim()))) {
    ElMessage.warning('请填写非空的正文、答案或子分段'); return
  }
  void update(segment, { content: draft.value.content,
    ...(view.value?.docForm === 'qa_model' ? { answer: draft.value.answer } : {}),
    ...(view.value?.docForm === 'hierarchical_model' ? { children: draft.value.children } : {}) })
}
async function toggle(segment: KnowledgeSegment) {
  try { await ElMessageBox.confirm(`${segment.enabled ? '停用后该分段不再参与检索' : '启用后该分段重新参与检索'}。将同步知识库副本，是否继续？`, '更新分段状态') }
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
