// Vue3 + Element Plus 启动辅助：
// 各页面仍然用对象写法定义组件选项（data 可以写成对象，这里统一转成函数），
// 通过 mountApp(options) 创建应用、注册 Element Plus、注册底部导航组件 footBar 后挂载到 #app。
function mountApp(options) {
  // Vue3 要求 data 必须是函数；页面里沿用了 Vue2 的对象写法，这里统一转换
  if (options.data && typeof options.data !== 'function') {
    const dataObj = options.data;
    options.data = function () {
      return dataObj;
    };
  }
  const app = Vue.createApp(options);
  app.use(ElementPlus);
  // Element Plus 不再像 Element UI 那样自动挂到 Vue.prototype.$message，这里手动挂上，页面里的 this.$message 保持可用
  app.config.globalProperties.$message = ElementPlus.ElMessage;
  if (typeof footBar !== 'undefined') {
    app.component('footBar', footBar);
  }
  // 电脑版顶部导航栏
  if (typeof topNav !== 'undefined') {
    app.component('topNav', topNav);
  }
  return app.mount('#app');
}
