<template>
  <router-link :to="{ name }" class="nav-item" :class="{ active: isCurrent }"
    :aria-current="isCurrent ? 'page' : undefined" @mouseenter="prefetch" @focus="prefetch" @touchstart.passive="prefetch">
    <el-icon><component :is="icon" /></el-icon>
    <span>{{ label }}</span>
  </router-link>
</template>

<script setup lang="ts">
import { computed, type Component } from 'vue'
import { useRoute } from 'vue-router'
import { preloadRouteByName } from '@/utils/routePreload'

const props = defineProps<{ name: string; label: string; icon: Component; active?: boolean }>()
const route = useRoute()
const isCurrent = computed(() => props.active || route.name === props.name)
function prefetch() { preloadRouteByName(props.name) }
</script>
