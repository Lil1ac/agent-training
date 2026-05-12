<template>
  <el-drawer
    v-model="drawerVisible"
    title="变量管理"
    size="420"
    direction="rtl"
    class="conversation-variables-drawer"
    :close-on-click-modal="true"
    destroy-on-close
    @close="emit('close')"
  >
    <template #header>
      <div class="drawer-header">
        <h3 class="drawer-title">变量管理</h3>
        <p class="drawer-subtitle">系统变量自动带入对话；全局变量可自定义，供变量赋值节点使用</p>
      </div>
    </template>
    <div class="drawer-body">
      <section class="sys-vars-section">
        <h4 class="section-title">系统变量</h4>
        <p class="section-desc">对话时自动传入，无需配置，在 Prompt 等节点中直接引用即可。</p>
        <div class="sys-vars-list">
          <div v-for="sv in CHAT_SYSTEM_VARIABLES" :key="sv.id" class="sys-var-card">
            <div class="sys-var-card__row">
              <span class="sys-var-card__name">{{ sv.name }}</span>
              <span class="sys-var-card__type">{{ sv.type }}</span>
            </div>
            <div class="sys-var-card__ref">
              <code class="sys-var-card__code">{{ sv.ref }}</code>
              <el-button type="primary" link size="small" class="sys-var-card__copy" @click="copyRef(sv.ref)">复制</el-button>
            </div>
            <p class="sys-var-card__desc">{{ sv.description }}</p>
          </div>
        </div>
      </section>

      <section class="global-vars-section">
        <div class="section-title-row">
          <h4 class="section-title">全局变量</h4>
          <el-button type="primary" size="small" @click="emit('add')">
            <el-icon><Plus /></el-icon>
            添加变量
          </el-button>
        </div>
        <p class="section-desc">变量赋值节点只能引用这里的变量。</p>
        <div v-if="!modelValue?.length" class="empty-state">
          <el-icon class="empty-state__icon" :size="28"><FolderOpened /></el-icon>
          <p class="empty-state__text">暂无全局变量</p>
          <p class="empty-state__hint">添加后可在变量赋值节点中引用</p>
          <el-button type="primary" size="small" @click="emit('add')">
            <el-icon><Plus /></el-icon>
            添加变量
          </el-button>
        </div>
        <div v-else class="variables-list">
          <div
            v-for="(cv, idx) in modelValue"
            :key="cv.id ?? cv.name + idx"
            class="variable-card"
          >
            <div class="variable-card__row variable-card__row--main">
              <el-input
                v-model="cv.name"
                placeholder="变量名"
                size="small"
                class="variable-card__name"
                @update:model-value="notifyChange"
              />
              <el-select
                v-model="cv.value_type"
                placeholder="类型"
                size="small"
                class="variable-card__type"
                @update:model-value="notifyChange"
              >
                <el-option label="string" value="string" />
                <el-option label="number" value="number" />
                <el-option label="boolean" value="boolean" />
                <el-option label="object" value="object" />
                <el-option label="array" value="array" />
              </el-select>
              <el-button type="default" link size="small" class="variable-card__remove" @click="emit('remove', idx)">
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <div class="variable-card__row">
              <el-input
                v-model="cv.value"
                placeholder="默认值"
                size="small"
                class="variable-card__value"
                @update:model-value="notifyChange"
              />
            </div>
            <div class="variable-card__row">
              <el-input
                v-model="cv.description"
                placeholder="描述（可选）"
                size="small"
                type="textarea"
                :autosize="{ minRows: 1, maxRows: 2 }"
                class="variable-card__desc"
                @update:model-value="notifyChange"
              />
            </div>
          </div>
        </div>
      </section>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete, FolderOpened } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { CHAT_SYSTEM_VARIABLES } from '@/utils/workflowChatUtils'

export interface ConversationVariableItem {
  id?: string
  name: string
  value_type?: string
  value?: string
  description?: string
}

const props = withDefaults(
  defineProps<{
    modelValue: ConversationVariableItem[]
    visible?: boolean
  }>(),
  { visible: false }
)

const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'add'): void
  (e: 'remove', index: number): void
  (e: 'close'): void
  (e: 'change'): void
}>()

const drawerVisible = computed({
  get: () => props.visible,
  set: (v) => emit('update:visible', v)
})

function notifyChange() {
  emit('change')
}

async function copyRef(ref: string) {
  try {
    await navigator.clipboard.writeText(ref)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('复制失败')
  }
}
</script>

<style scoped>
.conversation-variables-drawer {
  --cv-bg: var(--el-bg-color-page);
  --cv-surface: var(--el-bg-color);
  --cv-border: var(--el-border-color);
  --cv-text: var(--el-text-color-primary);
  --cv-muted: var(--el-text-color-regular);
  --cv-space: 16px;
}

.conversation-variables-drawer :deep(.el-drawer__header) {
  margin-bottom: 0;
  padding: var(--cv-space) 20px;
  border-bottom: 1px solid var(--cv-border);
}

.conversation-variables-drawer :deep(.el-drawer__body) {
  background: var(--cv-bg);
  padding: var(--cv-space);
}

.drawer-title {
  margin: 0 0 4px 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--cv-text);
}

.drawer-subtitle {
  margin: 0;
  font-size: 12px;
  color: var(--cv-muted);
  line-height: 1.4;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.section-title {
  margin: 0 0 4px 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--cv-text);
}

.section-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.section-title-row .section-title {
  margin: 0;
}

.section-desc {
  margin: 0 0 10px 0;
  font-size: 12px;
  color: var(--cv-muted);
  line-height: 1.4;
}

.sys-vars-section {
  flex-shrink: 0;
}

.sys-vars-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sys-var-card {
  background: var(--cv-surface);
  border: 1px solid var(--cv-border);
  border-radius: 8px;
  padding: 12px 14px;
}

.sys-var-card__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.sys-var-card__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--cv-text);
}

.sys-var-card__type {
  font-size: 11px;
  color: var(--cv-muted);
}

.sys-var-card__ref {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.sys-var-card__code {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  padding: 4px 8px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--cv-border);
  border-radius: 4px;
  font-family: ui-monospace, monospace;
}

.sys-var-card__copy {
  flex-shrink: 0;
}

.sys-var-card__desc {
  margin: 0;
  font-size: 12px;
  color: var(--cv-muted);
  line-height: 1.45;
}

.global-vars-section {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.global-vars-section .section-desc {
  margin-bottom: 10px;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  text-align: center;
  background: var(--cv-surface);
  border-radius: 8px;
  border: 1px dashed var(--cv-border);
}

.empty-state__icon {
  color: var(--cv-muted);
  margin-bottom: 10px;
}

.empty-state__text {
  margin: 0 0 4px 0;
  font-size: 14px;
  font-weight: 500;
  color: var(--cv-text);
}

.empty-state__hint {
  margin: 0 0 12px 0;
  font-size: 12px;
  color: var(--cv-muted);
}

.variables-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.variable-card {
  background: var(--cv-surface);
  border: 1px solid var(--cv-border);
  border-radius: 8px;
  padding: 12px;
}

.variable-card__row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.variable-card__row:last-child {
  margin-bottom: 0;
}

.variable-card__row--main {
  margin-bottom: 10px;
}

.variable-card__name {
  flex: 1;
  min-width: 0;
}

.variable-card__type {
  width: 100px;
  flex-shrink: 0;
}

.variable-card__remove {
  flex-shrink: 0;
}

.variable-card__value,
.variable-card__desc {
  flex: 1;
  min-width: 0;
}
</style>
