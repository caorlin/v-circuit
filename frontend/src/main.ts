// ant-design-vue 官方基础样式重置（body margin、box-sizing 等）
import 'ant-design-vue/dist/reset.css'
// 全局汽车电路风格主题（设计令牌 + 基础样式）
import './styles/theme.css'

import { createApp } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import router from './router'
import { bindProjectTheme } from './stores/nodeTheme'
import { bindStandardSync } from './stores/standardSync'

const app = createApp(App)

app.use(createPinia())
app.use(router)

// 节点样式跟随当前项目：启动套用该项目样式，之后切换项目自动换（须在 pinia 安装后）
bindProjectTheme()
// 服务端标准明细同步：切项目即拉 /standard/detail 覆盖本地同名键（须在主题绑定之后）
bindStandardSync()

app.mount('#app')
