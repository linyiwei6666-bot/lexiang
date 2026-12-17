import { createRouter, createWebHistory } from 'vue-router';
import Index from '../views/Index.vue';
import Login from '../views/Login.vue';
import Login2 from '../views/Login2.vue';
import ShopList from '../views/ShopList.vue';
import ShopDetail from '../views/ShopDetail.vue';
import BlogDetail from '../views/BlogDetail.vue';
import BlogEdit from '../views/BlogEdit.vue';
import Info from '../views/Info.vue';
import InfoEdit from '../views/InfoEdit.vue';
import OtherInfo from '../views/OtherInfo.vue';

// 路由地址沿用原来的 xxx.html，页面之间的跳转参数（?id=、?type=、?keyword=）保持不变
const routes = [
  { path: '/', redirect: '/index.html' },
  { path: '/index.html', name: 'index', component: Index, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/index.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/inline-index.css"] } },
  { path: '/login.html', name: 'login', component: Login, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/login.css"] } },
  { path: '/login2.html', name: 'login2', component: Login2, meta: { css: ["/page-css/login.css", "/page-css/desktop.css", "/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/inline-login2.css"] } },
  { path: '/shop-list.html', name: 'shop-list', component: ShopList, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/shop-list.css", "/page-css/main.css", "/page-css/desktop.css"] } },
  { path: '/shop-detail.html', name: 'shop-detail', component: ShopDetail, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/shop-detail.css", "/page-css/main.css", "/page-css/desktop.css"] } },
  { path: '/blog-detail.html', name: 'blog-detail', component: BlogDetail, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/blog-detail.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/inline-blog-detail.css"] } },
  { path: '/blog-edit.html', name: 'blog-edit', component: BlogEdit, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/blog-edit.css"] } },
  { path: '/info.html', name: 'info', component: Info, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/info.css", "/page-css/inline-info.css"] } },
  { path: '/info-edit.html', name: 'info-edit', component: InfoEdit, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/info.css"] } },
  { path: '/other-info.html', name: 'other-info', component: OtherInfo, meta: { css: ["/page-css/element-plus.css", "/page-css/element-icons.css", "/page-css/element-plus-compat.css", "/page-css/main.css", "/page-css/desktop.css", "/page-css/info.css", "/page-css/inline-other-info.css"] } },
  { path: '/:pathMatch(.*)*', redirect: '/index.html' }
];

const router = createRouter({
  history: createWebHistory(),
  routes
});

// 每个页面按原来 <head> 中的顺序加载自己的样式表（原页面各自引入不同的 css，顺序也不同，
// 例如 login2.html 的顺序与其他页面不同），切换页面时整体替换，避免页面之间样式互相影响
// 每个页面按原来 <head> 中的顺序加载自己的样式表（原页面各自引入不同的 css，顺序也不同，
// 例如 login2.html 的顺序与其他页面不同）。做法：每个路由预留一个固定的占位注释节点，
// 该页面的样式表按顺序插在占位节点之前，因此多个页面的样式表之间也保持路由定义的先后顺序；
// 离开页面时移除该页面的样式，避免页面之间样式互相影响。
const anchors = {};
function anchorFor(name) {
  if (!anchors[name]) {
    const c = document.createComment('page-css:' + name);
    document.head.appendChild(c);
    anchors[name] = c;
  }
  return anchors[name];
}
for (const r of routes) {
  if (r.meta && r.meta.css) anchorFor(r.name);
}

function loadPageCss(name, list) {
  const anchor = anchorFor(name);
  return Promise.all(list.map(href => new Promise(resolve => {
    const link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = href;
    link.setAttribute('data-page-css', name);
    link.onload = link.onerror = () => resolve();
    document.head.insertBefore(link, anchor);
  })));
}
function removePageCss(name) {
  document.querySelectorAll(`link[data-page-css="${name}"]`).forEach(l => l.parentNode.removeChild(l));
}

router.beforeEach(async (to, from) => {
  if (to.name === from.name && document.querySelector(`link[data-page-css="${to.name}"]`)) return;
  await loadPageCss(to.name, (to.meta && to.meta.css) || []);
});
router.afterEach((to, from) => {
  if (from.name && from.name !== to.name) removePageCss(from.name);
});

export default router;
