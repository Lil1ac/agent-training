<template>
  <el-dialog :model-value="true" :title="dataset ? '知识库设置' : '新建知识库'"
    width="min(600px, 94vw)" align-center append-to-body class="library-settings-dialog"
    :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @closed="emit('close')">
    <div v-if="loading" class="pending" v-loading="true" aria-label="读取配置" />
    <el-result v-else-if="failed" icon="warning" title="暂时无法读取知识库配置">
      <template #extra><el-button @click="load">重新加载</el-button></template>
    </el-result>
    <el-form v-else label-position="top" :disabled="saving" @submit.prevent="save">
      <template v-if="!dataset">
        <el-form-item label="知识库名称" required>
          <el-input v-model="name" autofocus maxlength="40" show-word-limit placeholder="例如，课程笔记" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="description" type="textarea" :rows="2" placeholder="选填，简要介绍收录的资料" />
        </el-form-item>
      </template>
      <p v-else class="rebuild-note">保存后将重建「{{ dataset.name }}」的全部文档索引，期间暂时无法检索。</p>
      <button v-if="!dataset" type="button" :aria-expanded="expanded" aria-label="索引设置"
        class="configuration" :disabled="saving" @click="expanded = !expanded">
        <el-icon><Operation /></el-icon>
        <span>索引设置<small v-if="!expanded">{{ indexSummary }}，自动分段</small></span>
        <el-icon class="chevron"><ArrowDown /></el-icon>
      </button>
      <KnowledgeDatasetSettingsForm v-show="expanded" v-model="settings" />
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="emit('close')">取消</el-button>
      <el-button type="primary" :disabled="loading || failed || (!dataset && !name.trim())"
        :loading="saving" @click="save">{{ dataset ? '保存并重建' : '创建' }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ArrowDown, Operation } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import knowledgeApi, { defaultKnowledgeSettings, type DatasetItem } from '@/api/knowledgeApi'
import KnowledgeDatasetSettingsForm from '@/components/workflow/nodes/knowledge-retrieval/KnowledgeDatasetSettingsForm.vue'
import { canManage } from './knowledgeState'

const props = defineProps<{ userId: string; dataset?: DatasetItem }>()
const emit = defineEmits<{ close: []; saved: [createdId?: string] }>()
const name = ref('')
const description = ref('')
const settings = ref(defaultKnowledgeSettings())
const loading = ref(true)
const failed = ref(false)
const saving = ref(false)
const expanded = ref(true)
const indexSummary = computed(() => settings.value.indexingTechnique === 'economy' ? '关键词检索' : '向量索引')

async function load() {
  loading.value = true
  failed.value = false
  try {
    if (props.dataset) {
      const { settings: saved } = await knowledgeApi.getSettings(props.userId, props.dataset.id)
      settings.value = saved
    } else {
      expanded.value = false
      settings.value = defaultKnowledgeSettings()
    }
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function save() {
  if (loading.value || failed.value || saving.value || !props.userId) return
  if (!props.dataset && !name.value.trim()) return
  if (settings.value.indexingTechnique === 'high_quality' && !settings.value.embeddingModelId) {
    expanded.value = true
    ElMessage.warning('请选择向量模型，或改用经济索引')
    return
  }
  saving.value = true
  try {
    if (props.dataset) {
      if (!canManage(props.dataset)) return
      await knowledgeApi.saveSettings(props.userId, props.dataset.id, settings.value)
      ElMessage.success('设置已保存，正在重建索引')
      emit('saved')
    } else {
      const created = await knowledgeApi.createStudentDataset(props.userId, {
        name: name.value.trim(), description: description.value.trim(), settings: settings.value
      })
      ElMessage.success('知识库已创建')
      emit('saved', created.datasetId)
    }
  } catch {
    // 请求层已提示具体原因，保留用户输入以便修改后重试。
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.pending { min-height: 180px; }
.configuration {
  display: flex; align-items: center; gap: 12px; width: 100%; text-align: left;
  font: 600 14px/1.5 var(--font-body); color: var(--student-text); background: var(--student-shell-bg);
  padding: 13px 15px; border-radius: 12px; border: 1px solid var(--student-border); cursor: pointer;
}
.configuration small { display: block; font-size: 13px; margin-top: 3px; font-weight: 400; color: var(--student-muted); }
.configuration .el-icon { font-size: 18px; color: var(--student-accent); }
.configuration .chevron { margin-left: auto; font-size: 14px; color: var(--student-muted); }
.configuration[aria-expanded="true"] { margin-bottom: 17px; }
.configuration[aria-expanded="true"] .chevron { transform: rotate(180deg); }
@media (hover: hover) {
  .configuration:hover { border-color: var(--student-accent); }
}
:deep(.el-form-item__label) { font-weight: 550; color: var(--student-text); }
:deep(.el-input__wrapper), :deep(.el-select__wrapper) { min-height: 38px; box-sizing: border-box; }
:deep(.el-input-number) { height: 38px; }
:deep(.el-textarea__inner) { padding: 9px 12px; }
:global(.library-settings-dialog .el-dialog__footer .el-button) { height: 38px; min-width: 78px; }
.rebuild-note { margin: 0 0 18px; line-height: 1.65; color: var(--student-muted); overflow-wrap: anywhere; }
:global(.library-settings-dialog .el-dialog__body) { max-height: 66dvh; overflow-y: auto; overscroll-behavior: contain; padding: 4px; }
</style>
