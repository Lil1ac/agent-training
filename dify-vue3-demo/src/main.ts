import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import './style.css'
import App from './App.vue'
import router from './router/index.js'

// 为 wheel/touch 事件默认使用 passive 监听器，消除控制台 [Violation] 警告并提升滚动流畅度
const passiveEvents = ['touchstart', 'touchmove', 'touchend', 'wheel']
const origAddEventListener = EventTarget.prototype.addEventListener
EventTarget.prototype.addEventListener = function (
  type: string,
  listener: EventListenerOrEventListenerObject,
  options?: boolean | AddEventListenerOptions
) {
  let opts = options
  if (typeof opts === 'object' && opts !== null && opts.passive === undefined && passiveEvents.includes(type)) {
    opts = { ...opts, passive: true }
  } else if (opts === undefined && passiveEvents.includes(type)) {
    opts = { passive: true }
  }
  return origAddEventListener.call(this, type, listener, opts)
}

const app = createApp(App)

// 注册 Element Plus
app.use(ElementPlus)
app.use(createPinia())

// 注册所有图标
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component)
}

app.use(router)
app.mount('#app')
