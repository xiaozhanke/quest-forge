import { fileURLToPath, URL } from 'node:url'

import { defineConfig, loadEnv, type ProxyOptions } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import tailwindcss from '@tailwindcss/vite'

const createBackendProxy = (target: string): ProxyOptions => ({
  target,
  changeOrigin: true,
})

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd())
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://localhost:6060'

  return {
    base: env.VITE_BASE_URL,
    plugins: [
      vue({
        template: {
          compilerOptions: {
            // Vue 3.5 内置 HTML_TAGS 尚未收录原生语义地标标签 <search>，
            // 排除组件解析使其直接按原生 HTML 元素渲染
            isCustomElement: (tag) => tag === 'search',
          },
        },
      }),
      vueDevTools(),
      AutoImport({
        imports: ['vue'],
        resolvers: [
          ElementPlusResolver({
            importStyle: false,
          }),
        ],
        dts: 'types/auto-imports.d.ts',
      }),
      Components({
        resolvers: [
          ElementPlusResolver({
            importStyle: false,
          }),
        ],
        dts: 'types/components.d.ts',
      }),
      tailwindcss(),
    ],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        // 业务 API
        [env.VITE_API_ROOT || '/api']: createBackendProxy(proxyTarget),
        // OpenAPI 文档（开发便捷访问）
        '/swagger-ui': createBackendProxy(proxyTarget),
        '/v3/api-docs': createBackendProxy(proxyTarget),
      },
    },
  }
})
