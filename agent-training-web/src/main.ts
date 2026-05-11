import { createApp } from 'vue'
import { createPinia } from 'pinia'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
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
  if (passiveEvents.includes(type) && typeof opts === 'object' && opts !== null && opts.passive === undefined) {
    opts = { ...opts, passive: true }
  } else if (passiveEvents.includes(type) && (opts === undefined || typeof opts === 'boolean')) {
    opts = { capture: !!opts, passive: true }
  }
  return origAddEventListener.call(this, type, listener, opts)
}

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.mount('#app')
