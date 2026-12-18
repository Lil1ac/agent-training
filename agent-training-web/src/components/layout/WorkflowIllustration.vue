<template>
  <!-- 画布的几何形状由同一块等距投影的节点复用，宽屏登录页和实训横幅可任意缩放。 -->
  <svg viewBox="0 0 640 390" fill="none" aria-hidden="true" focusable="false" class="workflow-illustration">
    <defs>
      <linearGradient :id="id + 'face'" x2=".86" y2="1">
        <stop stop-color="var(--art-sky)" /><stop offset=".5" stop-color="var(--art-blue)" />
        <stop offset="1" stop-color="var(--art-depth)" />
      </linearGradient>
      <linearGradient :id="id + 'side'">
        <stop stop-color="var(--art-blue)" /><stop offset=".5" stop-color="var(--art-depth)" />
        <stop offset=".51" stop-color="var(--art-shadow)" /><stop offset="1" stop-color="var(--art-blue)" />
      </linearGradient>
      <linearGradient :id="id + 'glass'" x2=".8" y2=".8">
        <stop stop-color="var(--brand-on-solid)" /><stop offset="1" stop-color="var(--art-edge)" />
      </linearGradient>
      <linearGradient :id="id + 'rim'">
        <stop stop-color="var(--art-edge)" /><stop offset=".49" stop-color="var(--art-sky)" />
        <stop offset=".52" stop-color="var(--art-edge)" /><stop offset="1" stop-color="var(--brand-on-solid)" />
      </linearGradient>
      <radialGradient :id="id + 'shade'">
        <stop stop-color="var(--art-depth)" stop-opacity=".34" />
        <stop offset="1" stop-color="var(--art-shadow)" stop-opacity="0" />
      </radialGradient>
      <path :id="id + 'tile'" d="M-118 -12 -22 -66 Q0 -78 22 -66 L118 -12 Q140 0 118 12 L22 66 Q0 78 -22 66 L-118 12 Q-140 0 -118 -12Z" />
      <path :id="id + 'depth'" d="M-129 0 H129 V23 Q129 30 118 36 L22 90 Q0 102 -22 90 L-118 36 Q-129 30 -129 23Z" />
      <g :id="id + 'slab'">
        <use :href="'#' + id + 'depth'" :fill="paint('rim')" />
        <use :href="'#' + id + 'tile'" :fill="paint('glass')" stroke="var(--brand-on-solid)" stroke-width="2.5" />
      </g>
      <g :id="id + 'satellite'">
        <ellipse cy="62" rx="167" ry="86" :fill="paint('shade')" />
        <use :href="'#' + id + 'slab'" />
        <use :href="'#' + id + 'tile'" transform="scale(.9)" fill="var(--brand-on-solid)" />
      </g>
      <path :id="id + 'spark'" d="M0 -12 Q1 -1 10 0 Q1 1 0 12 Q-1 1 -10 0 Q-1 -1 0 -12Z" />
    </defs>
    <g stroke="currentColor" stroke-linejoin="round" stroke-linecap="round">
      <path d="M12 204 270 56 Q320 28 370 56 L628 204 M29 248 274 383 M611 248 366 383" stroke-opacity=".26" stroke-dasharray="4 8" />
      <path d="M103 132 458 334 Q481 347 504 334 L601 278 M537 132 181 334 Q158 347 135 334 L39 278" stroke-width="2.6" stroke-opacity=".7" />
      <path d="M134 289 584 36 M506 289 56 36" stroke-width="2.6" stroke-opacity=".7" />
      <path d="m213 181 -41 -23 m260 20 56 -32 M199 254 166 273 m275 -19 32 19" stroke-width="5" />
      <g stroke-width="2.8" fill="var(--art-tile)">
        <circle cx="176" cy="334" r="5" /><circle cx="465" cy="337" r="5" />
        <circle cx="56" cy="36" r="4" /><circle cx="584" cy="36" r="4" />
      </g>
    </g>
    <ellipse cx="320" cy="281" rx="202" ry="105" :fill="paint('shade')" />
    <g transform="translate(320 236)">
      <use :href="'#' + id + 'slab'" />
      <use :href="'#' + id + 'tile'" transform="translate(0 -14) scale(.91)" fill="var(--brand-mint)" />
      <use :href="'#' + id + 'slab'" transform="translate(0 -37)" />
      <use :href="'#' + id + 'tile'" transform="translate(0 -39) scale(.88)" fill="var(--art-sky)" opacity=".7" />
      <path d="M-87 -26V-94 M87 -26V-94 M0 36V-32" stroke="var(--art-blue)" stroke-width="2" stroke-dasharray="4 6" />
      <g transform="translate(0 -103)">
        <use :href="'#' + id + 'depth'" :fill="paint('side')" />
        <use :href="'#' + id + 'tile'" :fill="paint('face')" stroke="var(--art-edge)" stroke-width="2" />
        <use :href="'#' + id + 'tile'" transform="scale(.91)" stroke="var(--brand-on-solid)" stroke-opacity=".35" />
        <!-- 输入节点分支后汇聚到输出节点。 -->
        <g stroke="var(--brand-on-solid)" stroke-width="6" fill="var(--brand-on-solid)" stroke-linejoin="round">
          <path d="M-53 0 -6 -26 Q0 -30 6 -26 L53 0 6 26 Q0 30 -6 26Z" fill="none" />
          <ellipse cx="-52" rx="12" ry="7" /><ellipse cx="52" rx="12" ry="7" />
          <ellipse cy="-27" rx="12" ry="7" /><ellipse cy="27" rx="12" ry="7" fill="var(--brand-mint)" stroke="var(--brand-mint)" />
        </g>
        <path d="M46 64 74 48 M84 42 88 40" stroke="var(--brand-mint)" stroke-width="4" stroke-linecap="round" />
      </g>
    </g>
    <g v-for="node in satellites" :key="node.icon" :transform="node.position">
      <use :href="'#' + id + 'satellite'" transform="scale(.49)" />
      <g :transform="node.angle" :stroke="node.color" stroke-width="4.5" stroke-linecap="round" stroke-linejoin="round">
        <path :d="node.icon" />
      </g>
    </g>
    <g fill="var(--brand-mint)">
      <use :href="'#' + id + 'spark'" x="462" y="65" />
      <use :href="'#' + id + 'spark'" x="60" y="232" />
      <circle cx="227" cy="41" r="4" /><circle cx="561" cy="323" r="5" />
    </g>
    <g fill="currentColor">
      <use :href="'#' + id + 'spark'" x="184" y="69" /><use :href="'#' + id + 'spark'" x="574" y="223" />
      <circle cx="107" cy="222" r="4" /><circle cx="420" cy="33" r="3" />
    </g>
  </svg>
</template>

<script setup lang="ts">
import { useId } from 'vue'

// 避免同一页的多个图形引用彼此的 SVG 渐变或路径。
const id = useId()
const paint = (name: string) => 'url(#' + id + name + ')'
const satellites = [
  { position: 'translate(96 115)', angle: 'matrix(.98 .54 -.88 .57 0 0)', color: 'var(--art-blue)', icon: 'M-15 -19H15V19H-15Z M-7 -8H7 M-7 0H7 M-7 8H2' },
  { position: 'translate(544 115)', angle: 'matrix(.98 -.54 .88 .57 0 0)', color: 'var(--art-violet)', icon: 'M-11 -10 -22 0 -11 10 M11 -10 22 0 11 10 M4 -16 -4 16' },
  { position: 'translate(130 275)', angle: 'matrix(.98 .54 -.88 .57 0 0)', color: 'var(--art-teal)', icon: 'M-18 -15 Q-10 -18 0 -12 Q10 -18 18 -15V14Q10 11 0 17Q-10 11 -18 14Z M0 -12V16' },
  { position: 'translate(510 275)', angle: 'matrix(.98 -.54 .88 .57 0 0)', color: 'var(--art-blue)', icon: 'M-10 14H-14 Q-20 14 -20 8V-10 Q-20 -16 -14 -16H14 Q20 -16 20 -10V8 Q20 14 14 14H0L-10 22Z M-9 0H-8 M0 0H1 M9 0H10' }
]
</script>

<style scoped>
.workflow-illustration { display: block; width: 100%; height: auto; color: var(--art-blue); pointer-events: none; }
</style>
