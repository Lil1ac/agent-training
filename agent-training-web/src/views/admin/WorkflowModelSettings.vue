<template>
  <div class="model-settings">
    <el-alert v-if="catalogError" type="warning" :closable="false">
      暂时无法读取模型配置
      <el-button link type="primary" @click="loadModels">重试</el-button>
    </el-alert>
    <section v-else class="model-panel" aria-labelledby="native-models-heading">
      <header class="model-panel__header">
        <div class="model-panel__heading">
          <h2 id="native-models-heading">默认模型</h2>
          <p>模型和凭据在部署环境中配置，可用性以实际调用结果为准。</p>
        </div>
        <el-button :icon="Refresh" :loading="refreshing" @click="loadModels">刷新目录</el-button>
      </header>
      <div v-loading="refreshing" class="model-panel__body model-defaults-grid">
        <div v-for="item in directModels" :key="item.title" class="model-default">
          <span class="model-default__label">
            <el-icon aria-hidden="true"><component :is="item.icon" /></el-icon>
            {{ item.title }}
          </span>
          <strong class="direct-model" :class="{ 'is-empty': !item.model }">{{ item.model || '未配置' }}</strong>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, shallowRef } from 'vue'
import { ChatDotRound, Connection, Refresh, Sort } from '@element-plus/icons-vue'
import { modelCatalogApi } from '@/api/modelCatalogApi'
const refreshing = ref(false)

const catalogError = ref(false)
const directModels = shallowRef<{ title: string; model?: string; icon: typeof ChatDotRound }[]>([])

async function loadModels() {
  catalogError.value = false
  refreshing.value = true
  try {
    const [chat, embedding, rerank] = await Promise.all([
      modelCatalogApi.get('llm'), modelCatalogApi.get('text-embedding'), modelCatalogApi.get('rerank')
    ])
    directModels.value = [
      { title: '对话模型', model: chat.defaultModel?.model, icon: ChatDotRound },
      { title: '向量模型', model: embedding.defaultModel?.model, icon: Connection },
      { title: '重排模型', model: rerank.defaultModel?.model, icon: Sort }
    ]
  } catch {
    catalogError.value = true
  } finally {
    refreshing.value = false
  }
}
onMounted(loadModels)
</script>

<style scoped src="./model-settings-panel.css"></style>

<style scoped>
.model-settings {
  min-width: 0;
}

.model-defaults-grid {
  display: grid;
}
.model-default {
  display: grid;
  grid-template-columns: minmax(110px, 24%) minmax(0, 1fr);
  align-items: baseline;
  gap: 12px;
  padding: 18px 0;
  border-top: 1px solid var(--student-border);
}
.direct-model {
  font: 500 15px/1.5 var(--font-mono);
  color: var(--student-text);
  overflow-wrap: anywhere;
}
@media (max-width: 540px) {
  .model-default { grid-template-columns: minmax(0, 1fr); gap: 6px; }
  .direct-model { margin-left: 24px; }
}
.direct-model.is-empty { color: var(--student-muted); font-weight: 400; }

.model-default__label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--student-muted);
  font-size: 14px;
}

.model-default__label .el-icon {
  color: var(--student-accent);
  font-size: 16px;
}

</style>
