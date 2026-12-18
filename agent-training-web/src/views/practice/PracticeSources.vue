<template>
  <el-drawer title="工具数据源" v-model="open" size="min(760px,100vw)" destroy-on-close>
    <div class="oj oj-gap sources" v-loading="loading">
      <div class="oj-toggle" role="group" aria-label="数据来源">
        <button :class="{ active: live }" :aria-pressed="live" @click="switchSource(true)">公开服务</button>
        <button :class="{ active: !live }" :aria-pressed="!live" @click="switchSource(false)">
          教师维护的教学数据
        </button>
      </div>
      <p v-if="live" class="oj-note">
        试查直接访问数据源，不调用模型。正式评分会核对该次运行返回的内容，不会再次查询。
      </p>
      <p v-else class="oj-note">教学数据供自定义练习使用。修改后，下次查询和判题使用新值，历史成绩不变。</p>
      <div class="oj-between">
        <el-select v-model="tool" aria-label="选择工具数据源" style="max-width: 240px" @change="reset">
          <el-option
            v-for="(label, name) in live ? publicNames : names"
            :key="name"
            :label="label"
            :value="name"
          />
        </el-select>
        <button v-if="!live" class="oj-link" @click="load">刷新</button>
        <button v-if="!live" class="oj-button primary" @click="edit()">新增记录</button>
      </div>
      <p v-if="tool === 'travel.weather'" class="oj-note">
        明日预报来自
        <a href="https://open-meteo.com/" class="oj-link" target="_blank" rel="noopener">Open-Meteo</a>
        。此处维护城市推荐的场馆。坐标已配置杭州、苏州、南京、上海、北京和广州。
      </p>
      <div v-if="live" class="oj-stack">
        <a class="oj-link" target="_blank" rel="noopener noreferrer" :href="source.href">{{ source.title }} ↗</a>
        <p class="oj-note">{{ source.hint }}</p>
      </div>
      <div class="query">
        <el-input
          v-model="question"
          aria-label="试查内容"
          :placeholder="live ? '例如 ' + source.example : '输入一个问题试查'"
          @keyup.enter="lookup"
        />
        <el-button type="primary" :loading="testing" :disabled="!question.trim()" @click="lookup">试查</el-button>
      </div>
      <button v-if="live" class="oj-link example" @click="question = source.example">
        填入示例 · {{ source.example }}
      </button>
      <div v-if="answer" class="oj-output">{{ answer }}</div>
      <button v-if="coords && tool === 'geo.locate'" class="oj-button" @click="useCoordinates">
        用这组坐标查天气
      </button>
      <el-alert v-if="error" :title="error" type="warning" :closable="false" />
      <div v-for="row in rows.filter((r) => r.entry.tool === tool)" :key="row.entry.subject" class="row">
        <div class="oj-stack">
          <b>
            {{ row.entry.subject }}
            <small>{{ row.entry.enabled ? '' : '已停用' }}</small>
          </b>
          <span>{{ row.entry.content }}</span>
          <small>
            第 {{ row.entry.revision }} 版 · {{ new Date(row.updatedAt).toLocaleString() }} · 匹配
            {{ row.entry.aliases.split('|').join('、') }}
          </small>
        </div>
        <button class="oj-link" :disabled="!row.editable" @click="edit(row.entry)">
          {{ row.editable ? '编辑' : '其他教师维护' }}
        </button>
      </div>
      <el-dialog v-model="editing" title="维护教学数据" append-to-body width="min(480px,96vw)">
        <el-form v-if="draft" label-position="top">
          <el-form-item :label="tool === 'travel.weather' ? '城市' : tool === 'travel.hours' ? '场馆' : '名称'">
            <el-input v-model="draft.subject" maxlength="100" :disabled="!!draft.revision" />
          </el-form-item>
          <el-form-item v-if="useAliases" label="匹配词，用 | 分隔">
            <el-input v-model="draft.aliases" maxlength="500" />
          </el-form-item>
          <el-form-item
            :label="
              tool === 'travel.weather'
                ? '推荐场馆'
                : tool === 'travel.hours'
                  ? '开放时间（如 09:00）'
                  : '服务返回的原文'
            "
          >
            <el-input v-model="draft.content" type="textarea" :rows="3" maxlength="2000" />
          </el-form-item>
          <el-switch v-model="draft.enabled" active-text="允许学生查询" />
          <p>请只录入可供所有学生查看的内容。</p>
        </el-form>
        <template #footer>
          <el-button @click="editing = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存并生效</el-button>
        </template>
      </el-dialog>
    </div>
  </el-drawer>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
const open = defineModel<boolean>({ required: true })
interface Entry {
  tool: string
  subject: string
  aliases: string
  content: string
  enabled: boolean
  revision: number
}
type Row = { entry: Entry; editable: boolean; updatedAt: string }
const names = {
  'library.stock': '馆藏查询',
  'library.policy': '借阅规则',
  'campus.rules': '校园规章',
  'travel.weather': '城市天气与推荐',
  'travel.hours': '场馆开放时间'
}
const publicNames = {
  'paper.title': '论文题名查询',
  'sun.rise': '日出时间',
  'sun.set': '日落时间',
  'geo.locate': '地名定位',
  'geo.weather': '坐标天气'
}
const live = ref(true)
const coords = ref('')
const source = computed(() => {
  if (tool.value === 'paper.title')
    return {
      title: 'Crossref',
      href: 'https://www.crossref.org/documentation/retrieve-metadata/rest-api/',
      hint: '输入公开 DOI。查询只发送 DOI，不发送问题全文。服务明确返回 404 时才显示“未收录”。',
      example: '10.1038/nature14539'
    }
  const geo = tool.value === 'geo.locate',
    point = tool.value === 'geo.weather'
  return {
    title: geo ? 'Open-Meteo · GeoNames' : 'Open-Meteo',
    href: geo ? 'https://open-meteo.com/en/docs/geocoding-api' : 'https://open-meteo.com/en/docs',
    hint:
      (point ? '输入地名定位返回的纬度和经度。' : '支持杭州、苏州、南京、上海、北京、广州。') +
      (geo ? '按地名编号区分同音城市。' : '按北京时间取明日数据。'),
    example: point ? '31.30408,120.59538' : geo ? '苏州' : '杭州'
  }
})
const tool = ref('paper.title'),
  rows = ref<Row[]>([]),
  question = ref(''),
  answer = ref(''),
  error = ref('')
const editing = ref(false),
  draft = ref<Entry>(),
  loading = ref(false),
  testing = ref(false),
  saving = ref(false)
const useAliases = computed(() => ['library.policy', 'campus.rules'].includes(tool.value))
const api = '/knowledge/practice-data'
const config = { sensitive: true, silentError: true }
function switchSource(external: boolean) {
  if (external === live.value) return
  live.value = external
  tool.value = external ? 'paper.title' : 'library.stock'
  reset()
  if (!external) void load()
}
function useCoordinates() {
  const value = coords.value
  tool.value = 'geo.weather'
  reset()
  question.value = value
  void lookup()
}
let generation = 0
const reset = () => {
  generation++
  coords.value = ''
  question.value = ''
  answer.value = ''
  error.value = ''
}
async function load() {
  loading.value = true
  error.value = ''
  try {
    rows.value = await request.get<unknown, Row[]>(api, config)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '无法读取教学数据'
  } finally {
    loading.value = false
  }
}
watch(open, (visible) => {
  if (visible) {
    reset()
    if (!live.value) void load()
  }
})
async function lookup() {
  const name = tool.value,
    text = question.value.trim()
  if (!text || testing.value) return
  const requestId = ++generation
  coords.value = ''
  testing.value = true
  answer.value = error.value = ''
  try {
    const result = await request.post<
      unknown,
      { text: string; provider: string; observedAt: string; targetDate?: string }
    >(api + '/lookup', { tool: name, text }, config)
    if (requestId !== generation || name !== tool.value) return
    if (name === 'geo.locate') coords.value = result.text
    answer.value =
      result.text +
      '\n' +
      result.provider +
      ' · ' +
      (result.targetDate ? '日期 ' + result.targetDate + ' · ' : '') +
      new Date(result.observedAt).toLocaleString()
  } catch (e) {
    if (requestId === generation) error.value = e instanceof Error ? e.message : '本次查询无结果'
  } finally {
    testing.value = false
  }
}
function edit(entry?: Entry) {
  draft.value = entry
    ? { ...entry }
    : { tool: tool.value, subject: '', content: '', aliases: '', enabled: true, revision: 0 }
  editing.value = true
}
async function save() {
  if (!draft.value || saving.value) return
  saving.value = true
  const row = { ...draft.value }
  row.subject = row.subject.trim()
  if (!useAliases.value) row.aliases = row.subject
  try {
    await request.put(api, row, config)
    editing.value = false
    answer.value = ''
    await load()
    ElMessage.success('已更新教学数据')
  } catch (e) {
    ElMessage.warning(e instanceof Error ? e.message : '更新失败')
  } finally {
    saving.value = false
  }
}
</script>
<style scoped>
.example {
  align-self: flex-start;
  text-align: left;
  width: fit-content;
}
.sources {
  padding: 0;
  overflow-wrap: anywhere;
}
.query,
.row {
  display: flex;
  align-items: center;
  gap: 12px;
  justify-content: space-between;
}
.row {
  padding: 14px 0;
  border-top: 1px solid var(--portal-line);
  overflow-wrap: anywhere;
}
.row button {
  flex-shrink: 0;
}
</style>
