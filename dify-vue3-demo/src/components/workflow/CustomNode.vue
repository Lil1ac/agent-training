<template>
  <div class="custom-node" :class="{ 'is-selected': selected, 'is-locked': isLocked }" @mouseleave="onMouseLeave">
    <Handle id="target" type="target" :position="Position.Left" class="custom-target-handle" />
    
    <div class="node-header" :class="`type-${data.originalType}`">
      <el-icon class="node-icon" :class="`icon-${data.originalType}`"><component :is="getIcon(data.originalType)" /></el-icon>
      <span class="node-title">{{ data.label }}</span>
      <el-icon v-if="isLocked" class="lock-icon"><Lock /></el-icon>
      
      <!-- 操作菜单：如果有可用操作则始终渲染 -->
      <div v-if="hasActions" class="node-actions">
         <el-icon class="more-btn" @click.stop="toggleMenu"><MoreFilled /></el-icon>
         
         <!-- 下拉菜单 -->
         <div v-if="showMenu" class="action-menu" @click.stop>
            <div v-if="canDelete" class="menu-item delete" @click="onDelete">
               <el-icon><Delete /></el-icon>
               <span>删除</span>
            </div>
         </div>
      </div>
    </div>
    
    <div class="node-body">
      <div class="node-type">{{ data.originalType }}</div>
      <div class="node-desc" v-if="data.desc">{{ data.desc }}</div>
    </div>

    <Handle id="source" type="source" :position="Position.Right" class="custom-source-handle">
      <el-icon class="plus-icon"><Plus /></el-icon>
    </Handle>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { Handle, Position, useVueFlow } from '@vue-flow/core'
import { Lock, User, VideoPlay, Setting, ChatDotRound, MoreFilled, Plus, Delete } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { useTaskStore } from '@/stores/taskStore'

const props = defineProps<{
  id: string
  data: any
  selected: boolean
  stepPolicy?: any
}>()

const showMenu = ref(false)
const { removeNodes } = useVueFlow()
const { canDeleteNode } = useWorkflowPermission()
const taskStore = useTaskStore()

const isProtectedNode = computed(() => {
  const type = props.data?.originalType || props.data?.type
  return type === 'start' || type === 'end'
})

const canDeleteByStep = computed(() => {
  if (!props.stepPolicy) return true
  if (props.stepPolicy.allowDeleteNode === undefined) return true
  return Boolean(props.stepPolicy.allowDeleteNode)
})

const isLocked = computed(() => {
  if (taskStore.stepPolicy && taskStore.stepAllowEditNodeIds?.length && !taskStore.stepAllowEditNodeIds.includes(props.id)) return true
  const policy = props.stepPolicy
  if (policy?.allowEditNodeIds?.length && !policy.allowEditNodeIds.includes(props.id)) return true
  return taskStore.graphConfig?.nodes?.[props.id]?.lockPosition === true
})

/** 仅在有 stepPolicy（学生标准演练）时禁止删开始/结束节点；模板配置下可删 */
const canDelete = computed(() => {
  if (!canDeleteByStep.value) return false
  if (props.stepPolicy && isProtectedNode.value) return false
  return canDeleteNode(props.id)
})

const hasActions = computed(() => {
  // 检查是否有可用操作。当前只有“删除”是一个操作。
  // 如果稍后添加“复制”或其他操作，将它们包含在这里。
  return canDelete.value
})

const onDelete = () => {
  if (!canDeleteByStep.value) {
    ElMessage.warning('本步骤不允许删除节点')
    showMenu.value = false
    return
  }
  if (props.stepPolicy && isProtectedNode.value) {
    ElMessage.warning('模板节点不允许删除')
    showMenu.value = false
    return
  }
  removeNodes([props.id])
  showMenu.value = false
}

const toggleMenu = () => {
  showMenu.value = !showMenu.value
}
// 点击外部关闭菜单逻辑通常需要全局监听，这里简单处理：鼠标离开节点时关闭菜单
const onMouseLeave = () => {
  showMenu.value = false
}

const getIcon = (type: string) => {
  switch (type) {
    case 'start': return User
    case 'end': return VideoPlay
    case 'llm': return ChatDotRound
    case 'agent': return ChatDotRound
    default: return Setting
  }
}
</script>

<style scoped>
.custom-node {
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  width: 200px;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);
  position: relative;
}

.custom-node:hover {
  box-shadow: 0 10px 15px -3px rgba(0, 0, 0, 0.1), 0 4px 6px -2px rgba(0, 0, 0, 0.05);
  transform: translateY(-2px);
}

.custom-node.is-selected {
  border-color: #3b82f6;
  box-shadow: 0 0 0 2px rgba(59, 130, 246, 0.3);
}

.custom-node.is-locked {
  background: #f8fafc;
  border-color: #e2e8f0;
}

.node-header {
  padding: 10px 14px;
  border-bottom: 1px solid rgba(0,0,0,0.05);
  display: flex;
  align-items: center;
  gap: 8px;
  background: linear-gradient(to bottom, #ffffff, #f8fafc);
  border-radius: 12px 12px 0 0;
  transition: background 0.3s;
}

/* Node Types Coloring */
.node-header.type-start { background: #eff6ff; color: #1d4ed8; }
.node-header.type-end { background: #fff1f2; color: #be123c; }
.node-header.type-llm { background: #f5f3ff; color: #6d28d9; }
.node-header.type-agent { background: #ecfeff; color: #0e7490; }
.node-header.type-tool { background: #f0fdf4; color: #15803d; }

.node-icon {
  font-size: 16px;
  padding: 4px;
  border-radius: 6px;
  background: rgba(255,255,255,0.6);
}
.icon-start { color: #2563eb; }
.icon-end { color: #e11d48; }
.icon-llm { color: #7c3aed; }
.icon-agent { color: #0891b2; }

.node-title {
  font-weight: 600;
  font-size: 13px;
  color: #334155;
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.node-body {
  padding: 12px 14px;
  background: #ffffff;
  border-radius: 0 0 12px 12px;
}

.node-type {
  font-size: 10px;
  color: #94a3b8;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 6px;
  font-weight: 600;
}

.node-desc {
  font-size: 12px;
  color: #64748b;
  line-height: 1.5;
}

/* 手柄样式 */
.custom-source-handle {
  width: 16px;
  height: 16px;
  background: #3b82f6;
  border: 2px solid #ffffff;
  border-radius: 50%;
  right: -8px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  box-shadow: 0 2px 4px rgba(59, 130, 246, 0.3);
  z-index: 10;
  opacity: 0; /* 默认隐藏 */
}

.custom-target-handle {
  width: 10px;
  height: 10px;
  background: #cbd5e1;
  left: -5px;
  border: 2px solid white;
  opacity: 0; /* 默认隐藏 */
  transition: opacity 0.2s;
}

/* 悬停或选中时显示手柄 */
.custom-node:hover .custom-source-handle,
.custom-node:hover .custom-target-handle,
.custom-node.is-selected .custom-source-handle,
.custom-node.is-selected .custom-target-handle {
  opacity: 1;
}

.custom-source-handle:hover {
  background: #2563eb;
  /* 移除宽度高度变化，防止动画过大 */
}

.plus-icon {
  color: white;
  font-size: 10px;
}
/* ... 其余样式 ... */
/* 操作菜单 */
.node-actions {
  position: relative;
  display: flex;
  align-items: center;
}

.more-btn {
  padding: 4px;
  border-radius: 4px;
  color: #94a3b8;
  cursor: pointer;
  transition: all 0.2s;
  opacity: 0;
}

.custom-node:hover .more-btn,
.custom-node.is-selected .more-btn,
.action-menu {
  opacity: 1;
}

.more-btn:hover {
  background: #f1f5f9;
  color: #475569;
}

.action-menu {
  position: absolute;
  top: 100%;
  right: 0;
  margin-top: 4px;
  background: white;
  border: 1px solid #e2e8f0;
  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1);
  border-radius: 6px;
  padding: 4px;
  min-width: 100px;
  z-index: 20;
  animation: slideIn 0.1s ease-out;
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  font-size: 12px;
  color: #475569;
  cursor: pointer;
  border-radius: 4px;
  transition: background 0.1s;
}

.menu-item:hover {
  background: #f1f5f9;
}

.menu-item.delete:hover {
  background: #fef2f2;
  color: #ef4444;
}

@keyframes slideIn {
  from { opacity: 0; transform: translateY(-4px); }
  to { opacity: 1; transform: translateY(0); }
}
</style>
