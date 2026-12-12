<template>
  <div class="model-settings">
    <el-tabs v-model="activeTab" class="settings-tabs">
      <el-tab-pane label="供应商与凭据" name="providers">
        <WorkflowProviderSettings @changed="refresh" />
      </el-tab-pane>
      <el-tab-pane label="默认模型" name="defaults">
        <section class="model-panel" aria-labelledby="default-models-heading">
          <header class="model-panel__header">
            <div class="model-panel__heading">
              <h2 id="default-models-heading">实训默认模型</h2>
              <p>新建节点时，系统将使用对应类型的默认模型。</p>
            </div>
            <el-button :icon="Refresh" :loading="refreshing" @click="refresh">刷新平台目录</el-button>
          </header>
          <div class="model-panel__body model-defaults-grid">
            <el-form
              v-for="item in modelTypes"
              :key="item.type"
              class="model-default"
              label-position="top"
              @submit.prevent="save(item.type)"
            >
              <el-form-item class="model-default__field">
                <template #label>
                  <span class="model-default__label">
                    <el-icon aria-hidden="true"><component :is="item.icon" /></el-icon>
                    {{ item.title }}
                  </span>
                </template>
                <WorkflowModelSelect
                  :type="item.type"
                  :selection="chosen[item.type] ?? catalogs[item.type].catalog?.configuredDefault"
                  :disabled="saving[item.type]"
                  @select="chosen[item.type] = $event"
                />
              </el-form-item>
              <div class="model-default__actions">
                <el-button
                  type="primary"
                  native-type="submit"
                  :loading="saving[item.type]"
                  :disabled="!chosen[item.type] || catalogs[item.type].loading || catalogs[item.type].error"
                >
                  保存默认模型
                </el-button>
              </div>
            </el-form>
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ChatDotRound, Refresh, Sort } from '@element-plus/icons-vue'
import WorkflowModelSelect from '@/components/workflow/nodes/shared/WorkflowModelSelect.vue'
import WorkflowProviderSettings from './WorkflowProviderSettings.vue'
import type { ModelSelection, WorkflowModelType } from '@/api/modelCatalogApi'
import { loadModelCatalog, saveDefaultModel, useModelCatalog } from '@/composables/useModelCatalog'

const activeTab = ref('providers')
const modelTypes = [
  { type: 'llm', title: '对话模型', icon: ChatDotRound },
  { type: 'rerank', title: '知识检索重排模型', icon: Sort }
] as const

const catalogs = { llm: useModelCatalog('llm'), rerank: useModelCatalog('rerank') }
const chosen = reactive<Partial<Record<WorkflowModelType, ModelSelection>>>({})
const saving = reactive({ llm: false, rerank: false })
const refreshing = ref(false)

async function refresh() {
  refreshing.value = true
  try {
    await Promise.all(modelTypes.map(({ type }) => loadModelCatalog(type, true)))
  } finally {
    refreshing.value = false
  }
}

async function save(type: WorkflowModelType) {
  const selection = chosen[type]
  if (!selection || saving[type]) return
  saving[type] = true
  try {
    await saveDefaultModel(type, selection)
    if (!catalogs[type].error) delete chosen[type]
    ElMessage.success('已保存实训默认模型')
  } catch {
    // 请求层会显示服务端的校验信息。
  } finally {
    saving[type] = false
  }
}
</script>

<style scoped src="./model-settings-panel.css"></style>

<style scoped>
.model-settings {
  min-width: 0;
}
.settings-tabs { --el-color-primary: var(--student-accent); }
.settings-tabs :deep(.el-tabs__item) { font-weight: 600; }
.settings-tabs :deep(.el-tabs__header) { margin: 0 0 14px; }
.settings-tabs :deep(.el-tabs__nav-wrap::after) { height: 1px; background: var(--student-border); }

.model-defaults-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 260px), 1fr));
  gap: 12px;
}

.model-default {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-width: 0;
  padding: 14px;
  border-radius: 9px;
  background: var(--student-shell-bg);
}

.model-default__field {
  margin-bottom: 14px;
}

.model-default__label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--text-color);
  font-weight: 600;
}

.model-default__label .el-icon {
  color: var(--student-accent);
  font-size: 16px;
}

.model-default__actions {
  display: flex;
  justify-content: flex-end;
}
</style>
