<template>
  <el-button :disabled="disabled" size="small" link type="primary" @click.stop.prevent="open">导入文件</el-button>
  <el-dialog
    v-model="visible"
    append-to-body
    destroy-on-close
    title="从文件提取正文"
    width="min(560px, 94vw)"
    :close-on-click-modal="false"
    @closed="close"
  >
    <p class="explain">在平台内提取文字，不加入知识库。确认后会替换当前输入，后续运行可能把正文交给模型。</p>
    <input
      type="file"
      aria-label="选择待识别文件"
      :accept="formats.map((f) => '.' + f).join(',')"
      :disabled="busy || !formats.length"
      @change="read"
    />
    <p class="explain" aria-live="polite">
      {{
        status || (formats.length ? formats.join(' · ').toUpperCase() + '，每份不超过 10 MB' : '正在获取可用格式…')
      }}
    </p>
    <template v-if="loaded">
      <div v-if="cleaned !== text || text !== original" class="clean">
        <el-button link type="primary" :disabled="cleaned === text" @click="text = cleaned">
          清理中文间空格
        </el-button>
        <el-button link :disabled="text === original" @click="text = original">恢复识别原文</el-button>
      </div>
      <el-input type="textarea" aria-label="核对识别文字" v-model="text" :rows="9" placeholder="核对识别文字" />
      <p class="explain" :class="{ exceeded: tooLong }">
        {{ text.length }}{{ limit ? ' / ' + limit : '' }} 字{{
          tooLong ? '，请缩短后再填入' : '，请核对换行、数字及标点'
        }}
      </p>
    </template>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :disabled="disabled || !loaded || busy || !text.trim() || tooLong" @click="apply">
        填入正文
      </el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, ref, onBeforeUnmount } from 'vue'
import knowledgeApi from '@/api/knowledgeApi'

const props = defineProps<{ limit?: number; disabled?: boolean }>()
const emit = defineEmits<{ apply: [text: string] }>()
const visible = ref(false),
  busy = ref(false),
  loaded = ref(false)
const formats = ref<string[]>([]),
  text = ref(''),
  status = ref('')
const original = ref('')
// OCR 常在连续汉字中间插入空格。只处理这一类，不合并段落、字母或日期数字。
const cleaned = computed(() => text.value.replace(/(\p{Script=Han})[ \t\u3000]+(?=\p{Script=Han})/gu, '$1'))
const tooLong = computed(() => !!props.limit && text.value.length > props.limit)
let generation = 0
function close() {
  generation++
  busy.value = false
  loaded.value = false
  status.value = ''
  formats.value = []
  original.value = ''
  text.value = ''
}
onBeforeUnmount(close)
async function open() {
  close()
  visible.value = true
  const id = generation
  try {
    const available = await knowledgeApi.uploadFormats()
    if (id === generation) formats.value = available
  } catch {
    if (id === generation) status.value = '获取文件格式失败，请重新打开。'
  }
}
async function read(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  input.value = ''
  loaded.value = false
  if (!file.size || file.size > 10 * 1024 * 1024) {
    status.value = '请选择非空文件，大小不能超过 10 MB。'
    return
  }
  const id = ++generation
  busy.value = true
  status.value = '正在识别文件…'
  try {
    const result = await knowledgeApi.extractPracticeText(file)
    // 对话框关闭后即丢弃这次识别，避免把上一份正文填到下一道题。
    if (id !== generation) return
    status.value = file.name + ' · ' + result.pages + ' 页'
    original.value = result.text
    text.value = result.text
    loaded.value = true
  } catch (e) {
    if (id === generation) status.value = e instanceof Error ? e.message : '提取失败，请核对文件格式。'
  } finally {
    if (id === generation) busy.value = false
  }
}
function apply() {
  if (!tooLong.value && text.value.trim() && !props.disabled) emit('apply', text.value)
  visible.value = false
}
</script>
<style scoped>
.explain {
  font-size: 13px;
  color: var(--student-muted);
  line-height: 1.65;
  overflow-wrap: anywhere;
  margin: 8px 0 12px;
}
.clean {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
}
.exceeded {
  color: var(--el-color-danger);
}
</style>
