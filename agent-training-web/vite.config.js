import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import ElementPlus from 'unplugin-element-plus/vite'

export default defineConfig({
  plugins: [
    vue(),
    ElementPlus(),
    Components({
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
