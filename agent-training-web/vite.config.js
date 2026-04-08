import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

export default defineConfig({
  plugins: [
    vue(),
    // 按需导入 element-plus 组件（大幅减少 JS 体积）
    Components({
      resolvers: [
        ElementPlusResolver({
          importStyle: false, // CSS 已通过 index.css 全局引入，不再单独导入
        })
      ]
    })
  ],
  base: '/agent',
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src')
    }
  },
  optimizeDeps: {
    include: ['echarts', 'vue-echarts', 'element-plus']
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks: {
          'echarts': ['echarts', 'vue-echarts'],
          'element-plus': ['element-plus'],
          'vue-flow': ['@vue-flow/core', '@vue-flow/background', '@vue-flow/controls'],
          'codemirror': ['codemirror', '@codemirror/lang-javascript', '@codemirror/lang-python', '@codemirror/theme-one-dark', 'vue-codemirror'],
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
        changeOrigin: true,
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