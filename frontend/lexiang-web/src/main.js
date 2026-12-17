import { createApp } from 'vue';
import ElementPlus, { ElMessage } from 'element-plus';
import App from './App.vue';
import router from './router';
import { setRouter } from './utils/nav';
import topNav from './components/TopNav.js';
import footBar from './components/FootBar.js';

setRouter(router);

// 顶部导航里的 <a href="/xxx.html"> 改为前端路由跳转（保留 Ctrl/⌘ 点击新开标签的默认行为）
document.addEventListener('click', e => {
  if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
  const a = e.target.closest && e.target.closest('a[href]');
  if (!a) return;
  const href = a.getAttribute('href');
  if (!href || !href.startsWith('/') || a.target === '_blank') return;
  e.preventDefault();
  router.push(href);
});

const app = createApp(App);
app.use(ElementPlus);
// Element Plus 不再像 Element UI 那样自动挂到 Vue.prototype.$message，这里手动挂上，页面里的 this.$message 保持可用
app.config.globalProperties.$message = ElMessage;
app.component('topNav', topNav);
app.component('footBar', footBar);
app.use(router);
router.isReady().then(() => app.mount('#root'));
