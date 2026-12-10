// 开发服务器在这里配置 Vue 插件和请求代理。本地页面与后端端口不同时，沿代理目标查请求最终发往哪里。
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '..', '')
  const backend = env.VITE_DEV_PROXY_TARGET || 'http://localhost:9090'
  return {
    envDir: '..',
    plugins: [vue()],
    server: {
      proxy: Object.fromEntries(
        ['/user', '/media', '/analysis', '/admin', '/research', '/health'].map(path => [
          path,
          { target: backend, changeOrigin: true }
        ])
      )
    }
  }
})
