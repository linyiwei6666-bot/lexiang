import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

// 与原 Nginx 一致：/api 去掉前缀后转发到后端 127.0.0.1:8081
const apiProxy = {
  '/api': {
    target: 'http://127.0.0.1:8081',
    changeOrigin: true,
    rewrite: path => path.replace(/^\/api/, '')
  }
};

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      // TopNav / FootBar 使用字符串 template，需要带模板编译器的 Vue 构建
      vue: 'vue/dist/vue.esm-bundler.js'
    }
  },
  define: {
    __VUE_OPTIONS_API__: 'true',
    __VUE_PROD_DEVTOOLS__: 'false',
    __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false'
  },
  appType: 'spa',
  server: {
    port: 5173,
    proxy: apiProxy
  },
  preview: {
    port: 4173,
    proxy: apiProxy
  }
});
