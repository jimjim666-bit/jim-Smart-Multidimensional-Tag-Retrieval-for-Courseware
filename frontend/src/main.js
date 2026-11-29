import { createApp } from 'vue'
// 按需引入：组件样式由 unplugin 自动注入；这里仅补全基础变量与命令式弹窗样式
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-message.css'
import 'element-plus/theme-chalk/el-message-box.css'
import './styles/theme.css'
import App from './App.vue'
import router from './router'

const app = createApp(App)
app.use(router)
app.mount('#app')
