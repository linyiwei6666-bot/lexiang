// 页面跳转：原页面使用 location.href = "/xxx.html?..."，SPA 中改为 Vue Router 跳转，地址保持 /xxx.html 不变
let router = null;

export function setRouter(r) {
  router = r;
}

export function go(url) {
  if (/^https?:\/\//.test(url)) {
    location.href = url;
    return;
  }
  // 相对地址（如 "login.html"）按原来的方式相对于站点根目录
  if (!url.startsWith('/')) {
    url = '/' + url;
  }
  if (router) {
    router.push(url);
  } else {
    location.href = url;
  }
}
