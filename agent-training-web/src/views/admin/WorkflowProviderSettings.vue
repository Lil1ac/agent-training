<template>
  <section class="model-panel" aria-labelledby="model-providers-heading">
    <header class="model-panel__header">
      <div class="model-panel__heading">
        <h2 id="model-providers-heading">模型供应商和凭据</h2>
        <p>凭据加密保存到平台，同步完成后，新请求会使用更新后的配置。</p>
      </div>
      <el-button :icon="Refresh" :loading="discovering" :disabled="saving" @click="discover">更新供应商与模型目录</el-button>
    </header>

    <div v-loading="loading && !providers.length" class="model-panel__body provider-list">
      <el-alert
        v-if="!encryptionReady && !loading"
        title="平台尚未配置凭据加密密钥，请联系管理员完成服务配置。"
        type="warning"
        show-icon
        :closable="false"
      />
      <el-alert v-if="error" title="暂时无法读取平台模型配置" type="warning" show-icon :closable="false" />
      <el-empty
        v-if="!loading && !error && !providers.length"
        :image-size="72"
        description="点击“更新供应商与模型目录”，获取已安装供应商的配置表单。"
      />

      <article v-for="provider in providers" :key="provider.configuration.id" class="provider">
        <header class="provider__header">
          <div class="provider__identity">
            <span class="provider__icon" aria-hidden="true"><el-icon><Connection /></el-icon></span>
            <div class="provider__details">
              <h3>{{ providerLabel(provider) }}</h3>
              <div v-if="providerLabel(provider) !== provider.configuration.provider" class="provider-note">
                {{ provider.configuration.provider }}
              </div>
            </div>
          </div>
          <div class="provider-actions">
            <el-tag size="small" :type="statusTypes[provider.configuration.syncStatus]">{{ statusLabels[provider.configuration.syncStatus] }}</el-tag>
            <el-button v-if="provider.configuration.revision" link :disabled="saving" @click="synchronize(provider)">重新同步</el-button>
            <el-button type="primary" plain :icon="Plus" :disabled="saving || !encryptionReady" @click="open(provider)">添加配置</el-button>
          </div>
        </header>

        <div v-if="provider.configuration.syncError || provider.configuration.definition.legacyCredentialCount" class="provider__notices">
          <el-alert
            v-if="provider.configuration.syncError"
            title="运行端同步失败"
            :description="provider.configuration.syncError"
            type="error"
            show-icon
            :closable="false"
          />
          <p v-if="provider.configuration.definition.legacyCredentialCount" class="provider-note">
            Dify 中有 {{ provider.configuration.definition.legacyCredentialCount }} 条历史凭据尚未由平台管理，重新录入后可由平台接管。历史凭据会保留。
          </p>
        </div>

        <ul v-if="provider.credentials.length" class="credential-list" :aria-label="providerLabel(provider) + '凭据'">
          <li v-for="entry in provider.credentials" :key="entry.id" class="credential">
            <div class="provider__details">
              <div class="credential__name">{{ entry.name }}</div>
              <div class="provider-note">{{ entry.modelName ? `${typeLabel(entry.modelType)} · ${entry.modelName}` : '供应商通用凭据' }}</div>
            </div>
            <div class="provider-actions">
              <el-tag v-if="entry.active" size="small" :type="provider.configuration.syncStatus === 'SYNCED' ? 'success' : 'info'">
                {{ provider.configuration.syncStatus === 'SYNCED' ? '当前使用' : '平台选用 · 待同步' }}
              </el-tag>
              <el-button v-else link :disabled="saving" @click="activate(provider, entry)">设为当前</el-button>
              <el-button link type="primary" :disabled="saving" @click="open(provider, entry)">编辑</el-button>
              <el-button link type="danger" :disabled="saving" @click="remove(provider, entry)">删除</el-button>
            </div>
          </li>
        </ul>
        <p v-else class="provider-note provider__empty">平台尚未保存此供应商的凭据。</p>
      </article>
    </div>

    <el-dialog v-model="visible" :title="editing ? '编辑模型配置' : '添加模型配置'" width="min(560px, 92vw)"
      :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving" @closed="clear">
      <p v-if="active" class="credential-form__provider provider-note">{{ providerLabel(active) }}</p>
      <el-form class="credential-form" label-position="top" @submit.prevent="save">
        <el-form-item label="配置名称" required><el-input v-model="name" maxlength="30" :disabled="saving" autocomplete="off" /></el-form-item>
        <el-form-item v-if="!editing" label="配置范围">
          <el-radio-group v-model="scope" :disabled="saving" @change="resetFields">
            <el-radio-button value="provider" :disabled="!providerFields.length">供应商通用凭据</el-radio-button>
            <el-radio-button value="model" :disabled="!modelFields.length">自定义模型</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div v-if="scope === 'model'" class="credential-form__model">
          <el-form-item label="模型类型" required>
            <el-select v-model="modelType" :disabled="saving || !!editing" @change="resetFields">
              <el-option v-for="type in supportedTypes" :key="type" :value="type" :label="typeLabel(type)" />
            </el-select>
          </el-form-item>
          <el-form-item label="模型名称" required>
            <el-input v-model="modelName" maxlength="255" :disabled="saving || !!editing" placeholder="填写供应商实际支持的模型名称" />
          </el-form-item>
        </div>
        <el-checkbox v-if="editing" v-model="replaceCredentials" :disabled="saving || !encryptionReady">重新录入凭据（不勾选则保留原凭据）</el-checkbox>
        <template v-if="!editing || replaceCredentials">
          <el-form-item v-for="field in visibleFields" :key="field.variable" :label="label(field.label, field.variable)" :required="field.required">
            <el-select v-if="field.type === 'select' || field.type === 'radio'" v-model="values[field.variable]" :disabled="saving">
              <el-option v-for="option in (field.options ?? []).filter(option => matches(option.show_on))" :key="option.value" :label="label(option.label, option.value)" :value="option.value" />
            </el-select>
            <el-switch v-else-if="field.type === 'switch'" v-model="values[field.variable]" active-value="true" inactive-value="false" :disabled="saving" />
            <el-input v-else v-model="values[field.variable]" :type="field.type === 'secret-input' ? 'password' : 'text'"
              :maxlength="field.max_length || undefined" autocomplete="off" :disabled="saving" />
          </el-form-item>
        </template>
        <p class="provider-note">凭据不会回显。平台先加密保存，再由运行端校验并同步；结果会显示在供应商卡片中。</p>
        <div class="credential-form__actions">
          <el-button :disabled="saving" @click="visible = false">取消</el-button>
          <el-button type="primary" native-type="submit" :loading="saving">保存到平台</el-button>
        </div>
      </el-form>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Plus, Refresh } from '@element-plus/icons-vue'
import { modelProviderApi, type WorkflowProvider, type PlatformCredential, type CredentialInput } from '@/api/modelProviderApi'

const emit = defineEmits<{ changed: [] }>()
const providers = ref<WorkflowProvider[]>([])
const encryptionReady = ref(true)
const loading = ref(false)
const discovering = ref(false)
const error = ref(false)
const saving = ref(false)
const visible = ref(false)
const active = ref<WorkflowProvider>()
const editing = ref<PlatformCredential>()
const name = ref('')
const scope = ref('provider')
const modelType = ref('llm')
const modelName = ref('')
const replaceCredentials = ref(false)
const values = ref<Record<string, string>>({})
const providerFields = computed(() => active.value?.configuration.definition.provider_credential_schema?.credential_form_schemas ?? [])
const modelFields = computed(() => active.value?.configuration.definition.model_credential_schema?.credential_form_schemas ?? [])
const fields = computed(() => scope.value === 'model' ? modelFields.value : providerFields.value)
const supportedTypes = computed(() => (active.value?.configuration.definition.supported_model_types ?? []).filter(t => t in typeLabels))
const visibleFields = computed(() => fields.value.filter(field => matches(field.show_on)))
const typeLabels: Record<string, string> = { llm: '对话模型', rerank: '重排模型', 'text-embedding': '向量模型', tts: '语音合成', speech2text: '语音识别' }
const statusLabels = { UNMANAGED: '待录入', PENDING: '待同步', SYNCED: '已同步', FAILED: '同步失败' }
const statusTypes = { UNMANAGED: 'info', PENDING: 'warning', SYNCED: 'success', FAILED: 'danger' } as const
const typeLabel = (type: string) => typeLabels[type] || type
const label = (value: { zh_Hans?: string; en_US?: string } | undefined, fallback: string) => value?.zh_Hans || value?.en_US || fallback
const providerLabel = (p: WorkflowProvider) => label(p.configuration.definition.label, p.configuration.provider)
let timer: ReturnType<typeof setInterval> | undefined
let syncSignature = ''

function matches(conditions?: { variable: string; value: string }[]) {
  const context = { ...values.value, __model_type: modelType.value, __model_name: modelName.value }
  return !conditions?.length || conditions.every(condition => context[condition.variable as keyof typeof context] === condition.value)
}

async function load() {
  if (loading.value) return
  loading.value = true
  error.value = false
  try {
    const result = await modelProviderApi.list()
    providers.value = result.providers
    encryptionReady.value = result.encryptionReady
    const signature = JSON.stringify(result.providers.map(p => [p.configuration.id, p.configuration.syncedRevision]))
    if (syncSignature && signature !== syncSignature) emit('changed')
    syncSignature = signature
  } catch { error.value = true }
  finally { loading.value = false }
}

async function discover() {
  discovering.value = true
  try {
    await modelProviderApi.discover()
    await load()
    emit('changed')
    ElMessage.success('供应商与模型目录已保存到平台')
  } catch { /* 请求层显示固定错误。 */ }
  finally { discovering.value = false }
}

function resetFields() {
  values.value = {}
  for (const field of fields.value) {
    if (field.type !== 'secret-input' && field.default != null) values.value[field.variable] = field.default
    if (field.type === 'switch' && !(field.variable in values.value)) values.value[field.variable] = 'false'
  }
}
function clear() { values.value = {}; name.value = ''; active.value = undefined; editing.value = undefined }
function open(provider: WorkflowProvider, entry?: PlatformCredential) {
  clear()
  active.value = provider
  editing.value = entry
  name.value = entry?.name ?? ''
  scope.value = entry ? (entry.modelName ? 'model' : 'provider') : (providerFields.value.length ? 'provider' : 'model')
  modelType.value = entry?.modelType || supportedTypes.value[0] || 'llm'
  modelName.value = entry?.modelName ?? ''
  replaceCredentials.value = false
  resetFields()
  visible.value = true
}

async function save() {
  if (!active.value || saving.value) return
  const replace = !editing.value || replaceCredentials.value
  if (!name.value.trim() || (scope.value === 'model' && !modelName.value.trim()) ||
      (replace && visibleFields.value.some(field => field.required && !values.value[field.variable]?.trim()))) {
    ElMessage.warning('请填写所有必填项'); return
  }
  const input: CredentialInput = { name: name.value.trim(), modelType: scope.value === 'model' ? modelType.value : '', modelName: scope.value === 'model' ? modelName.value.trim() : '' }
  if (replace) input.credentials = Object.fromEntries(visibleFields.value.filter(f => values.value[f.variable]?.trim()).map(f => [f.variable, values.value[f.variable] ?? '']))
  saving.value = true
  try {
    await modelProviderApi.save(active.value.configuration.id, input, editing.value?.id)
    visible.value = false
    clear()
    await load()
    ElMessage.success('已保存到平台，等待运行副本同步')
  } catch { /* 不记录含凭据的请求或异常。 */ }
  finally { saving.value = false }
}

async function activate(provider: WorkflowProvider, entry: PlatformCredential) {
  await mutate(() => modelProviderApi.activate(provider.configuration.id, entry.id))
}
async function synchronize(provider: WorkflowProvider) {
  await mutate(() => modelProviderApi.synchronize(provider.configuration.id))
}
async function remove(provider: WorkflowProvider, entry: PlatformCredential) {
  try { await ElMessageBox.confirm(`删除“${entry.name}”后，将同步移除对应的 Dify 运行副本。`, '删除模型凭据', { type: 'warning' }) }
  catch { return }
  await mutate(() => modelProviderApi.remove(provider.configuration.id, entry.id))
}
async function mutate(action: () => Promise<unknown>) {
  if (saving.value) return
  saving.value = true
  try { await action(); await load(); ElMessage.success('平台配置已更新，等待同步') }
  catch { /* 请求层展示结果。 */ }
  finally { saving.value = false }
}

onMounted(() => {
  void load()
  // 只在有待同步配置时刷新状态，离开页面即停止。
  timer = setInterval(() => {
    if (!saving.value && !visible.value && providers.value.some(p => ['PENDING', 'FAILED'].includes(p.configuration.syncStatus))) void load()
  }, 5000)
})
onUnmounted(() => { if (timer) clearInterval(timer); clear() })
</script>

<style scoped src="./model-settings-panel.css"></style>

<style scoped>
.provider-list,
.provider__notices {
  display: grid;
  gap: 12px;
}

.provider-list {
  min-height: 96px;
}

.provider {
  min-width: 0;
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.provider__header,
.credential {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 16px;
  padding: 12px 16px;
}

.provider__header {
  border-radius: 8px 8px 0 0;
  background: var(--panel-bg);
}

.provider__identity,
.provider-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.provider-actions {
  flex-wrap: wrap;
}

.provider-actions .el-button + .el-button {
  margin-left: 0;
}

.provider__icon {
  display: grid;
  flex: 0 0 36px;
  height: 36px;
  place-items: center;
  border-radius: 8px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 18px;
}

.provider__details,
.provider__notices {
  min-width: 0;
  overflow-wrap: anywhere;
}

.provider__details h3,
.credential__name {
  margin: 0;
  color: var(--text-color);
  font-size: 14px;
  font-weight: 600;
}

.provider-note {
  margin: 2px 0 0;
  color: var(--text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.provider__notices {
  padding: 12px 16px 0;
}

.credential-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.credential,
.provider__empty {
  border-top: 1px solid var(--card-border);
}

.provider__empty {
  margin: 0;
  padding: 12px 16px;
}

.provider__notices + .credential-list,
.provider__notices + .provider__empty {
  margin-top: 12px;
}

.credential-form__provider {
  margin: 0 0 16px;
}

.credential-form__model {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 180px), 1fr));
  gap: 0 12px;
}

.credential-form .el-select {
  width: 100%;
}

.credential-form > .el-checkbox {
  margin-bottom: 12px;
}

.credential-form__actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
