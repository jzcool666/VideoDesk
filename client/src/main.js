import './tokens.css'
// Vue 启动入口。创建根组件 App 并挂载到 index.html 中的节点，后续页面由 App.vue 决定。
import { createApp } from 'vue'
import './style.css'
import './app.css'
import './site.css'
import './tech.css'
import './reader.css'
import App from './App.vue'

createApp(App).mount('#app')
