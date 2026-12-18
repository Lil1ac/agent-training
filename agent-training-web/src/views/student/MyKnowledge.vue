<template>
  <div class="library-page">
    <div v-if="loading && !loaded" v-loading="true" class="library-loading" aria-label="正在加载知识库" />
    <el-result v-else-if="error" icon="warning" :title="error">
      <template #extra>
        <el-button v-if="datasetId" @click="backToList">返回知识库</el-button>
        <el-button type="primary" @click="refresh()">重新加载</el-button>
      </template>
    </el-result>
    <template v-else-if="datasetId">
      <KnowledgeDocuments v-if="selected" :key="selected.id" :dataset="selected" :user-id="userId"
        :records="records" :loading="loading" @refresh="refresh()" @deleted="backToList" />
      <el-empty v-else description="知识库不存在或当前账号无权访问">
        <el-button type="primary" @click="backToList">返回知识库</el-button>
      </el-empty>
    </template>
    <template v-else>
      <header class="library-toolbar">
        <h2>{{ searching ? '搜索结果' : '个人知识库' }} <span v-if="searching || personal.length">{{ searching ? matched.length : personal.length }}</span></h2>
        <div class="library-actions">
          <el-input v-model="keyword" :prefix-icon="Search" clearable placeholder="搜索知识库" aria-label="搜索知识库" />
          <el-button class="refresh-btn" :icon="Refresh" :loading="loading" aria-label="刷新知识库" title="刷新" @click="refresh()" />
          <div v-if="personal.length > 1 || shared.length > 1" role="group" aria-label="显示方式" class="view-switch">
            <button v-for="mode in modes" :key="mode.name" type="button" :title="mode.name" :aria-label="mode.name"
              :aria-pressed="compact === mode.compact" @click="compact = mode.compact">
              <el-icon><component :is="mode.icon" /></el-icon>
            </button>
          </div>
        </div>
        <el-button v-if="personal.length || searching" class="create" type="primary" :icon="Plus" @click="creating = true">新建知识库</el-button>
      </header>
      <el-empty v-if="searching && !matched.length" description="没有匹配的知识库">
        <el-button @click="keyword = ''">清空搜索</el-button>
      </el-empty>
      <template v-else>
        <LibraryEmpty v-if="!personal.length && !searching" @create="creating = true" />
        <template v-for="group in groups" :key="group.title">
          <section v-if="group.items.length" :aria-label="group.title" class="shelf">
            <h2 v-if="group.shared || searching">{{ group.title }} <span>{{ group.items.length }}</span></h2>
            <div class="library-grid" :class="{ rows: compact || group.items.length === 1 }">
              <router-link v-for="item in group.items" :key="item.id" class="library-card"
                :to="{ name: 'learning-knowledge', query: { dataset: item.id } }">
                <LibraryCover :dataset="item" />
                <div class="card-copy">
                  <h3 :title="item.name">{{ item.name }}</h3>
                  <p v-if="item.description" :title="item.description">{{ item.description }}</p>
                </div>
                <div class="facts">
                  <span><el-icon><Document /></el-icon>{{ documentCount(item) }} 份文档</span>
                  <span v-if="indexLabel(item)"><el-icon><Connection /></el-icon>{{ indexLabel(item) }}</span>
                  <LibraryStatus :status="datasetStatus(item)" />
                </div>
                <el-icon class="go"><ArrowRight /></el-icon>
              </router-link>
            </div>
          </section>
        </template>
      </template>
      <KnowledgeSettingsDialog v-if="creating" :user-id="userId" @close="creating = false" @saved="onCreated" />
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Connection, Document, Grid, List, Plus, Refresh, Search } from '@element-plus/icons-vue'
import useAuth from '@/composables/useAuth'
import KnowledgeDocuments from './knowledge/KnowledgeDocuments.vue'
import KnowledgeSettingsDialog from './knowledge/KnowledgeSettingsDialog.vue'
import LibraryEmpty from './knowledge/LibraryEmpty.vue'
import LibraryCover from './knowledge/LibraryCover.vue'
import LibraryStatus from './knowledge/LibraryStatus.vue'
import { datasetStatus, documentCount, indexLabel } from './knowledge/knowledgeState'
import { useKnowledgeLibrary } from './knowledge/useKnowledgeLibrary'

const route = useRoute()
const router = useRouter()
const { user } = useAuth()
const userId = computed(() => user.value?.id ?? '')
const datasetId = computed(() => typeof route.query.dataset === 'string' ? route.query.dataset : '')
const { datasets, selected, records, loaded, loading, error, refresh } = useKnowledgeLibrary(userId, datasetId)
const creating = ref(false)
const keyword = ref('')
const searching = computed(() => !!keyword.value.trim())
const compact = ref(false)
const modes = [
  { name: '封面视图', icon: Grid, compact: false },
  { name: '列表视图', icon: List, compact: true }
]
const personal = computed(() => datasets.value.filter(item => item.visibility === 'PRIVATE'))
const shared = computed(() => datasets.value.filter(item => item.visibility === 'TEACHER_SHARED'))
const matched = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  return datasets.value.filter(item => [item.name, item.description].some(text => text?.toLowerCase().includes(query)))
})
const groups = computed(() => [
  { title: '个人知识库', shared: false, items: matched.value.filter(item => item.visibility === 'PRIVATE') },
  { title: '教师共享', shared: true, items: matched.value.filter(item => item.visibility === 'TEACHER_SHARED') }
])

function backToList() {
  void router.replace({ name: 'learning-knowledge' })
}

function onCreated(id?: string) {
  creating.value = false
  keyword.value = ''
  if (id) void router.push({ name: 'learning-knowledge', query: { dataset: id } })
  else void refresh()
}
</script>

<style scoped>
.library-page { max-width: 1280px; margin: 0 auto; container: library / inline-size; }
.library-loading { min-height: 280px; }
.library-toolbar, .library-actions, .view-switch, .facts, .facts > span {
  display: flex; align-items: center;
}
.library-toolbar { gap: 12px; margin-bottom: 20px; }
h2 { margin: 0; font-size: 21px; font-weight: 660; line-height: 1.45; }
h2 span { margin-left: 5px; font-size: 16px; font-weight: 500; color: var(--student-muted); }
.library-actions { gap: 10px; margin-left: auto; }
.library-actions .el-input { width: clamp(185px, 21cqw, 260px); }
.library-actions :deep(.el-input__wrapper) { min-height: 36px; }
.library-actions .refresh-btn, .create { height: 38px; }
.library-actions .refresh-btn { width: 38px; padding: 0; font-size: 16px; }
.create { padding-inline: 14px 16px; }
.view-switch {
  padding: 3px; gap: 2px; border: 1px solid var(--portal-control-border);
  border-radius: 10px; background: var(--student-surface);
}
.view-switch button {
  display: grid; place-items: center; border: 0; width: 33px; height: 30px;
  color: var(--student-muted); background: none; font-size: 17px; border-radius: 6px; cursor: pointer;
}
.view-switch button[aria-pressed="true"] { background: var(--student-accent-soft); color: var(--student-accent); }
.shelf + .shelf, .empty-library + .shelf { margin-top: 34px; }
.shelf h2 { margin-bottom: 16px; }
.library-grid { display: grid; gap: 18px; grid-template-columns: repeat(2, minmax(0,1fr)); }
.library-card {
  display: grid; grid-template-columns: auto minmax(0, 1fr) auto; grid-template-rows: 1fr auto;
  grid-template-areas: "cover copy go" "cover facts facts"; gap: 13px 22px; align-items: center;
  min-width: 0; padding: 23px 24px; text-decoration: none; color: inherit;
  background: var(--student-surface); border-radius: var(--portal-radius); border: 1px solid var(--student-border);
  box-shadow: var(--portal-shadow);
}
.library-cover { grid-area: cover; }
.card-copy { grid-area: copy; align-self: start; min-width: 0; }
.card-copy h3, .card-copy p {
  margin: 0; overflow: hidden; display: -webkit-box; overflow-wrap: anywhere;
  -webkit-line-clamp: 2; -webkit-box-orient: vertical;
}
.card-copy h3 { font-size: 18px; font-weight: 650; line-height: 1.45; }
.card-copy p { margin-top: 6px; font-size: 14px; line-height: 1.6; text-wrap: pretty; color: var(--student-muted); }
.go { grid-area: go; color: var(--portal-subtle); font-size: 15px; align-self: start; margin-top: 5px; }
.facts {
  grid-area: facts; color: var(--student-muted); font-size: 13px; line-height: 22px;
  flex-wrap: wrap; gap: 5px 18px; font-variant-numeric: tabular-nums;
}
.facts > span { gap: 5px; white-space: nowrap; }
.facts .el-icon { font-size: 15px; }
.facts .library-status { gap: 7px; }
@container library (min-width: 800px) {
  .rows { grid-template-columns: 1fr; gap: 0; }
  .rows .library-card {
    grid-template-areas: "cover copy facts go"; grid-template-columns: auto minmax(0, 1fr) auto auto;
    grid-template-rows: auto; padding: 17px 24px; border-radius: 0;
  }
  .rows .library-card:first-child { border-radius: var(--portal-radius) var(--portal-radius) 0 0; }
  .rows .library-card:last-child { border-bottom-left-radius: var(--portal-radius); border-bottom-right-radius: var(--portal-radius); }
  .rows .library-card + .library-card { margin-top: -1px; }
  .rows .library-cover { width: 47px; }
  .rows .go, .rows .card-copy { align-self: center; margin-top: 0; }
  .rows .card-copy p { -webkit-line-clamp: 1; margin-top: 4px; }
  .rows .card-copy h3 { font-size: 17px; }
  .rows .facts { display: grid; grid-template-columns: 102px 110px 92px; gap: clamp(12px, 3cqw, 48px); }
  .rows .library-status { grid-column: 3; }
}
@container library (max-width: 930px) {
  .library-card { padding: 20px; column-gap: 15px; }
  .library-cover { width: 64px; }
  .facts { column-gap: 12px; }
}
@container library (width < 800px) {
  .library-grid { grid-template-columns: 1fr; gap: 14px; }
  .view-switch { display: none; }
}
@container library (max-width: 600px) {
  .library-toolbar { flex-wrap: wrap; justify-content: space-between; gap: 14px; margin-bottom: 16px; }
  .library-actions { order: 1; width: 100%; }
  .library-actions .el-input { flex: 1; min-width: 0; }
  h2 { font-size: 19px; }
  .library-card { padding: 17px; gap: 13px 14px; grid-template-areas: "cover copy go" "facts facts facts"; }
  .library-cover { width: 50px; }
  .card-copy h3 { font-size: 16px; }
  .card-copy p { margin-top: 4px; font-size: 13px; }
  .facts { justify-content: space-between; gap: 6px; }
  .shelf + .shelf, .empty-library + .shelf { margin-top: 24px; }
}
@media (prefers-reduced-motion: no-preference) {
  .library-card { transition: border-color 160ms, box-shadow 160ms; }
  .library-cover { transition: transform 180ms ease-out; }
}
@media (hover: hover) {
  .library-card:hover { z-index: 1; border-color: var(--student-accent); box-shadow: var(--portal-float-shadow); }
  .library-card:hover h3, .library-card:hover .go, .view-switch button:hover { color: var(--student-accent); }
  .library-card:hover .library-cover { transform: translateY(-2px) rotate(-2deg); }
}
.library-card:focus-visible { z-index: 1; }
</style>
