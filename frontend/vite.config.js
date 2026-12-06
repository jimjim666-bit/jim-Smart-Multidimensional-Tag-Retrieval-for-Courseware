import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

// 开发期代理跟随后端 SERVER_PORT，未设置时使用 Spring Boot 的默认项目端口。
export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需自动引入：模板组件与对应样式自动注册，未使用的组件不打包
    AutoImport({ resolvers: [ElementPlusResolver()] }),
    Components({ resolvers: [ElementPlusResolver()] })
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: `http://127.0.0.1:${process.env.SERVER_PORT || '8080'}`,
        changeOrigin: true
      }
    }
  }
})
