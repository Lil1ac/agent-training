import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'
import { createRequire } from 'node:module'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import ElementPlus from 'unplugin-element-plus/vite'

// 本地可能同时保留 npm 平铺目录与 pnpm 链接。沿 Vue 封装解析核心模块，
// 保证扩展与编辑器共享类/Facet 身份，也避免强制使用根目录中较旧的 view API。
const projectRequire = createRequire(import.meta.url)
const editorRequire = createRequire(projectRequire.resolve('vue-codemirror'))
const editorCoreAliases = Object.fromEntries(
  ['@codemirror/state', '@codemirror/view'].map(name => [
    name, path.join(path.dirname(editorRequire.resolve(name)), 'index.js')
  ])
)

export default defineConfig({
  plugins: [
    vue(),
    ElementPlus(),
    Components({
      // 节点配置组件都通过各 node/definition.ts 显式注册；排除它们可避免同名 Config 全局组件冲突。
      globs: [
        'src/components/**/*.vue',
        '!src/components/workflow/nodes/**/Config.vue',
      ],
      resolvers: [
        ElementPlusResolver({
          importStyle: 'css',
        })
      ]
    })
  ],
  base: '/agent',
  resolve: {
    alias: {
      ...editorCoreAliases,
      '@': path.resolve(__dirname, 'src')
    }
  },
  optimizeDeps: {
    include: ['element-plus']
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks: {
          'vue-vendor': ['vue', 'vue-router', 'pinia'],
          // 注意：echarts 和 element-plus 不放在 manualChunks 里，否则 Vite 会自动为它们添加
          // <link rel="modulepreload">，导致登录页等轻量页面也下载大体积公共包
          'vue-flow': ['@vue-flow/core', '@vue-flow/background', '@vue-flow/controls'],
          // 业务代码只使用 vue-codemirror 与具体语言扩展，不需要把 codemirror 聚合包打进同一块。
          'codemirror-core': ['vue-codemirror', '@codemirror/view'],
          'codemirror-lang': ['@codemirror/lang-javascript', '@codemirror/lang-python', '@codemirror/theme-one-dark'],
        }
      }
    },
    chunkSizeWarningLimit: 500,
    sourcemap: false,
    minify: 'esbuild',
    esbuildOptions: {
      drop: ['console', 'debugger']
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/agent/api': {
        target: 'http://localhost:8080',
        // 保留浏览器的 Host（含端口），让网关正确识别经开发代理转发的同源请求。
        changeOrigin: false,
        ws: false,
        headers: {
          Connection: 'keep-alive'
        },
        configure: (proxy, _options) => {
          proxy.on('proxyRes', (proxyRes, req, _res) => {
            const ct = proxyRes.headers['content-type'] || ''
            if (ct.includes('text/event-stream')) {
              proxyRes.headers['cache-control'] = 'no-cache, no-store, no-transform'
              proxyRes.headers['x-accel-buffering'] = 'no'
              delete proxyRes.headers['content-encoding']
              delete proxyRes.headers['content-length']
              delete proxyRes.headers['transfer-encoding']
            }
          })
        }
      }
    }
  }
})
