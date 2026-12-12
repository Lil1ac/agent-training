<template>
  <div class="http-request-node-config">
    <div class="request-target">
      <div class="request-field">
        <h4>请求方法</h4>
        <el-select
          v-model="localMethod"
          :disabled="!canEdit('data.method')"
          placeholder="HTTP 方法"
          style="width: 100%"
          @change="emitAll"
        >
          <el-option label="GET" value="get" />
          <el-option label="POST" value="post" />
          <el-option label="PUT" value="put" />
          <el-option label="PATCH" value="patch" />
          <el-option label="DELETE" value="delete" />
          <el-option label="HEAD" value="head" />
          <el-option label="OPTIONS" value="options" />
        </el-select>
      </div>
      <div class="request-field">
        <h4>请求 URL</h4>
        <el-input
          v-model="localUrl"
          :disabled="!canEdit('data.url')"
          placeholder="https://api.example.com/..."
          @change="emitAll"
        />
      </div>
    </div>
    <div class="section">
      <h4>请求头 (Headers)</h4>
      <el-input
        v-model="localHeaders"
        type="textarea"
        :rows="3"
        :disabled="!canEdit('data.headers')"
        placeholder="每行一个 Header，如：&#10;Content-Type: application/json&#10;Authorization: Bearer xxx"
        @change="emitAll"
      />
    </div>
    <div class="section">
      <h4>查询参数 (Params)</h4>
      <el-input
        v-model="localParams"
        type="textarea"
        :rows="2"
        :disabled="!canEdit('data.params')"
        placeholder="每行一个参数，如：&#10;key1=value1&#10;key2=value2"
        @change="emitAll"
      />
    </div>
    <div class="section">
      <h4>请求体类型</h4>
      <el-select
        v-model="localBodyType"
        :disabled="!canEdit('data.body')"
        placeholder="Body 类型"
        style="width: 100%"
        @change="emitBody"
      >
        <el-option label="无" value="none" />
        <el-option label="JSON" value="json" />
        <el-option label="原始文本" value="raw-text" />
        <el-option label="表单 (form-data)" value="form-data" />
        <el-option label="x-www-form-urlencoded" value="x-www-form-urlencoded" />
      </el-select>
    </div>
    <div v-if="localBodyType === 'json' || localBodyType === 'raw-text'" class="section">
      <h4>请求体内容</h4>
      <el-input
        v-model="localBodyRaw"
        type="textarea"
        :rows="4"
        :disabled="!canEdit('data.body')"
        :placeholder="localBodyType === 'json' ? jsonPlaceholder : '原始文本内容'"
        @change="emitBody"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
}>()

const jsonPlaceholder = '{"key": "value"}'

const localMethod = ref<string>('get')
const localUrl = ref<string>('')
const localHeaders = ref<string>('')
const localParams = ref<string>('')
const localBodyType = ref<string>('none')
const localBodyRaw = ref<string>('')

const formData = computed(() => props.formData ?? {})

watch(
  formData,
  (fd) => {
    localMethod.value = (fd.method || 'get').toLowerCase()
    localUrl.value = String(fd.url ?? '')
    localHeaders.value = String(fd.headers ?? '')
    localParams.value = String(fd.params ?? '')
    const body = fd.body
    if (body && typeof body === 'object') {
      localBodyType.value = body.type || 'none'
      if (body.type === 'json' || body.type === 'raw-text') {
        const raw = Array.isArray(body.data) && body.data[0] ? body.data[0].value : body.raw ?? ''
        localBodyRaw.value = typeof raw === 'string' ? raw : JSON.stringify(raw)
      } else {
        localBodyRaw.value = ''
      }
    } else {
      localBodyType.value = 'none'
      localBodyRaw.value = ''
    }
  },
  { immediate: true, deep: true }
)

const canEdit = (path: string) => props.canEdit(path)

function emitAll() {
  props.updateField('data.method', localMethod.value)
  props.updateField('data.url', localUrl.value)
  props.updateField('data.headers', localHeaders.value)
  props.updateField('data.params', localParams.value)
}

function emitBody() {
  const type = localBodyType.value || 'none'
  let body: { type: string; data: any[] } = { type, data: [] }
  if (type === 'json' || type === 'raw-text') {
    const raw = localBodyRaw.value.trim()
    if (raw) {
      body.data = [{ key: '', type: type === 'json' ? 'text' : 'text', value: raw, file: [] }]
    }
  }
  props.updateField('data.body', body)
}
</script>

<style scoped>
.http-request-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-xs);
}
.request-target { display: grid; grid-template-columns: 98px minmax(0, 1fr); gap: 10px; padding: 10px 0; }
.request-field { min-width: 0; }
.request-field,
.section {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}
.request-field h4,
.section h4 {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
</style>
